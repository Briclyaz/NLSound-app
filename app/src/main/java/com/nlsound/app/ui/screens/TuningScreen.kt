package com.nlsound.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.AppUiState
import com.nlsound.app.ui.components.AdaptiveContentContainer
import com.nlsound.app.ui.components.ExpressiveConnectedToggleGroup
import com.nlsound.app.ui.state.DaxTuneStateHolder
import com.nlsound.core.audio.PresetId
import com.nlsound.core.audio.TweakConfig

enum class TuningSubMode {
    SYSTEM,
    DOLBY,
}

@Composable
fun TuningScreen(
    uiState: AppUiState,
    dax: DaxTuneStateHolder,
    subMode: TuningSubMode,
    onSubModeChange: (TuningSubMode) -> Unit,
    onUpdateDraft: ((TweakConfig) -> TweakConfig) -> Unit,
    onApplyPreset: (PresetId) -> Unit,
    onDiscardDraft: () -> Unit,
    onOpenPlanReview: () -> Unit,
    onCheckRemoteAcdb: () -> Unit,
) {
    AdaptiveContentContainer {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ExpressiveConnectedToggleGroup(
                options = listOf(
                    stringResource(R.string.tuning_tab_system),
                    stringResource(R.string.tuning_tab_dolby),
                ),
                selectedIndex = if (subMode == TuningSubMode.DOLBY) 1 else 0,
                onSelected = { idx ->
                    onSubModeChange(if (idx == 1) TuningSubMode.DOLBY else TuningSubMode.SYSTEM)
                },
                height = 42.dp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )

            when (subMode) {
                TuningSubMode.SYSTEM -> SystemTuningContent(
                    uiState = uiState,
                    onUpdateDraft = onUpdateDraft,
                    onApplyPreset = onApplyPreset,
                    onDiscardDraft = onDiscardDraft,
                    onOpenPlanReview = onOpenPlanReview,
                    onCheckRemoteAcdb = onCheckRemoteAcdb,
                )

                TuningSubMode.DOLBY -> DolbyTuningContent(
                    uiState = uiState,
                    dax = dax,
                    onOpenSystemTuning = { onSubModeChange(TuningSubMode.SYSTEM) },
                )
            }
        }
    }
}
