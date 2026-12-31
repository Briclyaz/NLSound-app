package com.nlsound.app.ui.components.expressive

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.components.rememberSystemAnimationsEnabled
import com.nlsound.app.ui.theme.extendedColors

private fun estimateSegmentWeight(label: String): Float {
    var units = 0f
    for (ch in label) {
        units += if (ch.code >= 0x2E80) 1.8f else 1f
    }
    return units.coerceIn(3f, 14f) + 4f
}

/**
 * Material Design 3 Expressive segmented pill bar with a smoothly sliding capsule indicator
 * (`animateFloatAsState` using spatial spring physics).
 */
@Composable
fun SegmentedPillBar(
    options: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 42.dp,
    enabled: Boolean = true,
    usePrimaryPill: Boolean = false,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    proportionalWeights: Boolean = false,
) {
    if (options.isEmpty()) return
    val hasSelection = selectedIndex in options.indices
    val clampedIndex = selectedIndex.coerceIn(0, options.lastIndex)
    val haptics = rememberAppHaptics()
    val animationsEnabled = rememberSystemAnimationsEnabled()
    val compactLabels = options.size >= 4 || (options.size == 3 && options.any { it.length > 10 })

    val weights = remember(options, proportionalWeights) {
        if (proportionalWeights && options.size >= 3) {
            options.map(::estimateSegmentWeight)
        } else {
            List(options.size) { 1f }
        }
    }
    val totalWeight = remember(weights) { weights.sum().coerceAtLeast(1f) }
    val startFractions = remember(weights, totalWeight) {
        var acc = 0f
        weights.map { w ->
            val start = acc / totalWeight
            acc += w
            start
        }
    }
    val widthFractions = remember(weights, totalWeight) {
        weights.map { it / totalWeight }
    }

    val pillColor = if (usePrimaryPill) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val activeTextColor = if (usePrimaryPill) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    val density = LocalDensity.current
    var trackWidthPx by remember { mutableIntStateOf(0) }
    val animStartFracState = animateFloatAsState(
        targetValue = startFractions[clampedIndex],
        animationSpec = if (animationsEnabled) ExpressiveMotionSpecs.spatialSpring() else snap(),
        label = "segmentedPillStart",
    )
    val animWidthFracState = animateFloatAsState(
        targetValue = widthFractions[clampedIndex],
        animationSpec = if (animationsEnabled) ExpressiveMotionSpecs.spatialSpring() else snap(),
        label = "segmentedPillWidth",
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f },
        shape = CircleShape,
        color = containerColor,
        border = BorderStroke(1.dp, MaterialTheme.extendedColors.cardBorder),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(3.dp)
                .onSizeChanged { trackWidthPx = it.width },
        ) {
            if (hasSelection && trackWidthPx > 0) {
                val pillWidthDp = with(density) { (animWidthFracState.value * trackWidthPx).coerceAtLeast(0f).toDp() }
                // Sliding active pill background (pure draw/layer translation — zero per-frame relayout)
                Box(
                    modifier = Modifier
                        .graphicsLayer {
                            translationX = animStartFracState.value * trackWidthPx
                        }
                        .width(pillWidthDp)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(pillColor),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth().fillMaxHeight(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                options.forEachIndexed { index, label ->
                    val isSelected = hasSelection && index == selectedIndex
                    val textColor by animateColorAsState(
                        targetValue = if (isSelected) activeTextColor else MaterialTheme.extendedColors.secondaryText,
                        animationSpec = if (animationsEnabled) ExpressiveMotionSpecs.fastSpring<Color>() else snap<Color>(),
                        label = "segmentedTextColor",
                    )
                    val interactionSource = remember(index) { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .weight(weights[index])
                            .fillMaxHeight()
                            .expressivePressScale(interactionSource, enabled = enabled, pressedScale = ExpressivePressScale.COMPACT)
                            .clip(CircleShape)
                            .clickable(
                                enabled = enabled,
                                interactionSource = interactionSource,
                                indication = null,
                                role = Role.Tab,
                                onClick = {
                                    if (!isSelected) {
                                        haptics.tick()
                                        onSelected(index)
                                    }
                                },
                            )
                            .padding(horizontal = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            style = if (compactLabels) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            color = textColor,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
