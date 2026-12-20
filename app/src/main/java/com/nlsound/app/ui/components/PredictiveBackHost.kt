package com.nlsound.app.ui.components

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.nlsound.app.ui.state.PredictiveBackStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

@Immutable
data class PredictiveBackConfig(
    val style: PredictiveBackStyle = PredictiveBackStyle.COLOR_OS,
    val scrimEnabled: Boolean = true,
)

val LocalPredictiveBackConfig = staticCompositionLocalOf { PredictiveBackConfig() }

internal data class MaterialBackReveal(
    val eased: Float,
    val commit: Float,
    val reveal: Float,
)

/** Material 3 predictive-back reveal curve shared by main tabs and drill-down hosts. */
internal fun materialBackReveal(progress: Float, commitProgress: Float): MaterialBackReveal {
    val normalizedProgress = progress.coerceIn(0f, 1f)
    val eased = 1f - (1f - normalizedProgress) * (1f - normalizedProgress)
    val commit = commitProgress.coerceIn(0f, 1f)
    return MaterialBackReveal(
        eased = eased,
        commit = commit,
        reveal = (eased + (1f - eased) * commit).coerceIn(0f, 1f),
    )
}

/**
 * Reusable predictive-back drill-down host supporting both ColorOS slide-back and
 * Material 3 expressive shrink-and-reveal styles, plus animated programmatic transitions.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> PredictiveBackDrillHost(
    current: T,
    canGoBack: Boolean,
    backTarget: T,
    onBackCommit: () -> Unit,
    isForward: (from: T, to: T) -> Boolean,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit,
) {
    val config = LocalPredictiveBackConfig.current
    val animationsEnabled = rememberSystemAnimationsEnabled()
    val haptics = rememberAppHaptics()
    val motion = MaterialTheme.motionScheme
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val scrimBaseAlpha = if (config.scrimEnabled) (if (dark) 0.32f else 0.16f) else 0f
    val effectsSpec = motion.fastEffectsSpec<Float>()
    val spatialSpec = motion.defaultSpatialSpec<Float>()

    var isGestureActive by remember { mutableStateOf(false) }
    var gestureSource by remember { mutableStateOf(current) }
    var gestureTarget by remember { mutableStateOf(backTarget) }
    var swipeEdge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }
    var touchDeltaY by remember { mutableFloatStateOf(0f) }
    var startX by remember { mutableFloatStateOf(0f) }
    var startY by remember { mutableFloatStateOf(0f) }
    var useTouchX by remember { mutableStateOf(false) }
    var hostWidthPx by remember { mutableIntStateOf(0) }
    val gestureProgress = remember { Animatable(0f) }
    val backCommitProgress = remember { Animatable(0f) }
    var skipNextProgrammatic by remember { mutableStateOf(false) }
    var gestureGeneration by remember { mutableIntStateOf(0) }
    var gestureJob by remember { mutableStateOf<Job?>(null) }
    var backDragJob by remember { mutableStateOf<Job?>(null) }
    var lastBackTarget by remember { mutableFloatStateOf(-1f) }

    var displayed by remember { mutableStateOf(current) }
    var outgoing by remember { mutableStateOf<T?>(null) }
    var hasOutgoing by remember { mutableStateOf(false) }
    var programmaticForward by remember { mutableStateOf(true) }
    val programmaticProgress = remember { Animatable(1f) }

    LaunchedEffect(current) {
        if (current == displayed) return@LaunchedEffect
        if (skipNextProgrammatic || !animationsEnabled) {
            skipNextProgrammatic = false
            displayed = current
            hasOutgoing = false
            outgoing = null
            programmaticProgress.snapTo(1f)
            return@LaunchedEffect
        }
        programmaticForward = isForward(displayed, current)
        outgoing = displayed
        hasOutgoing = true
        displayed = current
        programmaticProgress.snapTo(0f)
        programmaticProgress.animateTo(1f, animationSpec = spatialSpec)
        hasOutgoing = false
        outgoing = null
    }

    fun beginSystemBack(edge: Int): Boolean {
        if (isGestureActive) return false
        gestureJob?.cancel()
        gestureJob = null
        backDragJob?.cancel()
        backDragJob = null
        gestureGeneration += 1
        lastBackTarget = -1f
        gestureSource = current
        gestureTarget = backTarget
        swipeEdge = edge
        touchDeltaY = 0f
        hasOutgoing = false
        outgoing = null
        isGestureActive = true
        return true
    }

    fun animateSystemBackProgress(target: Float) {
        if (!isGestureActive) return
        val clamped = target.coerceIn(0f, 1f)
        if (lastBackTarget >= 0f && abs(clamped - lastBackTarget) < 0.0005f) return
        lastBackTarget = clamped
        val dragStiffness = if (config.style == PredictiveBackStyle.COLOR_OS) 5000f else 1500f
        backDragJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            gestureProgress.animateTo(
                targetValue = clamped,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = dragStiffness,
                    visibilityThreshold = 0.0005f,
                ),
            )
        }
    }

    fun finishGesture(commit: Boolean, progressVelocity: Float = 0f) {
        if (!isGestureActive) return
        backDragJob?.cancel()
        backDragJob = null
        lastBackTarget = -1f
        val generation = gestureGeneration
        val isMaterial3 = config.style == PredictiveBackStyle.MATERIAL_3
        gestureJob?.cancel()
        gestureJob = scope.launch {
            try {
                if (commit) {
                    haptics.click()
                    if (isMaterial3) {
                        backCommitProgress.animateTo(1f, animationSpec = effectsSpec)
                    } else {
                        val width = hostWidthPx.coerceAtLeast(1).toFloat()
                        val minVelocity = 120f / width
                        val maxVelocity = 10000f / width
                        gestureProgress.animateTo(
                            targetValue = 1f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = 400f,
                                visibilityThreshold = 0.0005f,
                            ),
                            initialVelocity = maxOf(progressVelocity, minVelocity).coerceAtMost(maxVelocity),
                        )
                    }
                    if (generation == gestureGeneration) {
                        skipNextProgrammatic = true
                        displayed = gestureTarget
                        isGestureActive = false
                        gestureProgress.snapTo(0f)
                        backCommitProgress.snapTo(0f)
                        touchDeltaY = 0f
                        onBackCommit()
                    }
                } else {
                    if (isMaterial3) {
                        backCommitProgress.snapTo(0f)
                        gestureProgress.animateTo(
                            targetValue = 0f,
                            animationSpec = effectsSpec,
                            initialVelocity = progressVelocity.coerceIn(-8f, 0f),
                        )
                    } else {
                        val width = hostWidthPx.coerceAtLeast(1).toFloat()
                        gestureProgress.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = 450f,
                                visibilityThreshold = 0.0005f,
                            ),
                            initialVelocity = progressVelocity.coerceIn(-10000f / width, 0f),
                        )
                    }
                    if (generation == gestureGeneration) {
                        isGestureActive = false
                        gestureProgress.snapTo(0f)
                        backCommitProgress.snapTo(0f)
                        touchDeltaY = 0f
                    }
                }
            } catch (cancelled: CancellationException) {
                if (generation == gestureGeneration) {
                    gestureJob = null
                    isGestureActive = false
                    touchDeltaY = 0f
                    scope.launch(start = CoroutineStart.UNDISPATCHED) {
                        gestureProgress.snapTo(0f)
                        backCommitProgress.snapTo(0f)
                    }
                }
                throw cancelled
            } finally {
                if (generation == gestureGeneration) {
                    gestureJob = null
                    if (!isGestureActive) {
                        touchDeltaY = 0f
                        scope.launch(start = CoroutineStart.UNDISPATCHED) {
                            backCommitProgress.snapTo(0f)
                        }
                    }
                }
            }
        }
    }

    PredictiveBackHandler(enabled = canGoBack) { progressFlow ->
        var started = false
        var hasFirstTouch = false
        var firstX = 0f
        var firstY = 0f
        var firstUseTouchX = false
        try {
            progressFlow.collect { backEvent ->
                if (!animationsEnabled) return@collect
                if (!hasFirstTouch) {
                    firstX = backEvent.touchX
                    firstY = backEvent.touchY
                    firstUseTouchX = backEvent.touchX > 0f || backEvent.touchY > 0f
                    hasFirstTouch = true
                }
                if (!started) {
                    if (!beginSystemBack(backEvent.swipeEdge)) return@collect
                    startX = firstX
                    startY = firstY
                    useTouchX = firstUseTouchX
                    started = true
                }
                touchDeltaY = backEvent.touchY - startY
                if (config.style == PredictiveBackStyle.MATERIAL_3) {
                    animateSystemBackProgress(backEvent.progress)
                } else {
                    val dx = if (swipeEdge == BackEventCompat.EDGE_LEFT) {
                        backEvent.touchX - startX
                    } else {
                        startX - backEvent.touchX
                    }
                    if (useTouchX && hostWidthPx > 0) {
                        animateSystemBackProgress((dx / hostWidthPx.toFloat()).coerceIn(0f, 1f))
                    } else {
                        animateSystemBackProgress(backEvent.progress)
                    }
                }
            }
            if (started) {
                finishGesture(commit = true, progressVelocity = gestureProgress.velocity)
            } else {
                if (isGestureActive) {
                    gestureGeneration += 1
                    gestureJob?.cancel()
                    gestureJob = null
                    backDragJob?.cancel()
                    backDragJob = null
                    isGestureActive = false
                    scope.launch(start = CoroutineStart.UNDISPATCHED) {
                        gestureProgress.snapTo(0f)
                        backCommitProgress.snapTo(0f)
                    }
                }
                haptics.click()
                onBackCommit()
            }
        } catch (cancelled: CancellationException) {
            if (started) finishGesture(commit = false, progressVelocity = gestureProgress.velocity)
            throw cancelled
        }
    }

    val isMaterial3 = config.style == PredictiveBackStyle.MATERIAL_3
    BoxWithConstraints(
        modifier = modifier
            .clipToBounds()
            .onSizeChanged { hostWidthPx = it.width },
    ) {
        val widthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val heightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)

        if (isGestureActive) {
            key(gestureTarget) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(0f)
                        .graphicsLayer {
                            val progress = gestureProgress.value.coerceIn(0f, 1f)
                            if (isMaterial3) {
                                val reveal = materialBackReveal(progress, backCommitProgress.value).reveal
                                val s = 0.95f + 0.05f * reveal
                                scaleX = s
                                scaleY = s
                            } else {
                                translationX = -0.25f * widthPx * (1f - progress)
                            }
                        }
                        .background(MaterialTheme.colorScheme.background),
                ) {
                    content(gestureTarget)
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(0.5f)
                    .graphicsLayer {
                        val progress = gestureProgress.value.coerceIn(0f, 1f)
                        val r = if (isMaterial3) materialBackReveal(progress, backCommitProgress.value).reveal else progress
                        alpha = scrimBaseAlpha * (1f - r)
                    }
                    .background(MaterialTheme.colorScheme.scrim),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .width(24.dp)
                    .fillMaxHeight()
                    .zIndex(0.6f)
                    .graphicsLayer {
                        val p = if (!isMaterial3) gestureProgress.value.coerceIn(0f, 1f) else 1f
                        translationX = p * widthPx - 24.dp.toPx()
                        alpha = if (!isMaterial3) 0.18f * (1f - p) else 0f
                    }
                    .background(Brush.horizontalGradient(listOf(Color.Transparent, MaterialTheme.colorScheme.scrim))),
            )
            key(gestureSource) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(1f)
                        .graphicsLayer {
                            val progress = gestureProgress.value.coerceIn(0f, 1f)
                            if (isMaterial3) {
                                val reveal = materialBackReveal(progress, backCommitProgress.value)
                                val eased = reveal.eased
                                val commit = reveal.commit
                                val swipeDir = if (swipeEdge == BackEventCompat.EDGE_LEFT) 1f else -1f
                                val maxShiftY = minOf(
                                    with(density) { 28.dp.toPx() },
                                    (heightPx * 0.05f - with(density) { 8.dp.toPx() }).coerceAtLeast(0f),
                                )
                                val normalizedY = (touchDeltaY / with(density) { 180.dp.toPx() }).coerceIn(-1f, 1f)
                                val finalScale = (1f - 0.10f * eased) - 0.08f * commit
                                scaleX = finalScale
                                scaleY = finalScale
                                translationX = swipeDir * with(density) { 16.dp.toPx() } * eased
                                translationY = normalizedY * maxShiftY * eased
                                alpha = (1f - commit * 1.15f).coerceIn(0f, 1f)
                                shape = RoundedCornerShape((28.dp * maxOf(eased, commit)).toPx())
                                clip = eased > 0f || commit > 0f
                            } else {
                                translationX = progress * widthPx
                                shape = RectangleShape
                                clip = false
                            }
                        }
                        .background(MaterialTheme.colorScheme.background),
                ) {
                    content(gestureSource)
                }
            }
        } else if (hasOutgoing && outgoing != null) {
            val slidePx = with(density) { 40.dp.toPx() }
            val outItem = outgoing
            key(outItem) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(if (programmaticForward) 0f else 1f)
                        .graphicsLayer {
                            val p = programmaticProgress.value.coerceIn(0f, 1f)
                            alpha = (1f - p * 1.3f).coerceIn(0f, 1f)
                            translationX = if (programmaticForward) -slidePx * 0.4f * p else slidePx * p
                        }
                        .focusProperties { canFocus = false }
                        .clearAndSetSemantics {}
                        .background(MaterialTheme.colorScheme.background),
                ) {
                    @Suppress("UNCHECKED_CAST")
                    content(outItem as T)
                }
            }
            key(displayed) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(if (programmaticForward) 1f else 0f)
                        .graphicsLayer {
                            val p = programmaticProgress.value.coerceIn(0f, 1f)
                            alpha = (p * 1.3f).coerceIn(0f, 1f)
                            translationX = if (programmaticForward) slidePx * (1f - p) else -slidePx * 0.4f * (1f - p)
                        }
                        .background(MaterialTheme.colorScheme.background),
                ) {
                    content(displayed)
                }
            }
        } else {
            key(displayed) {
                Box(modifier = Modifier.fillMaxSize()) {
                    content(displayed)
                }
            }
        }
    }
}
