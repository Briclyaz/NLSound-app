package com.nlsound.app.ui.components.expressive

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nlsound.app.ui.components.NavDestinationItem
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.components.rememberSystemAnimationsEnabled
import com.nlsound.app.ui.theme.extendedColors

/**
 * 6-tab Material Design 3 Expressive bottom navigation bar.
 *
 * Uses a tonal `primaryContainer` pill around the active destination with smooth horizontal label
 * reveal (`AnimatedVisibility`) sized to fit all 6 tabs comfortably without clipping on `360.dp` screens.
 */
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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items.forEach { item ->
                    val selected = item.id == selectedId
                    val interactionSource = remember(item.id) { MutableInteractionSource() }
                    val pressed by interactionSource.collectIsPressedAsState()
                    val pressScale by animateFloatAsState(
                        targetValue = if (pressed) 0.94f else 1f,
                        animationSpec = if (animationsEnabled) ExpressiveMotionSpecs.fastSpring<Float>() else snap<Float>(),
                        label = "bottomBarPress",
                    )
                    val bgColor by animateColorAsState(
                        targetValue = if (selected) cs.primaryContainer else Color.Transparent,
                        animationSpec = if (animationsEnabled) ExpressiveMotionSpecs.fastSpring<Color>() else snap<Color>(),
                        label = "bottomBarBg",
                    )
                    val fgColor by animateColorAsState(
                        targetValue = if (selected) cs.primary else ext.secondaryText,
                        animationSpec = if (animationsEnabled) ExpressiveMotionSpecs.fastSpring<Color>() else snap<Color>(),
                        label = "bottomBarFg",
                    )

                    Box(
                        modifier = Modifier
                            .height(42.dp)
                            .widthIn(min = 40.dp)
                            .graphicsLayer {
                                scaleX = pressScale
                                scaleY = pressScale
                            }
                            .animateContentSize(
                                animationSpec = if (animationsEnabled) ExpressiveMotionSpecs.spatialSpring<IntSize>() else snap<IntSize>(),
                            )
                            .clip(CircleShape)
                            .background(bgColor)
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null,
                                role = Role.Tab,
                                onClick = {
                                    if (!selected) {
                                        haptics.tick()
                                        onSelect(item.id)
                                    }
                                },
                            )
                            .padding(horizontal = if (selected) 12.dp else 9.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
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
                                            .background(ext.statusError),
                                    )
                                }
                            }
                            AnimatedVisibility(
                                visible = selected,
                                enter = expandHorizontally(
                                    animationSpec = if (animationsEnabled) ExpressiveMotionSpecs.spatialSpring<IntSize>() else snap<IntSize>(),
                                    expandFrom = Alignment.Start,
                                ) + fadeIn(),
                                exit = shrinkHorizontally(
                                    animationSpec = if (animationsEnabled) ExpressiveMotionSpecs.spatialSpring<IntSize>() else snap<IntSize>(),
                                    shrinkTowards = Alignment.Start,
                                ) + fadeOut(),
                            ) {
                                Text(
                                    text = item.label,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                                    fontWeight = FontWeight.SemiBold,
                                    color = cs.onPrimaryContainer,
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
    }
}
