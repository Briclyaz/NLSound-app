package com.nlsound.app.ui.screens

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.animateBounds
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.components.BentoCard
import com.nlsound.app.ui.components.DolbyQuickToggleIcons
import com.nlsound.app.ui.components.StatusPill
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.components.rememberSystemAnimationsEnabled
import com.nlsound.app.ui.state.DaxTuneStateHolder
import com.nlsound.app.ui.state.QuickToggleId

private data class QuickToggleItemUi(
    val id: QuickToggleId,
    val label: String,
    val checked: Boolean,
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DolbyQuickTogglesSection(
    dax: DaxTuneStateHolder,
    onCustomize: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberAppHaptics()
    val animationsEnabled = rememberSystemAnimationsEnabled()
    val quickIds = dax.quickToggleIds
    val dolbyEnabled = dax.dolbyProcessingEnabled
    val items = quickIds.map { id ->
        QuickToggleItemUi(
            id = id,
            label = localizedQuickToggleLabel(id),
            checked = dax.isQuickToggleChecked(id),
        )
    }
    val activeCount = items.count { it.checked }

    BentoCard(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.dax_quick_toggles_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (quickIds.isNotEmpty()) {
                    val hasActive = activeCount > 0 && dolbyEnabled
                    StatusPill(
                        text = "$activeCount/${quickIds.size}",
                        color = if (hasActive) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        containerColor = if (hasActive) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest
                        },
                        mono = true,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Surface(
                onClick = {
                    haptics.click()
                    onCustomize()
                },
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Text(
                    text = stringResource(R.string.action_customize),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        if (quickIds.isEmpty()) {
            Surface(
                onClick = {
                    haptics.click()
                    onCustomize()
                },
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.dax_quick_toggles_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                )
            }
        } else {
            val onToggle: (QuickToggleId, Boolean) -> Unit = { id, next ->
                haptics.toggle(next)
                dax.setQuickToggleChecked(id, next)
            }
            val spatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>()
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(animationSpec = if (animationsEnabled) spatialSpec else snap()),
            ) {
                QuickTogglesJustifiedCapsules(
                    items = items,
                    dolbyEnabled = dolbyEnabled,
                    onToggle = onToggle,
                )
            }
        }
    }
}

/**
 * Adaptive justified capsules stretched evenly across each row with animated bounds reflow.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalSharedTransitionApi::class)
@Composable
private fun QuickTogglesJustifiedCapsules(
    items: List<QuickToggleItemUi>,
    dolbyEnabled: Boolean,
    onToggle: (QuickToggleId, Boolean) -> Unit,
) {
    val animationsEnabled = rememberSystemAnimationsEnabled()
    val boundsSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Rect>()
    LookaheadScope {
        JustifiedFlowLayout(
            horizontalSpacing = 8.dp,
            verticalSpacing = 8.dp,
            rowHeight = 44.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            items.forEach { item ->
                key(item.id) {
                    FlowCapsuleQuickToggle(
                        item = item,
                        dolbyEnabled = dolbyEnabled,
                        onToggle = { onToggle(item.id, !item.checked) },
                        modifier = Modifier.animateBounds(
                            lookaheadScope = this@LookaheadScope,
                            boundsTransform = { _, _ -> if (animationsEnabled) boundsSpec else snap() },
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun JustifiedFlowLayout(
    horizontalSpacing: Dp,
    verticalSpacing: Dp,
    rowHeight: Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Layout(
        content = content,
        modifier = modifier,
    ) { measurables, constraints ->
        if (measurables.isEmpty()) {
            return@Layout layout(constraints.minWidth, 0) {}
        }
        val hGap = horizontalSpacing.roundToPx()
        val vGap = verticalSpacing.roundToPx()
        val rowH = rowHeight.roundToPx()
        val maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth else Int.MAX_VALUE

        val rows = mutableListOf<MutableList<Pair<Measurable, Int>>>()
        var currentRow = mutableListOf<Pair<Measurable, Int>>()
        var usedWidth = 0

        for (measurable in measurables) {
            val naturalW = measurable.maxIntrinsicWidth(rowH).coerceIn(1, maxWidth)
            val needed = if (currentRow.isEmpty()) naturalW else hGap + naturalW
            if (currentRow.isNotEmpty() && usedWidth + needed > maxWidth) {
                rows.add(currentRow)
                currentRow = mutableListOf()
                usedWidth = 0
            }
            usedWidth += if (currentRow.isEmpty()) naturalW else hGap + naturalW
            currentRow.add(measurable to naturalW)
        }
        if (currentRow.isNotEmpty()) {
            rows.add(currentRow)
        }

        val measuredRows = rows.map { row ->
            val gapsTotal = hGap * (row.size - 1)
            val contentWidth = row.sumOf { it.second } + gapsTotal
            val remaining = if (maxWidth != Int.MAX_VALUE) (maxWidth - contentWidth).coerceAtLeast(0) else 0
            val baseExtra = remaining / row.size
            val remainder = remaining % row.size
            row.mapIndexed { idx, (measurable, naturalW) ->
                val targetW = (naturalW + baseExtra + if (idx < remainder) 1 else 0).coerceAtMost(maxWidth)
                measurable.measure(Constraints.fixed(width = targetW, height = rowH))
            }
        }

        val totalHeight = measuredRows.size * rowH + (measuredRows.size - 1).coerceAtLeast(0) * vGap
        val layoutWidth = if (maxWidth != Int.MAX_VALUE) {
            maxWidth
        } else {
            measuredRows.maxOf { row -> row.sumOf { it.width } + hGap * (row.size - 1) }
        }

        layout(layoutWidth, totalHeight) {
            var y = 0
            measuredRows.forEach { row ->
                var x = 0
                row.forEach { placeable ->
                    placeable.placeRelative(x = x, y = y)
                    x += placeable.width + hGap
                }
                y += rowH + vGap
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FlowCapsuleQuickToggle(
    item: QuickToggleItemUi,
    dolbyEnabled: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val animationsEnabled = rememberSystemAnimationsEnabled()
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val activeAccent = item.checked && dolbyEnabled

    val dpSpec = MaterialTheme.motionScheme.fastSpatialSpec<Dp>()
    val floatSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val colorSpec = MaterialTheme.motionScheme.fastEffectsSpec<Color>()

    val enterProgress = remember { Animatable(if (animationsEnabled) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (animationsEnabled) {
            enterProgress.animateTo(1f, animationSpec = floatSpec)
        } else {
            enterProgress.snapTo(1f)
        }
    }

    val corner by animateDpAsState(
        targetValue = if (item.checked) 22.dp else 12.dp,
        animationSpec = if (animationsEnabled) dpSpec else snap(),
        label = "qtCorner",
    )
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1f,
        animationSpec = if (animationsEnabled) floatSpec else snap(),
        label = "qtPress",
    )
    val badgeScale by animateFloatAsState(
        targetValue = if (item.checked) 1f else 0.9f,
        animationSpec = if (animationsEnabled) floatSpec else snap(),
        label = "qtBadgeScale",
    )

    val bg by animateColorAsState(
        targetValue = when {
            activeAccent -> MaterialTheme.colorScheme.primaryContainer
            item.checked -> MaterialTheme.colorScheme.secondaryContainer
            else -> MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = if (animationsEnabled) colorSpec else snap(),
        label = "qtBg",
    )
    val fg by animateColorAsState(
        targetValue = when {
            activeAccent -> MaterialTheme.colorScheme.onPrimaryContainer
            item.checked -> MaterialTheme.colorScheme.onSecondaryContainer
            else -> MaterialTheme.colorScheme.onSurface
        },
        animationSpec = if (animationsEnabled) colorSpec else snap(),
        label = "qtFg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (item.checked) Color.Transparent else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
        animationSpec = if (animationsEnabled) colorSpec else snap(),
        label = "qtBorder",
    )
    val badgeBg by animateColorAsState(
        targetValue = when {
            activeAccent -> MaterialTheme.colorScheme.primary
            item.checked -> MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.16f)
            else -> MaterialTheme.colorScheme.surfaceContainerHighest
        },
        animationSpec = if (animationsEnabled) colorSpec else snap(),
        label = "qtBadgeBg",
    )
    val iconTint by animateColorAsState(
        targetValue = when {
            activeAccent -> MaterialTheme.colorScheme.onPrimary
            item.checked -> MaterialTheme.colorScheme.onSecondaryContainer
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = if (animationsEnabled) colorSpec else snap(),
        label = "qtIcon",
    )

    Surface(
        onClick = onToggle,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(corner),
        color = bg,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .height(44.dp)
            .graphicsLayer {
                val s = pressScale * (0.9f + 0.1f * enterProgress.value)
                scaleX = s
                scaleY = s
                alpha = enterProgress.value.coerceIn(0f, 1f)
            },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .graphicsLayer {
                        scaleX = badgeScale
                        scaleY = badgeScale
                    }
                    .clip(CircleShape)
                    .background(badgeBg),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = DolbyQuickToggleIcons.forQuickToggle(item.id),
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(16.dp),
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = item.label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (item.checked) FontWeight.SemiBold else FontWeight.Medium,
                color = fg,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
