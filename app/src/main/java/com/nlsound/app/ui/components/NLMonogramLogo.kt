package com.nlsound.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Architectural Swiss-grid NL monogram matching the adaptive launcher icon.
 * Supports smooth path-trim animation for the splash screen and static emblem rendering on Info/Root screens.
 */
@Composable
fun NLMonogramLogo(
    size: Dp = 88.dp,
    progressN: Float = 1f,
    progressL: Float = 1f,
    dotScale: Float = 1f,
    showBadgeBackground: Boolean = true,
    monogramColor: Color = MaterialTheme.colorScheme.onSurface,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    badgeColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(size * 0.26f)
    Box(
        modifier = modifier
            .size(size)
            .then(
                if (showBadgeBackground) {
                    Modifier.clip(shape).background(badgeColor)
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(size * 0.72f)) {
            val w = this.size.width
            val h = this.size.height
            val strokeWidth = w * 0.135f
            val stroke = Stroke(
                width = strokeWidth,
                cap = StrokeCap.Butt,
                join = StrokeJoin.Miter,
            )

            // Coordinates normalized to 100x100 optical grid matching ic_launcher_foreground
            val topY = h * 0.16f
            val botY = h * 0.84f

            // Letter N (bottom-left -> top-left -> bottom-right -> top-right)
            val fullN = Path().apply {
                moveTo(w * 0.14f, botY)
                lineTo(w * 0.14f, topY)
                lineTo(w * 0.50f, botY)
                lineTo(w * 0.50f, topY)
            }
            if (progressN > 0f) {
                val partialN = Path()
                val pmN = PathMeasure().apply { setPath(fullN, false) }
                pmN.getSegment(0f, pmN.length * progressN.coerceIn(0f, 1f), partialN, true)
                drawPath(path = partialN, color = monogramColor, style = stroke)
            }

            // Letter L (top -> bottom -> right)
            val fullL = Path().apply {
                moveTo(w * 0.67f, topY)
                lineTo(w * 0.67f, botY - strokeWidth * 0.15f)
                lineTo(w * 0.92f, botY - strokeWidth * 0.15f)
            }
            if (progressL > 0f) {
                val partialL = Path()
                val pmL = PathMeasure().apply { setPath(fullL, false) }
                pmL.getSegment(0f, pmL.length * progressL.coerceIn(0f, 1f), partialL, true)
                drawPath(path = partialL, color = monogramColor, style = stroke)
            }

            // Signal Orange dot balancing upper-right quadrant of L
            if (dotScale > 0.01f) {
                val radius = w * 0.095f * dotScale.coerceAtLeast(0f)
                drawCircle(
                    color = accentColor,
                    radius = radius,
                    center = Offset(w * 0.86f, h * 0.245f),
                )
            }
        }
    }
}
