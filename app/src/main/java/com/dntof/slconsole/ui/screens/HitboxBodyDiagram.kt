// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import com.dntof.slconsole.data.model.HitboxBodyLayout
import com.dntof.slconsole.data.model.HitboxFineZones
import com.dntof.slconsole.data.model.HitboxZones

/**
 * Front-view 11-zone silhouette. Color tracks each zone's hit share.
 * Player's left is on the right side of the drawing.
 */
@Composable
fun HitboxBodyDiagram(
    fine: HitboxFineZones,
    selectedKey: String?,
    baseColor: Color,
    hotColor: Color,
    strokeColor: Color,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .fillMaxWidth()
            .aspectRatio(0.62f)
            .pointerInput(onSelect) {
                detectTapGestures { offset ->
                    val nx = offset.x / size.width
                    val ny = offset.y / size.height
                    HitboxBodyLayout.hitTest(nx, ny)?.let(onSelect)
                }
            },
    ) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            val radius = minOf(w, h) * 0.04f
            for (shape in HitboxBodyLayout.shapes) {
                val stat = HitboxZones.fine(fine, shape.key)
                val color = lerp(baseColor, hotColor, HitboxZones.intensity(stat))
                val left = shape.left * w
                val top = shape.top * h
                val width = (shape.right - shape.left) * w
                val height = (shape.bottom - shape.top) * h
                if (shape.oval) {
                    drawOval(color, topLeft = Offset(left, top), size = Size(width, height))
                } else {
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(left, top),
                        size = Size(width, height),
                        cornerRadius = CornerRadius(radius, radius),
                    )
                }
                if (shape.key == selectedKey) {
                    val stroke = Stroke(width = minOf(w, h) * 0.012f)
                    if (shape.oval) {
                        drawOval(
                            color = strokeColor,
                            topLeft = Offset(left, top),
                            size = Size(width, height),
                            style = stroke,
                        )
                    } else {
                        drawRoundRect(
                            color = strokeColor,
                            topLeft = Offset(left, top),
                            size = Size(width, height),
                            cornerRadius = CornerRadius(radius, radius),
                            style = stroke,
                        )
                    }
                }
            }
        }
    }
}
