package com.nlsound.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import kotlinx.coroutines.launch
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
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
 * Material 3 Expressive Floating Pill Toolbar supporting top-level destinations:
 * Inactive items show crisp icons, while the active item smoothly spring-expands into
 * a tonal pill revealing `Icon + Full Label`.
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
                shadowElevation = 6.dp,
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
                        val interactionSource = remember(item.id) { MutableInteractionSource() }
                        val pressed by interactionSource.collectIsPressedAsState()
                        val pressScale by animateFloatAsState(
                            targetValue = if (pressed) 0.93f else 1f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessHigh,
                            ),
                            label = "navPress",
                        )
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
                                .graphicsLayer {
                                    scaleX = pressScale
                                    scaleY = pressScale
                                }
                                .animateContentSize(animationSpec = MaterialTheme.motionScheme.fastSpatialSpec())
                                .clip(RoundedCornerShape(itemCorner))
                                .background(bgColor)
                                .clickable(
                                    interactionSource = interactionSource,
                                    indication = null,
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
                                    AnimatedNavTabIcon(
                                        tabId = item.id,
                                        icon = item.icon,
                                        contentDescription = item.label,
                                        tint = fgColor,
                                        selected = selected,
                                        size = 21.dp,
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
                BadgedBox(
                    badge = {
                        Badge(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ) {
                            Text(contextualFabCount.toString())
                        }
                    },
                    modifier = Modifier.padding(top = 8.dp, bottom = 8.dp),
                ) {
                    FloatingActionButton(
                        onClick = {
                            haptics.click()
                            onContextualFabClick()
                        },
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ) {
                        Icon(
                            imageVector = AppIcons.Check,
                            contentDescription = contextualFabContentDescription,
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
                        AnimatedNavTabIcon(
                            tabId = item.id,
                            icon = item.icon,
                            contentDescription = item.label,
                            tint = LocalContentColor.current,
                            selected = selected,
                            size = 22.dp,
                        )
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
 * Expressive per-tab icon micro-interaction triggered on selection changes across
 * Material 3 floating toolbar, MIUIX pill dockbar, and NavigationRail.
 * Reads all animation values strictly inside `graphicsLayer` for zero recompositions per frame.
 */
@Composable
private fun AnimatedNavTabIcon(
    tabId: String,
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    selected: Boolean,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val animationsEnabled = rememberSystemAnimationsEnabled()
    val density = LocalDensity.current
    val scaleXAnim = remember(tabId) { Animatable(1f) }
    val scaleYAnim = remember(tabId) { Animatable(1f) }
    val rotationAnim = remember(tabId) { Animatable(0f) }
    val offsetYAnim = remember(tabId) { Animatable(0f) }
    var wasSelected by remember(tabId) { mutableStateOf(selected) }

    LaunchedEffect(selected, animationsEnabled) {
        if (!animationsEnabled) {
            scaleXAnim.snapTo(1f)
            scaleYAnim.snapTo(1f)
            rotationAnim.snapTo(0f)
            offsetYAnim.snapTo(0f)
            wasSelected = selected
            return@LaunchedEffect
        }
        val becameSelected = selected && !wasSelected
        wasSelected = selected

        if (becameSelected) {
            val bouncy = spring<Float>(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMedium,
            )
            val snappy = spring<Float>(
                dampingRatio = 0.55f,
                stiffness = Spring.StiffnessMediumLow,
            )
            val liftPx = with(density) { 3.dp.toPx() }
            when (tabId) {
                "overview" -> {
                    scaleXAnim.snapTo(0.84f)
                    scaleYAnim.snapTo(0.84f)
                    rotationAnim.snapTo(-14f)
                    launch { scaleXAnim.animateTo(1f, bouncy) }
                    launch { scaleYAnim.animateTo(1f, bouncy) }
                    launch { rotationAnim.animateTo(0f, snappy) }
                }

                "sound" -> {
                    // Equalizer sliders snapping into groove
                    scaleXAnim.snapTo(1.14f)
                    scaleYAnim.snapTo(0.80f)
                    offsetYAnim.snapTo(-liftPx)
                    launch { scaleXAnim.animateTo(1f, bouncy) }
                    launch { scaleYAnim.animateTo(1f, bouncy) }
                    launch { offsetYAnim.animateTo(0f, bouncy) }
                }

                "dolby" -> {
                    // Wide surround soundstage bloom
                    scaleXAnim.snapTo(0.78f)
                    scaleYAnim.snapTo(0.88f)
                    launch { scaleXAnim.animateTo(1f, snappy) }
                    launch { scaleYAnim.animateTo(1f, bouncy) }
                }

                "diagnostics" -> {
                    // Live ECG double-pulse beat
                    launch {
                        scaleXAnim.animateTo(1.22f, tween(90))
                        scaleXAnim.animateTo(0.95f, tween(80))
                        scaleXAnim.animateTo(1.12f, tween(85))
                        scaleXAnim.animateTo(1f, bouncy)
                    }
                    launch {
                        scaleYAnim.animateTo(1.22f, tween(90))
                        scaleYAnim.animateTo(0.95f, tween(80))
                        scaleYAnim.animateTo(1.12f, tween(85))
                        scaleYAnim.animateTo(1f, bouncy)
                    }
                    launch {
                        offsetYAnim.animateTo(-liftPx * 0.85f, tween(90))
                        offsetYAnim.animateTo(0f, bouncy)
                    }
                }

                "recovery" -> {
                    // Shield drop-and-lock settle
                    scaleXAnim.snapTo(0.86f)
                    scaleYAnim.snapTo(0.86f)
                    offsetYAnim.snapTo(-liftPx * 1.25f)
                    rotationAnim.snapTo(-9f)
                    launch { scaleXAnim.animateTo(1f, bouncy) }
                    launch { scaleYAnim.animateTo(1f, bouncy) }
                    launch { offsetYAnim.animateTo(0f, snappy) }
                    launch { rotationAnim.animateTo(0f, snappy) }
                }

                "settings" -> {
                    // Mechanical gear cog 60-degree spin
                    rotationAnim.snapTo(0f)
                    scaleXAnim.snapTo(0.90f)
                    scaleYAnim.snapTo(0.90f)
                    launch { rotationAnim.animateTo(60f, snappy) }
                    launch { scaleXAnim.animateTo(1f, bouncy) }
                    launch { scaleYAnim.animateTo(1f, bouncy) }
                }

                else -> {
                    scaleXAnim.snapTo(0.86f)
                    scaleYAnim.snapTo(0.86f)
                    launch { scaleXAnim.animateTo(1f, bouncy) }
                    launch { scaleYAnim.animateTo(1f, bouncy) }
                }
            }
        } else if (!selected) {
            val settle = spring<Float>(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMedium,
            )
            launch { scaleXAnim.animateTo(1f, settle) }
            launch { scaleYAnim.animateTo(1f, settle) }
            launch { offsetYAnim.animateTo(0f, settle) }
            launch { rotationAnim.animateTo(0f, settle) }
        }
    }

    Icon(
        imageVector = icon,
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = scaleXAnim.value
                scaleY = scaleYAnim.value
                rotationZ = rotationAnim.value
                translationY = offsetYAnim.value
            },
    )
}

/**
 * Authored Material 3 Expressive brand monogram container shape (`Cookie9Sided`),
 * reserved exclusively for the NL brand mark on Splash, RootGate, and About screens.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun expressiveBrandMonogramShape(): Shape = MaterialShapes.Cookie9Sided.toShape()

/**
 * Clean Material 3 tonal icon container (uniform circular shape — avoids decorative polygon soup).
 */
@Composable
fun TonalIconContainer(
    icon: ImageVector,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    size: Dp = 40.dp,
    iconSize: Dp = 20.dp,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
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

@Composable
fun ExpressiveSegmentedItem(
    position: SegmentedPosition,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val style = LocalSurfaceStyle.current
    val shape = segmentedItemShape(position)
    val border = if (style.subtleOutlineAlpha > 0f) {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = style.subtleOutlineAlpha))
    } else {
        null
    }

    if (onClick != null) {
        val haptics = rememberAppHaptics()
        Card(
            onClick = {
                haptics.click()
                onClick()
            },
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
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
    height: Dp = 44.dp,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
) {
    if (items.isEmpty()) return
    val haptics = rememberAppHaptics()
    val morphShapes = ButtonDefaults.shapes()

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEach { item ->
            val itemModifier = Modifier
                .weight(item.weight)
                .fillMaxHeight()
                .heightIn(min = height.coerceAtLeast(40.dp))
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
                    Text(
                        text = item.label,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                ExpressiveButtonStyle.TONAL -> FilledTonalButton(
                    onClick = onPress,
                    shapes = morphShapes,
                    enabled = item.enabled,
                    contentPadding = contentPadding,
                    modifier = itemModifier,
                ) {
                    Text(
                        text = item.label,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                ExpressiveButtonStyle.OUTLINED -> OutlinedButton(
                    onClick = onPress,
                    shapes = morphShapes,
                    enabled = item.enabled,
                    border = BorderStroke(
                        1.dp,
                        if (item.enabled) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.outlineVariant,
                    ),
                    contentPadding = contentPadding,
                    modifier = itemModifier,
                ) {
                    Text(
                        text = item.label,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                ExpressiveButtonStyle.OUTLINED_ERROR -> OutlinedButton(
                    onClick = onPress,
                    shapes = morphShapes,
                    enabled = item.enabled,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    border = BorderStroke(
                        1.dp,
                        if (item.enabled) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant,
                    ),
                    contentPadding = contentPadding,
                    modifier = itemModifier,
                ) {
                    Text(
                        text = item.label,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private fun estimateSegmentWeight(label: String): Float {
    var units = 0f
    for (ch in label) {
        units += if (ch.code >= 0x2E80) 1.8f else 1f
    }
    return units.coerceIn(3f, 14f) + 4f
}

/**
 * Material 3 Expressive Connected Toggle Button Group using native Material `Surface(selected, onClick)`
 * with authentic ripple feedback, uniform single-line segment height, and connected corner-shape morphing.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveConnectedToggleGroup(
    options: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 40.dp,
    fillWidth: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
    enabled: Boolean = true,
) {
    if (options.isEmpty()) return
    val haptics = rememberAppHaptics()
    val animationsEnabled = rememberSystemAnimationsEnabled()
    val segHeight = height.coerceAtLeast(40.dp)
    val useProportionalWeights = fillWidth && options.size >= 3
    val compactText = options.size >= 4 || (options.size == 3 && options.any { it.length > 10 })
    val groupModifier = (if (fillWidth) modifier.fillMaxWidth() else modifier)
        .graphicsLayer { alpha = if (enabled) 1f else 0.45f }

    Row(
        modifier = groupModifier,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEachIndexed { index, label ->
            val isSelected = index == selectedIndex
            val isFirst = index == 0
            val isLast = index == options.lastIndex

            val bg by animateColorAsState(
                targetValue = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                animationSpec = if (animationsEnabled) MaterialTheme.motionScheme.fastEffectsSpec<Color>() else snap<Color>(),
                label = "toggleBg",
            )
            val fg by animateColorAsState(
                targetValue = if (isSelected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                animationSpec = if (animationsEnabled) MaterialTheme.motionScheme.fastEffectsSpec<Color>() else snap<Color>(),
                label = "toggleFg",
            )

            val fullCorner = segHeight / 2f
            val innerCorner by animateDpAsState(
                targetValue = if (isSelected) fullCorner else 8.dp,
                animationSpec = if (animationsEnabled) MaterialTheme.motionScheme.fastSpatialSpec<Dp>() else snap<Dp>(),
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

            val segWeight = if (useProportionalWeights) estimateSegmentWeight(label) else 1f
            Surface(
                selected = isSelected,
                enabled = enabled,
                onClick = {
                    if (!isSelected) {
                        haptics.click()
                        onSelected(index)
                    }
                },
                shape = segShape,
                color = bg,
                contentColor = fg,
                modifier = (if (fillWidth) Modifier.weight(segWeight) else Modifier)
                    .height(segHeight),
            ) {
                Box(
                    modifier = Modifier.padding(contentPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = if (compactText) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = fg,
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

data class ExpressiveDropdownOption<T>(
    val value: T,
    val label: String,
    val subtitle: String? = null,
    val badge: String? = null,
)

/**
 * Material 3 Expressive tonal dropdown selector with spring-animated chevron rotation,
 * expanded tonal highlight, matched popup width, and selected checkmark row indicator.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> ExpressiveDropdownSelector(
    options: List<ExpressiveDropdownOption<T>>,
    selectedValue: T,
    onSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    monoValue: Boolean = false,
    enabled: Boolean = true,
) {
    if (options.isEmpty()) return
    val haptics = rememberAppHaptics()
    val animationsEnabled = rememberSystemAnimationsEnabled()
    val density = LocalDensity.current
    var expanded by remember { mutableStateOf(false) }
    var triggerWidthPx by remember { mutableIntStateOf(0) }

    val selectedOption = options.firstOrNull { it.value == selectedValue } ?: options.first()
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = if (animationsEnabled) MaterialTheme.motionScheme.fastSpatialSpec<Float>() else snap<Float>(),
        label = "dropdownChevron",
    )
    val triggerBg by animateColorAsState(
        targetValue = if (expanded) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        animationSpec = if (animationsEnabled) MaterialTheme.motionScheme.fastEffectsSpec<Color>() else snap<Color>(),
        label = "dropdownTriggerBg",
    )
    val triggerFg by animateColorAsState(
        targetValue = if (expanded) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
        animationSpec = if (animationsEnabled) MaterialTheme.motionScheme.fastEffectsSpec<Color>() else snap<Color>(),
        label = "dropdownTriggerFg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (expanded) MaterialTheme.colorScheme.primary else Color.Transparent,
        animationSpec = if (animationsEnabled) MaterialTheme.motionScheme.fastEffectsSpec<Color>() else snap<Color>(),
        label = "dropdownBorder",
    )

    Box(modifier = modifier.fillMaxWidth()) {
        Surface(
            onClick = {
                haptics.click()
                expanded = !expanded
            },
            enabled = enabled,
            shape = MaterialTheme.shapes.large,
            color = triggerBg,
            contentColor = triggerFg,
            border = if (expanded) BorderStroke(1.5.dp, borderColor) else null,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .onGloballyPositioned { triggerWidthPx = it.size.width }
                .graphicsLayer { alpha = if (enabled) 1f else 0.45f },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (leadingIcon != null) {
                    Icon(
                        imageVector = leadingIcon,
                        contentDescription = null,
                        tint = if (expanded) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = selectedOption.label,
                        style = if (monoValue) MaterialTheme.typography.titleSmall.tabularMono() else MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = triggerFg,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!selectedOption.subtitle.isNullOrBlank()) {
                        Text(
                            text = selectedOption.subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (expanded) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (!selectedOption.badge.isNullOrBlank()) {
                    StatusPill(
                        text = selectedOption.badge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        mono = true,
                    )
                }
                Icon(
                    imageVector = AppIcons.ChevronDown,
                    contentDescription = null,
                    tint = if (expanded) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(20.dp)
                        .rotate(chevronRotation),
                )
            }
        }

        val popupWidth = with(density) { triggerWidthPx.toDp() }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            shape = MaterialTheme.shapes.large,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shadowElevation = 6.dp,
            modifier = if (popupWidth > 0.dp) Modifier.widthIn(min = popupWidth) else Modifier,
        ) {
            options.forEach { option ->
                val isSelected = option.value == selectedValue
                Box(
                    modifier = Modifier
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                        .clip(MaterialTheme.shapes.medium)
                        .background(if (isSelected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent),
                ) {
                    DropdownMenuItem(
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text(
                                    text = option.label,
                                    style = if (monoValue) MaterialTheme.typography.bodyMedium.tabularMono() else MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (isSelected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (!option.subtitle.isNullOrBlank()) {
                                    Text(
                                        text = option.subtitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isSelected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        },
                        trailingIcon = {
                            when {
                                isSelected -> Icon(
                                    imageVector = AppIcons.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(18.dp),
                                )
                                !option.badge.isNullOrBlank() -> Text(
                                    text = option.badge,
                                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                        onClick = {
                            expanded = false
                            if (!isSelected) {
                                haptics.click()
                                onSelected(option.value)
                            }
                        },
                    )
                }
            }
        }
    }
}

/**
 * Rolling vertical counter for live state changes (e.g. active tweak counts),
 * honoring system Reduce Motion.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveRollingLabel(
    text: String,
    modifier: Modifier = Modifier,
    style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.labelMedium.tabularMono(),
    color: Color = LocalContentColor.current,
    fontWeight: FontWeight? = null,
) {
    val animationsEnabled = rememberSystemAnimationsEnabled()
    val motion = MaterialTheme.motionScheme
    AnimatedContent(
        targetState = text,
        transitionSpec = {
            if (!animationsEnabled) {
                androidx.compose.animation.EnterTransition.None togetherWith androidx.compose.animation.ExitTransition.None
            } else {
                (slideInVertically(motion.fastSpatialSpec<androidx.compose.ui.unit.IntOffset>()) { it / 2 } +
                    fadeIn(motion.fastEffectsSpec<Float>()))
                    .togetherWith(
                        slideOutVertically(motion.fastSpatialSpec<androidx.compose.ui.unit.IntOffset>()) { -it / 2 } +
                            fadeOut(motion.fastEffectsSpec<Float>()),
                    )
            }
        },
        modifier = modifier,
        label = "rollingLabel",
    ) { current ->
        Text(
            text = current,
            style = style,
            color = color,
            fontWeight = fontWeight,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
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
 * Material 3 tonal surface card — flat opaque container roles, native ripple, no press-scale or gradient wash.
 */
@Composable
fun BentoCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    borderColor: Color? = null,
    cornerRadius: Dp? = null,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val style = LocalSurfaceStyle.current
    val resolvedRadius = cornerRadius ?: style.cardCornerRadius
    val shape = RoundedCornerShape(resolvedRadius)
    val effectiveBorder: BorderStroke? = when {
        borderColor != null -> BorderStroke(1.dp, borderColor)
        style.subtleOutlineAlpha > 0f -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = style.subtleOutlineAlpha))
        else -> null
    }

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
            border = effectiveBorder,
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(contentPadding), content = content)
        }
    } else {
        Card(
            modifier = modifier,
            shape = shape,
            colors = CardDefaults.cardColors(containerColor = containerColor),
            border = effectiveBorder,
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(contentPadding), content = content)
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
    leadingIcon: ImageVector? = null,
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = containerColor,
        contentColor = color,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = color,
                    modifier = Modifier.size(14.dp),
                )
            }
            Text(
                text = text,
                style = if (mono) MaterialTheme.typography.labelSmall.tabularMono() else MaterialTheme.typography.labelSmall,
                color = color,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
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
        modifier = modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 12.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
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
        shape = MaterialTheme.shapes.medium,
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
                    line.startsWith("+") && !line.startsWith("+++") -> palette.okContainer to palette.ok
                    line.startsWith("-") && !line.startsWith("---") -> palette.errorContainer to palette.error
                    line.startsWith("@@") -> palette.infoContainer to palette.info
                    else -> Color.Transparent to MaterialTheme.colorScheme.onSurfaceVariant
                }
                Text(
                    text = line,
                    style = MaterialTheme.typography.bodySmall.tabularMono(),
                    color = fg,
                    modifier = Modifier
                        .background(bg, MaterialTheme.shapes.extraSmall)
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                )
            }
        }
    }
}

/**
 * Material 3 Expressive confirmation dialog.
 */
@Composable
fun AppAdaptiveDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    dismissLabel: String,
    onDismiss: () -> Unit,
    icon: ImageVector? = null,
    isDestructive: Boolean = false,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = icon?.let { vec ->
            {
                Icon(
                    imageVector = vec,
                    contentDescription = null,
                    tint = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
            }
        },
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = confirmLabel,
                    color = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(dismissLabel)
            }
        },
    )
}

/**
 * Material 3 Expressive modal bottom sheet with predictive back gesture support.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppAdaptiveBottomSheet(
    onDismissRequest: () -> Unit,
    title: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))
    DaxPredictiveModalSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        content()
    }
}
