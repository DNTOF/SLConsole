// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.ui.screens

import android.graphics.Paint
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.dntof.slconsole.mapgen.MapRoomUi
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** 主地图和回放地图共用的区域配色。 */
internal data class FacilityZoneStyle(val fill: Color, val label: Color, val stroke: Color)

internal data class FacilityZonePalette(
    val styles: Map<String, FacilityZoneStyle>,
    val fallback: FacilityZoneStyle,
    val panelBg: Color,
    val panelStroke: Color,
    val onPanel: Color,
)

/**
 * 房间名怎么放进格子。
 * [SingleLineCull] 是主地图原来的单行、碰撞剔除。
 * [ProportionalWrap] 字号是格子屏幕边长的固定比例,放大跟着变大,中英文按 [ReplayMapLabels] 换行。
 */
internal enum class FacilityLabelStyle {
    SingleLineCull,
    ProportionalWrap,
}

@Composable
internal fun rememberFacilityZonePalette(): FacilityZonePalette {
    val darkTheme = isSystemInDarkTheme()
    val styles = mapOf(
        "LightContainment" to FacilityZoneStyle(
            fill = if (darkTheme) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.secondaryContainer,
            label = if (darkTheme) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onSecondaryContainer,
            stroke = if (darkTheme) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.35f),
        ),
        "HeavyContainment" to FacilityZoneStyle(
            fill = if (darkTheme) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer,
            label = if (darkTheme) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer,
            stroke = if (darkTheme) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.35f),
        ),
        "Entrance" to FacilityZoneStyle(
            fill = if (darkTheme) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.tertiaryContainer,
            label = if (darkTheme) MaterialTheme.colorScheme.onTertiary else MaterialTheme.colorScheme.onTertiaryContainer,
            stroke = if (darkTheme) MaterialTheme.colorScheme.onTertiary else MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.35f),
        ),
        "Surface" to FacilityZoneStyle(
            fill = MaterialTheme.colorScheme.onSurfaceVariant,
            label = MaterialTheme.colorScheme.surface,
            stroke = MaterialTheme.colorScheme.surface,
        ),
    )
    val fallback = FacilityZoneStyle(
        fill = MaterialTheme.colorScheme.onSurfaceVariant,
        label = MaterialTheme.colorScheme.surface,
        stroke = MaterialTheme.colorScheme.surface,
    )
    return FacilityZonePalette(
        styles = styles,
        fallback = fallback,
        panelBg = MaterialTheme.colorScheme.surfaceContainerLow,
        panelStroke = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
        onPanel = MaterialTheme.colorScheme.onBackground,
    )
}

/** 房间几何包围盒(minX, maxX, minZ, maxZ)。空列表返回 null。 */
internal fun facilityContentBounds(rooms: List<MapRoomUi>): DoubleArray? {
    if (rooms.isEmpty()) return null
    return doubleArrayOf(
        rooms.minOf { it.rx - it.w / 2 },
        rooms.maxOf { it.rx + it.w / 2 },
        rooms.minOf { it.rz - it.d / 2 },
        rooms.maxOf { it.rz + it.d / 2 },
    )
}

/** 把世界包围盒铺进视口,留 16px 边。视口还没有尺寸时返回 null。 */
internal fun facilityProjection(
    viewW: Int,
    viewH: Int,
    minX: Double,
    maxX: Double,
    minZ: Double,
    maxZ: Double,
): Triple<Float, Float, Float>? {
    if (viewW == 0 || viewH == 0) return null
    val pad = 16f
    val bw = max(1.0, maxX - minX).toFloat()
    val bh = max(1.0, maxZ - minZ).toFloat()
    val scale = min((viewW - 2 * pad) / bw, (viewH - 2 * pad) / bh)
    return Triple(
        scale,
        (viewW - bw * scale) / 2 - (minX * scale).toFloat(),
        (viewH - bh * scale) / 2 - (minZ * scale).toFloat(),
    )
}

/**
 * 画设施平面:面板底、连接臂、房间字形、房间名,然后 [overlay](玩家等)。
 * 投影和笔画与主地图原来的 Canvas 一致。
 */
internal fun DrawScope.drawFacilityMap(
    rooms: List<MapRoomUi>,
    projection: Triple<Float, Float, Float>?,
    userScale: Float,
    userPan: Offset,
    zoneStyles: Map<String, FacilityZoneStyle>,
    fallbackZoneStyle: FacilityZoneStyle,
    panelBg: Color,
    panelStroke: Color,
    onPanel: Color,
    selected: MapRoomUi?,
    density: Density,
    labelStyle: FacilityLabelStyle = FacilityLabelStyle.SingleLineCull,
    overlay: (DrawScope.(px: (Double) -> Float, py: (Double) -> Float, viewScale: Float) -> Unit)? = null,
) {
    val (baseScale, ox, oy) = projection ?: return
    drawRoundRect(
        color = panelBg,
        topLeft = Offset.Zero,
        size = Size(size.width, size.height),
        cornerRadius = CornerRadius(28f),
    )
    drawRoundRect(
        color = panelStroke,
        topLeft = Offset.Zero,
        size = Size(size.width, size.height),
        cornerRadius = CornerRadius(28f),
        style = Stroke(1.5f),
    )
    val cx = size.width / 2f
    val cy = size.height / 2f
    fun px(x: Double) = cx + ((ox + (x * baseScale).toFloat()) - cx) * userScale + userPan.x
    fun py(z: Double) = cy + ((oy + (z * baseScale).toFloat()) - cy) * userScale + userPan.y
    val viewScale = baseScale * userScale

    val cell = max(15f * viewScale, 12f)
    val armW = max(0.44f * cell, 4f)
    val armLen = cell / 2f + 0.6f
    val bodyW = max(0.88f * cell, 10f)
    val bodyH = max(0.62f * cell, 8f)

    fun drawRoomShape(room: MapRoomUi, sx: Float, sy: Float) {
        val style = zoneStyles[room.zone] ?: fallbackZoneStyle
        val selectedRoom = selected
        val isSelected = selectedRoom != null && room.rawName == selectedRoom.rawName && room.zone == selectedRoom.zone
        val fill = style.fill
        val stroke = if (isSelected) onPanel else style.stroke
        val strokeWidth = (if (isSelected) 2.5f else 1.2f) * density.density

        fun strokePath(path: Path) {
            drawPath(path, fill)
            drawPath(path, stroke, style = Stroke(strokeWidth))
        }

        when (room.glyph) {
            "corridor", "pass" -> {
                drawRoundRect(
                    fill, Offset(sx - armW / 2, sy - armW / 2),
                    Size(armW, armW), CornerRadius(2f),
                )
                drawRoundRect(
                    stroke, Offset(sx - armW / 2, sy - armW / 2),
                    Size(armW, armW), CornerRadius(2f), style = Stroke(strokeWidth),
                )
            }
            "circle" -> {
                drawCircle(fill, radius = 0.42f * cell, center = Offset(sx, sy))
                drawCircle(stroke, radius = 0.42f * cell, center = Offset(sx, sy), style = Stroke(strokeWidth))
            }
            "gate" -> {
                drawRoundRect(
                    fill, Offset(sx - bodyW / 2, sy - bodyH / 2),
                    Size(bodyW, bodyH), CornerRadius(0.04f * cell),
                )
                drawRoundRect(
                    stroke, Offset(sx - bodyW / 2, sy - bodyH / 2),
                    Size(bodyW, bodyH), CornerRadius(0.04f * cell), style = Stroke(strokeWidth),
                )
            }
            "octagon", "hex", "shield", "dead" -> {
                val x0 = sx - bodyW / 2
                val x1 = sx + bodyW / 2
                val y0 = sy - bodyH / 2
                val y1 = sy + bodyH / 2
                val path = Path()
                when (room.glyph) {
                    "octagon" -> {
                        val k = min(0.16f * cell, min(bodyW, bodyH) / 3f)
                        path.moveTo(x0 + k, y0); path.lineTo(x1 - k, y0)
                        path.lineTo(x1, y0 + k); path.lineTo(x1, y1 - k)
                        path.lineTo(x1 - k, y1); path.lineTo(x0 + k, y1)
                        path.lineTo(x0, y1 - k); path.lineTo(x0, y0 + k)
                    }
                    "hex" -> {
                        val k = bodyW * 0.2f
                        path.moveTo(x0 + k, y0); path.lineTo(x1 - k, y0)
                        path.lineTo(x1, sy); path.lineTo(x1 - k, y1)
                        path.lineTo(x0 + k, y1); path.lineTo(x0, sy)
                    }
                    "shield" -> {
                        val k = bodyH * 0.34f
                        path.moveTo(x0, y0 + k); path.lineTo(x0 + k, y0)
                        path.lineTo(x1 - k, y0); path.lineTo(x1, y0 + k)
                        path.lineTo(x1, y1); path.lineTo(x0, y1)
                    }
                    else -> {
                        val k = bodyW * 0.16f
                        path.moveTo(x0 + k, y0); path.lineTo(x1 - k, y0)
                        path.lineTo(x1, y1); path.lineTo(x0, y1)
                    }
                }
                path.close()
                strokePath(path)
            }
            else -> {
                drawRoundRect(
                    fill, Offset(sx - bodyW / 2, sy - bodyH / 2),
                    Size(bodyW, bodyH), CornerRadius(0.11f * cell),
                )
                drawRoundRect(
                    stroke, Offset(sx - bodyW / 2, sy - bodyH / 2),
                    Size(bodyW, bodyH), CornerRadius(0.11f * cell), style = Stroke(strokeWidth),
                )
            }
        }
    }

    rooms.forEach { room ->
        val sx = px(room.rx)
        val sy = py(room.rz)
        room.conn.forEach { (dx, dz) ->
            when {
                dx != 0 -> drawRect(
                    (zoneStyles[room.zone] ?: fallbackZoneStyle).fill,
                    Offset(if (dx > 0) sx else sx - armLen, sy - armW / 2),
                    Size(armLen, armW),
                )
                dz != 0 -> drawRect(
                    (zoneStyles[room.zone] ?: fallbackZoneStyle).fill,
                    Offset(sx - armW / 2, if (dz > 0) sy else sy - armLen),
                    Size(armW, armLen),
                )
            }
        }
        drawRoomShape(room, sx, sy)
    }

    if (labelStyle == FacilityLabelStyle.ProportionalWrap) {
        drawProportionalLabels(rooms, ::px, ::py, viewScale, zoneStyles, fallbackZoneStyle)
    } else {
        drawSingleLineLabels(rooms, ::px, ::py, viewScale, zoneStyles, fallbackZoneStyle, selected, density)
    }

    overlay?.invoke(this, { x -> px(x) }, { z -> py(z) }, viewScale)
}

/** 主地图原来的单行标签:统一字号,放不下就缩小,互相压住的丢掉,选中的房间始终画。 */
private fun DrawScope.drawSingleLineLabels(
    rooms: List<MapRoomUi>,
    px: (Double) -> Float,
    py: (Double) -> Float,
    viewScale: Float,
    zoneStyles: Map<String, FacilityZoneStyle>,
    fallbackZoneStyle: FacilityZoneStyle,
    selected: MapRoomUi?,
    density: Density,
) {
    val labelSize = with(density) { 9.dp.toPx() }
    val textPaint = Paint().apply {
        isAntiAlias = true
        textAlign = Paint.Align.CENTER
        textSize = labelSize
    }
    val drawnLabels = mutableListOf<Rect>()
    rooms
        .sortedWith(
            compareBy(
                { it.isCorridor },
                { -(it.w * it.d) },
            )
        )
        .forEach { room ->
            val roomPxW = (room.w * viewScale).toFloat()
            val isSel = selected != null && room.rawName == selected.rawName && room.zone == selected.zone
            val sx = px(room.rx)
            val sy = py(room.rz)
            val fullW = textPaint.measureText(room.label)
            val targetW = min(fullW, roomPxW * 0.94f)
            var sizePx = if (targetW < fullW) labelSize * (targetW / fullW) else labelSize
            val minPx = with(density) { 5.5.dp.toPx() }
            if (sizePx < minPx) {
                if (!isSel) return@forEach
                sizePx = minPx
            }
            textPaint.textSize = sizePx
            textPaint.color = (zoneStyles[room.zone] ?: fallbackZoneStyle).label.toArgb()
            val rect = Rect(sx - targetW / 2, sy - sizePx, sx + targetW / 2, sy + sizePx * 0.3f)
            if (!isSel && drawnLabels.any { it.overlaps(rect) }) return@forEach
            drawContext.canvas.nativeCanvas.drawText(room.label, sx, sy + sizePx / 3f, textPaint)
            drawnLabels += rect
        }
}

/**
 * 回放地图的标签:字号 = 格子屏幕边长 × [ReplayMapLabels.FONT_RATIO],
 * 拉丁文按空格换行,汉字按字换行,并裁在格子里。
 */
private fun DrawScope.drawProportionalLabels(
    rooms: List<MapRoomUi>,
    px: (Double) -> Float,
    py: (Double) -> Float,
    viewScale: Float,
    zoneStyles: Map<String, FacilityZoneStyle>,
    fallbackZoneStyle: FacilityZoneStyle,
) {
    val textPaint = Paint().apply {
        isAntiAlias = true
        textAlign = Paint.Align.CENTER
    }
    val measurer = ReplayMapLabels.Measurer { text, fontPx ->
        textPaint.textSize = fontPx
        textPaint.measureText(text)
    }
    val drawnCenters = mutableListOf<Offset>()
    rooms
        .sortedWith(
            compareBy(
                { it.isCorridor },
                { -(it.w * it.d) },
            )
        )
        .forEach { room ->
            val tilePx = (min(room.w, room.d) * viewScale).toFloat()
            val fitted = ReplayMapLabels.fit(room.label, tilePx, measurer) ?: return@forEach
            val sx = px(room.rx)
            val sy = py(room.rz)
            val half = tilePx / 2f
            if (drawnCenters.any { abs(it.x - sx) < half && abs(it.y - sy) < half }) return@forEach
            drawnCenters += Offset(sx, sy)
            textPaint.textSize = fitted.fontPx
            textPaint.color = (zoneStyles[room.zone] ?: fallbackZoneStyle).label.toArgb()
            val nc = drawContext.canvas.nativeCanvas
            nc.save()
            nc.clipRect(sx - half, sy - half, sx + half, sy + half)
            val blockH = fitted.lineHeightPx * fitted.lines.size
            val fm = textPaint.fontMetrics
            var baseline = sy - blockH / 2f + (fitted.lineHeightPx - (fm.descent - fm.ascent)) / 2f - fm.ascent
            fitted.lines.forEach { line ->
                nc.drawText(line, sx, baseline, textPaint)
                baseline += fitted.lineHeightPx
            }
            nc.restore()
        }
}

internal suspend fun PointerInputScope.detectMapCamera(
    onTap: (Offset) -> Unit,
    onTransform: (pan: Offset, zoom: Float) -> Unit,
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val start = down.position
        var twoFinger = false
        var moved = false
        var pastSlop = false
        var zoomAcc = 1f
        var panAcc = Offset.Zero
        val slop = viewConfiguration.touchSlop
        do {
            val event = awaitPointerEvent()
            val pressed = event.changes.filter { it.pressed }
            if (pressed.size >= 2) {
                twoFinger = true
                val zoomChange = event.calculateZoom()
                val panChange = event.calculatePan()
                if (!pastSlop) {
                    zoomAcc *= zoomChange
                    panAcc += panChange
                    val centroid = event.calculateCentroidSize(useCurrent = false)
                    if (abs(1f - zoomAcc) * centroid > slop || panAcc.getDistance() > slop) {
                        pastSlop = true
                    }
                }
                if (pastSlop) {
                    onTransform(panChange, zoomChange)
                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                }
            } else if (!twoFinger && pressed.size == 1) {
                if ((pressed[0].position - start).getDistance() > slop) moved = true
            }
        } while (event.changes.any { it.pressed })
        if (!twoFinger && !moved) onTap(start)
    }
}

/** 缩放限制在刚好看全图到 8 倍之间,平移不能把地图拖出视口(留一圈边)。 */
internal fun clampMapCamera(
    scale: Float,
    pan: Offset,
    minX: Double,
    maxX: Double,
    minZ: Double,
    maxZ: Double,
    baseScale: Float,
    ox: Float,
    oy: Float,
    viewW: Float,
    viewH: Float,
): Pair<Float, Offset> {
    val nextScale = scale.coerceIn(1f, 8f)
    val cx = viewW / 2f
    val cy = viewH / 2f
    fun contentX(world: Double) = cx + ((ox + (world * baseScale).toFloat()) - cx) * nextScale
    fun contentY(world: Double) = cy + ((oy + (world * baseScale).toFloat()) - cy) * nextScale
    val margin = 24f
    return nextScale to Offset(
        clampMapAxis(pan.x, contentX(minX), contentX(maxX), viewW, margin),
        clampMapAxis(pan.y, contentY(minZ), contentY(maxZ), viewH, margin),
    )
}

private fun clampMapAxis(pan: Float, start: Float, end: Float, view: Float, margin: Float): Float {
    val size = end - start
    if (size <= view - 2 * margin) {
        return (view - size) / 2f - start
    }
    val minPan = view - margin - end
    val maxPan = margin - start
    return pan.coerceIn(minOf(minPan, maxPan), maxOf(minPan, maxPan))
}
