package com.nlsound.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.nlsound.app.ui.theme.tabularMono
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Draggable Material 3 Expressive vertical scrollbar for long [LazyColumn] lists.
 *
 * Appears automatically while scrolling or dragging and fades out after idle.
 * While dragging, shows a compact position indicator pill (`index / total`).
 */
@Composable
fun ExpressiveLazyColumnScrollbar(
    listState: LazyListState,
    totalCount: Int,
    modifier: Modifier = Modifier,
    bottomPadding: Dp = 16.dp,
    topPadding: Dp = 8.dp,
) {
    val metrics by remember(totalCount) {
        derivedStateOf {
            val visibleCount = listState.layoutInfo.visibleItemsInfo.size
            val canScroll = totalCount > visibleCount && visibleCount > 0
            canScroll to visibleCount
        }
    }
    val scrollFractionState = remember(totalCount) {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val visibleCount = layoutInfo.visibleItemsInfo.size
            val denom = (totalCount - visibleCount).coerceAtLeast(1)
            val firstIdx = listState.firstVisibleItemIndex
            val firstItemSize = layoutInfo.visibleItemsInfo.firstOrNull()?.size?.coerceAtLeast(1) ?: 1
            val subOffset = (listState.firstVisibleItemScrollOffset.toFloat() / firstItemSize.toFloat()).coerceIn(0f, 1f)
            ((firstIdx + subOffset) / denom.toFloat()).coerceIn(0f, 1f)
        }
    }

    val canScroll = metrics.first
    val visibleCount = metrics.second
    if (!canScroll) return

    val cs = MaterialTheme.colorScheme
    val haptics = rememberAppHaptics()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    var isDragging by remember { mutableStateOf(false) }
    var isVisible by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var lastTargetIndex by remember { mutableIntStateOf(-1) }

    LaunchedEffect(listState.isScrollInProgress, isDragging) {
        if (listState.isScrollInProgress || isDragging) {
            isVisible = true
        } else {
            delay(1200L)
            isVisible = false
        }
    }

    val alphaState = animateFloatAsState(
        targetValue = if (isVisible || isDragging) 1f else 0f,
        animationSpec = tween(durationMillis = 220),
        label = "scrollbarAlpha",
    )
    val thumbWidth by animateDpAsState(
        targetValue = if (isDragging) 8.dp else 4.dp,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMedium),
        label = "scrollbarThumbWidth",
    )
    var trackHeightIntPx by remember { mutableIntStateOf(0) }

    Box(
        modifier = modifier
            .fillMaxHeight()
            .padding(top = topPadding, bottom = bottomPadding)
            .onSizeChanged { trackHeightIntPx = it.height },
    ) {
        val trackHeightPx = trackHeightIntPx.toFloat().coerceAtLeast(1f)
        val minThumbPx = with(density) { 40.dp.toPx() }
        val maxThumbPx = (trackHeightPx * 0.45f).coerceAtLeast(minThumbPx)
        val thumbHeightPx = ((visibleCount.toFloat() / totalCount.toFloat()) * trackHeightPx)
            .coerceIn(minThumbPx, maxThumbPx)
        val thumbHeightDp = with(density) { thumbHeightPx.toDp() }
        val scrollablePx = (trackHeightPx - thumbHeightPx).coerceAtLeast(1f)
        val latestTotalCount by rememberUpdatedState(totalCount)
        val latestThumbHeightPx by rememberUpdatedState(thumbHeightPx)
        val latestScrollablePx by rememberUpdatedState(scrollablePx)

        // Interactive drag zone along the right edge
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .width(28.dp)
                .fillMaxHeight()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        try {
                            val total = latestTotalCount
                            val thumbH = latestThumbHeightPx
                            val scrollSpan = latestScrollablePx
                            val startFrac = ((down.position.y - thumbH / 2f) / scrollSpan).coerceIn(0f, 1f)
                            isDragging = true
                            isVisible = true
                            dragFraction = startFrac
                            val startIdx = (startFrac * (total - 1)).roundToInt().coerceIn(0, (total - 1).coerceAtLeast(0))
                            lastTargetIndex = startIdx
                            haptics.tick()
                            scope.launch { listState.scrollToItem(startIdx) }

                            drag(down.id) { change ->
                                change.consume()
                                val nextFrac = ((change.position.y - latestThumbHeightPx / 2f) / latestScrollablePx).coerceIn(0f, 1f)
                                dragFraction = nextFrac
                                val curTotal = latestTotalCount
                                val targetIdx = (nextFrac * (curTotal - 1)).roundToInt().coerceIn(0, (curTotal - 1).coerceAtLeast(0))
                                if (targetIdx != lastTargetIndex) {
                                    lastTargetIndex = targetIdx
                                    scope.launch { listState.scrollToItem(targetIdx) }
                                }
                            }
                        } finally {
                            isDragging = false
                            lastTargetIndex = -1
                        }
                    }
                },
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 4.dp)
                    .offset {
                        val frac = if (isDragging) dragFraction else scrollFractionState.value
                        IntOffset(0, (frac * scrollablePx).coerceIn(0f, scrollablePx).roundToInt())
                    }
                    .width(thumbWidth)
                    .height(thumbHeightDp)
                    .graphicsLayer { alpha = alphaState.value }
                    .clip(RoundedCornerShape(50))
                    .background(if (isDragging) cs.primary else cs.onSurfaceVariant.copy(alpha = 0.55f)),
            )
        }

        // Compact position pill while dragging
        AnimatedVisibility(
            visible = isDragging,
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(180)),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = 34.dp)
                .offset { IntOffset(0, (dragFraction * scrollablePx).coerceIn(0f, scrollablePx).roundToInt()) },
        ) {
            val activeIndex = (dragFraction * (totalCount - 1)).roundToInt().coerceIn(0, (totalCount - 1).coerceAtLeast(0))
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = cs.primaryContainer,
                tonalElevation = 3.dp,
            ) {
                Text(
                    text = "${activeIndex + 1} / $totalCount",
                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                    color = cs.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}
