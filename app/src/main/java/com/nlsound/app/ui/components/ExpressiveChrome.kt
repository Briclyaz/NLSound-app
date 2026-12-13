package com.nlsound.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nlsound.app.ui.theme.LocalStatusPalette
import com.nlsound.app.ui.theme.LocalSurfaceStyle
import com.nlsound.app.ui.theme.tabularMono

data class NavDestinationItem(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val badgeCount: Int = 0,
)

/**
 * Material 3 Expressive Collapsing Flexible Top App Bar with bold expressive title,
 * optional subtitle, and transparent-to-tonal scroll behavior.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveScreenTopBar(
    title: String,
    subtitle: String? = null,
    scrollBehavior: TopAppBarScrollBehavior? = null,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    windowInsets: WindowInsets = TopAppBarDefaults.windowInsets,
) {
    val barColors = TopAppBarDefaults.topAppBarColors(
        containerColor = MaterialTheme.colorScheme.background,
        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
        titleContentColor = MaterialTheme.colorScheme.onBackground,
        actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (!subtitle.isNullOrBlank()) {
        MediumFlexibleTopAppBar(
            title = {
                Text(
                    text = title,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            subtitle = {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            navigationIcon = navigationIcon,
            actions = actions,
            scrollBehavior = scrollBehavior,
            windowInsets = windowInsets,
            colors = barColors,
        )
    } else {
        MediumFlexibleTopAppBar(
            title = {
                Text(
                    text = title,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            navigationIcon = navigationIcon,
            actions = actions,
            scrollBehavior = scrollBehavior,
            windowInsets = windowInsets,
            colors = barColors,
        )
    }
}

/**
 * Material 3 Expressive Floating Pill Toolbar supporting 6 top-level destinations:
 * Inactive items show crisp icons, while the active item smoothly spring-expands into
 * a tonal pill revealing `Icon + Full Label` (zero text ellipsis on any locale or width).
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
    val style = LocalSurfaceStyle.current
    val pillRadius = style.pillCornerRadius
    val outlineBorder = if (style.subtleOutlineAlpha > 0f) {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = style.subtleOutlineAlpha + 0.15f))
    } else {
        null
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        ) {
            Surface(
                shape = RoundedCornerShape(pillRadius),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 0.dp,
                shadowElevation = if (style.isMiuiXStyle) 10.dp else 6.dp,
                border = outlineBorder,
                modifier = Modifier.weight(1f),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 5.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    items.forEach { item ->
                        val selected = item.id == selectedId
                        val bgColor by animateColorAsState(
                            targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                            animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                            label = "navBg",
                        )
                        val fgColor by animateColorAsState(
                            targetValue = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                            label = "navFg",
                        )
                        val itemCorner by animateDpAsState(
                            targetValue = if (selected) (pillRadius - 5.dp).coerceAtLeast(18.dp) else 16.dp,
                            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                            label = "navCorner",
                        )

                        Box(
                            modifier = Modifier
                                .height(46.dp)
                                .animateContentSize(animationSpec = MaterialTheme.motionScheme.fastSpatialSpec())
                                .clip(RoundedCornerShape(itemCorner))
                                .background(bgColor)
                                .clickable(
                                    role = Role.Tab,
                                    onClick = {
                                        if (!selected) {
                                            haptics.click()
                                            onSelect(item.id)
                                        }
                                    },
                                )
                                .padding(horizontal = if (selected) 13.dp else 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = item.icon,
                                        contentDescription = item.label,
                                        tint = fgColor,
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
                                AnimatedVisibility(
                                    visible = selected,
                                    enter = expandHorizontally(
                                        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                                        expandFrom = Alignment.Start,
                                    ) + fadeIn(animationSpec = MaterialTheme.motionScheme.fastEffectsSpec()),
                                    exit = shrinkHorizontally(
                                        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                                        shrinkTowards = Alignment.Start,
                                    ) + fadeOut(animationSpec = MaterialTheme.motionScheme.fastEffectsSpec()),
                                ) {
                                    Text(
                                        text = item.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = fgColor,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = contextualFabCount > 0 && onContextualFabClick != null,
                enter = scaleIn(animationSpec = MaterialTheme.motionScheme.fastSpatialSpec()) +
                    expandHorizontally(animationSpec = MaterialTheme.motionScheme.fastSpatialSpec()) +
                    fadeIn(animationSpec = MaterialTheme.motionScheme.fastEffectsSpec()),
                exit = scaleOut(animationSpec = MaterialTheme.motionScheme.fastSpatialSpec()) +
                    shrinkHorizontally(animationSpec = MaterialTheme.motionScheme.fastSpatialSpec()) +
                    fadeOut(animationSpec = MaterialTheme.motionScheme.fastEffectsSpec()),
            ) {
                FloatingActionButton(
                    onClick = {
                        haptics.click()
                        onContextualFabClick?.invoke()
                    },
                    shape = RoundedCornerShape(20.dp),
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 4.dp),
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
                icon = {
                    BadgedBox(
                        badge = {
                            if (item.badgeCount > 0) {
                                Badge { Text(item.badgeCount.toString()) }
                            }
                        },
                    ) {
                        Icon(item.icon, contentDescription = item.label, modifier = Modifier.size(22.dp))
                    }
                },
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

/**
 * Material 3 Expressive geometric shape badge powered by official `MaterialShapes` (`toShape()`).
 */
enum class ExpressiveShapeKind {
    COOKIE_7,
    COOKIE_9,
    CLOVER_4,
    SOFT_BURST,
    SUNNY,
    FLOWER,
    OVAL,
    PILL,
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun expressivePolygonShape(kind: ExpressiveShapeKind): Shape = when (kind) {
    ExpressiveShapeKind.COOKIE_7 -> MaterialShapes.Cookie7Sided.toShape()
    ExpressiveShapeKind.COOKIE_9 -> MaterialShapes.Cookie9Sided.toShape()
    ExpressiveShapeKind.CLOVER_4 -> MaterialShapes.Clover4Leaf.toShape()
    ExpressiveShapeKind.SOFT_BURST -> MaterialShapes.SoftBurst.toShape()
    ExpressiveShapeKind.SUNNY -> MaterialShapes.Sunny.toShape()
    ExpressiveShapeKind.FLOWER -> MaterialShapes.Flower.toShape()
    ExpressiveShapeKind.OVAL -> MaterialShapes.Oval.toShape()
    ExpressiveShapeKind.PILL -> MaterialShapes.Pill.toShape()
}

@Composable
fun ExpressiveShapeBadge(
    icon: ImageVector,
    kind: ExpressiveShapeKind = ExpressiveShapeKind.COOKIE_7,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    size: Dp = 44.dp,
    iconSize: Dp = 22.dp,
    modifier: Modifier = Modifier,
) {
    val shape = expressivePolygonShape(kind)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(containerColor),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(iconSize),
        )
    }
}

/**
 * Material 3 Expressive Switch with built-in animated check/close thumb icons and tactile feedback.
 */
@Composable
fun ExpressiveSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val haptics = rememberAppHaptics()
    Switch(
        checked = checked,
        onCheckedChange = { next ->
            haptics.toggle(next)
            onCheckedChange(next)
        },
        enabled = enabled,
        modifier = modifier,
        thumbContent = {
            Icon(
                imageVector = if (checked) AppIcons.Check else AppIcons.Close,
                contentDescription = null,
                modifier = Modifier.size(SwitchDefaults.IconSize),
            )
        },
    )
}

/**
 * Android 16 / MD3 Expressive Segmented List Position — computes coupled outer/inner corner shapes
 * so stacked items inside a section fuse visually with crisp 2dp tonal gaps and zero harsh dividers.
 */
enum class SegmentedPosition {
    SINGLE,
    FIRST,
    MIDDLE,
    LAST,
}

@Composable
fun segmentedItemShape(position: SegmentedPosition): RoundedCornerShape {
    val style = LocalSurfaceStyle.current
    val outer = style.groupOuterRadius
    val inner = style.groupInnerRadius
    return when (position) {
        SegmentedPosition.SINGLE -> RoundedCornerShape(outer)
        SegmentedPosition.FIRST -> RoundedCornerShape(topStart = outer, topEnd = outer, bottomStart = inner, bottomEnd = inner)
        SegmentedPosition.MIDDLE -> RoundedCornerShape(inner)
        SegmentedPosition.LAST -> RoundedCornerShape(topStart = inner, topEnd = inner, bottomStart = outer, bottomEnd = outer)
    }
}

@Composable
fun ExpressiveSegmentedColumn(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val style = LocalSurfaceStyle.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(style.groupItemSpacing),
        content = content,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveSegmentedItem(
    position: SegmentedPosition,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 15.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val style = LocalSurfaceStyle.current
    val shape = segmentedItemShape(position)
    val border = if (style.subtleOutlineAlpha > 0f) {
        BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = style.subtleOutlineAlpha))
    } else {
        null
    }

    if (onClick != null) {
        val haptics = rememberAppHaptics()
        val interactionSource = remember { MutableInteractionSource() }
        val isPressed by interactionSource.collectIsPressedAsState()
        val pressScale by animateFloatAsState(
            targetValue = if (isPressed) 0.985f else 1f,
            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
            label = "segScale",
        )
        Card(
            onClick = {
                haptics.click()
                onClick()
            },
            interactionSource = interactionSource,
            modifier = modifier
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = pressScale
                    scaleY = pressScale
                },
            shape = shape,
            colors = CardDefaults.cardColors(containerColor = containerColor),
            border = border,
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(contentPadding), content = content)
        }
    } else {
        Card(
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            colors = CardDefaults.cardColors(containerColor = containerColor),
            border = border,
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(contentPadding), content = content)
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
    expandedRatio: Float = 0f,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
) {
    if (items.isEmpty()) return
    val haptics = rememberAppHaptics()
    val morphShapes = ButtonDefaults.shapes()

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEach { item ->
            val itemModifier = Modifier
                .weight(item.weight)
                .height(height)
            val onPress: () -> Unit = {
                if (item.isDestructive) haptics.reset() else haptics.click()
                item.onClick()
            }
            when (item.style) {
                ExpressiveButtonStyle.FILLED -> Button(
                    onClick = onPress,
                    shapes = morphShapes,
                    enabled = item.enabled,
                    contentPadding = contentPadding,
                    modifier = itemModifier,
                ) {
                    Text(item.label, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                ExpressiveButtonStyle.TONAL -> FilledTonalButton(
                    onClick = onPress,
                    shapes = morphShapes,
                    enabled = item.enabled,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ),
                    contentPadding = contentPadding,
                    modifier = itemModifier,
                ) {
                    Text(item.label, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                ExpressiveButtonStyle.OUTLINED -> OutlinedButton(
                    onClick = onPress,
                    shapes = morphShapes,
                    enabled = item.enabled,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    contentPadding = contentPadding,
                    modifier = itemModifier,
                ) {
                    Text(item.label, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                ExpressiveButtonStyle.OUTLINED_ERROR -> OutlinedButton(
                    onClick = onPress,
                    shapes = morphShapes,
                    enabled = item.enabled,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = if (item.enabled) 0.55f else 0.25f)),
                    contentPadding = contentPadding,
                    modifier = itemModifier,
                ) {
                    Text(item.label, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/**
 * Material 3 Expressive Connected Toggle Group with spring-animated color transitions and
 * shape morphing (unselected connected segments have subtle inner corners, selected morphs into full pill).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveConnectedToggleGroup(
    options: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 42.dp,
    fillWidth: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
) {
    if (options.isEmpty()) return
    val haptics = rememberAppHaptics()

    Row(
        modifier = if (fillWidth) modifier.fillMaxWidth() else modifier,
        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEachIndexed { index, label ->
            val isSelected = index == selectedIndex
            val isFirst = index == 0
            val isLast = index == options.lastIndex

            val bg by animateColorAsState(
                targetValue = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                label = "toggleBg",
            )
            val fg by animateColorAsState(
                targetValue = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                label = "toggleFg",
            )

            val fullCorner = (height / 2f).coerceAtLeast(20.dp)
            val innerCorner by animateDpAsState(
                targetValue = if (isSelected) fullCorner else 8.dp,
                animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                label = "toggleInnerCorner",
            )
            val startCorner = if (isFirst || isSelected) fullCorner else innerCorner
            val endCorner = if (isLast || isSelected) fullCorner else innerCorner
            val segShape = RoundedCornerShape(
                topStart = startCorner,
                bottomStart = startCorner,
                topEnd = endCorner,
                bottomEnd = endCorner,
            )

            Box(
                modifier = (if (fillWidth) Modifier.weight(1f) else Modifier)
                    .height(height)
                    .clip(segShape)
                    .background(bg)
                    .clickable(role = Role.RadioButton) {
                        if (!isSelected) {
                            haptics.click()
                            onSelected(index)
                        }
                    }
                    .padding(contentPadding),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = fg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveWavyLinearProgress(
    progress: () -> Float,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
) {
    LinearWavyProgressIndicator(
        progress = progress,
        modifier = modifier,
        color = color,
        trackColor = trackColor,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveWavyCircularProgress(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
) {
    CircularWavyProgressIndicator(
        modifier = modifier,
        color = color,
        trackColor = trackColor,
    )
}

/**
 * MD3 Expressive tonal surface card (borderless by default per Material 3 Expressive surface
 * hierarchy; adapts corner radius & optional hairline elevation to the active theme style).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BentoCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    borderColor: Color? = null,
    backgroundBrush: Brush? = null,
    cornerRadius: Dp? = null,
    contentPadding: PaddingValues = PaddingValues(18.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val style = LocalSurfaceStyle.current
    val resolvedRadius = cornerRadius ?: style.cardCornerRadius
    val shape = RoundedCornerShape(resolvedRadius)
    val effectiveBorder: BorderStroke? = when {
        borderColor != null -> BorderStroke(1.dp, borderColor)
        style.subtleOutlineAlpha > 0f -> BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = style.subtleOutlineAlpha))
        else -> null
    }
    val innerModifier = if (backgroundBrush != null) {
        Modifier.fillMaxWidth().background(backgroundBrush).padding(contentPadding)
    } else {
        Modifier.fillMaxWidth().padding(contentPadding)
    }
    val effectiveBg = if (backgroundBrush != null) Color.Transparent else containerColor

    if (onClick != null) {
        val haptics = rememberAppHaptics()
        val interactionSource = remember { MutableInteractionSource() }
        val isPressed by interactionSource.collectIsPressedAsState()
        val pressScale by animateFloatAsState(
            targetValue = if (isPressed) 0.985f else 1f,
            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
            label = "cardScale",
        )
        Card(
            onClick = {
                haptics.click()
                onClick()
            },
            interactionSource = interactionSource,
            modifier = modifier.graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            },
            shape = shape,
            colors = CardDefaults.cardColors(containerColor = effectiveBg),
            border = effectiveBorder,
        ) {
            Column(modifier = innerModifier, content = content)
        }
    } else {
        Card(
            modifier = modifier,
            shape = shape,
            colors = CardDefaults.cardColors(containerColor = effectiveBg),
            border = effectiveBorder,
        ) {
            Column(modifier = innerModifier, content = content)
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
        modifier = modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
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
