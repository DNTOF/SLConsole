// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.ui.screens

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.PathParser
import com.dntof.slconsole.data.model.HitboxZones
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HitboxDiagramTest {
    @Test
    fun heatColor_hitsStopsAndClamps() {
        assertColor(Color(0xFF1E293B), HitboxSilhouette.heatColor(0f))
        assertColor(Color(0xFFFF2D55), HitboxSilhouette.heatColor(50f))
        assertColor(Color(0xFFFF2D55), HitboxSilhouette.heatColor(100f))
        assertColor(Color(0xFF1E293B), HitboxSilhouette.heatColor(-4f))
        assertColor(Color(0xFF1E293B), HitboxSilhouette.heatColor(Float.NaN))
        assertColor(Color(0xFF1E293B), HitboxSilhouette.heatColor(10f, scale = 0f))
        HitboxSilhouette.HEAT_STOPS.forEach { stop ->
            assertColor(stop.color, HitboxSilhouette.heatColor(stop.at, scale = 1f))
        }
    }

    @Test
    fun heatColor_interpolatesLinearlyBetweenStops() {
        val u = (0.075f - 0f) / (0.15f - 0f)
        val expected = lerp(Color(0xFF1E293B), Color(0xFF7C3F12), u)
        assertColor(expected, HitboxSilhouette.heatColor(0.075f, scale = 1f))

        val mid = 0.15f + (0.35f - 0.15f) * 0.5f
        val expectedMid = lerp(Color(0xFF7C3F12), Color(0xFFB45309), 0.5f)
        assertColor(expectedMid, HitboxSilhouette.heatColor(mid, scale = 1f))
    }

    @Test
    fun coordinates_mapHeightAndLateralIntoTheViewBox() {
        assertEquals(900f, HitboxSilhouette.VIEW_W)
        assertEquals(760f, HitboxSilhouette.VIEW_H)
        assertEquals(716f, HitboxSilhouette.ratioToY(0f), 0.001f)
        assertEquals(44f, HitboxSilhouette.ratioToY(1f), 0.001f)
        assertEquals(380f, HitboxSilhouette.ratioToY(0.5f), 0.001f)
        assertEquals(716f - 0.62f * 672f, HitboxSilhouette.ratioToY(0.62f), 0.001f)
        assertEquals(716f - 0.50f * 672f, HitboxSilhouette.ratioToY(0.50f), 0.001f)
        assertEquals(716f - 0.28f * 672f, HitboxSilhouette.ratioToY(0.28f), 0.001f)
        assertEquals(716f, HitboxSilhouette.ratioToY(Float.NaN), 0.001f)

        assertEquals(450f, HitboxSilhouette.lateralToX(0f), 0.001f)
        assertEquals(420f, HitboxSilhouette.lateralToX(0.1f), 0.001f)
        assertEquals(510f, HitboxSilhouette.lateralToX(-0.2f), 0.001f)
        assertTrue(HitboxSilhouette.lateralToX(0.2f) < HitboxSilhouette.CX)

        val dot = HitboxSilhouette.scatterOffset(0.9f, 0.01f)
        assertEquals(450f - 0.01f * 300f, dot!!.x, 0.001f)
        assertEquals(716f - 0.9f * 672f, dot.y, 0.001f)
        assertNull(HitboxSilhouette.scatterOffset(Float.NaN, 0f))
        assertNull(HitboxSilhouette.scatterOffset(0.5f, Float.POSITIVE_INFINITY))
    }

    @Test
    fun scatterColor_followsCoarseAndFine() {
        assertEquals(HitboxSilhouette.DOT_HEAD, HitboxSilhouette.scatterColor("head", null))
        assertEquals(HitboxSilhouette.DOT_HEAD, HitboxSilhouette.scatterColor("", "head"))
        assertEquals(HitboxSilhouette.DOT_BODY, HitboxSilhouette.scatterColor("body", "chest"))
        assertEquals(HitboxSilhouette.DOT_BODY, HitboxSilhouette.scatterColor("body", "stomach"))
        assertEquals(HitboxSilhouette.DOT_LIMB, HitboxSilhouette.scatterColor("limb", "left_thigh"))
        assertEquals(HitboxSilhouette.DOT_LIMB, HitboxSilhouette.scatterColor("", "right_forearm"))
        assertEquals(HitboxSilhouette.DOT_UNKNOWN, HitboxSilhouette.scatterColor("", null))
        assertEquals(HitboxSilhouette.DOT_UNKNOWN, HitboxSilhouette.scatterColor("nope", "unknown"))
    }

    @Test
    fun paths_parseAndCoverAllElevenZones() {
        assertEquals(11, HitboxSilhouette.zones.size)
        assertEquals(HitboxZones.ANATOMICAL.toSet(), HitboxSilhouette.zones.map { it.key }.toSet())
        assertEquals(HitboxZones.ANATOMICAL.toSet(), HitboxSilhouette.paintOrder.toSet())
        val start = HitboxSilhouette.zones.filter { it.calloutOnStart }.map { it.key }.toSet()
        assertEquals(
            setOf(
                HitboxZones.HEAD,
                HitboxZones.RIGHT_UPPER_ARM,
                HitboxZones.RIGHT_FOREARM,
                HitboxZones.RIGHT_THIGH,
                HitboxZones.RIGHT_CALF,
            ),
            start,
        )
        HitboxSilhouette.zones.forEach { zone ->
            val nodes = PathParser().parsePathString(zone.d).toNodes()
            assertTrue("${zone.key} parsed empty", nodes.isNotEmpty())
            assertTrue("${zone.key} does not start with MoveTo", nodes.first() is PathNode.MoveTo)
            assertTrue("${zone.key} is not closed", nodes.any { it is PathNode.Close })
            assertTrue(zone.centerX in HitboxSilhouette.CROP_LEFT..HitboxSilhouette.CROP_RIGHT)
            assertTrue(zone.centerY in HitboxSilhouette.CROP_TOP..HitboxSilhouette.CROP_BOTTOM)
            assertEquals(zone.key, HitboxSilhouette.hitTest(zone.centerX, zone.centerY))
        }
        val head = PathParser().parsePathString(HitboxSilhouette.zones.first { it.key == HitboxZones.HEAD }.d).toNodes()
        val move = head.first() as PathNode.MoveTo
        assertEquals(450f, move.x, 0.001f)
        assertEquals(46f, move.y, 0.001f)
        assertTrue(head.any { it is PathNode.CurveTo })

        val neck = PathParser().parsePathString(HitboxSilhouette.NECK).toNodes()
        assertTrue(neck.first() is PathNode.MoveTo)
        assertTrue(neck.any { it is PathNode.LineTo })
        val waist = PathParser().parsePathString(HitboxSilhouette.WAIST).toNodes()
        assertTrue(waist.first() is PathNode.MoveTo)
        assertTrue(waist.any { it is PathNode.LineTo })
        assertEquals(2, HitboxSilhouette.HANDS.size)
        assertEquals(338f, HitboxSilhouette.HANDS[0].cx, 0.001f)
        assertEquals(562f, HitboxSilhouette.HANDS[1].cx, 0.001f)

        assertNull(HitboxSilhouette.hitTest(10f, 10f))
        assertNull(HitboxSilhouette.hitTest(450f, 20f))
        assertNull(HitboxSilhouette.hitTest(Float.NaN, 100f))
        assertEquals(HitboxZones.HEAD, HitboxSilhouette.hitTest(450f, 100f))
        assertEquals(HitboxZones.CHEST, HitboxSilhouette.hitTest(450f, 204f))
        assertEquals(HitboxZones.LEFT_UPPER_ARM, HitboxSilhouette.hitTest(540f, 245f))
        assertEquals(HitboxZones.RIGHT_CALF, HitboxSilhouette.hitTest(416f, 618f))
    }

    @Test
    fun fitAndCallouts_keepTheBodyAndLabelsInside() {
        val fit = HitboxSilhouette.fit(centerLeft = 100f, centerRight = 220f, canvasHeight = 280f)
        val headTop = fit.sy(46f)
        val feet = fit.sy(712f)
        assertTrue(headTop > 0f)
        assertTrue(feet < 280f)
        assertTrue(fit.sx(327f) > 100f)
        assertTrue(fit.sx(573f) < 220f)
        val windowMid = (fit.sx(HitboxSilhouette.CROP_LEFT) + fit.sx(HitboxSilhouette.CROP_RIGHT)) / 2f
        assertEquals(160f, windowMid, 0.5f)
        assertEquals(windowMid, fit.sx(HitboxSilhouette.CX), 0.5f)
        assertEquals(450f, fit.svgX(fit.sx(450f)), 0.01f)
        assertEquals(100f, fit.svgY(fit.sy(100f)), 0.01f)

        val packed = HitboxSilhouette.packCenters(listOf(100f, 110f, 120f), 30f, 0f, 200f)
        assertEquals(100f, packed[0], 0.01f)
        assertTrue(packed[1] >= packed[0] + 30f - 0.01f)
        assertTrue(packed[2] >= packed[1] + 30f - 0.01f)

        val squeezed = HitboxSilhouette.packCenters(listOf(80f, 90f, 95f), 30f, 0f, 100f)
        assertTrue(squeezed.first() >= 0f)
        assertTrue(squeezed.last() <= 100f)
        assertTrue(squeezed[1] >= squeezed[0] + 30f - 0.01f)

        val placed = HitboxSilhouette.placeCallouts(fit, canvasHeight = 320f, calloutHeight = 32f, minGap = 36f)
        assertEquals(11, placed.map { it.key }.toSet().size)
        placed.groupBy { it.onStart }.values.forEach { group ->
            val ys = group.map { it.centerY }.sorted()
            for (i in 1 until ys.size) {
                assertTrue(ys[i] >= ys[i - 1] + 36f - 0.5f)
            }
            assertTrue(ys.first() >= 16f)
            assertTrue(ys.last() <= 304f)
        }
    }

    private fun assertColor(expected: Color, actual: Color) {
        assertEquals(expected.alpha, actual.alpha, 0.004f)
        assertEquals(expected.red, actual.red, 0.004f)
        assertEquals(expected.green, actual.green, 0.004f)
        assertEquals(expected.blue, actual.blue, 0.004f)
    }
}
