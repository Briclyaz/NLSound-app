package com.nlsound.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.NavigationEventTransitionState
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.nlsound.app.ui.theme.ApplyDialogMaxRefreshRate
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Standard state for NLSound predictive-back modal sheets (hidden ↔ expanded). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun rememberDaxModalSheetState(): SheetState =
    rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))

/**
 * [ModalBottomSheet] with a uniform predictive-back dismissal that slides the whole
 * sheet surface downward with the finger in every predictive-back style.
 *
 * The built-in M3 predictive-back path is disabled
 * ([ModalBottomSheetProperties.shouldDismissOnBackPress] = false), so no M3
 * shrink-to-center animation is registered on the sheet dialog. Instead, a
 * [PredictiveBackHandler] inside the sheet content resolves against the sheet
 * dialog's own back dispatcher and translates the sheet by the gesture progress
 * while fading the scrim in sync. No root/Activity handler is added, so the
 * tab-level handler in MainActivity and the sheet handler never compete.
 *
 * On commit one critically damped effects animation finishes the visual travel
 * and then calls [onDismissRequest]. Cancellation settles the translation back to
 * zero without dismissing the sheet and without overshoot.
 *
 * Everything else stays native M3: scrim tap and drag settle through the sheet
 * state and call [onDismissRequest] directly.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DaxPredictiveModalSheet(
    sheetState: SheetState,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    containerColor: Color = BottomSheetDefaults.ContainerColor,
    content: @Composable ColumnScope.() -> Unit
) {
    val predictiveOffset = remember(sheetState) { Animatable(0f) }
    var sheetHeightPx by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    var backGeneration by remember { mutableIntStateOf(0) }
    var backCommitted by remember { mutableStateOf(false) }
    var backTracking by remember { mutableStateOf(false) }
    var settleJob by remember { mutableStateOf<Job?>(null) }
    var dismissRequested by remember { mutableStateOf(false) }
    val currentOnDismiss = rememberUpdatedState(onDismissRequest)
    // Effects specs are critically damped, so settling never overshoots.
    val settleSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val dismissOnce: () -> Unit = {
        if (!dismissRequested) {
            dismissRequested = true
            backGeneration += 1
            settleJob?.cancel()
            settleJob = null
            currentOnDismiss.value()
        }
    }

    // Read predictiveOffset only while a back gesture is actively tracking/committing so idle
    // sheets trigger zero per-frame recompositions.
    val baseScrimColor = BottomSheetDefaults.ScrimColor
    val scrimColor = if ((backTracking || backCommitted) && sheetHeightPx > 0) {
        val dismissalProgress = (predictiveOffset.value / sheetHeightPx.toFloat()).coerceIn(0f, 1f)
        baseScrimColor.copy(alpha = baseScrimColor.alpha * (1f - dismissalProgress))
    } else {
        baseScrimColor
    }

    ModalBottomSheet(
        onDismissRequest = dismissOnce,
        sheetState = sheetState,
        sheetGesturesEnabled = !backTracking && !backCommitted,
        modifier = modifier
            .onSizeChanged { sheetHeightPx = it.height }
            .graphicsLayer {
                translationY = predictiveOffset.value
                clip = false
            },
        shape = shape,
        containerColor = containerColor,
        scrimColor = scrimColor,
        properties = ModalBottomSheetProperties(
            shouldDismissOnBackPress = false
        )
    ) {
        ApplyDialogMaxRefreshRate()
        val sheetNavState = rememberNavigationEventState(NavigationEventInfo.None)
        var activeGestureGen by remember { mutableIntStateOf(-1) }
        var gestureStartOffset by remember { mutableFloatStateOf(0f) }

        NavigationBackHandler(
            state = sheetNavState,
            isBackEnabled = sheetState.isVisible &&
                sheetState.targetValue != SheetValue.Hidden &&
                !backCommitted && !dismissRequested,
            onBackCancelled = {
                val generation = activeGestureGen
                activeGestureGen = -1
                if (generation == backGeneration && !backCommitted) {
                    settleJob?.cancel()
                    settleJob = scope.launch {
                        try {
                            predictiveOffset.animateTo(0f, settleSpec)
                        } finally {
                            if (generation == backGeneration) {
                                settleJob = null
                                backTracking = false
                            }
                        }
                    }
                }
            },
            onBackCompleted = {
                if (backCommitted || dismissRequested) return@NavigationBackHandler
                val generation = if (activeGestureGen == backGeneration) activeGestureGen else ++backGeneration
                activeGestureGen = -1
                backCommitted = true
                settleJob?.cancel()
                settleJob = scope.launch {
                    try {
                        val travel = sheetHeightPx.toFloat().coerceAtLeast(predictiveOffset.value)
                        predictiveOffset.animateTo(travel, settleSpec)
                        if (generation == backGeneration) {
                            settleJob = null
                            dismissOnce()
                        }
                    } finally {
                        if (generation == backGeneration) {
                            settleJob = null
                            backTracking = false
                            if (scope.isActive) backCommitted = false
                        }
                    }
                }
            },
        )

        val sheetTransition = sheetNavState.transitionState
        LaunchedEffect(sheetTransition) {
            if (sheetTransition is NavigationEventTransitionState.InProgress && !backCommitted && !dismissRequested) {
                if (activeGestureGen != backGeneration) {
                    activeGestureGen = ++backGeneration
                    settleJob?.cancel()
                    backTracking = true
                    gestureStartOffset = predictiveOffset.value
                }
                val progress = sheetTransition.latestEvent.progress.coerceIn(0f, 1f)
                val travel = sheetHeightPx.toFloat().coerceAtLeast(gestureStartOffset)
                predictiveOffset.snapTo(gestureStartOffset + progress * (travel - gestureStartOffset))
            }
        }
        content()
    }
}