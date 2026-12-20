package com.nlsound.app.ui.infographics

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.nlsound.app.ui.components.LocalTabActive
import com.nlsound.app.ui.components.rememberSystemAnimationsEnabled
import com.nlsound.app.ui.theme.LocalStatusPalette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

enum class SoundCategoryArt {
    VOLUME_BALANCE,
    CLARITY_DYNAMICS,
    HEADPHONES_IO,
    PURE_DIRECT,
    ENGINEERING,
}

/**
 * Animated M3 Expressive acoustic wave hero illustration for the Home screen.
 * Adapts organically to Monet, all 6 theme presets, Light/Dark/OLED, and active tweak state.
 */
@Composable
fun SoundWaveHeroIllustration(
    isEnhanced: Boolean,
    isScanning: Boolean,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val container = MaterialTheme.colorScheme.primaryContainer
    val surfaceLow = MaterialTheme.colorScheme.surfaceContainerLowest

    val shouldAnimate = LocalTabActive.current && rememberSystemAnimationsEnabled() && (isScanning || isEnhanced)
    val phaseState: State<Float>?
    val breatheState: State<Float>?
    if (shouldAnimate) {
        val transition = rememberInfiniteTransition(label = "heroWave")
        phaseState = transition.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = if (isScanning) 1800 else 5200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "wavePhase",
        )
        breatheState = transition.animateFloat(
            initialValue = 0.88f,
            targetValue = 1.08f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "waveBreathe",
        )
    } else {
        phaseState = null
        breatheState = null
    }

    val wavePath1 = remember { Path() }
    val wavePath2 = remember { Path() }
    val wavePath3 = remember { Path() }
    val fillPath = remember { Path() }

    Canvas(modifier = modifier) {
        val phase = phaseState?.value ?: 0.7f
        val breathe = breatheState?.value ?: 1f
        val w = size.width
        val h = size.height
        val cy = h * 0.54f

        // Organic M3 Expressive backdrop blobs
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(primary.copy(alpha = if (isEnhanced) 0.28f else 0.14f), Color.Transparent),
                center = Offset(w * 0.78f, h * 0.34f),
                radius = min(w, h) * 0.78f * breathe,
            ),
            radius = min(w, h) * 0.78f * breathe,
            center = Offset(w * 0.78f, h * 0.34f),
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(tertiary.copy(alpha = if (isEnhanced) 0.22f else 0.10f), Color.Transparent),
                center = Offset(w * 0.22f, h * 0.68f),
                radius = min(w, h) * 0.65f,
            ),
            radius = min(w, h) * 0.65f,
            center = Offset(w * 0.22f, h * 0.68f),
        )

        // Subtle decorative organic pill & dot accents
        drawCircle(
            color = container.copy(alpha = 0.55f),
            radius = min(w, h) * 0.14f,
            center = Offset(w * 0.14f, h * 0.26f),
        )
        drawCircle(
            color = secondary.copy(alpha = 0.22f),
            radius = min(w, h) * 0.08f,
            center = Offset(w * 0.88f, h * 0.22f),
        )

        // Multi-harmonic expressive ribbons
        val ampScale = if (isEnhanced) 1.0f else 0.52f
        val steps = 56
        wavePath1.reset()
        wavePath2.reset()
        wavePath3.reset()
        fillPath.reset()

        for (i in 0..steps) {
            val t = i.toFloat() / steps.toFloat()
            val x = w * t
            // Smooth Hann window so edges taper gracefully
            val env = sin(t * PI).toFloat()
            val y1 = cy - sin(t * 2.5f * PI.toFloat() + phase) * (h * 0.26f * ampScale * breathe) * env
            val y2 = cy - sin(t * 3.4f * PI.toFloat() - phase * 0.8f + 1.1f) * (h * 0.19f * ampScale) * env
            val y3 = cy - cos(t * 1.9f * PI.toFloat() + phase * 0.55f) * (h * 0.13f * ampScale) * env

            if (i == 0) {
                wavePath1.moveTo(x, y1)
                wavePath2.moveTo(x, y2)
                wavePath3.moveTo(x, y3)
                fillPath.moveTo(x, h)
                fillPath.lineTo(x, y1)
            } else {
                wavePath1.lineTo(x, y1)
                wavePath2.lineTo(x, y2)
                wavePath3.lineTo(x, y3)
                fillPath.lineTo(x, y1)
            }
            if (i == steps) {
                fillPath.lineTo(x, h)
                fillPath.close()
            }
        }

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(
                    primary.copy(alpha = if (isEnhanced) 0.22f else 0.10f),
                    surfaceLow.copy(alpha = 0f),
                ),
                startY = cy - h * 0.3f,
                endY = h,
            ),
        )

        drawPath(
            path = wavePath3,
            color = tertiary.copy(alpha = if (isEnhanced) 0.50f else 0.28f),
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
        )
        drawPath(
            path = wavePath2,
            color = secondary.copy(alpha = if (isEnhanced) 0.72f else 0.40f),
            style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round),
        )
        drawPath(
            path = wavePath1,
            brush = Brush.horizontalGradient(listOf(secondary, primary, tertiary)),
            style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round),
        )

        // Tactile equalizer accent bars nestled near the center-right
        val barCount = 5
        val barW = 5.dp.toPx()
        val barGap = 6.dp.toPx()
        val totalBarW = barCount * barW + (barCount - 1) * barGap
        val startX = w * 0.5f - totalBarW / 2f
        val barMultipliers = floatArrayOf(0.45f, 0.85f, 1.0f, 0.72f, 0.42f)
        for (i in 0 until barCount) {
            val animFactor = 0.65f + 0.35f * sin(phase * 1.4f + i * 0.9f)
            val bh = h * 0.34f * barMultipliers[i] * animFactor * (if (isEnhanced) 1f else 0.55f)
            val bx = startX + i * (barW + barGap)
            drawRoundRect(
                color = if (i == 2) primary.copy(alpha = 0.88f) else primary.copy(alpha = 0.38f),
                topLeft = Offset(bx, cy - bh / 2f),
                size = Size(barW, bh),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f),
            )
        }
    }
}

/**
 * Spatial concentric soundstage illustration for Dolby Atmos cards.
 */
@Composable
fun DolbySpatialIllustration(
    isActive: Boolean,
    isBroken: Boolean,
    modifier: Modifier = Modifier,
) {
    val palette = LocalStatusPalette.current
    val accent = when {
        isBroken -> palette.error
        isActive -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val secondaryAccent = if (isBroken) palette.error else MaterialTheme.colorScheme.primary

    val shouldAnimate = LocalTabActive.current && rememberSystemAnimationsEnabled() && isActive && !isBroken
    val pulseState: State<Float>? = if (shouldAnimate) {
        val transition = rememberInfiniteTransition(label = "dolbyStage")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3600, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "dolbyPulse",
        )
    } else {
        null
    }

    Canvas(modifier = modifier) {
        val pulse = pulseState?.value ?: 0.35f
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val r = min(size.width, size.height) * 0.46f

        // Organic backdrop circle
        drawCircle(
            color = accent.copy(alpha = if (isActive) 0.16f else 0.08f),
            radius = r,
            center = Offset(cx, cy),
        )

        // Concentric spatial arcs (left & right soundfield)
        val arcRadii = floatArrayOf(r * 0.48f, r * 0.72f, r * 0.94f)
        val strokeWidthPx = (r * 0.115f).coerceIn(1.5.dp.toPx(), 2.4.dp.toPx())
        arcRadii.forEachIndexed { idx, ar ->
            val a = if (isActive) (0.75f - idx * 0.2f + pulse * 0.15f).coerceIn(0.18f, 0.92f) else 0.28f - idx * 0.06f
            val rect = Rect(cx - ar, cy - ar, cx + ar, cy + ar)
            drawArc(
                color = accent.copy(alpha = a),
                startAngle = -50f,
                sweepAngle = 100f,
                useCenter = false,
                topLeft = rect.topLeft,
                size = rect.size,
                style = Stroke(width = strokeWidthPx, cap = StrokeCap.Round),
            )
            drawArc(
                color = accent.copy(alpha = a),
                startAngle = 130f,
                sweepAngle = 100f,
                useCenter = false,
                topLeft = rect.topLeft,
                size = rect.size,
                style = Stroke(width = strokeWidthPx, cap = StrokeCap.Round),
            )
        }

        // Core acoustic orb
        drawCircle(
            color = secondaryAccent.copy(alpha = if (isActive) 0.95f else 0.45f),
            radius = r * (0.24f + if (isActive) pulse * 0.04f else 0f),
            center = Offset(cx, cy),
        )
    }
}

/**
 * Stylized USB Microphone illustration for quick toggle cards.
 */
@Composable
fun UsbMicIllustration(
    isActive: Boolean,
    modifier: Modifier = Modifier,
) {
    val palette = LocalStatusPalette.current
    val accent = if (isActive) palette.ok else MaterialTheme.colorScheme.secondary
    val bgTint = if (isActive) palette.okContainer else MaterialTheme.colorScheme.secondaryContainer

    Canvas(modifier = modifier) {
        val cx = size.width * 0.5f
        val cy = size.height * 0.48f
        val u = min(size.width, size.height)

        drawCircle(
            color = bgTint.copy(alpha = 0.85f),
            radius = u * 0.46f,
            center = Offset(cx, cy),
        )

        // Capsule body
        val capW = u * 0.24f
        val capH = u * 0.36f
        drawRoundRect(
            color = accent,
            topLeft = Offset(cx - capW / 2f, cy - capH * 0.58f),
            size = Size(capW, capH),
            cornerRadius = CornerRadius(capW / 2f, capW / 2f),
        )

        // Mic cradle arc
        val cradleR = u * 0.22f
        drawArc(
            color = accent,
            startAngle = 10f,
            sweepAngle = 160f,
            useCenter = false,
            topLeft = Offset(cx - cradleR, cy - cradleR * 0.65f),
            size = Size(cradleR * 2f, cradleR * 2f),
            style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round),
        )
        // Stand stem & base
        drawLine(
            color = accent,
            start = Offset(cx, cy + cradleR * 1.35f),
            end = Offset(cx, cy + cradleR * 1.72f),
            strokeWidth = 2.4.dp.toPx(),
            cap = StrokeCap.Round,
        )
        drawLine(
            color = accent,
            start = Offset(cx - u * 0.11f, cy + cradleR * 1.72f),
            end = Offset(cx + u * 0.11f, cy + cradleR * 1.72f),
            strokeWidth = 2.4.dp.toPx(),
            cap = StrokeCap.Round,
        )

        // Active sound ripples on sides
        if (isActive) {
            val wr = u * 0.36f
            drawArc(
                color = accent.copy(alpha = 0.55f),
                startAngle = -35f,
                sweepAngle = 70f,
                useCenter = false,
                topLeft = Offset(cx - wr, cy - wr * 1.05f),
                size = Size(wr * 2f, wr * 2f),
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
            )
            drawArc(
                color = accent.copy(alpha = 0.55f),
                startAngle = 145f,
                sweepAngle = 70f,
                useCenter = false,
                topLeft = Offset(cx - wr, cy - wr * 1.05f),
                size = Size(wr * 2f, wr * 2f),
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
            )
        }
    }
}

/**
 * Expressive Safety Shield illustration for Home & Recovery Center hero.
 * Adapts color and badge state for Healthy / Warning / Alert.
 */
@Composable
fun SafetyShieldIllustration(
    isProtected: Boolean,
    hasAlert: Boolean = false,
    isWarning: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val palette = LocalStatusPalette.current
    val accent = when {
        hasAlert -> palette.error
        isWarning -> palette.warn
        isProtected -> palette.ok
        else -> MaterialTheme.colorScheme.primary
    }
    val container = when {
        hasAlert -> palette.errorContainer
        isWarning -> palette.warnContainer
        isProtected -> palette.okContainer
        else -> MaterialTheme.colorScheme.primaryContainer
    }

    val shouldAnimate = LocalTabActive.current && rememberSystemAnimationsEnabled() && (hasAlert || isWarning)
    val auraScaleState: State<Float>? = if (shouldAnimate) {
        val transition = rememberInfiniteTransition(label = "shieldPulse")
        transition.animateFloat(
            initialValue = 0.94f,
            targetValue = 1.05f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3000, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "shieldAura",
        )
    } else {
        null
    }

    val shieldPath = remember { Path() }
    val checkPath = remember { Path() }

    Canvas(modifier = modifier) {
        val auraScale = auraScaleState?.value ?: 1f
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val u = min(size.width, size.height)

        // Outer breathing aura
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(accent.copy(alpha = 0.22f), Color.Transparent),
                center = Offset(cx, cy),
                radius = u * 0.50f * auraScale,
            ),
            radius = u * 0.50f * auraScale,
            center = Offset(cx, cy),
        )

        // Decorative scalloped ring
        val petalCount = 8
        val ringR = u * 0.36f
        for (i in 0 until petalCount) {
            val angle = (i * 2.0 * PI / petalCount).toFloat()
            val px = cx + cos(angle) * ringR
            val py = cy + sin(angle) * ringR
            drawCircle(
                color = container.copy(alpha = 0.65f),
                radius = u * 0.085f,
                center = Offset(px, py),
            )
        }

        // Sculpted shield silhouette
        val sw = u * 0.48f
        val sh = u * 0.56f
        val topY = cy - sh * 0.50f
        shieldPath.reset()
        shieldPath.moveTo(cx, topY)
        shieldPath.lineTo(cx + sw * 0.50f, topY + sh * 0.16f)
        shieldPath.lineTo(cx + sw * 0.50f, cy + sh * 0.04f)
        shieldPath.cubicTo(
            cx + sw * 0.50f, cy + sh * 0.32f,
            cx + sw * 0.24f, cy + sh * 0.44f,
            cx, topY + sh,
        )
        shieldPath.cubicTo(
            cx - sw * 0.24f, cy + sh * 0.44f,
            cx - sw * 0.50f, cy + sh * 0.32f,
            cx - sw * 0.50f, cy + sh * 0.04f,
        )
        shieldPath.lineTo(cx - sw * 0.50f, topY + sh * 0.16f)
        shieldPath.close()

        drawPath(path = shieldPath, color = container)
        drawPath(
            path = shieldPath,
            color = accent,
            style = Stroke(width = 2.6.dp.toPx(), join = StrokeJoin.Round),
        )

        if (hasAlert || isWarning) {
            // Exclamation mark inside shield
            drawLine(
                color = accent,
                start = Offset(cx, cy - u * 0.09f),
                end = Offset(cx, cy + u * 0.04f),
                strokeWidth = 3.2.dp.toPx(),
                cap = StrokeCap.Round,
            )
            drawCircle(
                color = accent,
                radius = 2.2.dp.toPx(),
                center = Offset(cx, cy + u * 0.11f),
            )
        } else {
            // Crisp checkmark inside shield
            checkPath.reset()
            checkPath.moveTo(cx - u * 0.11f, cy + u * 0.01f)
            checkPath.lineTo(cx - u * 0.03f, cy + u * 0.09f)
            checkPath.lineTo(cx + u * 0.12f, cy - u * 0.08f)
            drawPath(
                path = checkPath,
                color = accent,
                style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}

/**
 * Animated Backup Vault illustration for BackupConfirmSheet & PlanReviewSheet.
 */
@Composable
fun BackupVaultIllustration(
    isBusy: Boolean,
    modifier: Modifier = Modifier,
) {
    val palette = LocalStatusPalette.current
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val okColor = palette.ok
    val okBg = palette.okContainer

    val shouldAnimate = rememberSystemAnimationsEnabled() && isBusy
    val orbitState: State<Float>? = if (shouldAnimate) {
        val transition = rememberInfiniteTransition(label = "vaultAnim")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "vaultOrbit",
        )
    } else {
        null
    }

    val dash = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 8f)) }

    Canvas(modifier = modifier) {
        val orbit = orbitState?.value ?: 0.5f
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val u = min(size.width, size.height)

        // Soft organic vault ring
        drawCircle(
            color = okBg.copy(alpha = 0.65f),
            radius = u * 0.44f,
            center = Offset(cx, cy),
        )
        drawCircle(
            color = okColor.copy(alpha = 0.35f),
            radius = u * 0.44f,
            center = Offset(cx, cy),
            style = Stroke(width = 1.6.dp.toPx(), pathEffect = dash),
        )

        // Stacked rounded audio-config cards gliding into the vault
        val cardW = u * 0.38f
        val cardH = u * 0.24f
        drawRoundRect(
            color = secondary.copy(alpha = 0.45f),
            topLeft = Offset(cx - cardW * 0.5f + u * 0.05f, cy - cardH * 0.65f - u * 0.06f),
            size = Size(cardW, cardH),
            cornerRadius = CornerRadius(u * 0.06f, u * 0.06f),
        )
        drawRoundRect(
            color = primary.copy(alpha = 0.85f),
            topLeft = Offset(cx - cardW * 0.5f - u * 0.03f, cy - cardH * 0.40f),
            size = Size(cardW, cardH),
            cornerRadius = CornerRadius(u * 0.06f, u * 0.06f),
        )
        // Mini waveform lines on the front card
        val lineY = cy - cardH * 0.40f + cardH * 0.5f
        drawLine(
            color = okBg,
            start = Offset(cx - cardW * 0.32f, lineY),
            end = Offset(cx + cardW * 0.22f, lineY),
            strokeWidth = 2.4.dp.toPx(),
            cap = StrokeCap.Round,
        )

        // Orbiting protection dots
        val orbitR = u * 0.44f
        val dotCount = if (isBusy) 3 else 2
        for (i in 0 until dotCount) {
            val a = orbit + i * (2f * PI.toFloat() / dotCount)
            drawCircle(
                color = if (i == 0) okColor else primary,
                radius = 4.dp.toPx(),
                center = Offset(cx + cos(a) * orbitR, cy + sin(a) * orbitR),
            )
        }
    }
}

/**
 * Bespoke M3 Expressive category artwork for the Sound Hub cards & Category detail headers.
 */
@Composable
fun SoundCategoryIllustration(
    art: SoundCategoryArt,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    modifier: Modifier = Modifier,
) {
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val onContainer = MaterialTheme.colorScheme.onPrimaryContainer

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val u = min(w, h)
        val cx = w * 0.5f
        val cy = h * 0.5f

        // Soft organic container backdrop
        drawRoundRect(
            color = containerColor.copy(alpha = 0.55f),
            topLeft = Offset(0f, 0f),
            size = Size(w, h),
            cornerRadius = CornerRadius(u * 0.32f, u * 0.32f),
        )

        when (art) {
            SoundCategoryArt.VOLUME_BALANCE -> drawVolumeBalanceArt(cx, cy, u, accentColor, secondary)
            SoundCategoryArt.CLARITY_DYNAMICS -> drawClarityDynamicsArt(cx, cy, u, accentColor, tertiary)
            SoundCategoryArt.HEADPHONES_IO -> drawHeadphonesIoArt(cx, cy, u, accentColor, secondary)
            SoundCategoryArt.PURE_DIRECT -> drawPureDirectArt(cx, cy, u, accentColor, tertiary)
            SoundCategoryArt.ENGINEERING -> drawEngineeringArt(cx, cy, u, accentColor, onContainer)
        }
    }
}

private fun DrawScope.drawVolumeBalanceArt(
    cx: Float,
    cy: Float,
    u: Float,
    accent: Color,
    secondary: Color,
) {
    // Stylized speaker body on left + smooth expanding arcs on right
    val spPath = Path().apply {
        moveTo(cx - u * 0.28f, cy - u * 0.10f)
        lineTo(cx - u * 0.14f, cy - u * 0.10f)
        lineTo(cx + u * 0.02f, cy - u * 0.24f)
        lineTo(cx + u * 0.02f, cy + u * 0.24f)
        lineTo(cx - u * 0.14f, cy + u * 0.10f)
        lineTo(cx - u * 0.28f, cy + u * 0.10f)
        close()
    }
    drawPath(path = spPath, color = accent)

    val r1 = u * 0.16f
    val r2 = u * 0.28f
    drawArc(
        color = accent,
        startAngle = -42f,
        sweepAngle = 84f,
        useCenter = false,
        topLeft = Offset(cx + u * 0.02f - r1, cy - r1),
        size = Size(r1 * 2f, r1 * 2f),
        style = Stroke(width = 2.8.dp.toPx(), cap = StrokeCap.Round),
    )
    drawArc(
        color = secondary.copy(alpha = 0.85f),
        startAngle = -48f,
        sweepAngle = 96f,
        useCenter = false,
        topLeft = Offset(cx + u * 0.02f - r2, cy - r2),
        size = Size(r2 * 2f, r2 * 2f),
        style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round),
    )
}

private fun DrawScope.drawClarityDynamicsArt(
    cx: Float,
    cy: Float,
    u: Float,
    accent: Color,
    tertiary: Color,
) {
    // Ascending dynamic-range equalizer bars + sparkle star
    val heights = floatArrayOf(0.22f, 0.36f, 0.52f, 0.38f, 0.24f)
    val barW = u * 0.085f
    val gap = u * 0.055f
    val totalW = heights.size * barW + (heights.size - 1) * gap
    val startX = cx - totalW / 2f
    heights.forEachIndexed { i, hf ->
        val bh = u * hf
        drawRoundRect(
            color = if (i == 2) accent else accent.copy(alpha = 0.55f),
            topLeft = Offset(startX + i * (barW + gap), cy + u * 0.26f - bh),
            size = Size(barW, bh),
            cornerRadius = CornerRadius(barW / 2f, barW / 2f),
        )
    }
    // 4-point sparkle accent at top-right
    val sx = cx + u * 0.24f
    val sy = cy - u * 0.22f
    val sr = u * 0.11f
    val sparkle = Path().apply {
        moveTo(sx, sy - sr)
        quadraticTo(sx, sy, sx + sr, sy)
        quadraticTo(sx, sy, sx, sy + sr)
        quadraticTo(sx, sy, sx - sr, sy)
        quadraticTo(sx, sy, sx, sy - sr)
        close()
    }
    drawPath(path = sparkle, color = tertiary)
}

private fun DrawScope.drawHeadphonesIoArt(
    cx: Float,
    cy: Float,
    u: Float,
    accent: Color,
    secondary: Color,
) {
    // Headband arc
    val bandR = u * 0.27f
    drawArc(
        color = accent,
        startAngle = 180f,
        sweepAngle = 180f,
        useCenter = false,
        topLeft = Offset(cx - bandR, cy - bandR * 0.85f),
        size = Size(bandR * 2f, bandR * 2f),
        style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round),
    )
    // Ear cups
    val cupW = u * 0.13f
    val cupH = u * 0.24f
    drawRoundRect(
        color = accent,
        topLeft = Offset(cx - bandR - cupW * 0.35f, cy - cupH * 0.15f),
        size = Size(cupW, cupH),
        cornerRadius = CornerRadius(cupW / 2f, cupW / 2f),
    )
    drawRoundRect(
        color = accent,
        topLeft = Offset(cx + bandR - cupW * 0.65f, cy - cupH * 0.15f),
        size = Size(cupW, cupH),
        cornerRadius = CornerRadius(cupW / 2f, cupW / 2f),
    )
    // Subtle bass pulse wave between cups
    val wave = Path().apply {
        moveTo(cx - u * 0.12f, cy + u * 0.12f)
        cubicTo(cx - u * 0.05f, cy - u * 0.02f, cx + u * 0.05f, cy + u * 0.26f, cx + u * 0.12f, cy + u * 0.12f)
    }
    drawPath(
        path = wave,
        color = secondary,
        style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round),
    )
}

private fun DrawScope.drawPureDirectArt(
    cx: Float,
    cy: Float,
    u: Float,
    accent: Color,
    tertiary: Color,
) {
    // Faded wavy clutter behind
    val clutter = Path().apply {
        moveTo(cx - u * 0.32f, cy - u * 0.16f)
        cubicTo(cx - u * 0.12f, cy - u * 0.32f, cx + u * 0.12f, cy + u * 0.02f, cx + u * 0.32f, cy - u * 0.14f)
    }
    drawPath(
        path = clutter,
        color = tertiary.copy(alpha = 0.38f),
        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
    )
    // Clean straight direct signal beam with arrow head
    val y = cy + u * 0.08f
    drawLine(
        color = accent,
        start = Offset(cx - u * 0.30f, y),
        end = Offset(cx + u * 0.24f, y),
        strokeWidth = 3.4.dp.toPx(),
        cap = StrokeCap.Round,
    )
    drawCircle(color = accent, radius = 4.dp.toPx(), center = Offset(cx - u * 0.30f, y))
    val arrow = Path().apply {
        moveTo(cx + u * 0.14f, y - u * 0.10f)
        lineTo(cx + u * 0.28f, y)
        lineTo(cx + u * 0.14f, y + u * 0.10f)
    }
    drawPath(
        path = arrow,
        color = accent,
        style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
}

private fun DrawScope.drawEngineeringArt(
    cx: Float,
    cy: Float,
    u: Float,
    accent: Color,
    onContainer: Color,
) {
    // Subtle calibration grid
    val half = u * 0.28f
    val gridColor = onContainer.copy(alpha = 0.16f)
    drawLine(gridColor, Offset(cx - half, cy), Offset(cx + half, cy), strokeWidth = 1.2.dp.toPx())
    drawLine(gridColor, Offset(cx, cy - half), Offset(cx, cy + half), strokeWidth = 1.2.dp.toPx())

    // Precision oscilloscope waveform
    val osc = Path().apply {
        moveTo(cx - half, cy)
        lineTo(cx - half * 0.45f, cy)
        lineTo(cx - half * 0.20f, cy - half * 0.72f)
        lineTo(cx + half * 0.18f, cy + half * 0.68f)
        lineTo(cx + half * 0.45f, cy)
        lineTo(cx + half, cy)
    }
    drawPath(
        path = osc,
        color = accent,
        style = Stroke(width = 2.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
    drawCircle(color = accent, radius = 3.2.dp.toPx(), center = Offset(cx - half * 0.20f, cy - half * 0.72f))
    drawCircle(color = accent, radius = 3.2.dp.toPx(), center = Offset(cx + half * 0.18f, cy + half * 0.68f))
}
