package com.nlsound.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.withFrameNanos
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
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.NavigationEventTransitionState
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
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

private object NullDrillKey

private enum class DrillLayerRole {
    IDLE,
    GESTURE_TARGET,
    GESTURE_SOURCE,
    PROG_OUTGOING,
    PROG_INCOMING,
}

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
    val drillProgrammaticSpec = remember {
        spring<Float>(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = 460f,
            visibilityThreshold = 0.0005f,
        )
    }

    var isGestureActive by remember { mutableStateOf(false) }
    var gestureSource by remember { mutableStateOf(current) }
    var gestureTarget by remember { mutableStateOf(backTarget) }
    var swipeEdge by remember { mutableIntStateOf(NavigationEvent.EDGE_LEFT) }
    var touchDeltaY by remember { mutableFloatStateOf(0f) }
    var startX by remember { mutableFloatStateOf(0f) }
    var startY by remember { mutableFloatStateOf(0f) }
    var useTouchX by remember { mutableStateOf(false) }
    var hostWidthPx by remember { mutableIntStateOf(0) }
    var hostHeightPx by remember { mutableIntStateOf(0) }
    var navGestureStarted by remember { mutableStateOf(false) }
    val gestureProgress = remember { Animatable(0f) }
    val backCommitProgress = remember { Animatable(0f) }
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
        if (isGestureActive) {
            gestureGeneration += 1
            gestureJob?.cancel()
            gestureJob = null
            backDragJob?.cancel()
            backDragJob = null
            isGestureActive = false
            touchDeltaY = 0f
            gestureProgress.snapTo(0f)
            backCommitProgress.snapTo(0f)
        }
        if (!animationsEnabled) {
            displayed = current
            hasOutgoing = false
            outgoing = null
            programmaticProgress.snapTo(1f)
            return@LaunchedEffect
        }
        // Snap progress to 0 BEFORE swapping layer state so no frame flashes at p=1f,
        // then wait one frame while outgoing still covers the viewport so incoming finishes
        // its initial composition/layout off-screen before the transition begins.
        programmaticProgress.snapTo(0f)
        programmaticForward = isForward(displayed, current)
        outgoing = displayed
        displayed = current
        hasOutgoing = true
        withFrameNanos { }
        try {
            programmaticProgress.animateTo(1f, animationSpec = drillProgrammaticSpec)
        } finally {
            if (displayed == current) {
                hasOutgoing = false
                outgoing = null
            }
        }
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

    val navEventState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = navEventState,
        isBackEnabled = canGoBack,
        onBackCancelled = {
            if (navGestureStarted) {
                navGestureStarted = false
                finishGesture(commit = false, progressVelocity = gestureProgress.velocity)
            }
        },
        onBackCompleted = {
            if (navGestureStarted) {
                navGestureStarted = false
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
        },
    )

    val transitionState = navEventState.transitionState
    LaunchedEffect(transitionState) {
        if (transitionState is NavigationEventTransitionState.InProgress && animationsEnabled) {
            val backEvent = transitionState.latestEvent
            if (!navGestureStarted) {
                if (!beginSystemBack(backEvent.swipeEdge)) return@LaunchedEffect
                startX = backEvent.touchX
                startY = backEvent.touchY
                useTouchX = backEvent.touchX > 0f || backEvent.touchY > 0f
                navGestureStarted = true
            }
            touchDeltaY = if (useTouchX && (backEvent.touchX > 0f || backEvent.touchY > 0f)) {
                backEvent.touchY - startY
            } else {
                0f
            }
            if (config.style == PredictiveBackStyle.MATERIAL_3) {
                animateSystemBackProgress(backEvent.progress)
            } else {
                val dx = if (swipeEdge == NavigationEvent.EDGE_LEFT) {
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
    }

    val isMaterial3 = config.style == PredictiveBackStyle.MATERIAL_3
    Box(
        modifier = modifier
            .background(MaterialTheme.colorScheme.background)
            .clipToBounds()
            .onSizeChanged {
                hostWidthPx = it.width
                hostHeightPx = it.height
            },
    ) {
        val widthPx = hostWidthPx.toFloat().coerceAtLeast(1f)
        val heightPx = hostHeightPx.toFloat().coerceAtLeast(1f)
        val slidePx = with(density) { 40.dp.toPx() }

        val layers: List<Pair<T, DrillLayerRole>> = when {
            isGestureActive -> if (gestureTarget == gestureSource) {
                listOf(gestureSource to DrillLayerRole.IDLE)
            } else {
                listOf(
                    gestureTarget to DrillLayerRole.GESTURE_TARGET,
                    gestureSource to DrillLayerRole.GESTURE_SOURCE,
                )
            }
            hasOutgoing -> {
                @Suppress("UNCHECKED_CAST")
                val outItem = outgoing as T
                if (outItem == displayed) {
                    listOf(displayed to DrillLayerRole.IDLE)
                } else {
                    listOf(
                        outItem to DrillLayerRole.PROG_OUTGOING,
                        displayed to DrillLayerRole.PROG_INCOMING,
                    )
                }
            }
            else -> listOf(displayed to DrillLayerRole.IDLE)
        }

        layers.forEach { (item, role) ->
            key(item ?: NullDrillKey) {
                val layerZ = when (role) {
                    DrillLayerRole.IDLE, DrillLayerRole.GESTURE_TARGET -> 0f
                    DrillLayerRole.GESTURE_SOURCE -> 1f
                    DrillLayerRole.PROG_OUTGOING -> if (programmaticForward) 0f else 1f
                    DrillLayerRole.PROG_INCOMING -> if (programmaticForward) 1f else 0f
                }
                val disableInput = role == DrillLayerRole.PROG_OUTGOING || role == DrillLayerRole.GESTURE_TARGET
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(layerZ)
                        .graphicsLayer {
                            when (role) {
                                DrillLayerRole.IDLE -> {
                                    scaleX = 1f
                                    scaleY = 1f
                                    translationX = 0f
                                    translationY = 0f
                                    alpha = 1f
                                    shape = RectangleShape
                                    clip = false
                                }
                                DrillLayerRole.GESTURE_TARGET -> {
                                    val progress = gestureProgress.value.coerceIn(0f, 1f)
                                    if (isMaterial3) {
                                        val reveal = materialBackReveal(progress, backCommitProgress.value).reveal
                                        val s = 0.95f + 0.05f * reveal
                                        scaleX = s
                                        scaleY = s
                                    } else {
                                        scaleX = 1f
                                        scaleY = 1f
                                        translationX = -0.25f * widthPx * (1f - progress)
                                    }
                                    translationY = 0f
                                    alpha = 1f
                                    shape = RectangleShape
                                    clip = false
                                }
                                DrillLayerRole.GESTURE_SOURCE -> {
                                    val progress = gestureProgress.value.coerceIn(0f, 1f)
                                    if (isMaterial3) {
                                        val reveal = materialBackReveal(progress, backCommitProgress.value)
                                        val eased = reveal.eased
                                        val commit = reveal.commit
                                        val swipeDir = if (swipeEdge == NavigationEvent.EDGE_LEFT) 1f else -1f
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
                                        scaleX = 1f
                                        scaleY = 1f
                                        translationX = progress * widthPx
                                        translationY = 0f
                                        alpha = 1f
                                        shape = RectangleShape
                                        clip = false
                                    }
                                }
                                DrillLayerRole.PROG_OUTGOING -> {
                                    val p = programmaticProgress.value.coerceIn(0f, 1f)
                                    scaleX = 1f
                                    scaleY = 1f
                                    translationY = 0f
                                    shape = RectangleShape
                                    clip = false
                                    if (programmaticForward) {
                                        // Underlying layer stays 100% opaque (no dual offscreen FBO or white bleed).
                                        alpha = 1f
                                        translationX = if (isMaterial3) -slidePx * 0.35f * p else -0.25f * widthPx * p
                                    } else if (isMaterial3) {
                                        // Top departing layer fades out smoothly over a 100% opaque incoming layer.
                                        alpha = (1f - p * 1.15f).coerceIn(0f, 1f)
                                        translationX = slidePx * p
                                    } else {
                                        // ColorOS-style full-width slide with alpha=1f (zero offscreen alpha FBOs).
                                        alpha = 1f
                                        translationX = widthPx * p
                                    }
                                }
                                DrillLayerRole.PROG_INCOMING -> {
                                    val p = programmaticProgress.value.coerceIn(0f, 1f)
                                    scaleX = 1f
                                    scaleY = 1f
                                    translationY = 0f
                                    shape = RectangleShape
                                    clip = false
                                    if (programmaticForward) {
                                        if (isMaterial3) {
                                            alpha = (p * 1.25f).coerceIn(0f, 1f)
                                            translationX = slidePx * (1f - p)
                                        } else {
                                            alpha = 1f
                                            translationX = widthPx * (1f - p)
                                        }
                                    } else {
                                        // Underlying returning screen is always 100% opaque & full scale.
                                        alpha = 1f
                                        translationX = if (isMaterial3) -slidePx * 0.35f * (1f - p) else -0.25f * widthPx * (1f - p)
                                    }
                                }
                            }
                        }
                        .then(
                            if (disableInput) {
                                Modifier
                                    .focusProperties { canFocus = false }
                                    .clearAndSetSemantics {}
                            } else {
                                Modifier
                            },
                        )
                        .background(
                            if (role == DrillLayerRole.IDLE) Color.Transparent else MaterialTheme.colorScheme.background,
                        ),
                ) {
                    content(item)
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .zIndex(0.5f)
                .graphicsLayer {
                    alpha = when {
                        isGestureActive -> {
                            val progress = gestureProgress.value.coerceIn(0f, 1f)
                            val r = if (isMaterial3) materialBackReveal(progress, backCommitProgress.value).reveal else progress
                            scrimBaseAlpha * (1f - r)
                        }
                        hasOutgoing -> {
                            val p = programmaticProgress.value.coerceIn(0f, 1f)
                            val factor = if (programmaticForward) p else (1f - p)
                            (scrimBaseAlpha * if (isMaterial3) 0.55f else 1f) * factor
                        }
                        else -> 0f
                    }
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
                    if (isGestureActive && !isMaterial3) {
                        val p = gestureProgress.value.coerceIn(0f, 1f)
                        translationX = p * widthPx - 24.dp.toPx()
                        alpha = 0.18f * (1f - p)
                    } else if (hasOutgoing && !isMaterial3) {
                        val p = programmaticProgress.value.coerceIn(0f, 1f)
                        val edgeX = if (programmaticForward) (1f - p) * widthPx else p * widthPx
                        translationX = edgeX - 24.dp.toPx()
                        alpha = 0.18f * (1f - p)
                    } else {
                        translationX = widthPx
                        alpha = 0f
                    }
                }
                .background(Brush.horizontalGradient(listOf(Color.Transparent, MaterialTheme.colorScheme.scrim))),
        )
    }
}
