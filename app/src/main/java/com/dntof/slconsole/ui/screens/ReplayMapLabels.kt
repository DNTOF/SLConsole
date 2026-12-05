// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.ui.screens

import com.dntof.slconsole.mapgen.MapGenData
import kotlin.math.floor

/**
 * 回放 2D 地图的房间标签。
 *
 * 字号是房间格子边长的固定比例([FONT_RATIO]),标签和格子一起缩放;
 * 放不进格子的名字换行、省略,仍放不下或字号小到看不清就不画。
 * 画的时候再按格子矩形裁剪,不会溢出到邻居或玩家名上。
 */
internal object ReplayMapLabels {
    /** 标签字号 = 格子边长 × 此比例。 */
    const val FONT_RATIO = 0.17f

    /** 低于此字号(px)不画,放大后自然显现。 */
    const val MIN_FONT_PX = 5f

    /** 文字可用宽度占格子边长的比例(左右各留边距)。 */
    const val FILL_RATIO = 0.94f

    private const val LINE_HEIGHT = 1.15f
    private const val MAX_LINES = 3
    private const val ELLIPSIS = "\u2026"

    /** 量取一段文字在给定字号下的宽度(px)。 */
    fun interface Measurer {
        fun width(text: String, fontPx: Float): Float
    }

    class Layout(val lines: List<String>, val fontPx: Float, val lineHeightPx: Float)

    /** 放不下时依次缩小字号的倍数(整体仍是格子边长的固定比例,只是个别长名字略小)。 */
    private val SHRINK_STEPS = floatArrayOf(1f, 0.9f, 0.8f, 0.7f)

    private fun isCjk(ch: Char) = ch.code >= 0x2E80

    /**
     * 把 [text] 排进边长 [tilePx] 的格子。放不下返回 null(不画)。
     * 拉丁文只在空格处换行,汉字按字符换行;单个拉丁单词放不下时先缩小字号,
     * 缩到底仍放不下才按字符断开,行数超出则最后一行以省略号收尾。
     */
    fun fit(text: String, tilePx: Float, measurer: Measurer): Layout? {
        val clean = text.trim()
        if (clean.isEmpty() || tilePx <= 0f) return null
        if (tilePx * FONT_RATIO < MIN_FONT_PX) return null
        val maxW = tilePx * FILL_RATIO

        var lastFont = 0f
        for (step in SHRINK_STEPS) {
            val fontPx = tilePx * FONT_RATIO * step
            if (fontPx < MIN_FONT_PX) break
            lastFont = fontPx
            val lineH = fontPx * LINE_HEIGHT
            val maxLines = floor(maxW / lineH).toInt().coerceIn(1, MAX_LINES)
            val lines = wrap(clean, maxW, fontPx, measurer, breakLatinWords = false) ?: continue
            if (lines.isNotEmpty() && lines.size <= maxLines) return Layout(lines, fontPx, lineH)
        }
        // 缩到底仍不行:在最小可读字号下按字符断开、必要时省略
        val fontPx = lastFont
        val lineH = fontPx * LINE_HEIGHT
        val maxLines = floor(maxW / lineH).toInt().coerceIn(1, MAX_LINES)
        val lines = wrap(clean, maxW, fontPx, measurer, breakLatinWords = true) ?: return null
        if (lines.isEmpty()) return null
        val shown = if (lines.size <= maxLines) lines else {
            val kept = lines.take(maxLines).toMutableList()
            kept[maxLines - 1] = ellipsize(lines.drop(maxLines - 1).joinToString(" "), maxW, fontPx, measurer)
            kept
        }
        // 省略后只剩一个孤立的省略号时,等于什么都没说
        if (shown.all { it == ELLIPSIS }) return null
        return Layout(shown, fontPx, lineH)
    }

    /** 返回 null 表示有拉丁单词本身超宽且不允许断开。 */
    private fun wrap(text: String, maxW: Float, fontPx: Float, m: Measurer, breakLatinWords: Boolean): List<String>? {
        val out = mutableListOf<String>()
        var cur = ""
        fun flush() {
            if (cur.isNotEmpty()) out += cur.trimEnd()
            cur = ""
        }
        for (word in text.split(' ').filter { it.isNotEmpty() }) {
            val joined = if (cur.isEmpty()) word else "$cur $word"
            if (m.width(joined, fontPx) <= maxW) {
                cur = joined
                continue
            }
            flush()
            if (m.width(word, fontPx) <= maxW) {
                cur = word
                continue
            }
            // 单词本身超宽:汉字(含汉字的词)按字符断开;纯拉丁词仅在最后兜底时断开
            if (!breakLatinWords && word.none { isCjk(it) }) return null
            for (ch in word) {
                val next = cur + ch
                if (cur.isNotEmpty() && m.width(next, fontPx) > maxW) {
                    flush()
                    cur = ch.toString()
                } else {
                    cur = next
                }
            }
        }
        flush()
        return out
    }
    private fun ellipsize(text: String, maxW: Float, fontPx: Float, m: Measurer): String {
        if (m.width(text, fontPx) <= maxW) return text
        var s = text
        while (s.isNotEmpty() && m.width(s + ELLIPSIS, fontPx) > maxW) s = s.dropLast(1)
        return s.trimEnd() + ELLIPSIS
    }

    /** 去掉 Unity 实例化后缀 `(Clone)` 和 `(1)` 之类的编号。 */
    fun stripInstanceSuffix(raw: String): String =
        raw.replace(Regex("\\s*\\((?i:clone|\\d+)\\)"), "").trim()

    /** 回放里房间名的原始写法(`HCZ_Curve`、`EzOfficeSm`)转成可读的英文词:去区域前缀和实例后缀,驼峰拆词。 */
    fun humanizeRaw(raw: String): String {
        val clean = stripInstanceSuffix(raw)
        val noPrefix = clean.replace(Regex("^(?i)(hcz|lcz|ez|surface)[_ ]?"), "")
        val base = noPrefix.ifBlank { clean }
        return base.replace('_', ' ')
            .replace(Regex("(?<=[a-z0-9])(?=[A-Z])"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    /** 回放里的走廊名按形状归类(`HCZ_Curve`、`EZ_ThreeWay (Clone)` 等);不是走廊返回 null,`Unnamed` 返回空串。 */
    fun corridorShapeOf(raw: String): String? {
        val n = stripInstanceSuffix(raw).lowercase().replace(Regex("[^a-z]"), "")
        return when {
            n == "unnamed" -> ""
            n.contains("curve") || n.contains("corner") -> "Curve"
            n.contains("straight") -> "Straight"
            n.contains("crossing") || n.contains("xshape") -> "XShape"
            n.contains("threeway") || n.contains("tshape") || n.contains("tjunction") || n.contains("intersection") -> "TShape"
            n.endsWith("endroom") || n.endsWith("deadend") -> "Endroom"
            else -> null
        }
    }
    /**
     * 显示名:先查主地图同源的本地化名称表(中英文),走廊按形状取走廊名,
     * 都没有时退化为去前缀、拆词后的原始名。
     */
    fun displayName(rawName: String, shape: String): String {
        val trimmed = stripInstanceSuffix(rawName)
        if (trimmed.isEmpty()) return ""
        MapGenData.ROOM_NAMES[trimmed]?.let { return com.dntof.slconsole.util.appString(it) }
        val corridor = corridorShapeOf(trimmed)
        if (corridor != null) return MapGenData.corridorName(corridor.ifEmpty { shape })
        return humanizeRaw(trimmed)
    }
}
