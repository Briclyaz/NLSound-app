package com.nlsound.app.ui.components.expressive

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nlsound.app.ui.components.NavDestinationItem
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.components.rememberSystemAnimationsEnabled
import com.nlsound.app.ui.theme.extendedColors
import kotlin.math.roundToInt

/**
 * 6-tab Material Design 3 Expressive bottom navigation bar.
 *
 * Uses a single spring-driven `selectionProgress` per tab with custom measure/layout passes
 * instead of nested `animateContentSize` + `AnimatedVisibility`, preventing rectangular clipping
 * of rounded pill edges and overflow collisions between concurrently expanding/collapsing tabs.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveBottomBar(
    items: List<NavDestinationItem>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberAppHaptics()
    val animationsEnabled = rememberSystemAnimationsEnabled()
    val ext = MaterialTheme.extendedColors
    val cs = MaterialTheme.colorScheme

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = cs.surfaceContainerLow,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(
                thickness = 1.dp,
                color = ext.cardBorder,
            )
            BottomBarRowLayout(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
            ) {
                items.forEach { item ->
                    val selected = item.id == selectedId
                    val interactionSource = remember(item.id) { MutableInteractionSource() }
                    val pressed by interactionSource.collectIsPressedAsState()
                    val pressScaleState = animateFloatAsState(
                        targetValue = if (pressed) ExpressivePressScale.COMPACT else 1f,
                        animationSpec = if (animationsEnabled) MaterialTheme.motionScheme.fastSpatialSpec<Float>() else snap<Float>(),
                        label = "bottomBarPress",
                    )
                    val selectionProgressState = animateFloatAsState(
                        targetValue = if (selected) 1f else 0f,
                        animationSpec = if (animationsEnabled) ExpressiveMotionSpecs.spatialSpring<Float>() else snap<Float>(),
                        label = "bottomBarSelection",
                    )
                    val labelAlphaState = animateFloatAsState(
                        targetValue = if (selected) 1f else 0f,
                        animationSpec = when {
                            !animationsEnabled -> snap<Float>()
                            selected -> tween(durationMillis = 150, delayMillis = 40)
                            else -> tween(durationMillis = 80)
                        },
                        label = "bottomBarLabelAlpha",
                    )
                    val bgColorState = animateColorAsState(
                        targetValue = if (selected) cs.primaryContainer else Color.Transparent,
                        animationSpec = if (animationsEnabled) ExpressiveMotionSpecs.fastSpring<Color>() else snap<Color>(),
                        label = "bottomBarBg",
                    )
                    val fgColor by animateColorAsState(
                        targetValue = if (selected) cs.primary else ext.secondaryText,
                        animationSpec = if (animationsEnabled) ExpressiveMotionSpecs.fastSpring<Color>() else snap<Color>(),
                        label = "bottomBarFg",
                    )

                    ExpressiveBottomBarItem(
                        item = item,
                        selected = selected,
                        selectionProgressState = selectionProgressState,
                        labelAlphaState = labelAlphaState,
                        pressScaleState = pressScaleState,
                        bgColorState = bgColorState,
                        fgColor = fgColor,
                        labelColor = cs.onPrimaryContainer,
                        badgeColor = ext.statusError,
                        interactionSource = interactionSource,
                        onClick = {
                            if (!selected) {
                                haptics.tick()
                                onSelect(item.id)
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun BottomBarRowLayout(
    modifier: Modifier = Modifier,
    barHeight: Dp = 42.dp,
    minItemWidth: Dp = 40.dp,
    minGap: Dp = 2.dp,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val barHeightPx = with(density) { barHeight.roundToPx() }
    val minCollapsedPx = with(density) { minItemWidth.roundToPx() }
    val minGapPx = with(density) { minGap.roundToPx() }

    val measurePolicy = remember(barHeightPx, minCollapsedPx, minGapPx) {
        MeasurePolicy { measurables, constraints ->
            if (measurables.isEmpty()) {
                return@MeasurePolicy layout(constraints.minWidth, barHeightPx) {}
            }
            val n = measurables.size
            val availableWidth = constraints.maxWidth
            val maxActiveWidthPx = (availableWidth - (n - 1) * (minCollapsedPx + minGapPx))
                .coerceAtLeast(minCollapsedPx)
            val desired = IntArray(n) { i ->
                measurables[i].maxIntrinsicWidth(barHeightPx).coerceIn(minCollapsedPx, maxActiveWidthPx)
            }
            val allocated = desired.copyOf()
            if (availableWidth < n * minCollapsedPx) {
                val evenWidth = (availableWidth / n).coerceAtLeast(1)
                for (i in 0 until n) allocated[i] = evenWidth
            } else {
                val maxTotalWidth = (availableWidth - (n - 1) * minGapPx).coerceAtLeast(n * minCollapsedPx)
                val totalDesired = desired.sum()
                if (totalDesired > maxTotalWidth) {
                    val excess = totalDesired - maxTotalWidth
                    val extras = IntArray(n) { i -> (desired[i] - minCollapsedPx).coerceAtLeast(0) }
                    val totalExtras = extras.sum()
                    if (totalExtras > 0) {
                        var reduced = 0
                        for (i in 0 until n) {
                            val cut = (extras[i].toLong() * excess / totalExtras).toInt().coerceAtMost(extras[i])
                            allocated[i] -= cut
                            reduced += cut
                        }
                        var rem = excess - reduced
                        var idx = 0
                        while (rem > 0 && idx < n * 2) {
                            val i = idx % n
                            if (allocated[i] > minCollapsedPx) {
                                allocated[i]--
                                rem--
                            }
                            idx++
                        }
                    }
                }
            }

            val placeables = List(n) { i ->
                measurables[i].measure(Constraints.fixed(allocated[i], barHeightPx))
            }
            val totalUsed = allocated.sum()
            val freeSpace = (availableWidth - totalUsed).coerceAtLeast(0)
            val stepGap = if (n > 1) freeSpace.toFloat() / (n - 1) else 0f

            layout(availableWidth, barHeightPx) {
                if (n == 1) {
                    placeables[0].placeRelative(x = (availableWidth - allocated[0]) / 2, y = 0)
                } else {
                    var cursor = 0f
                    for (i in 0 until n) {
                        val x = if (i == n - 1) {
                            (availableWidth - allocated[i]).coerceAtLeast(0)
                        } else {
                            cursor.roundToInt()
                        }
                        placeables[i].placeRelative(x = x, y = 0)
                        cursor += allocated[i] + stepGap
                    }
                }
            }
        }
    }

    Layout(
        content = content,
        modifier = modifier,
        measurePolicy = measurePolicy,
    )
}

@Composable
private fun ExpressiveBottomBarItem(
    item: NavDestinationItem,
    selected: Boolean,
    selectionProgressState: State<Float>,
    labelAlphaState: State<Float>,
    pressScaleState: State<Float>,
    bgColorState: State<Color>,
    fgColor: Color,
    labelColor: Color,
    badgeColor: Color,
    interactionSource: MutableInteractionSource,
    onClick: () -> Unit,
) {
    val selectedState = rememberUpdatedState(selected)
    val density = LocalDensity.current
    val minCollapsedPx = with(density) { 40.dp.roundToPx() }
    val expandedPaddingPx = with(density) { 12.dp.roundToPx() }
    val iconLabelGapPx = with(density) { 5.dp.roundToPx() }

    val measurePolicy = remember(
        selectionProgressState,
        labelAlphaState,
        selectedState,
        minCollapsedPx,
        expandedPaddingPx,
        iconLabelGapPx,
    ) {
        object : MeasurePolicy {
            override fun IntrinsicMeasureScope.maxIntrinsicWidth(
                measurables: List<IntrinsicMeasurable>,
                height: Int,
            ): Int {
                val iconW = measurables[0].maxIntrinsicWidth(height)
                val labelW = measurables[1].maxIntrinsicWidth(height)
                val expandedW = maxOf(minCollapsedPx, expandedPaddingPx * 2 + iconW + iconLabelGapPx + labelW)
                val widthProgress = selectionProgressState.value.coerceAtLeast(0f)
                return (minCollapsedPx + (expandedW - minCollapsedPx) * widthProgress)
                    .roundToInt()
                    .coerceAtLeast(minCollapsedPx)
            }

            override fun MeasureScope.measure(
                measurables: List<Measurable>,
                constraints: Constraints,
            ): MeasureResult {
                val width = constraints.maxWidth
                val height = constraints.maxHeight
                val progress = selectionProgressState.value
                val clampedProgress = progress.coerceIn(0f, 1f)
                val iconPlaceable = measurables[0].measure(Constraints())
                val availableForLabel = (width - expandedPaddingPx * 2 - iconPlaceable.width - iconLabelGapPx)
                    .coerceAtLeast(0)
                val labelConstraints = if (selectedState.value && progress >= 0.995f) {
                    Constraints(maxWidth = availableForLabel)
                } else {
                    Constraints()
                }
                val labelPlaceable = measurables[1].measure(labelConstraints)

                val iconY = (height - iconPlaceable.height) / 2
                val collapsedIconX = (width - iconPlaceable.width) / 2f
                val contentW = iconPlaceable.width + iconLabelGapPx + labelPlaceable.width
                val expandedIconX = ((width - contentW) / 2f).coerceAtLeast(expandedPaddingPx.toFloat())
                val iconX = (collapsedIconX + (expandedIconX - collapsedIconX) * clampedProgress).roundToInt()

                return layout(width, height) {
                    iconPlaceable.placeRelative(x = iconX, y = iconY)
                    val alphaValue = labelAlphaState.value
                    if (alphaValue > 0.005f) {
                        labelPlaceable.placeRelativeWithLayer(
                            x = iconX + iconPlaceable.width + iconLabelGapPx,
                            y = (height - labelPlaceable.height) / 2,
                        ) {
                            alpha = alphaValue
                        }
                    }
                }
            }
        }
    }

    Layout(
        modifier = Modifier
            .graphicsLayer {
                val s = pressScaleState.value
                scaleX = s
                scaleY = s
            }
            .clip(CircleShape)
            .drawBehind { drawRect(bgColorState.value) }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            ),
        measurePolicy = measurePolicy,
        content = {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = item.label,
                    tint = fgColor,
                    modifier = Modifier.size(20.dp),
                )
                if (item.badgeCount > 0) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(badgeColor),
                    )
                }
            }
            Text(
                text = item.label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                fontWeight = FontWeight.SemiBold,
                color = labelColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        },
    )
}
