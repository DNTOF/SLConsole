// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.ui.screens

import android.graphics.Matrix
import android.graphics.Path as AndroidPath
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dntof.slconsole.R
import com.dntof.slconsole.data.model.HitboxFineZones
import com.dntof.slconsole.data.model.HitboxRecentHit
import com.dntof.slconsole.data.model.HitboxZoneStat
import com.dntof.slconsole.data.model.HitboxZones
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

private val PanelBg = Color(0xFF0D1520)
private val PanelEdge = Color(0xFF334155)
private val ZoneStroke = Color(0xFF64748B)
private val ZoneStrokeDeep = Color(0xFF475569)
private val SelectedStroke = Color(0xFFF8FAFC)
private val Amber = Color(0xFFFBBF24)
private val AmberSoft = Color(0xFFFDE68A)
private val Cyan = Color(0xFF22D3EE)
private val CalloutText = Color(0xFFF8FAFC)
private val CalloutMeta = Color(0xFFCBD5E1)
private val CalloutDim = Color(0xFF94A3B8)
private val DecorStroke = Color(0xFF64748B)
private val Leader = Color(0xFF94A3B8)
private val Guide = Color.White.copy(alpha = 0.30f)

private val PanelShape = RoundedCornerShape(14.dp)
private val CalloutShape = RoundedCornerShape(6.dp)
private val LegendShape = RoundedCornerShape(4.dp)

/**
 * 正面解剖剪影。路径用 [PathParser] 解析后按画布缩放平移，颜色走战术热力色带。
 * 画面左侧是受击者右侧。
 */
@Composable
fun HitboxBodyDiagram(
    fine: HitboxFineZones,
    selectedKey: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    recent: List<HitboxRecentHit> = emptyList(),
) {
    val zonePaths = remember {
        HitboxSilhouette.zones.associate { zone ->
            zone.key to PathParser().parsePathString(zone.d).toPath()
        }
    }
    val neckPath = remember { PathParser().parsePathString(HitboxSilhouette.NECK).toPath() }
    val waistPath = remember { PathParser().parsePathString(HitboxSilhouette.WAIST).toPath() }
    val handPaths = remember {
        HitboxSilhouette.HANDS.map { hand ->
            Path().apply {
                addOval(Rect(hand.cx - hand.rx, hand.cy - hand.ry, hand.cx + hand.rx, hand.cy + hand.ry))
            }
        }
    }

    Column(
        modifier
            .fillMaxWidth()
            .clip(PanelShape)
            .background(PanelBg)
            .border(1.dp, PanelEdge, PanelShape)
            .padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextLine(
                stringResource(R.string.hitbox_orient_victim_right),
                color = Amber,
                align = TextAlign.Start,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            TextLine(
                stringResource(R.string.hitbox_orient_victim_left),
                color = Cyan,
                align = TextAlign.End,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(6.dp))
        BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(0.92f)) {
            val density = LocalDensity.current
            val widthPx = with(density) { maxWidth.toPx() }
            val heightPx = with(density) { maxHeight.toPx() }
            val calloutW = with(density) { min(96.dp.toPx(), widthPx * 0.30f) }
            val gutter = with(density) { 4.dp.toPx() }
            val calloutH = with(density) { 34.dp.toPx() }
            val minGap = with(density) { 36.dp.toPx() }
            val centerLeft = calloutW + gutter
            val centerRight = (widthPx - calloutW - gutter).coerceAtLeast(centerLeft + 1f)
            val frame = remember(widthPx, heightPx, calloutW, gutter, calloutH, minGap) {
                val fit = HitboxSilhouette.fit(centerLeft, centerRight, heightPx)
                DiagramFrame(
                    fit = fit,
                    widthPx = widthPx,
                    calloutW = calloutW,
                    gutter = gutter,
                    centerLeft = centerLeft,
                    centerRight = centerRight,
                    placements = HitboxSilhouette.placeCallouts(fit, heightPx, calloutH, minGap),
                )
            }
            val mappedZones = remember(zonePaths, frame.fit) {
                zonePaths.mapValues { (_, path) -> mapPath(path, frame.fit) }
            }
            val mappedNeck = remember(neckPath, frame.fit) { mapPath(neckPath, frame.fit) }
            val mappedWaist = remember(waistPath, frame.fit) { mapPath(waistPath, frame.fit) }
            val mappedHands = remember(handPaths, frame.fit) { handPaths.map { mapPath(it, frame.fit) } }

            Canvas(
                Modifier
                    .matchParentSize()
                    .pointerInput(frame.fit, onSelect) {
                        detectTapGestures { offset ->
                            val key = HitboxSilhouette.hitTest(
                                frame.fit.svgX(offset.x),
                                frame.fit.svgY(offset.y),
                            )
                            if (key != null) onSelect(key)
                        }
                    },
            ) {
                drawDiagram(
                    frame = frame,
                    fine = fine,
                    selectedKey = selectedKey,
                    recent = recent,
                    zones = mappedZones,
                    neck = mappedNeck,
                    waist = mappedWaist,
                    hands = mappedHands,
                )
            }
            frame.placements.forEach { slot ->
                ZoneCallout(
                    slot = slot,
                    stat = HitboxZones.fine(fine, slot.key),
                    selected = slot.key == selectedKey,
                    calloutW = frame.calloutW,
                    calloutH = calloutH,
                    canvasWidth = frame.widthPx,
                    onSelect = onSelect,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        HeatLegend()
    }
}

@Composable
private fun TextLine(text: String, color: Color, align: TextAlign, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier,
        color = color,
        fontSize = 10.sp,
        lineHeight = 13.sp,
        fontWeight = FontWeight.Bold,
        textAlign = align,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        softWrap = false,
    )
}

@Composable
private fun ZoneCallout(
    slot: CalloutPlacement,
    stat: HitboxZoneStat,
    selected: Boolean,
    calloutW: Float,
    calloutH: Float,
    canvasWidth: Float,
    onSelect: (String) -> Unit,
) {
    val density = LocalDensity.current
    val widthDp = with(density) { calloutW.toDp() }
    val heightDp = with(density) { calloutH.toDp() }
    val x = if (slot.onStart) 0 else (canvasWidth - calloutW).roundToInt()
    val y = (slot.centerY - calloutH / 2f).roundToInt()
    val pct = if (stat.hitPercent.isFinite()) "%.1f".format(stat.hitPercent) else "0.0"
    val meta = stringResource(
        R.string.hitbox_callout_meta,
        stringResource(R.string.hitbox_percent, pct),
        stat.hits,
    )
    val nameColor = when {
        selected -> Amber
        stat.hits <= 0 -> CalloutDim
        else -> CalloutText
    }
    val metaColor = when {
        selected -> AmberSoft
        stat.hits <= 0 -> CalloutDim
        else -> CalloutMeta
    }
    Column(
        Modifier
            .offset { IntOffset(x, y) }
            .width(widthDp)
            .height(heightDp)
            .clip(CalloutShape)
            .background(if (selected) Amber.copy(alpha = 0.18f) else Color.Transparent)
            .semantics { this.selected = selected }
            .clickable(role = Role.Button, onClick = { onSelect(slot.key) })
            .padding(horizontal = 3.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = if (slot.onStart) Alignment.End else Alignment.Start,
    ) {
        Text(
            stringResource(shortZoneRes(slot.key)),
            color = nameColor,
            fontSize = 11.sp,
            lineHeight = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            softWrap = false,
            textAlign = if (slot.onStart) TextAlign.End else TextAlign.Start,
        )
        Text(
            meta,
            color = metaColor,
            fontSize = 10.sp,
            lineHeight = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            softWrap = false,
            textAlign = if (slot.onStart) TextAlign.End else TextAlign.Start,
        )
    }
}

@Composable
private fun HeatLegend() {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TextLine(
            stringResource(R.string.hitbox_legend_zero),
            color = CalloutMeta,
            align = TextAlign.Start,
        )
        Box(
            Modifier
                .weight(1f)
                .padding(horizontal = 8.dp)
                .height(8.dp)
                .clip(LegendShape)
                .background(
                    Brush.horizontalGradient(
                        colorStops = HitboxSilhouette.HEAT_STOPS.map { it.at to it.color }.toTypedArray(),
                    ),
                )
                .border(0.5.dp, PanelEdge, LegendShape),
        )
        TextLine(
            stringResource(R.string.hitbox_legend_high),
            color = Color(0xFFFF2D55),
            align = TextAlign.End,
        )
    }
}

private fun DrawScope.drawDiagram(
    frame: DiagramFrame,
    fine: HitboxFineZones,
    selectedKey: String?,
    recent: List<HitboxRecentHit>,
    zones: Map<String, Path>,
    neck: Path,
    waist: Path,
    hands: List<Path>,
) {
    val fit = frame.fit
    if (fit.scale <= 0f) return
    drawLeaders(frame, selectedKey)
    for (key in HitboxSilhouette.paintOrder) {
        val path = zones[key] ?: continue
        val stat = HitboxZones.fine(fine, key)
        drawPath(path, HitboxSilhouette.heatColor(stat.hitPercent.toFloat()), style = Fill)
    }
    val decor = Stroke(width = 1.15f)
    drawPath(neck, DecorStroke, style = decor)
    for (hand in hands) drawPath(hand, DecorStroke, style = decor)
    drawPath(waist, DecorStroke, style = decor)
    drawGuides(fit)
    for (key in HitboxSilhouette.paintOrder) {
        val path = zones[key] ?: continue
        val selected = key == selectedKey
        val stat = HitboxZones.fine(fine, key)
        val strokeColor = when {
            selected -> SelectedStroke
            stat.hitPercent >= 40.0 -> ZoneStrokeDeep
            else -> ZoneStroke
        }
        drawPath(path, strokeColor, style = Stroke(width = if (selected) 2.4f else 1.15f))
    }
    drawScatter(fit, recent)
}

private fun DrawScope.drawLeaders(frame: DiagramFrame, selectedKey: String?) {
    for (slot in frame.placements) {
        val selected = slot.key == selectedKey
        val color = if (selected) Amber else Leader
        val width = if (selected) 1.7f else 1.05f
        val start = Offset(frame.fit.sx(slot.anchorX), frame.fit.sy(slot.anchorY))
        val gutterX = if (slot.onStart) {
            frame.centerLeft - frame.gutter / 2f
        } else {
            frame.centerRight + frame.gutter / 2f
        }
        val endX = if (slot.onStart) frame.calloutW else frame.widthPx - frame.calloutW
        val bend = Offset(gutterX, start.y)
        val rise = Offset(gutterX, slot.centerY)
        val end = Offset(endX, slot.centerY)
        drawLine(color, start, bend, strokeWidth = width, cap = StrokeCap.Round)
        if (abs(bend.y - rise.y) > 0.5f) {
            drawLine(color, bend, rise, strokeWidth = width, cap = StrokeCap.Round)
        }
        drawLine(color, rise, end, strokeWidth = width, cap = StrokeCap.Round)
    }
}

private fun DrawScope.drawGuides(fit: BodyFit) {
    val dash = PathEffect.dashPathEffect(floatArrayOf(3.5f, 4.5f), 0f)
    drawLine(
        Guide,
        Offset(fit.sx(HitboxSilhouette.CX), fit.sy(HitboxSilhouette.BODY_TOP)),
        Offset(fit.sx(HitboxSilhouette.CX), fit.sy(HitboxSilhouette.BODY_BOTTOM)),
        strokeWidth = 1f,
        pathEffect = dash,
        cap = StrokeCap.Round,
    )
    val x0 = fit.sx(HitboxSilhouette.CROP_LEFT + 8f)
    val x1 = fit.sx(HitboxSilhouette.CROP_RIGHT - 8f)
    for (ratio in HitboxSilhouette.GUIDE_RATIOS) {
        val y = fit.sy(HitboxSilhouette.ratioToY(ratio))
        drawLine(Guide, Offset(x0, y), Offset(x1, y), strokeWidth = 1f, pathEffect = dash, cap = StrokeCap.Round)
    }
}

private fun DrawScope.drawScatter(fit: BodyFit, recent: List<HitboxRecentHit>) {
    for (hit in recent) {
        val height = hit.heightRatio ?: continue
        val lateral = hit.lateralM ?: continue
        val point = HitboxSilhouette.scatterOffset(height.toFloat(), lateral.toFloat()) ?: continue
        val center = Offset(fit.sx(point.x), fit.sy(point.y))
        val color = HitboxSilhouette.scatterColor(hit.coarse, hit.fine)
        drawCircle(color, radius = 4.4f, center = center)
        drawCircle(PanelBg, radius = 4.4f, center = center, style = Stroke(width = 1f))
    }
}

/** 缩放再平移，描边宽度保持在画布像素里。 */
private fun mapPath(path: Path, fit: BodyFit): Path {
    val mapped = AndroidPath()
    mapped.addPath(path.asAndroidPath())
    val matrix = Matrix()
    matrix.setScale(fit.scale, fit.scale)
    matrix.postTranslate(fit.dx, fit.dy)
    mapped.transform(matrix)
    return mapped.asComposePath()
}

private data class DiagramFrame(
    val fit: BodyFit,
    val widthPx: Float,
    val calloutW: Float,
    val gutter: Float,
    val centerLeft: Float,
    val centerRight: Float,
    val placements: List<CalloutPlacement>,
)

@StringRes
private fun shortZoneRes(key: String): Int = when (key) {
    HitboxZones.HEAD -> R.string.hitbox_zone_short_head
    HitboxZones.CHEST -> R.string.hitbox_zone_short_chest
    HitboxZones.STOMACH -> R.string.hitbox_zone_short_stomach
    HitboxZones.LEFT_UPPER_ARM -> R.string.hitbox_zone_short_left_upper_arm
    HitboxZones.LEFT_FOREARM -> R.string.hitbox_zone_short_left_forearm
    HitboxZones.RIGHT_UPPER_ARM -> R.string.hitbox_zone_short_right_upper_arm
    HitboxZones.RIGHT_FOREARM -> R.string.hitbox_zone_short_right_forearm
    HitboxZones.LEFT_THIGH -> R.string.hitbox_zone_short_left_thigh
    HitboxZones.LEFT_CALF -> R.string.hitbox_zone_short_left_calf
    HitboxZones.RIGHT_THIGH -> R.string.hitbox_zone_short_right_thigh
    HitboxZones.RIGHT_CALF -> R.string.hitbox_zone_short_right_calf
    else -> R.string.hitbox_zone_unknown
}
