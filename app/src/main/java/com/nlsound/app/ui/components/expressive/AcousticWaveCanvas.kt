package com.nlsound.app.ui.components.expressive

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nlsound.app.ui.components.LocalTabActive
import com.nlsound.app.ui.components.rememberSystemAnimationsEnabled
import kotlin.math.PI
import kotlin.math.sin

/**
 * Live organic acoustic wave visualization for the Overview Hero card.
 *
 * Renders 3 layered translucent sine envelopes with horizontal fade gradients (`transparent -> primary -> transparent`).
 * All animated values are read strictly inside the [Canvas] draw scope to avoid recomposing parent layouts.
 */
@Composable
fun AcousticWaveCanvas(
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    height: Dp = 76.dp,
    primaryColor: Color = MaterialTheme.colorScheme.primary,
    secondaryColor: Color = MaterialTheme.colorScheme.secondary,
) {
    val tabActive = LocalTabActive.current
    val animationsEnabled = rememberSystemAnimationsEnabled()
    val shouldAnimate = tabActive && animationsEnabled

    val phaseState: State<Float> = if (shouldAnimate) {
        val transition = rememberInfiniteTransition(label = "acousticWavePhase")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = if (isPlaying) 3200 else 6400,
                    easing = LinearEasing,
                ),
                repeatMode = RepeatMode.Restart,
            ),
            label = "phase",
        )
    } else {
        remember { mutableFloatStateOf(0.85f) }
    }

    val breatheState: State<Float> = if (shouldAnimate) {
        val transition = rememberInfiniteTransition(label = "acousticWaveBreathe")
        transition.animateFloat(
            initialValue = 0.82f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = if (isPlaying) 1400 else 3200,
                    easing = LinearEasing,
                ),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "breathe",
        )
    } else {
        remember { mutableFloatStateOf(0.92f) }
    }

    val activityScaleState = animateFloatAsState(
        targetValue = if (isPlaying) 1.0f else 0.56f,
        animationSpec = if (animationsEnabled) ExpressiveMotionSpecs.spatialSpring<Float>() else snap<Float>(),
        label = "waveActivityScale",
    )

    val upperPath = remember { Path() }
    val lowerPath = remember { Path() }
    val ribbonPath = remember { Path() }
    val harmonicPath = remember { Path() }
    val samples = 96
    val upperYs = remember { FloatArray(samples + 1) }
    val lowerYs = remember { FloatArray(samples + 1) }

    Spacer(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .drawWithCache {
                val w = size.width
                val h = size.height
                val midY = h * 0.5f

                val fillBrush = Brush.horizontalGradient(
                    colorStops = arrayOf(
                        0.00f to Color.Transparent,
                        0.18f to primaryColor.copy(alpha = 0.08f),
                        0.50f to primaryColor.copy(alpha = 0.24f),
                        0.82f to primaryColor.copy(alpha = 0.08f),
                        1.00f to Color.Transparent,
                    ),
                )
                val primaryStrokeBrush = Brush.horizontalGradient(
                    colorStops = arrayOf(
                        0.00f to Color.Transparent,
                        0.15f to primaryColor.copy(alpha = 0.45f),
                        0.50f to primaryColor.copy(alpha = 0.92f),
                        0.85f to primaryColor.copy(alpha = 0.45f),
                        1.00f to Color.Transparent,
                    ),
                )
                val secondaryStrokeBrush = Brush.horizontalGradient(
                    colorStops = arrayOf(
                        0.00f to Color.Transparent,
                        0.20f to secondaryColor.copy(alpha = 0.28f),
                        0.50f to primaryColor.copy(alpha = 0.55f),
                        0.80f to secondaryColor.copy(alpha = 0.28f),
                        1.00f to Color.Transparent,
                    ),
                )
                val baselineBrush = Brush.horizontalGradient(
                    listOf(Color.Transparent, primaryColor.copy(alpha = 0.16f), Color.Transparent),
                )
                val baselineStrokeW = 1.dp.toPx()
                val harmonicStroke = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                val upperStroke = Stroke(width = 2.0.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                val lowerStroke = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)

                onDrawBehind {
                    if (w <= 0f || h <= 0f) return@onDrawBehind
                    val maxAmp = h * 0.42f * activityScaleState.value * breatheState.value
                    val phase = phaseState.value

                    // Subtle center baseline
                    drawLine(
                        brush = baselineBrush,
                        start = androidx.compose.ui.geometry.Offset(0f, midY),
                        end = androidx.compose.ui.geometry.Offset(w, midY),
                        strokeWidth = baselineStrokeW,
                    )

                    upperPath.reset()
                    lowerPath.reset()
                    ribbonPath.reset()
                    harmonicPath.reset()

                    for (i in 0..samples) {
                        val t = i.toFloat() / samples.toFloat()
                        val x = t * w
                        val window = sin(t * PI).toFloat().let { it * it }
                        val env = window * maxAmp

                        val primaryWave =
                            sin(t * 4.0 * PI + phase).toFloat() * 0.62f +
                                sin(t * 7.5 * PI - phase * 1.35f).toFloat() * 0.28f +
                                sin(t * 11.0 * PI + phase * 0.6f).toFloat() * 0.10f

                        val mirrorWave =
                            sin(t * 3.5 * PI - phase * 1.15f + 1.1f).toFloat() * 0.58f +
                                sin(t * 6.5 * PI + phase * 0.85f).toFloat() * 0.30f

                        val upperY = midY - kotlin.math.abs(primaryWave) * env * 0.95f - primaryWave * env * 0.18f
                        val lowerY = midY + kotlin.math.abs(mirrorWave) * env * 0.90f - mirrorWave * env * 0.15f
                        val harmonicY = midY + sin(t * 5.0 * PI + phase * 1.6f).toFloat() * env * 0.68f

                        upperYs[i] = upperY
                        lowerYs[i] = lowerY

                        if (i == 0) {
                            upperPath.moveTo(x, upperY)
                            lowerPath.moveTo(x, lowerY)
                            ribbonPath.moveTo(x, upperY)
                            harmonicPath.moveTo(x, harmonicY)
                        } else {
                            upperPath.lineTo(x, upperY)
                            lowerPath.lineTo(x, lowerY)
                            ribbonPath.lineTo(x, upperY)
                            harmonicPath.lineTo(x, harmonicY)
                        }
                    }

                    for (i in samples downTo 0) {
                        val t = i.toFloat() / samples.toFloat()
                        ribbonPath.lineTo(t * w, lowerYs[i])
                    }
                    ribbonPath.close()

                    drawPath(path = ribbonPath, brush = fillBrush)
                    drawPath(path = harmonicPath, brush = secondaryStrokeBrush, style = harmonicStroke)
                    drawPath(path = upperPath, brush = primaryStrokeBrush, style = upperStroke)
                    drawPath(path = lowerPath, brush = secondaryStrokeBrush, style = lowerStroke)
                }
            },
    )
}
