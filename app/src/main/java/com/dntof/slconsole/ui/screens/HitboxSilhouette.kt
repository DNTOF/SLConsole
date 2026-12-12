// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.ui.screens

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.PathParser
import com.dntof.slconsole.data.model.HitboxZones
import kotlin.math.max
import kotlin.math.min

/**
 * 正面 11 区剪影，坐标系与 SLDataAPI 命中查看器一致：`viewBox="0 0 900 760"`。
 * 观察者面对受击者，画面左侧是受击者右侧，画面右侧是受击者左侧。
 * 横向米制往受击者右侧增大，所以 `x = CX - lateralM * PX_PER_M`。
 */
object HitboxSilhouette {
    const val VIEW_W = 900f
    const val VIEW_H = 760f
    const val CX = 450f
    const val BODY_TOP = 44f
    const val BODY_BOTTOM = 716f
    const val PX_PER_M = 300f

    /** 身体（含手）在画布上的裁切窗口，两侧留给标注。 */
    const val CROP_LEFT = 300f
    const val CROP_TOP = 20f
    const val CROP_RIGHT = 600f
    const val CROP_BOTTOM = 740f

    const val NECK = "M432 160 L432 174 L468 174 L468 160"
    const val WAIST = "M394 324 L506 324"

    val GUIDE_RATIOS: List<Float> = listOf(0.62f, 0.50f, 0.28f)

    val HANDS: List<HandOutline> = listOf(
        HandOutline(cx = 338f, cy = 396f, rx = 11f, ry = 15f),
        HandOutline(cx = 562f, cy = 396f, rx = 11f, ry = 15f),
    )

    val DOT_HEAD = Color(0xFFF87171)
    val DOT_BODY = Color(0xFFFBBF24)
    val DOT_LIMB = Color(0xFF38BDF8)
    val DOT_UNKNOWN = Color(0xFFA78DFA)

    val HEAT_STOPS: List<HeatStop> = listOf(
        HeatStop(0.00f, Color(0xFF1E293B)),
        HeatStop(0.15f, Color(0xFF7C3F12)),
        HeatStop(0.35f, Color(0xFFB45309)),
        HeatStop(0.60f, Color(0xFFEA580C)),
        HeatStop(0.80f, Color(0xFFDC2626)),
        HeatStop(1.00f, Color(0xFFFF2D55)),
    )

    /**
     * 从后往前画。命中检测倒序，后画的区盖住先画的区。
     */
    val paintOrder: List<String> = listOf(
        HitboxZones.RIGHT_CALF,
        HitboxZones.LEFT_CALF,
        HitboxZones.RIGHT_THIGH,
        HitboxZones.LEFT_THIGH,
        HitboxZones.RIGHT_FOREARM,
        HitboxZones.LEFT_FOREARM,
        HitboxZones.RIGHT_UPPER_ARM,
        HitboxZones.LEFT_UPPER_ARM,
        HitboxZones.STOMACH,
        HitboxZones.CHEST,
        HitboxZones.HEAD,
    )

    val zones: List<Zone> = listOf(
        Zone(
            HitboxZones.HEAD,
            "M450 46 C420 46 406 70 407 98 C408 122 418 140 432 150 L432 166 L468 166 L468 150 C482 140 492 122 493 98 C494 70 480 46 450 46 Z",
            450f,
            100f,
            calloutOnStart = true,
        ),
        Zone(
            HitboxZones.CHEST,
            "M392 172 L508 172 C516 186 522 206 520 236 L380 236 C378 206 384 186 392 172 Z",
            450f,
            204f,
            calloutOnStart = false,
        ),
        Zone(
            HitboxZones.STOMACH,
            "M380 238 L520 238 C519 272 512 300 506 324 L394 324 C388 300 381 272 380 238 Z",
            450f,
            281f,
            calloutOnStart = false,
        ),
        Zone(
            HitboxZones.RIGHT_UPPER_ARM,
            "M388 174 C366 176 352 188 346 208 L326 300 L360 300 L366 262 L380 232 Z",
            360f,
            245f,
            calloutOnStart = true,
        ),
        Zone(
            HitboxZones.RIGHT_FOREARM,
            "M326 300 C320 326 318 346 322 362 C324 372 332 384 340 384 C348 384 352 376 351 366 L352 344 L360 300 Z",
            340f,
            345f,
            calloutOnStart = true,
        ),
        Zone(
            HitboxZones.LEFT_UPPER_ARM,
            "M512 174 C534 176 548 188 554 208 L574 300 L540 300 L534 262 L520 232 Z",
            540f,
            245f,
            calloutOnStart = false,
        ),
        Zone(
            HitboxZones.LEFT_FOREARM,
            "M574 300 C580 326 582 346 578 362 C576 372 568 384 560 384 C552 384 548 376 549 366 L548 344 L540 300 Z",
            560f,
            345f,
            calloutOnStart = false,
        ),
        Zone(
            HitboxZones.RIGHT_THIGH,
            "M394 326 L447 326 L444 420 C443 462 441 494 438 520 L394 520 C394 490 392 460 390 420 Z",
            418f,
            424f,
            calloutOnStart = true,
        ),
        Zone(
            HitboxZones.RIGHT_CALF,
            "M394 520 L438 520 L436 566 C435 604 434 640 432 676 L430 700 C430 708 420 712 404 712 C392 712 386 706 390 698 L398 680 C396 640 394 600 394 560 Z",
            416f,
            618f,
            calloutOnStart = true,
        ),
        Zone(
            HitboxZones.LEFT_THIGH,
            "M506 326 L453 326 L456 420 C457 462 459 494 462 520 L506 520 C506 490 508 460 510 420 Z",
            482f,
            424f,
            calloutOnStart = false,
        ),
        Zone(
            HitboxZones.LEFT_CALF,
            "M506 520 L462 520 L464 566 C465 604 466 640 468 676 L470 700 C470 708 480 712 496 712 C508 712 514 706 510 698 L502 680 C504 640 506 600 506 560 Z",
            484f,
            618f,
            calloutOnStart = false,
        ),
    )

    private val hitOrder: List<String> = paintOrder.asReversed()

    private val polygons: Map<String, List<Offset>> by lazy {
        zones.associate { it.key to polygonOf(it.d) }
    }

    private val zoneBounds: Map<String, Rect> by lazy {
        polygons.mapValues { (_, pts) ->
            var left = Float.POSITIVE_INFINITY
            var top = Float.POSITIVE_INFINITY
            var right = Float.NEGATIVE_INFINITY
            var bottom = Float.NEGATIVE_INFINITY
            for (p in pts) {
                if (p.x < left) left = p.x
                if (p.y < top) top = p.y
                if (p.x > right) right = p.x
                if (p.y > bottom) bottom = p.y
            }
            Rect(left, top, right, bottom)
        }
    }

    init {
        check(zones.map { it.key }.toSet() == HitboxZones.ANATOMICAL.toSet()) {
            "Body diagram must cover the 11 anatomical zones"
        }
        check(paintOrder.toSet() == HitboxZones.ANATOMICAL.toSet())
    }

    /** `ratioToY(r) = BODY_BOTTOM - r * (BODY_BOTTOM - BODY_TOP)`。 */
    fun ratioToY(ratio: Float): Float {
        if (!ratio.isFinite()) return BODY_BOTTOM
        return BODY_BOTTOM - ratio * (BODY_BOTTOM - BODY_TOP)
    }

    /** 画面 x。正的 [lateralM] 朝受击者右侧，也就是画面左侧。 */
    fun lateralToX(lateralM: Float): Float {
        if (!lateralM.isFinite()) return CX
        return CX - lateralM * PX_PER_M
    }

    fun scatterOffset(heightRatio: Float, lateralM: Float): Offset? {
        if (!heightRatio.isFinite() || !lateralM.isFinite()) return null
        return Offset(lateralToX(lateralM), ratioToY(heightRatio))
    }

    fun scatterColor(coarse: String?, fine: String?): Color {
        val c = coarse?.trim()?.lowercase().orEmpty()
        val f = fine?.trim()?.lowercase().orEmpty()
        return when {
            c == HitboxZones.HEAD || f == HitboxZones.HEAD -> DOT_HEAD
            c == HitboxZones.BODY || f == HitboxZones.CHEST || f == HitboxZones.STOMACH -> DOT_BODY
            c == HitboxZones.LIMB || f in LIMB_FINES -> DOT_LIMB
            else -> DOT_UNKNOWN
        }
    }

    /**
     * 命中占比 [pct] 为 0..100。[scale] 是拉满到最红的占比，默认 50%。
     * 在色标之间按线性插值。
     */
    fun heatColor(pct: Float, scale: Float = 50f): Color {
        if (!pct.isFinite() || !scale.isFinite() || scale <= 0f) return HEAT_STOPS.first().color
        val t = (pct / scale).coerceIn(0f, 1f)
        val stops = HEAT_STOPS
        if (t <= stops.first().at) return stops.first().color
        for (i in 0 until stops.lastIndex) {
            val a = stops[i]
            val b = stops[i + 1]
            if (t <= b.at) {
                val span = b.at - a.at
                val u = if (span <= 0f) 0f else (t - a.at) / span
                return lerp(a.color, b.color, u)
            }
        }
        return stops.last().color
    }

    /** 把 SVG 裁切窗口放进身体列，均匀缩放并平移。返回值把 SVG 坐标变成画布像素。 */
    fun fit(centerLeft: Float, centerRight: Float, canvasHeight: Float): BodyFit {
        val windowW = CROP_RIGHT - CROP_LEFT
        val windowH = CROP_BOTTOM - CROP_TOP
        val centerW = (centerRight - centerLeft).coerceAtLeast(1f)
        val height = canvasHeight.coerceAtLeast(1f)
        val scale = min(centerW / windowW, height / windowH)
        val fittedW = windowW * scale
        val fittedH = windowH * scale
        val dx = centerLeft + (centerW - fittedW) / 2f - CROP_LEFT * scale
        val dy = (height - fittedH) / 2f - CROP_TOP * scale
        return BodyFit(scale, dx, dy)
    }

    /**
     * 把期望的中心 y 排开，相邻至少 [minGap]，并且落在 [minY, maxY]。
     * 放得下时尽量贴着原来的高度；放不下就均匀排开。
     */
    fun packCenters(desired: List<Float>, minGap: Float, minY: Float, maxY: Float): List<Float> {
        val n = desired.size
        if (n == 0) return emptyList()
        if (n == 1) return listOf(desired[0].coerceIn(minY, maxY))
        val span = (maxY - minY).coerceAtLeast(0f)
        val gap = min(minGap, span / (n - 1))
        val placed = FloatArray(n)
        var prev = minY - gap
        for (i in 0 until n) {
            val y = max(desired[i], prev + gap)
            placed[i] = y
            prev = y
        }
        val overflow = placed[n - 1] - maxY
        if (overflow > 0f) {
            for (i in 0 until n) placed[i] -= overflow
        }
        if (placed[0] < minY) {
            for (i in 0 until n) placed[i] = minY + gap * i
        }
        return placed.toList()
    }

    fun placeCallouts(
        fit: BodyFit,
        canvasHeight: Float,
        calloutHeight: Float,
        minGap: Float,
    ): List<CalloutPlacement> {
        val margin = calloutHeight / 2f
        val minY = margin
        val maxY = (canvasHeight - margin).coerceAtLeast(minY)
        fun place(group: List<Zone>): List<CalloutPlacement> {
            val ordered = group.sortedBy { it.centerY }
            val packed = packCenters(ordered.map { fit.sy(it.centerY) }, minGap, minY, maxY)
            return ordered.zip(packed).map { (zone, y) ->
                val anchor = anchorOf(zone)
                CalloutPlacement(zone.key, zone.calloutOnStart, y, anchor.x, anchor.y)
            }
        }
        return place(zones.filter { it.calloutOnStart }) + place(zones.filter { !it.calloutOnStart })
    }

    /** SVG 坐标。重叠时后绘制的区优先。 */
    fun hitTest(x: Float, y: Float): String? {
        if (!x.isFinite() || !y.isFinite()) return null
        for (key in hitOrder) {
            val poly = polygons[key] ?: continue
            if (pointInPolygon(x, y, poly)) return key
        }
        return null
    }

    private fun anchorOf(zone: Zone): Offset {
        val bounds = zoneBounds.getValue(zone.key)
        val x = if (zone.calloutOnStart) bounds.left - 4f else bounds.right + 4f
        return Offset(x, zone.centerY)
    }

    private fun polygonOf(d: String): List<Offset> {
        val nodes = PathParser().parsePathString(d).toNodes().toList()
        val pts = ArrayList<Offset>(nodes.size * 4)
        var cx = 0f
        var cy = 0f
        for (node in nodes) {
            when (node) {
                is PathNode.MoveTo -> {
                    cx = node.x
                    cy = node.y
                    pts += Offset(cx, cy)
                }
                is PathNode.LineTo -> {
                    cx = node.x
                    cy = node.y
                    pts += Offset(cx, cy)
                }
                is PathNode.CurveTo -> {
                    val samples = flattenCubic(
                        Offset(cx, cy),
                        Offset(node.x1, node.y1),
                        Offset(node.x2, node.y2),
                        Offset(node.x3, node.y3),
                    )
                    pts += samples
                    cx = node.x3
                    cy = node.y3
                }
                is PathNode.Close -> Unit
                else -> error("Hitbox path uses an unsupported command: ${node::class.simpleName}")
            }
        }
        return pts
    }

    private fun flattenCubic(p0: Offset, p1: Offset, p2: Offset, p3: Offset, steps: Int = 12): List<Offset> {
        val out = ArrayList<Offset>(steps)
        for (step in 1..steps) {
            val t = step / steps.toFloat()
            val u = 1f - t
            val uu = u * u
            val tt = t * t
            val x = uu * u * p0.x + 3f * uu * t * p1.x + 3f * u * tt * p2.x + tt * t * p3.x
            val y = uu * u * p0.y + 3f * uu * t * p1.y + 3f * u * tt * p2.y + tt * t * p3.y
            out += Offset(x, y)
        }
        return out
    }

    private fun pointInPolygon(x: Float, y: Float, polygon: List<Offset>): Boolean {
        if (polygon.size < 3) return false
        var inside = false
        var j = polygon.lastIndex
        for (i in polygon.indices) {
            val pi = polygon[i]
            val pj = polygon[j]
            val crosses = (pi.y > y) != (pj.y > y)
            if (crosses) {
                val denom = pj.y - pi.y
                if (denom != 0f) {
                    val xInt = (pj.x - pi.x) * (y - pi.y) / denom + pi.x
                    if (x < xInt) inside = !inside
                }
            }
            j = i
        }
        return inside
    }

    private val LIMB_FINES = setOf(
        HitboxZones.LEFT_UPPER_ARM,
        HitboxZones.LEFT_FOREARM,
        HitboxZones.RIGHT_UPPER_ARM,
        HitboxZones.RIGHT_FOREARM,
        HitboxZones.LEFT_THIGH,
        HitboxZones.LEFT_CALF,
        HitboxZones.RIGHT_THIGH,
        HitboxZones.RIGHT_CALF,
    )
}

data class HeatStop(val at: Float, val color: Color)

data class HandOutline(val cx: Float, val cy: Float, val rx: Float, val ry: Float)

data class Zone(
    val key: String,
    val d: String,
    val centerX: Float,
    val centerY: Float,
    val calloutOnStart: Boolean,
)

/** `canvas = svg * scale + (dx, dy)`。 */
data class BodyFit(val scale: Float, val dx: Float, val dy: Float) {
    fun sx(svgX: Float): Float = dx + svgX * scale
    fun sy(svgY: Float): Float = dy + svgY * scale
    fun svgX(canvasX: Float): Float = if (scale == 0f) 0f else (canvasX - dx) / scale
    fun svgY(canvasY: Float): Float = if (scale == 0f) 0f else (canvasY - dy) / scale
}

data class CalloutPlacement(
    val key: String,
    val onStart: Boolean,
    val centerY: Float,
    val anchorX: Float,
    val anchorY: Float,
)
