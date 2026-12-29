package com.nlsound.app.ui.state

import androidx.compose.runtime.Immutable
import com.nlsound.core.smartpa.model.AmpWorkspaceSnapshot

@Immutable
data class AmpTunerUiState(
    val isLoading: Boolean = false,
    val isApplyingLive: Boolean = false,
    val workspace: AmpWorkspaceSnapshot? = null,
    val hasAcdbSmartPaDsp: Boolean = false,
    val selectedProfileName: String = "",
    val selectedChipIndex: Int? = null,
    val liveStatusMessage: String? = null,
    val errorMessage: String? = null,
)
