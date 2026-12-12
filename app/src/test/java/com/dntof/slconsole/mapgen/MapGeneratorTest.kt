// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.mapgen

import com.dntof.slconsole.TestStrings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MapGeneratorTest {
    init {
        TestStrings.install()
    }

    @Test
    fun everyShapeOccupiesOneCell() {
        val shapes = listOf("Endroom", "Straight", "Curve", "TShape", "XShape")
        assertEquals(shapes.toSet(), MapGenData.SHAPE_GRID_SIZE.keys)
        for (shape in shapes) {
            assertEquals(shape, 1 to 1, MapGenData.SHAPE_GRID_SIZE[shape])
        }
    }

    @Test
    fun layoutFootprintStaysOneCellForEveryShapeAndRotation() {
        for (shape in MapGenData.SHAPE_GRID_SIZE.keys) {
            for (rot in listOf(0, 90, 180, 270)) {
                val laid = MapGenerator.layoutFromGen(listOf(spawned(shape, rot, 0.0, 0.0)))
                val room = laid.rooms.single()
                assertEquals("$shape@$rot w", 15.0, room.w, 0.001)
                assertEquals("$shape@$rot d", 15.0, room.d, 0.001)
                assertEquals("$shape@$rot spanX", 15.0, laid.maxX - laid.minX, 0.001)
                assertEquals("$shape@$rot spanZ", 15.0, laid.maxZ - laid.minZ, 0.001)
            }
        }
    }

    @Test
    fun adjacentRoomsShareAnEdgeWithoutExtraPadding() {
        val laid = MapGenerator.layoutFromGen(
            listOf(
                spawned("Straight", 0, 0.0, 0.0),
                spawned("Endroom", 0, 15.0, 0.0).copy(name = "Lcz914"),
            ),
        )
        assertEquals(2, laid.rooms.size)
        assertTrue(laid.rooms.all { it.w == 15.0 && it.d == 15.0 })
        assertEquals(-7.5, laid.minX, 0.001)
        assertEquals(22.5, laid.maxX, 0.001)
        assertEquals(30.0, laid.maxX - laid.minX, 0.001)
    }

    @Test
    fun worldSlotAndYBucketMatchUnityGrid() {
        assertEquals(7 to 5, MapGenerator.worldGridSlot(105.0, 75.0))
        assertEquals(4 to 8, MapGenerator.worldGridSlot(60.0, 120.0))
        assertEquals(13 to 6, MapGenerator.worldGridSlot(195.0, 90.0))
        assertEquals(5 to 0, MapGenerator.worldGridSlot(76.0, 0.0))
        assertEquals(1, MapGenerator.worldYBucket(100.0))
        assertEquals(-1, MapGenerator.worldYBucket(-100.0))
        assertEquals(3, MapGenerator.worldYBucket(300.0))
        assertEquals(-3, MapGenerator.worldYBucket(-300.0))
    }

    private fun spawned(shape: String, rot: Int, x: Double, z: Double) = SpawnedRoom(
        name = if (shape == "Endroom") "LczClassDSpawn" else "Unnamed",
        shape = shape,
        zone = "LightContainment",
        coordsX = 0,
        coordsZ = 0,
        rotY = rot,
        worldX = x,
        worldY = 100.0,
        worldZ = z,
        conn = emptyList(),
    )
}
