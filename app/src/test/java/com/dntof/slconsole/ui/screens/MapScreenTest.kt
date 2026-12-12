// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.ui.screens

import com.dntof.slconsole.mapgen.MapRoomUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MapScreenTest {
    @Test
    fun cellEdgePrefersOwningRoomOverNearerPivot() {
        // LczClassDSpawn 的格子覆盖 x=76,但几何上更靠近隔壁房间的中心。
        val spawn = room("LczClassDSpawn", "LightContainment", 68.0, 100.0, 0.0)
        val neighbor = room("Lcz914", "LightContainment", 83.0, 100.0, 0.0)
        val hit = closestRoomTo(76.0, 100.0, 0.0, listOf(neighbor, spawn))
        assertEquals("LczClassDSpawn", hit?.rawName)
        assertEquals("LightContainment", hit?.zone)
    }

    @Test
    fun yBucketSeparatesStackedZones() {
        val spawn = room("LczClassDSpawn", "LightContainment", 75.0, 100.0, 0.0)
        val heavy = room("Hcz096", "HeavyContainment", 75.0, -100.0, 0.0)
        val rooms = listOf(heavy, spawn)
        assertEquals("LightContainment", closestRoomTo(76.0, 100.0, 0.0, rooms)?.zone)
        assertEquals("LczClassDSpawn", closestRoomTo(76.0, 100.0, 0.0, rooms)?.rawName)
        assertEquals("HeavyContainment", closestRoomTo(76.0, -100.0, 0.0, rooms)?.zone)
        assertEquals("Hcz096", closestRoomTo(76.0, -90.0, 0.0, rooms)?.rawName)
    }

    @Test
    fun serverZoneWinsWhenPivotWouldCrossZones() {
        val spawn = room("LczClassDSpawn", "LightContainment", 68.0, 100.0, 0.0)
        val heavy = room("Hcz096", "HeavyContainment", 76.0, -100.0, 0.0)
        val rooms = listOf(heavy, spawn)
        // y 缺失时两种楼层的纵向距离一样,最近中心会落到重收容区。
        assertEquals("HeavyContainment", closestRoomTo(76.0, 0.0, 0.0, rooms)?.zone)
        assertEquals(
            "LczClassDSpawn",
            closestRoomTo(76.0, 0.0, 0.0, rooms, zone = "LCZ")?.rawName,
        )
        assertEquals(
            "LightContainment",
            closestRoomTo(76.0, -100.0, 0.0, rooms, zone = "LightContainment")?.zone,
        )
    }

    @Test
    fun namedZoneWithoutThatCellFallsBackInsideTheZone() {
        val spawn = room("LczClassDSpawn", "LightContainment", 0.0, 100.0, 0.0)
        val heavy = room("Hcz096", "HeavyContainment", 75.0, -100.0, 0.0)
        val rooms = listOf(heavy, spawn)
        assertEquals("Hcz096", closestRoomTo(76.0, -100.0, 0.0, rooms)?.rawName)
        assertEquals(
            "LczClassDSpawn",
            closestRoomTo(76.0, -100.0, 0.0, rooms, zone = "lcz")?.rawName,
        )
    }

    @Test
    fun unmatchedCellFallsBackToNearestPivot() {
        val left = room("LczClassDSpawn", "LightContainment", 0.0, 100.0, 0.0)
        val right = room("Lcz914", "LightContainment", 100.0, 100.0, 0.0)
        val hit = closestRoomTo(40.0, 100.0, 0.0, listOf(right, left))
        assertEquals("LczClassDSpawn", hit?.rawName)
    }

    @Test
    fun surfaceAndPocketStayOffTheFacility() {
        val spawn = room("LczClassDSpawn", "LightContainment", 75.0, 100.0, 0.0)
        val rooms = listOf(spawn)
        assertNull(closestRoomTo(76.0, 300.0, 0.0, rooms))
        assertNull(closestRoomTo(76.0, 250.0, 0.0, rooms))
        assertNull(closestRoomTo(76.0, -300.0, 0.0, rooms))
        assertNull(closestRoomTo(10.0, 40.0, 0.0, rooms, zone = "Surface"))
        assertNull(closestRoomTo(10.0, 40.0, 0.0, rooms, zone = "Pocket"))
        assertNull(closestRoomTo(1.0, 1.0, 1.0, emptyList()))
    }

    private fun room(name: String, zone: String, x: Double, y: Double, z: Double) = MapRoomUi(
        rawName = name,
        label = name,
        zone = zone,
        shape = "Endroom",
        isCorridor = false,
        glyph = "rect",
        rx = x,
        rz = z,
        w = 15.0,
        d = 15.0,
        worldX = x,
        worldY = y,
        worldZ = z,
        conn = emptyList(),
    )
}
