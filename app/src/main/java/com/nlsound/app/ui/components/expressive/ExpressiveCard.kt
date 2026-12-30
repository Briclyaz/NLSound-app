package com.nlsound.app.ui.components.expressive

import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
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
import androidx.compose.foundation.interaction.PressInteraction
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.components.rememberSystemAnimationsEnabled
import com.nlsound.app.ui.theme.AppMonoTypography
import com.nlsound.app.ui.theme.LocalSurfaceStyle
import com.nlsound.app.ui.theme.extendedColors
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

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
 * Subtle tactile squish animation implemented via [Modifier.Node] + [LayoutModifierNode]
 * (`placeWithLayer`) to avoid `Modifier.composed` sub-compositions and per-frame recompositions
 * across ~120+ interactive elements.
 */
fun Modifier.expressivePressScale(
    interactionSource: InteractionSource,
    enabled: Boolean = true,
    pressedScale: Float = ExpressivePressScale.CARD,
): Modifier = this then ExpressivePressScaleElement(
    interactionSource = interactionSource,
    enabled = enabled,
    pressedScale = pressedScale,
)

private data class ExpressivePressScaleElement(
    val interactionSource: InteractionSource,
    val enabled: Boolean,
    val pressedScale: Float,
) : ModifierNodeElement<ExpressivePressScaleNode>() {
    override fun create(): ExpressivePressScaleNode = ExpressivePressScaleNode(
        interactionSource = interactionSource,
        enabled = enabled,
        pressedScale = pressedScale,
    )

    override fun update(node: ExpressivePressScaleNode) {
        node.updateParams(interactionSource, enabled, pressedScale)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "expressivePressScale"
        properties["enabled"] = enabled
        properties["pressedScale"] = pressedScale
    }
}

private class ExpressivePressScaleNode(
    private var interactionSource: InteractionSource,
    private var enabled: Boolean,
    private var pressedScale: Float,
) : Modifier.Node(), LayoutModifierNode, CompositionLocalConsumerModifierNode {

    private val scaleAnim = Animatable(1f)
    private var collectJob: Job? = null
    private var animJob: Job? = null
    private var isPressed = false
    private var animationsEnabled = true

    override fun onAttach() {
        val ctx = currentValueOf(LocalContext)
        animationsEnabled = runCatching {
            Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
        }.getOrDefault(true)
        startCollecting()
    }

    override fun onDetach() {
        collectJob?.cancel()
        collectJob = null
        animJob?.cancel()
        animJob = null
        isPressed = false
    }

    fun updateParams(source: InteractionSource, enabled: Boolean, pressedScale: Float) {
        val sourceChanged = this.interactionSource != source
        val stateChanged = this.enabled != enabled || this.pressedScale != pressedScale
        this.interactionSource = source
        this.enabled = enabled
        this.pressedScale = pressedScale
        if (isAttached) {
            if (sourceChanged) {
                isPressed = false
                startCollecting()
            }
            if (sourceChanged || stateChanged) {
                animateToCurrentTarget()
            }
        }
    }

    private fun startCollecting() {
        collectJob?.cancel()
        collectJob = coroutineScope.launch {
            val activePresses = ArrayList<PressInteraction.Press>(2)
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> activePresses.add(interaction)
                    is PressInteraction.Release -> activePresses.remove(interaction.press)
                    is PressInteraction.Cancel -> activePresses.remove(interaction.press)
                }
                val nowPressed = activePresses.isNotEmpty()
                if (nowPressed != isPressed) {
                    isPressed = nowPressed
                    animateToCurrentTarget()
                }
            }
        }
    }

    private fun animateToCurrentTarget() {
        val target = if (enabled && isPressed) pressedScale else 1f
        animJob?.cancel()
        animJob = coroutineScope.launch {
            if (animationsEnabled) {
                scaleAnim.animateTo(
                    targetValue = target,
                    animationSpec = ExpressiveMotionSpecs.fastSpring(),
                )
            } else {
                scaleAnim.snapTo(target)
            }
        }
    }

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            placeable.placeWithLayer(0, 0) {
                val s = scaleAnim.value
                scaleX = s
                scaleY = s
            }
        }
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
 * Uses critically damped (`DampingRatioNoBouncy`) springs so collapsing settles seamlessly
 * to `0 px` without velocity clipping or end-of-animation snapping.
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
    val expandSpec = remember {
        spring<IntSize>(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
            visibilityThreshold = IntSize(1, 1),
        )
    }
    val collapseSpec = remember {
        spring<IntSize>(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
            visibilityThreshold = IntSize(1, 1),
        )
    }
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = if (animationsEnabled) {
            expandVertically(animationSpec = expandSpec) +
                fadeIn(animationSpec = motion.defaultEffectsSpec())
        } else {
            EnterTransition.None
        },
        exit = if (animationsEnabled) {
            shrinkVertically(animationSpec = collapseSpec) +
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
