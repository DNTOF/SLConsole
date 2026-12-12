// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplayMapLabelsTest {
    /** 近似度量:拉丁字符 0.55em,CJK 1em。 */
    private val measurer = ReplayMapLabels.Measurer { text, fontPx ->
        text.sumOf { ch -> if (ch.code > 0x2E80) 1.0 else 0.55 }.toFloat() * fontPx
    }

    private fun assertFits(layout: ReplayMapLabels.Layout, tile: Float) {
        val maxW = tile * ReplayMapLabels.FILL_RATIO
        layout.lines.forEach { assertTrue("'$it' wider than tile", measurer.width(it, layout.fontPx) <= maxW + 0.01f) }
        assertTrue(layout.lines.size * layout.lineHeightPx <= tile + 0.01f)
    }

    @Test
    fun fontIsFixedProportionOfTile() {
        val a = ReplayMapLabels.fit("Ramp", 60f, measurer)!!
        val b = ReplayMapLabels.fit("Ramp", 120f, measurer)!!
        assertEquals(60f * ReplayMapLabels.FONT_RATIO, a.fontPx, 0.001f)
        assertEquals(2f, b.fontPx / a.fontPx, 0.001f)
    }

    @Test
    fun tooSmallTileDrawsNothingAndZoomRevealsIt() {
        assertNull(ReplayMapLabels.fit("Tesla Gate", 14f, measurer))
        assertNotNull(ReplayMapLabels.fit("Tesla Gate", 40f, measurer))
    }

    @Test
    fun longNamesWrapAndStayInsideTile() {
        for (tile in listOf(30f, 45f, 60f, 96f)) {
            for (name in listOf("Warhead Control Room", "Checkpoint (to Entrance Zone)", "核弹控制室", "检查点(通往办公区)", "SCP-049 / 173 Chamber")) {
                val layout = ReplayMapLabels.fit(name, tile, measurer) ?: continue
                assertFits(layout, tile)
            }
        }
    }

    @Test
    fun overflowIsEllipsized() {
        val layout = ReplayMapLabels.fit("Checkpoint (to Entrance Zone) extra extra extra words", 36f, measurer)!!
        assertTrue(layout.lines.last().endsWith("\u2026"))
        assertFits(layout, 36f)
    }

    @Test
    fun latinWordsAreNeverBrokenMidWord() {
        val names = listOf("Crossroads", "Checkpoint (to Entrance Zone)", "Warhead Control Room", "Evacuation Shelter", "Gate A (surface exit)", "Straight corridor")
        for (tile in listOf(45f, 60f, 80f, 120f)) {
            for (name in names) {
                val layout = ReplayMapLabels.fit(name, tile, measurer) ?: continue
                if (layout.lines.last().endsWith("\u2026")) continue
                assertEquals("$name @ $tile", name, layout.lines.joinToString(" "))
                assertFits(layout, tile)
            }
        }
    }

    @Test
    fun longSingleWordShrinksFontBeforeBreaking() {
        // 10 个拉丁字符在 FONT_RATIO 下刚好略宽于格子时,缩小字号后整词放下
        val tile = 60f
        val wide = ReplayMapLabels.Measurer { text, fontPx -> text.length * fontPx * 0.62f }
        val layout = ReplayMapLabels.fit("Crossroads", tile, wide)!!
        assertEquals(listOf("Crossroads"), layout.lines)
        assertTrue(layout.fontPx < tile * ReplayMapLabels.FONT_RATIO)
        assertTrue(layout.fontPx >= tile * ReplayMapLabels.FONT_RATIO * 0.7f - 0.001f)
    }

    @Test
    fun cjkWrapsPerCharacterAndKeepsAllCharacters() {
        for (tile in listOf(60f, 80f, 120f)) {
            val name = "检查点(通往办公区)"
            val layout = ReplayMapLabels.fit(name, tile, measurer)!!
            if (layout.lines.last().endsWith("\u2026")) continue
            assertEquals(name, layout.lines.joinToString(""))
            assertTrue(layout.lines.size > 1)
            assertFits(layout, tile)
        }
    }

    @Test
    fun blankTextIsSkipped() {
        assertNull(ReplayMapLabels.fit("  ", 80f, measurer))
    }

    @Test
    fun humanizeRawNames() {
        assertEquals("Office Sm", ReplayMapLabels.humanizeRaw("EzOfficeSm"))
        assertEquals("Curve", ReplayMapLabels.humanizeRaw("HCZ_Curve"))
        assertEquals("Servers", ReplayMapLabels.humanizeRaw("HczServers"))
        assertEquals("Servers", ReplayMapLabels.humanizeRaw("HczServers (Clone)"))
        assertEquals("Servers", ReplayMapLabels.humanizeRaw("HczServers (1)"))
    }

    @Test
    fun corridorShapes() {
        assertEquals("Curve", ReplayMapLabels.corridorShapeOf("HCZ_Curve"))
        assertEquals("Straight", ReplayMapLabels.corridorShapeOf("LCZ_Straight"))
        assertEquals("", ReplayMapLabels.corridorShapeOf("Unnamed"))
        assertEquals("TShape", ReplayMapLabels.corridorShapeOf("EZ_ThreeWay (Clone)"))
        assertEquals("XShape", ReplayMapLabels.corridorShapeOf("HCZ_Crossing(Clone)"))
        assertEquals("Straight", ReplayMapLabels.corridorShapeOf("HCZ_Straight_Column (Clone)"))
        assertEquals("Curve", ReplayMapLabels.corridorShapeOf("HCZ_Corner_Deep (Clone)"))
        assertNull(ReplayMapLabels.corridorShapeOf("Hcz096"))
    }
}
