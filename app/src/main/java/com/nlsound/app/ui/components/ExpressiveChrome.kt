package com.nlsound.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nlsound.app.ui.theme.LocalStatusPalette
import com.nlsound.app.ui.theme.tabularMono

data class NavDestinationItem(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val badgeCount: Int = 0,
)

/**
 * Material 3 Expressive Floating Toolbar with 4 uniform, non-jumping navigation items +
 * optional contextual Floating Action Button slot on the right for pending changes.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveFloatingToolbar(
    items: List<NavDestinationItem>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    contextualFabCount: Int = 0,
    contextualFabContentDescription: String = "",
    onContextualFabClick: (() -> Unit)? = null,
) {
    val haptics = rememberAppHaptics()

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(32.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 6.dp,
                shadowElevation = 8.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                modifier = Modifier.weight(1f, fill = false),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    items.forEach { item ->
                        val selected = item.id == selectedId
                        val bg = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent
                        val fg = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(26.dp))
                                .background(bg)
                                .clickable {
                                    if (!selected) {
                                        haptics.click()
                                        onSelect(item.id)
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Box {
                                    Icon(
                                        imageVector = item.icon,
                                        contentDescription = item.label,
                                        tint = fg,
                                        modifier = Modifier.size(21.dp),
                                    )
                                    if (item.badgeCount > 0) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primary),
                                        )
                                    }
                                }
                                Text(
                                    text = item.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = fg,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = contextualFabCount > 0 && onContextualFabClick != null,
                enter = scaleIn(animationSpec = MaterialTheme.motionScheme.fastSpatialSpec()) +
                    expandHorizontally() + fadeIn(),
                exit = scaleOut() + shrinkHorizontally() + fadeOut(),
            ) {
                FloatingActionButton(
                    onClick = {
                        haptics.click()
                        onContextualFabClick?.invoke()
                    },
                    shape = RoundedCornerShape(22.dp),
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 6.dp),
                    modifier = Modifier.size(56.dp),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = AppIcons.Check,
                            contentDescription = contextualFabContentDescription,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = contextualFabCount.toString(),
                            style = MaterialTheme.typography.labelSmall.tabularMono(),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Adaptive NavigationRail for Medium / Expanded screens (landscape, foldables, tablets).
 */
@Composable
fun ExpressiveNavigationRail(
    items: List<NavDestinationItem>,
    selectedId: String,
    onSelect: (String) -> Unit,
    contextualFabCount: Int = 0,
    contextualFabContentDescription: String = "",
    onContextualFabClick: (() -> Unit)? = null,
) {
    val haptics = rememberAppHaptics()
    NavigationRail(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        header = {
            if (contextualFabCount > 0 && onContextualFabClick != null) {
                FloatingActionButton(
                    onClick = {
                        haptics.click()
                        onContextualFabClick()
                    },
                    shape = RoundedCornerShape(18.dp),
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.padding(top = 8.dp, bottom = 8.dp),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(AppIcons.Check, contentDescription = contextualFabContentDescription, modifier = Modifier.size(20.dp))
                        Text(
                            text = contextualFabCount.toString(),
                            style = MaterialTheme.typography.labelSmall.tabularMono(),
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        },
    ) {
        Spacer(Modifier.height(8.dp))
        items.forEach { item ->
            val selected = item.id == selectedId
            NavigationRailItem(
                selected = selected,
                onClick = {
                    if (!selected) {
                        haptics.click()
                        onSelect(item.id)
                    }
                },
                icon = { Icon(item.icon, contentDescription = item.label, modifier = Modifier.size(22.dp)) },
                label = {
                    Text(
                        text = item.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    )
                },
            )
        }
    }
}

enum class ExpressiveButtonStyle {
    FILLED,
    TONAL,
    OUTLINED,
    OUTLINED_ERROR,
}

data class ExpressiveActionItem(
    val label: String,
    val style: ExpressiveButtonStyle = ExpressiveButtonStyle.FILLED,
    val enabled: Boolean = true,
    val isDestructive: Boolean = false,
    val weight: Float = 1f,
    val onClick: () -> Unit,
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveActionButtonGroup(
    items: List<ExpressiveActionItem>,
    modifier: Modifier = Modifier,
    height: Dp = 46.dp,
    expandedRatio: Float = ButtonGroupDefaults.ExpandedRatio,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
) {
    if (items.isEmpty()) return
    val haptics = rememberAppHaptics()

    ButtonGroup(
        overflowIndicator = {},
        modifier = modifier.fillMaxWidth(),
        expandedRatio = expandedRatio,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items.forEach { item ->
            customItem(
                buttonGroupContent = {
                    val interactionSource = remember { MutableInteractionSource() }
                    val itemModifier = Modifier
                        .weight(item.weight)
                        .height(height)
                        .animateWidth(interactionSource)
                    val onPress: () -> Unit = {
                        if (item.isDestructive) haptics.reset() else haptics.click()
                        item.onClick()
                    }
                    when (item.style) {
                        ExpressiveButtonStyle.FILLED -> Button(
                            onClick = onPress,
                            shapes = ButtonDefaults.shapes(),
                            enabled = item.enabled,
                            contentPadding = contentPadding,
                            interactionSource = interactionSource,
                            modifier = itemModifier,
                        ) {
                            Text(item.label, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }

                        ExpressiveButtonStyle.TONAL -> FilledTonalButton(
                            onClick = onPress,
                            shapes = ButtonDefaults.shapes(),
                            enabled = item.enabled,
                            contentPadding = contentPadding,
                            interactionSource = interactionSource,
                            modifier = itemModifier,
                        ) {
                            Text(item.label, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }

                        ExpressiveButtonStyle.OUTLINED -> OutlinedButton(
                            onClick = onPress,
                            shapes = ButtonDefaults.shapes(),
                            enabled = item.enabled,
                            contentPadding = contentPadding,
                            interactionSource = interactionSource,
                            modifier = itemModifier,
                        ) {
                            Text(item.label, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }

                        ExpressiveButtonStyle.OUTLINED_ERROR -> OutlinedButton(
                            onClick = onPress,
                            shapes = ButtonDefaults.shapes(),
                            enabled = item.enabled,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = if (item.enabled) 0.55f else 0.25f)),
                            contentPadding = contentPadding,
                            interactionSource = interactionSource,
                            modifier = itemModifier,
                        ) {
                            Text(item.label, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                },
                menuContent = {},
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveConnectedToggleGroup(
    options: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 40.dp,
    fillWidth: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
) {
    if (options.isEmpty()) return
    val haptics = rememberAppHaptics()

    ButtonGroup(
        overflowIndicator = {},
        modifier = if (fillWidth) modifier.fillMaxWidth() else modifier,
        expandedRatio = 0.08f,
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        options.forEachIndexed { index, label ->
            customItem(
                buttonGroupContent = {
                    val interactionSource = remember { MutableInteractionSource() }
                    val isSelected = index == selectedIndex
                    val shapes = when {
                        options.size == 1 -> ToggleButtonDefaults.shapesFor(height)
                        index == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        index == options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    }
                    val itemModifier = if (fillWidth) {
                        Modifier.weight(1f).height(height).animateWidth(interactionSource)
                    } else {
                        Modifier.height(height).animateWidth(interactionSource)
                    }
                    FilledTonalToggleButton(
                        checked = isSelected,
                        onCheckedChange = {
                            if (!isSelected) {
                                haptics.click()
                                onSelected(index)
                            }
                        },
                        shapes = shapes,
                        contentPadding = contentPadding,
                        interactionSource = interactionSource,
                        modifier = itemModifier,
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                menuContent = {},
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveLoadingIndicator(
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    contained: Boolean = true,
    color: Color = MaterialTheme.colorScheme.primary,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
) {
    if (contained) {
        ContainedLoadingIndicator(
            modifier = modifier.size(size),
            containerColor = containerColor,
            indicatorColor = color,
        )
    } else {
        LoadingIndicator(modifier = modifier.size(size), color = color)
    }
}

@Composable
fun BentoCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
    cornerRadius: Dp = 26.dp,
    contentPadding: PaddingValues = PaddingValues(18.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(cornerRadius)
    val border = BorderStroke(1.dp, borderColor)
    if (onClick != null) {
        val haptics = rememberAppHaptics()
        Card(
            onClick = {
                haptics.click()
                onClick()
            },
            modifier = modifier,
            shape = shape,
            colors = CardDefaults.cardColors(containerColor = containerColor),
            border = border,
        ) {
            Column(modifier = Modifier.padding(contentPadding), content = content)
        }
    } else {
        Card(
            modifier = modifier,
            shape = shape,
            colors = CardDefaults.cardColors(containerColor = containerColor),
            border = border,
        ) {
            Column(modifier = Modifier.padding(contentPadding), content = content)
        }
    }
}

@Composable
fun StatusPill(
    text: String,
    color: Color,
    containerColor: Color,
    modifier: Modifier = Modifier,
    mono: Boolean = false,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = containerColor,
    ) {
        Text(
            text = text,
            style = if (mono) MaterialTheme.typography.labelSmall.tabularMono() else MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
fun SectionHeader(
    title: String,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}

@Composable
fun ReadableDiffView(
    unifiedDiff: String,
    modifier: Modifier = Modifier,
    maxLines: Int = 80,
) {
    val palette = LocalStatusPalette.current
    val lines = remember(unifiedDiff, maxLines) { unifiedDiff.lines().take(maxLines) }
    val scrollState = rememberScrollState()

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
    ) {
        Column(
            modifier = Modifier
                .horizontalScroll(scrollState)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            lines.forEach { line ->
                val (bg, fg) = when {
                    line.startsWith("+") && !line.startsWith("+++") -> palette.okContainer.copy(alpha = 0.55f) to palette.ok
                    line.startsWith("-") && !line.startsWith("---") -> palette.errorContainer.copy(alpha = 0.55f) to palette.error
                    line.startsWith("@@") -> palette.infoContainer.copy(alpha = 0.45f) to palette.info
                    else -> Color.Transparent to MaterialTheme.colorScheme.onSurfaceVariant
                }
                Text(
                    text = line,
                    style = MaterialTheme.typography.bodySmall.tabularMono().copy(fontSize = 11.5.sp),
                    color = fg,
                    modifier = Modifier
                        .background(bg, RoundedCornerShape(4.dp))
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                )
            }
        }
    }
}
