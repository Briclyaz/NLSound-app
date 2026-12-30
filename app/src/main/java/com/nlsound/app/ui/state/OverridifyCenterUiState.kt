package com.nlsound.app.ui.state

import androidx.compose.runtime.Immutable

@Immutable
data class OverridifyCenterUiState(
    val isLoading: Boolean = false,
    val liveProps: Map<String, String> = emptyMap(),
    val lastLoadedAtMs: Long = 0L,
)
