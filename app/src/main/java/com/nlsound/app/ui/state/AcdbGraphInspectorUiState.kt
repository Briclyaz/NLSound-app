package com.nlsound.app.ui.state

import androidx.compose.runtime.Immutable
import com.nlsound.core.audio.acdb.AcdbGeneration
import com.nlsound.core.audio.acdb.AcdbTractCategory
import com.nlsound.core.audio.acdb.AudioReachCalDomain
import com.nlsound.core.audio.acdb.LegacyCalTable
import com.nlsound.core.audio.acdb.inspector.AcdbInspectorWorkspace
import com.nlsound.core.root.SavedAcdbRecipeEntry

enum class AcdbInspectorBrowseMode {
    GRAPHS,
    SUBGRAPHS,
    DEVICES,
}

enum class AcdbLiveVerifyStatus {
    IDLE,
    VERIFYING,
    VERIFIED_VENDOR_LIB,
    VERIFIED_STRUCTURAL,
    FAILED,
}

@Immutable
data class AcdbLiveVerifySummary(
    val status: AcdbLiveVerifyStatus = AcdbLiveVerifyStatus.IDLE,
    val checkedFileCount: Int = 0,
    val modifiedFileCount: Int = 0,
    val vendorLibAvailable: Boolean = false,
    val vendorLibVerified: Boolean = false,
    val ioctlGraphsSucceeded: Int = 0,
    val ioctlGraphsQueried: Int = 0,
    val ioctlCalSucceeded: Int = 0,
    val ioctlCalQueried: Int = 0,
    val checkedPoolRefs: Int = 0,
    val detailMessage: String = "",
)

@Immutable
data class PublicAcdbRecipeFileEntry(
    val fileName: String,
    val fullPath: String,
)

@Immutable
data class AcdbGraphInspectorUiState(
    val isLoading: Boolean = false,
    val workspace: AcdbInspectorWorkspace? = null,
    val browseMode: AcdbInspectorBrowseMode = AcdbInspectorBrowseMode.GRAPHS,
    val searchQuery: String = "",
    val selectedTract: AcdbTractCategory? = null,
    val selectedCalDomain: AudioReachCalDomain? = null,
    val selectedLegacyTable: LegacyCalTable? = null,
    val vendorCustomOnly: Boolean = false,
    val savedRecipes: List<SavedAcdbRecipeEntry> = emptyList(),
    val publicRecipeFiles: List<PublicAcdbRecipeFileEntry> = emptyList(),
    val isRecipeStoreBusy: Boolean = false,
    val liveVerify: AcdbLiveVerifySummary = AcdbLiveVerifySummary(),
    val errorMessage: String? = null,
) {
    val effectiveBrowseMode: AcdbInspectorBrowseMode
        get() = when (workspace?.generation) {
            AcdbGeneration.LEGACY_QCMSNDDB -> AcdbInspectorBrowseMode.DEVICES
            AcdbGeneration.AUDIO_REACH -> if (browseMode == AcdbInspectorBrowseMode.DEVICES) {
                AcdbInspectorBrowseMode.GRAPHS
            } else {
                browseMode
            }
            else -> browseMode
        }
}
