package com.nlsound.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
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
    NLMonogramLogo(
        size = size,
        progressN = { progressN },
        progressL = { progressL },
        dotScale = { dotScale },
        showBadgeBackground = showBadgeBackground,
        monogramColor = monogramColor,
        accentColor = accentColor,
        badgeColor = badgeColor,
        modifier = modifier,
    )
}

@Composable
fun NLMonogramLogo(
    size: Dp = 88.dp,
    progressN: () -> Float,
    progressL: () -> Float,
    dotScale: () -> Float,
    showBadgeBackground: Boolean = true,
    monogramColor: Color = MaterialTheme.colorScheme.onSurface,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    badgeColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(size * 0.26f)
    val fullN = remember { Path() }
    val fullL = remember { Path() }
    val partialN = remember { Path() }
    val partialL = remember { Path() }
    val pmN = remember { PathMeasure() }
    val pmL = remember { PathMeasure() }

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
        Spacer(
            modifier = Modifier
                .size(size * 0.72f)
                .drawWithCache {
                    val w = this.size.width
                    val h = this.size.height
                    val strokeWidth = w * 0.135f
                    val stroke = Stroke(
                        width = strokeWidth,
                        cap = StrokeCap.Butt,
                        join = StrokeJoin.Miter,
                    )
                    val topY = h * 0.16f
                    val botY = h * 0.84f

                    fullN.reset()
                    fullN.moveTo(w * 0.14f, botY)
                    fullN.lineTo(w * 0.14f, topY)
                    fullN.lineTo(w * 0.50f, botY)
                    fullN.lineTo(w * 0.50f, topY)
                    pmN.setPath(fullN, false)
                    val lenN = pmN.length

                    fullL.reset()
                    fullL.moveTo(w * 0.67f, topY)
                    fullL.lineTo(w * 0.67f, botY - strokeWidth * 0.15f)
                    fullL.lineTo(w * 0.92f, botY - strokeWidth * 0.15f)
                    pmL.setPath(fullL, false)
                    val lenL = pmL.length

                    val dotCenter = Offset(w * 0.86f, h * 0.245f)
                    val baseDotRadius = w * 0.095f

                    onDrawBehind {
                        val pN = progressN().coerceIn(0f, 1f)
                        if (pN > 0f) {
                            partialN.reset()
                            pmN.getSegment(0f, lenN * pN, partialN, true)
                            drawPath(path = partialN, color = monogramColor, style = stroke)
                        }

                        val pL = progressL().coerceIn(0f, 1f)
                        if (pL > 0f) {
                            partialL.reset()
                            pmL.getSegment(0f, lenL * pL, partialL, true)
                            drawPath(path = partialL, color = monogramColor, style = stroke)
                        }

                        val dS = dotScale().coerceAtLeast(0f)
                        if (dS > 0.01f) {
                            drawCircle(
                                color = accentColor,
                                radius = baseDotRadius * dS,
                                center = dotCenter,
                            )
                        }
                    }
                },
        )
    }
}
