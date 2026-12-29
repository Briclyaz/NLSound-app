package com.nlsound.app.ui.state

import androidx.compose.runtime.Immutable
import com.nlsound.core.audio.acdb.AcdbTractCategory
import com.nlsound.core.audio.acdb.recipe.AcdbChannelScope
import com.nlsound.core.audio.acdb.tuner.AcdbTractSnapshot
import com.nlsound.core.audio.acdb.tuner.AcdbTractTunerDraft
import com.nlsound.core.audio.acdb.tuner.AcdbTunerDraftBundle
import com.nlsound.core.audio.acdb.tuner.AcdbTunerWorkspaceSnapshot

@Immutable
data class AcdbTunerUiState(
    val isLoading: Boolean = false,
    val workspace: AcdbTunerWorkspaceSnapshot? = null,
    val selectedTract: AcdbTractCategory = AcdbTractCategory.SPEAKER,
    val isGlobalTabSelected: Boolean = false,
    val selectedMbdrcBandIndex: Int = 0,
    val selectedEqBandIndex: Int? = null,
    val selectedSharedEqBandIndex: Int? = null,
    val draftBundle: AcdbTunerDraftBundle = AcdbTunerDraftBundle(),
    val errorMessage: String? = null,
) {
    val activeTractSnapshot: AcdbTractSnapshot?
        get() = workspace?.tracts?.get(selectedTract)

    val activeTractDraft: AcdbTractTunerDraft
        get() = draftBundle.tractDraft(selectedTract)

    val activeChannelScope: AcdbChannelScope
        get() = activeTractDraft.channelScope
}
