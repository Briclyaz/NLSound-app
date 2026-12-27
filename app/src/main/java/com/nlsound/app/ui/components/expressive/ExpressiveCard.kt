package com.nlsound.app.ui.components.expressive

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.components.rememberSystemAnimationsEnabled
import com.nlsound.app.ui.theme.AppMonoTypography
import com.nlsound.app.ui.theme.LocalSurfaceStyle
import com.nlsound.app.ui.theme.extendedColors

/**
 * Unified press-scale presets across cards and compact controls.
 */
object ExpressivePressScale {
    const val CARD = 0.97f
    const val COMPACT = 0.94f
}

/**
 * Shared spring physics matching Material Design 3 Expressive motion tokens.
 */
object ExpressiveMotionSpecs {
    fun <T> fastSpring(): SpringSpec<T> = spring(
        dampingRatio = 0.7f,
        stiffness = 500f,
    )

    fun <T> spatialSpring(): SpringSpec<T> = spring(
        dampingRatio = 0.8f,
        stiffness = 320f,
    )
}

/**
 * Subtle tactile squish animation rendered in [graphicsLayer]
 * to avoid layout passes or parent recomposition.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
fun Modifier.expressivePressScale(
    interactionSource: InteractionSource,
    enabled: Boolean = true,
    pressedScale: Float = ExpressivePressScale.CARD,
): Modifier = composed {
    val animationsEnabled = rememberSystemAnimationsEnabled()
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (enabled && pressed) pressedScale else 1f,
        animationSpec = if (animationsEnabled) MaterialTheme.motionScheme.fastSpatialSpec<Float>() else snap<Float>(),
        label = "expressivePressScale",
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Unified rotating chevron indicator for expandable cards, accordions, and dropdown triggers.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveExpandChevron(
    expanded: Boolean,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    size: Dp = 20.dp,
    contentDescription: String? = null,
) {
    val animationsEnabled = rememberSystemAnimationsEnabled()
    val rotationState = animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = if (animationsEnabled) MaterialTheme.motionScheme.fastSpatialSpec() else snap(),
        label = "expressiveChevron",
    )
    Icon(
        imageVector = AppIcons.ChevronDown,
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier
            .size(size)
            .graphicsLayer { rotationZ = rotationState.value },
    )
}

/**
 * Unified vertical expand/collapse container obeying [rememberSystemAnimationsEnabled].
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveExpandable(
    visible: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable AnimatedVisibilityScope.() -> Unit,
) {
    val animationsEnabled = rememberSystemAnimationsEnabled()
    val motion = MaterialTheme.motionScheme
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = if (animationsEnabled) {
            expandVertically(animationSpec = motion.defaultSpatialSpec()) +
                fadeIn(animationSpec = motion.fastEffectsSpec())
        } else {
            EnterTransition.None
        },
        exit = if (animationsEnabled) {
            shrinkVertically(animationSpec = motion.defaultSpatialSpec()) +
                fadeOut(animationSpec = motion.fastEffectsSpec())
        } else {
            ExitTransition.None
        },
        content = content,
    )
}

/**
 * Core Material Design 3 Expressive card container:
 * 24.dp rounded corners, `surfaceContainerLow`, delicate 1.dp hairline border (`extendedColors.cardBorder`),
 * 0.dp elevation, and optional tactile squish + haptic feedback on tap.
 */
@Composable
fun ExpressiveCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    borderColor: Color = MaterialTheme.extendedColors.cardBorder,
    borderWidth: Dp = 1.dp,
    cornerRadius: Dp? = null,
    shape: Shape? = null,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val surfaceStyle = LocalSurfaceStyle.current
    val resolvedShape = shape ?: RoundedCornerShape(cornerRadius ?: surfaceStyle.cardCornerRadius)
    val border = if (borderWidth > 0.dp && borderColor.alpha > 0f) {
        BorderStroke(borderWidth, borderColor)
    } else {
        null
    }

    if (onClick != null) {
        val haptics = rememberAppHaptics()
        val interactionSource = remember { MutableInteractionSource() }
        Card(
            onClick = {
                haptics.click()
                onClick()
            },
            enabled = enabled,
            interactionSource = interactionSource,
            shape = resolvedShape,
            colors = CardDefaults.cardColors(containerColor = containerColor),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            border = border,
            modifier = modifier.expressivePressScale(interactionSource, enabled = enabled),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(contentPadding),
                content = content,
            )
        }
    } else {
        Card(
            shape = resolvedShape,
            colors = CardDefaults.cardColors(containerColor = containerColor),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            border = border,
            modifier = modifier,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(contentPadding),
                content = content,
            )
        }
    }
}

/**
 * Shared nested Bento info tile matching the Diagnostics "Device & Hardware" 2x2 grid style.
 */
@Composable
fun BentoInfoTile(
    label: String,
    primary: String,
    modifier: Modifier = Modifier,
    secondary: String? = null,
    primaryMono: Boolean = false,
    primaryColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    val cs = MaterialTheme.colorScheme
    val surfaceStyle = LocalSurfaceStyle.current
    Surface(
        modifier = modifier.fillMaxHeight(),
        shape = RoundedCornerShape(surfaceStyle.tileCornerRadius),
        color = cs.surfaceContainerHigh.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.25f)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant,
            )
            Text(
                text = primary,
                style = if (primaryMono) {
                    AppMonoTypography.small.copy(fontWeight = FontWeight.SemiBold)
                } else {
                    MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold)
                },
                color = primaryColor,
                softWrap = true,
            )
            if (!secondary.isNullOrBlank()) {
                Text(
                    text = secondary,
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant,
                    softWrap = true,
                )
            }
        }
    }
}
