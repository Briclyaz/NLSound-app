package com.nlsound.app.ui.infographics

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nlsound.app.ui.components.rememberSystemAnimationsEnabled
import com.nlsound.app.ui.theme.AppMonoTypography
import com.nlsound.app.ui.theme.ExpressiveTypography
import com.nlsound.app.ui.theme.LocalSurfaceStyle
import com.nlsound.app.ui.theme.extendedColors
import com.nlsound.app.ui.theme.tabularMono

/** Global toggle controlling whether factory/stock reference curves are drawn on charts. */
val LocalShowStockCurve = compositionLocalOf { false }

/** Numeric labels keep the chart dimensions and use NLSound's tabular font. */
internal object DaxTextStyles {
    val monoLabelSmall = AppMonoTypography.caption
    val monoLabelLargeSemiBold = ExpressiveTypography.labelLarge.tabularMono().copy(fontWeight = FontWeight.SemiBold)
    val numericLabelLargeBold = monoLabelLargeSemiBold.copy(fontWeight = FontWeight.Bold)
}

/** Shared chart chrome. The plot never paints into the HUD strip above [PlotTopWithHud]. */
object DaxChartTokens {
    val CornerRadius = 20.dp
    val HudTopPadding = 8.dp
    val HudEndPadding = 10.dp
    val PlotTopWithHud = 40.dp
    val PlotLeftWithYAxis = 34.dp
    val PlotRightPad = 16.dp
    val PlotBottomWithXAxis = 26.dp
}

/** Plot insets in px, converted once from the shared [DaxChartTokens] dp values. */
data class DaxPlotInsetsPx(
    val left: Float,
    val right: Float,
    val top: Float,
    val bottom: Float,
)

fun Density.daxPlotInsetsPx(): DaxPlotInsetsPx = DaxPlotInsetsPx(
    left = DaxChartTokens.PlotLeftWithYAxis.toPx(),
    right = DaxChartTokens.PlotRightPad.toPx(),
    top = DaxChartTokens.PlotTopWithHud.toPx(),
    bottom = DaxChartTokens.PlotBottomWithXAxis.toPx(),
)

/** Theme-resolved chart palette shared by the Canvas infographics. */
@Stable
data class DaxChartColors(
    val primary: Color,
    val onPrimary: Color,
    val secondary: Color,
    val onSecondary: Color,
    val tertiary: Color,
    val onTertiary: Color,
    val onSurface: Color,
    val onSurfaceVariant: Color,
    val outlineVariant: Color,
    val chartBackground: Color,
    val zeroAxisColor: Color,
    val rightChannel: Color,
    val onRightChannel: Color,
    val cardBorder: Color,
    val statusSuccess: Color,
    val statusWarning: Color,
    val statusError: Color,
)

@Composable
fun rememberDaxChartColors(): DaxChartColors {
    val scheme = MaterialTheme.colorScheme
    val ext = MaterialTheme.extendedColors
    return remember(scheme, ext) {
        DaxChartColors(
            primary = scheme.primary,
            onPrimary = scheme.onPrimary,
            secondary = scheme.secondary,
            onSecondary = scheme.onSecondary,
            tertiary = scheme.tertiary,
            onTertiary = scheme.onTertiary,
            onSurface = scheme.onSurface,
            onSurfaceVariant = scheme.onSurfaceVariant,
            outlineVariant = scheme.outlineVariant,
            chartBackground = scheme.surfaceContainerLowest,
            zeroAxisColor = scheme.onSurfaceVariant.copy(alpha = 0.5f),
            rightChannel = ext.chartRightChannel,
            onRightChannel = ext.onChartRightChannel,
            cardBorder = ext.cardBorder,
            statusSuccess = ext.statusSuccess,
            statusWarning = ext.statusWarning,
            statusError = ext.statusError,
        )
    }
}

@Composable
fun rememberChartAxisLabelStyle(): TextStyle {
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val base = MaterialTheme.typography.labelSmall.tabularMono()
    return remember(onSurfaceVariant, base) {
        base.copy(
            color = onSurfaceVariant.copy(alpha = 0.65f),
            fontSize = 9.5.sp,
            lineHeight = TextUnit.Unspecified,
            letterSpacing = TextUnit.Unspecified,
            fontWeight = FontWeight.Normal
        )
    }
}

@Composable
fun DaxChartSurface(
    isLocked: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val corner = (LocalSurfaceStyle.current.cardCornerRadius - 4.dp).coerceAtLeast(14.dp)
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(corner),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(
            1.dp,
            if (isLocked) MaterialTheme.extendedColors.cardBorder
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)
        )
    ) {
        Box(content = content)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DaxChartHud(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    val animationsEnabled = rememberSystemAnimationsEnabled()
    Surface(
        // Paint the pill at the animated bounds, outside the target-sized content.
        modifier = modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.86f))
            .animateContentSize(
                animationSpec = if (animationsEnabled) MaterialTheme.motionScheme.fastSpatialSpec() else snap(),
                alignment = Alignment.TopEnd
            ),
        color = Color.Transparent
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content
        )
    }
}

@Composable
fun DaxChartHudDot(color: Color, modifier: Modifier = Modifier) {
    Box(modifier = modifier.size(8.dp).background(color, CircleShape))
}

@Composable
internal fun DaxChartHudDot(inactive: Color, active: Color, mix: State<Float>) {
    Canvas(Modifier.size(8.dp)) { drawCircle(lerp(inactive, active, mix.value)) }
}

@Composable
fun DaxChartHudText(
    text: String,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    Text(
        text = text,
        color = color,
        style = MaterialTheme.typography.labelSmall.tabularMono(),
        maxLines = 1,
        softWrap = false
    )
}

/** Keep the handle intact so animated frames invalidate drawing, not the whole editor. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun rememberChartEnabledMixState(enabled: Boolean, label: String): State<Float> = animateFloatAsState(
    targetValue = if (enabled) 1f else 0f,
    animationSpec = if (rememberSystemAnimationsEnabled()) MaterialTheme.motionScheme.fastEffectsSpec() else snap(),
    label = label
)

/** Shared node treatment for editable response curves and control points. */
fun DrawScope.drawDaxChartNode(
    center: Offset,
    fillColor: Color,
    surfaceBg: Color,
    contentColor: Color,
    radiusPx: Float,
    isSelected: Boolean,
    isDragging: Boolean,
    alpha: Float = 1f,
    labelLayout: TextLayoutResult? = null
) {
    if (isSelected || isDragging) {
        drawCircle(
            color = fillColor.copy(alpha = fillColor.alpha * (if (isDragging) 0.28f else 0.18f) * alpha),
            radius = radiusPx + (if (isDragging) 8.dp else 5.dp).toPx(),
            center = center
        )
    }
    drawCircle(
        color = surfaceBg.copy(alpha = 1f),
        radius = radiusPx + 1.5.dp.toPx(),
        center = center
    )
    drawCircle(
        color = fillColor.copy(alpha = fillColor.alpha * alpha),
        radius = radiusPx,
        center = center
    )
    if (labelLayout != null) {
        drawText(
            textLayoutResult = labelLayout,
            topLeft = Offset(
                center.x - labelLayout.size.width / 2f,
                center.y - labelLayout.size.height / 2f
            ),
            color = contentColor.copy(alpha = contentColor.alpha * alpha)
        )
    } else {
        drawCircle(
            color = contentColor.copy(alpha = contentColor.alpha * alpha),
            radius = (radiusPx * 0.32f).coerceIn(2.dp.toPx(), 3.dp.toPx()),
            center = center
        )
    }
}

@Stable
data class AdaptiveAxisState(val targetBound: Float, val animatedBoundState: State<Float>) {
    val animatedBound: Float get() = animatedBoundState.value
}

private class FloatHolder(var value: Float)

/**
 * Labels use [AdaptiveAxisState.targetBound]; drawing and pointer mapping use animatedBound.
 * Expansion is immediate, but an active gesture can never cause the scale to shrink.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun rememberAdaptiveAxisBound(
    peakValue: Float,
    steps: List<Float>,
    isGestureActive: Boolean,
    expandMargin: Float = 0.5f,
    shrinkMargin: Float = 2.0f,
    label: String = "chartAxis"
): AdaptiveAxisState {
    val axisSteps = remember(steps) {
        require(steps.isNotEmpty() && steps.all { it.isFinite() && it > 0f })
        require(steps.zipWithNext().all { (lower, upper) -> lower < upper })
        steps.toList()
    }
    require(expandMargin.isFinite() && expandMargin >= 0f)
    require(shrinkMargin.isFinite() && shrinkMargin >= 0f)
    return rememberAnimatedAxisBound(axisSteps, label) { previous ->
        adaptiveAxisTarget(previous, peakValue, axisSteps, isGestureActive, expandMargin, shrinkMargin)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun rememberAnimatedAxisBound(
    steps: List<Float>,
    label: String,
    targetFor: (Float) -> Float
): AdaptiveAxisState {
    val previousBound = remember(steps) { FloatHolder(steps.first()) }
    val targetBound = targetFor(previousBound.value)
    previousBound.value = targetBound
    val animatedBoundState = animateFloatAsState(
        targetValue = targetBound,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = label
    )
    return AdaptiveAxisState(targetBound, animatedBoundState)
}
