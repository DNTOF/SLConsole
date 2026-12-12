// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.ui.screens

import com.dntof.slconsole.TestStrings
import com.dntof.slconsole.data.model.ReplayRoomMeta
import com.dntof.slconsole.mapgen.MapRoomUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ReplayMapLayoutTest {
    init {
        TestStrings.install()
    }

    @Test
    fun hallwayMapsToGlyphsLabelsAndConnections() {
        val model = ReplayMapLayout.toModel(
            listOf(
                room("LczClassDSpawn", "LightContainment", "Endroom", 0, 0),
                room("LCZ_Straight (Clone)", "LightContainment", "Straight", 1, 0),
                room("Lcz914", "lcz", "Endroom", 2, 0),
            ),
        )
        val spawn = model.rooms.first { it.rawName == "LczClassDSpawn" }
        val corridor = model.rooms.first { it.isCorridor }
        val chamber = model.rooms.first { it.rawName == "Lcz914" }

        assertEquals("D 级人员出生点", spawn.label)
        assertEquals("rect", spawn.glyph)
        assertEquals("直线走廊", corridor.label)
        assertEquals("corridor", corridor.glyph)
        assertFalse(corridor.label.contains("Clone"))
        assertEquals("SCP-914 收容间", chamber.label)
        assertEquals("octagon", chamber.glyph)
        assertEquals("LightContainment", chamber.zone)

        assertTrue(spawn.conn.contains(1 to 0))
        assertTrue(corridor.conn.contains(-1 to 0))
        assertTrue(corridor.conn.contains(1 to 0))
        assertTrue(chamber.conn.contains(-1 to 0))

        assertEquals(0.0, spawn.rx, 0.001)
        assertEquals(15.0, corridor.rx, 0.001)
        assertEquals(30.0, chamber.rx, 0.001)
        assertEquals(15.0, spawn.w, 0.001)
        assertEquals(15.0, corridor.w, 0.001)
        assertEquals(15.0, corridor.d, 0.001)
    }

    @Test
    fun straightCorridorStaysOneCellWhenRotated() {
        val model = ReplayMapLayout.toModel(
            listOf(room("LCZ_Straight", "LightContainment", "Straight", 0, 0, rot = 90.0)),
        )
        val corridor = model.rooms.single()
        assertEquals(15.0, corridor.w, 0.001)
        assertEquals(15.0, corridor.d, 0.001)
    }

    @Test
    fun heavyRoomsMirrorAndLightRoomsShareTheSameShiftAsPlayers() {
        val model = ReplayMapLayout.toModel(
            listOf(
                room("LczClassDSpawn", "LightContainment", "Endroom", 0, 0, x = 0.0, z = 0.0),
                room("Hcz096", "HeavyContainment", "Endroom", 4, 0, x = 60.0, z = 0.0),
            ),
        )
        val light = model.rooms.first { it.zone == "LightContainment" }
        val heavy = model.rooms.first { it.zone == "HeavyContainment" }
        assertEquals("octagon", heavy.glyph)
        assertEquals(-heavy.worldX, heavy.rx, 0.001)
        assertEquals(-heavy.worldZ, heavy.rz, 0.001)
        assertTrue(light.rx != light.worldX || light.rz != light.worldZ)
        assertTrue(model.layout.lightShiftDx != 0.0 || model.layout.lightShiftDz != 0.0)

        val inLight = ReplayMapLayout.placePlayer("LightContainment", 1.0, 2.0, 0, 0, 90, model)!!
        assertEquals(light.rx + 1.0, inLight.x, 0.001)
        assertEquals(light.rz + 2.0, inLight.z, 0.001)
        assertEquals(90, inLight.yaw)

        val inHeavy = ReplayMapLayout.placePlayer("hcz", heavy.worldX + 1.0, heavy.worldZ + 2.0, 4, 0, 90, model)!!
        assertEquals(-(heavy.worldX + 1.0), inHeavy.x, 0.001)
        assertEquals(-(heavy.worldZ + 2.0), inHeavy.z, 0.001)
        assertEquals(270, inHeavy.yaw)
    }

    @Test
    fun mirroredHeavyNeighborsPointAtEachOther() {
        val model = ReplayMapLayout.toModel(
            listOf(
                room("Hcz096", "HeavyContainment", "Endroom", 0, 0, x = 0.0, z = 0.0),
                room("Hcz079", "HeavyContainment", "Endroom", -1, 0, x = -15.0, z = 0.0, rot = 180.0),
            ),
        )
        val h096 = model.rooms.first { it.rawName == "Hcz096" }
        val h079 = model.rooms.first { it.rawName == "Hcz079" }
        assertTrue(h096.conn.contains(1 to 0))
        assertTrue(h079.conn.contains(-1 to 0))
        assertEquals(0.0, h096.rx, 0.001)
        assertEquals(15.0, h079.rx, 0.001)
    }

    @Test
    fun entranceCheckpointKeepsGateGlyphAndStripsClone() {
        val model = ReplayMapLayout.toModel(
            listOf(
                room(
                    "HczCheckpointToEntranceZone (Clone)",
                    "HeavyContainment",
                    "Straight",
                    1,
                    2,
                    x = 15.0,
                    z = 30.0,
                    rot = 270.0,
                ),
            ),
        )
        val gate = model.rooms.single()
        assertEquals("gate", gate.glyph)
        assertEquals("检查点(通往办公区)", gate.label)
        assertFalse(gate.label.contains("Clone"))
        assertEquals(setOf(-1 to 0, 1 to 0), gate.conn.toSet())
    }

    @Test
    fun gridFallbackUsesCellsAndSnapsPlayersToRoomCenters() {
        val model = ReplayMapLayout.toModel(
            listOf(
                room("LczClassDSpawn", "LightContainment", "Endroom", 0, 0, x = 0.0, z = 0.0),
                room("LCZ_Straight (Clone)", "LightContainment", "Straight", 1, 0, x = 0.0, z = 0.0),
            ),
        )
        assertTrue(model.usedGridFallback)
        assertFalse(model.gridFromWorld)
        val corridor = model.rooms.first { it.isCorridor }
        assertEquals(15.0, corridor.rx, 0.001)
        val mark = ReplayMapLayout.placePlayer("LightContainment", 999.0, 999.0, 1, 0, 0, model)
        assertNotNull(mark)
        assertEquals(corridor.rx, mark!!.x, 0.001)
        assertEquals(corridor.rz, mark.z, 0.001)
    }

    @Test
    fun gridSlotsConnectWhenWorldRoundingWouldCollide() {
        val model = ReplayMapLayout.toModel(
            listOf(
                room("LczClassDSpawn", "LightContainment", "Endroom", 0, 0, x = 7.6, z = 0.0),
                room("LCZ_Straight", "LightContainment", "Straight", 1, 0, x = 22.4, z = 0.0),
            ),
        )
        val spawn = model.rooms.first { it.rawName == "LczClassDSpawn" }
        val corridor = model.rooms.first { it.isCorridor }
        assertTrue(spawn.conn.contains(1 to 0))
        assertTrue(corridor.conn.contains(-1 to 0))
        assertEquals(7.6, spawn.rx, 0.001)
        assertEquals(22.4, corridor.rx, 0.001)
        assertFalse(model.gridFromWorld)
    }

    @Test
    fun surfaceAndMissingGridStayOffTheFacility() {
        val model = ReplayMapLayout.toModel(
            listOf(room("LczClassDSpawn", "LightContainment", "Endroom", 0, 0)),
        )
        assertNull(ReplayMapLayout.placePlayer("Surface", 12.0, 4.0, null, null, 10, model))
        assertNull(ReplayMapLayout.placePlayer("Outside", 12.0, 4.0, 0, 0, 10, model))
        assertNull(ReplayMapLayout.placePlayer("LightContainment", 1.0, 1.0, null, null, 0, model))
        assertEquals(180, ReplayMapLayout.displayYaw("Entrance", 0))
        assertEquals(0, ReplayMapLayout.displayYaw("LightContainment", 0))
    }

    @Test
    fun unknownNamesDropCloneSuffixAndTraySitsBelowTheFacility() {
        val model = ReplayMapLayout.toModel(
            listOf(room("EzOfficeSm (Clone)", "Entrance", "", 0, 0, x = 10.0, z = -5.0)),
        )
        val office = model.rooms.single()
        assertEquals("Office Sm", office.label)
        assertEquals("rect", office.glyph)
        assertEquals("Entrance", office.zone)
        assertFalse(office.label.contains("Clone"))
        val tray = ReplayMapLayout.trayPositions(model.rooms, 2)
        assertEquals(2, tray.size)
        val floor = model.rooms.maxOf { it.rz + it.d / 2.0 }
        assertTrue(tray.all { it.second > floor })
        val framed = ReplayMapLayout.framedBounds(model.rooms, tray)!!
        assertTrue(framed[3] >= tray.maxOf { it.second })
    }

    @Test
    fun curveNameAndEmptyInput() {
        val curve = ReplayMapLayout.toModel(
            listOf(room("HCZ_Curve (1)", "HeavyContainment", "Curve", 0, 0)),
        ).rooms.single()
        assertEquals("转角走廊", curve.label)
        assertTrue(curve.isCorridor)
        assertEquals("corridor", curve.glyph)

        val empty = ReplayMapLayout.toModel(emptyList())
        assertTrue(empty.rooms.isEmpty())
        assertNull(ReplayMapLayout.framedBounds(empty.rooms, emptyList()))
        val onlySurface = ReplayMapLayout.toModel(
            listOf(room("Outside", "Surface", "Endroom", 0, 0, x = 5.0, z = 5.0)),
        )
        assertTrue(onlySurface.rooms.isEmpty())
    }

    @Test
    fun previewSampleHasConnectionsAcrossZones() {
        val model = ReplayMapLayout.toModel(previewRooms())
        assertTrue(model.rooms.count { it.conn.isNotEmpty() } >= 4)
        val spawn = model.rooms.first { it.rawName == "LczClassDSpawn" }
        val branch = model.rooms.first { it.shape == "TShape" }
        assertTrue(spawn.conn.contains(1 to 0))
        assertTrue(branch.conn.any { it.first != 0 || it.second != 0 })
    }

    @Test
    fun zeroedServerGridSeparatesRoomsAndPlacesPlayers() {
        val model = ReplayMapLayout.toModel(slDataApiRooms())
        assertFalse(model.usedGridFallback)
        assertTrue(model.gridFromWorld)
        assertEquals(7, model.rooms.size)
        assertEquals(
            listOf(7 to 5, 8 to 5, 9 to 5, 4 to 8, 3 to 8, 13 to 6, 13 to 7),
            model.cells,
        )

        val spawn = model.rooms.first { it.rawName == "LczClassDSpawn" }
        val lczHall = model.rooms.first { it.zone == "LightContainment" && it.isCorridor }
        val chamber = model.rooms.first { it.rawName == "Lcz914" }
        val h096 = model.rooms.first { it.rawName == "Hcz096" }
        val hczHall = model.rooms.first { it.zone == "HeavyContainment" && it.isCorridor }
        val gate = model.rooms.first { it.rawName == "EzGateA" }
        val ezHall = model.rooms.first { it.zone == "Entrance" && it.isCorridor }

        assertEquals("LightContainment", spawn.zone)
        assertEquals("HeavyContainment", h096.zone)
        assertEquals("Entrance", gate.zone)
        assertTrue(spawn.conn.contains(1 to 0))
        assertEquals(setOf(-1 to 0, 1 to 0), lczHall.conn.toSet())
        assertTrue(chamber.conn.contains(-1 to 0))
        assertTrue(h096.conn.contains(1 to 0))
        assertTrue(hczHall.conn.contains(-1 to 0))
        assertTrue(gate.conn.contains(0 to -1))
        assertTrue(ezHall.conn.contains(0 to 1))
        assertEquals(15.0, lczHall.w, 0.001)
        assertEquals(15.0, lczHall.d, 0.001)
        assertEquals(15.0, hczHall.w, 0.001)
        assertEquals(15.0, ezHall.w, 0.001)

        val inSpawn = ReplayMapLayout.placePlayer("LightContainment", 105.0, 75.0, 0, 0, 90, model)!!
        assertEquals(spawn.rx, inSpawn.x, 0.001)
        assertEquals(spawn.rz, inSpawn.z, 0.001)
        assertEquals(90, inSpawn.yaw)
        val nearEdge = ReplayMapLayout.placePlayer("lcz", 107.0, 76.0, 0, 0, 0, model)!!
        assertTrue(inside(spawn, nearEdge.x, nearEdge.z))
        assertFalse(inside(lczHall, nearEdge.x, nearEdge.z))

        val inHeavy = ReplayMapLayout.placePlayer("HeavyContainment", 62.0, 121.0, 0, 0, 90, model)!!
        assertEquals(270, inHeavy.yaw)
        assertTrue(inside(h096, inHeavy.x, inHeavy.z))
        assertFalse(inside(hczHall, inHeavy.x, inHeavy.z))
        assertEquals(-62.0, inHeavy.x, 0.001)
        assertEquals(-121.0, inHeavy.z, 0.001)

        val inGate = ReplayMapLayout.placePlayer("Entrance", 196.0, 91.0, 0, 0, 0, model)!!
        assertTrue(inside(gate, inGate.x, inGate.z))
        assertFalse(inside(ezHall, inGate.x, inGate.z))
        assertEquals(180, inGate.yaw)

        assertNull(ReplayMapLayout.placePlayer("Surface", 10.0, 40.0, 0, 0, 0, model))
    }

    @Test
    fun collidingGridInOneZoneFallsBackToWorldSlots() {
        val model = ReplayMapLayout.toModel(
            listOf(
                room("LczClassDSpawn", "LightContainment", "Endroom", 4, 2, x = 105.0, z = 75.0),
                room("LCZ_Straight", "LightContainment", "Straight", 4, 2, x = 120.0, z = 75.0),
                room("Hcz096", "HeavyContainment", "Endroom", 4, 2, x = 60.0, z = 120.0),
            ),
        )
        assertTrue(model.gridFromWorld)
        assertFalse(model.usedGridFallback)
        val spawn = model.rooms.first { it.rawName == "LczClassDSpawn" }
        val corridor = model.rooms.first { it.isCorridor }
        assertTrue(spawn.conn.contains(1 to 0))
        assertTrue(corridor.conn.contains(-1 to 0))
        assertEquals(105.0, spawn.worldX, 0.001)
        assertEquals(60.0, model.rooms.first { it.rawName == "Hcz096" }.worldX, 0.001)
        assertEquals(listOf(7 to 5, 8 to 5, 4 to 8), model.cells)
    }

    private fun inside(room: MapRoomUi, x: Double, z: Double): Boolean =
        abs(x - room.rx) <= room.w / 2.0 + 0.001 && abs(z - room.rz) <= room.d / 2.0 + 0.001

    /** 当前 SLDataAPI 回放:每间房和玩家帧的 gx/gz 都是 0,x/z 才是 15 米网格上的世界坐标。 */
    private fun slDataApiRooms(): List<ReplayRoomMeta> = listOf(
        room("LczClassDSpawn", "LightContainment", "Endroom", 0, 0, x = 105.0, z = 75.0, y = 100.0),
        room("LCZ_Straight (Clone)", "LightContainment", "Straight", 0, 0, x = 120.0, z = 75.0, y = 100.0),
        room("Lcz914", "LightContainment", "Endroom", 0, 0, x = 135.0, z = 75.0, y = 100.0),
        room("Hcz096", "HeavyContainment", "Endroom", 0, 0, x = 60.0, z = 120.0, y = -100.0),
        room("HCZ_Straight (Clone)", "HeavyContainment", "Straight", 0, 0, x = 45.0, z = 120.0, y = -100.0),
        room("EzGateA", "Entrance", "Endroom", 0, 0, x = 195.0, z = 90.0, y = -100.0),
        room("EZ_Straight (Clone)", "Entrance", "Straight", 0, 0, x = 195.0, z = 105.0, y = -100.0),
        room("Outside", "Surface", "Endroom", 0, 0, x = 10.0, z = 40.0, y = 300.0),
    )

    private fun previewRooms(): List<ReplayRoomMeta> = listOf(
        room("LczClassDSpawn", "LightContainment", "Endroom", 0, 0, x = 0.0, z = 0.0),
        room("LCZ_ThreeWay (Clone)", "LightContainment", "TShape", 1, 0, x = 15.0, z = 0.0, rot = 90.0),
        room("LCZ_Straight (Clone)", "LightContainment", "Straight", 2, 0, x = 30.0, z = 0.0),
        room("Lcz914", "LightContainment", "Endroom", 3, 0, x = 45.0, z = 0.0),
        room("Lcz330", "LightContainment", "Endroom", 1, 1, x = 15.0, z = 15.0, rot = 270.0),
        room("Hcz096", "HeavyContainment", "Endroom", 0, -4, x = 0.0, z = -60.0, rot = 180.0),
        room("HCZ_Straight (Clone)", "HeavyContainment", "Straight", 1, -4, x = 15.0, z = -60.0),
        room("HczCheckpointToEntranceZone", "HeavyContainment", "Straight", 2, -4, x = 30.0, z = -60.0),
        room("EZ_Straight (Clone)", "Entrance", "Straight", 3, -4, x = 45.0, z = -60.0, rot = 270.0),
        room("EzGateA", "Entrance", "Endroom", 4, -4, x = 60.0, z = -60.0, rot = 270.0),
        room("HCZ_Curve (Clone)", "HeavyContainment", "Curve", 1, -5, x = 15.0, z = -75.0, rot = 180.0),
    )

    private fun room(
        name: String,
        zone: String,
        shape: String,
        gx: Int,
        gz: Int,
        x: Double = gx * 15.0,
        z: Double = gz * 15.0,
        y: Double = 0.0,
        rot: Double = 0.0,
    ) = ReplayRoomMeta(
        name = name,
        zone = zone,
        shape = shape,
        gx = gx,
        gz = gz,
        rotY = rot,
        x = x,
        z = z,
        y = y,
    )
}
