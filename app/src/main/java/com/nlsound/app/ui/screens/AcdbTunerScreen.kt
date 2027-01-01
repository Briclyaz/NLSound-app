package com.nlsound.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.components.AdaptiveContentContainer
import com.nlsound.app.ui.components.AppAdaptiveDialog
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.BentoCard
import com.nlsound.app.ui.components.ExpressiveConnectedToggleGroup
import com.nlsound.app.ui.components.ExpressiveDropdownOption
import com.nlsound.app.ui.components.ExpressiveDropdownSelector
import com.nlsound.app.ui.components.ExpressiveLoadingIndicator
import com.nlsound.app.ui.components.ExpressiveScreenTopBar
import com.nlsound.app.ui.components.ExpressiveSlider
import com.nlsound.app.ui.components.ExpressiveSwitch
import com.nlsound.app.ui.components.StatusPill
import com.nlsound.app.ui.components.expressive.ExpressiveExpandChevron
import com.nlsound.app.ui.components.expressive.ExpressiveExpandable
import com.nlsound.app.ui.components.expressive.ExpressivePressScale
import com.nlsound.app.ui.components.expressive.expressivePressScale
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.infographics.AcdbDynamicsTransferChart
import com.nlsound.app.ui.infographics.AcdbIirResponseChart
import com.nlsound.app.ui.infographics.AcdbMbdrcBandsChart
import com.nlsound.app.ui.infographics.AcdbSpeakerProtectionChart
import com.nlsound.app.ui.infographics.AcdbVolumeStepsChart
import com.nlsound.app.ui.infographics.formatDbValue
import com.nlsound.app.ui.infographics.formatFrequencyValue
import com.nlsound.app.ui.infographics.formatSignedDbValue
import com.nlsound.app.ui.state.AcdbTunerUiState
import com.nlsound.app.ui.theme.tabularMono
import com.nlsound.core.audio.acdb.AcdbGeneration
import com.nlsound.core.audio.acdb.AcdbTractCategory
import com.nlsound.core.audio.acdb.codec.RbjFilterSpec
import com.nlsound.core.audio.acdb.codec.RbjFilterType
import com.nlsound.core.audio.acdb.recipe.AcdbChannelScope
import com.nlsound.core.audio.acdb.recipe.AcdbIirPatchMode
import com.nlsound.core.audio.acdb.tuner.AcdbAudioSphereSnapshot
import com.nlsound.core.audio.acdb.tuner.AcdbEqChartModel
import com.nlsound.core.audio.acdb.tuner.AcdbGainSnapshot
import com.nlsound.core.audio.acdb.tuner.AcdbIirKind
import com.nlsound.core.audio.acdb.tuner.AcdbGlobalResamplerPreset
import com.nlsound.core.audio.acdb.tuner.AcdbGlobalResamplerSnapshot
import com.nlsound.core.audio.acdb.tuner.AcdbIirSnapshot
import com.nlsound.core.audio.acdb.tuner.AcdbLegacyResamplerSnapshot
import com.nlsound.core.audio.acdb.tuner.AcdbMbdrcBandDraft
import com.nlsound.core.audio.acdb.tuner.AcdbMfcSnapshot
import com.nlsound.core.audio.acdb.tuner.AcdbOemCloneProfileOption
import com.nlsound.core.audio.acdb.tuner.AcdbPipelineBlockSummary
import com.nlsound.core.audio.acdb.tuner.AcdbSharedStreamPpDraft
import com.nlsound.core.audio.acdb.tuner.AcdbSharedStreamPpSnapshot
import com.nlsound.core.audio.acdb.tuner.AcdbSoftPauseSnapshot
import com.nlsound.core.audio.acdb.tuner.AcdbSpeakerProtectionSnapshot
import com.nlsound.core.audio.acdb.tuner.AcdbTractSnapshot
import com.nlsound.core.audio.acdb.tuner.AcdbTractTunerDraft
import com.nlsound.core.audio.acdb.tuner.AcdbTunerCurveMath
import com.nlsound.core.audio.acdb.tuner.AcdbTunerDraftBundle
import com.nlsound.core.audio.acdb.tuner.AcdbTunerRecipeCodec
import com.nlsound.core.audio.acdb.tuner.FRIENDLY_ACDB_TRACTS
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

private val FRIENDLY_FILTER_TYPES = listOf(
    RbjFilterType.PEAKING,
    RbjFilterType.LOW_SHELF,
    RbjFilterType.HIGH_SHELF,
    RbjFilterType.HIGH_PASS,
    RbjFilterType.LOW_PASS,
)

private val NEW_BAND_DEFAULT_FREQS = listOf(80.0, 250.0, 1000.0, 3500.0, 10_000.0, 160.0, 600.0, 6500.0)
private val MFC_BIT_CANDIDATES = listOf(16, 24, 32, -1)
private val MFC_RATE_CANDIDATES = listOf(48_000, 96_000, 192_000, -1)
private val MFC_DYN_RESAMP_CANDIDATES = listOf(0, 1)
private val MFC_QUALITY_CANDIDATES = listOf(0, 1, 2)
private val LEGACY_RESAMP_MODE_CANDIDATES = listOf(0, 1)
private val LEGACY_RESAMP_DELAY_CANDIDATES = listOf(0, 1)
private val VOL_RAMP_CANDIDATES_MS = listOf(0, 15, 40, 80)
private val VOL_RAMP_CURVE_CANDIDATES = listOf(0, 1)
private val SOFT_PAUSE_RAMP_CANDIDATES_MS = listOf(0, 15, 40, 80)
private val REVERB_PRESET_CANDIDATES = listOf(0, 15, 16, 17, 14, 18, 19, 3, 20)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AcdbTunerScreen(
    state: AcdbTunerUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onSelectTract: (AcdbTractCategory) -> Unit,
    onSelectGlobalTab: () -> Unit = {},
    onSelectChannel: (AcdbChannelScope) -> Unit,
    onSelectMbdrcBand: (Int) -> Unit,
    onSelectEqBand: (Int?) -> Unit,
    onSelectSharedEqBand: (Int?) -> Unit = {},
    onUpdateTractDraft: ((AcdbTractTunerDraft) -> AcdbTractTunerDraft) -> Unit,
    onUpdateSharedStreamDraft: ((AcdbSharedStreamPpDraft) -> AcdbSharedStreamPpDraft) -> Unit = {},
    onSelectGlobalResamplerPreset: (AcdbGlobalResamplerPreset?) -> Unit = {},
    onSelectOemCloneProfile: (AcdbOemCloneProfileOption?) -> Unit = {},
    onResetTract: () -> Unit,
    onResetAll: () -> Unit,
    hasPendingChanges: Boolean = false,
    smartPaRecipe: com.nlsound.core.smartpa.recipe.AmpPatchRecipe? = null,
    onUpdateBqfbBand: (
        bank: com.nlsound.core.smartpa.model.AmpDspEqBank,
        slotIndex: Int,
        channelBank: Int,
        stockBand: com.nlsound.core.smartpa.model.AmpBiquadBand?,
        newType: com.nlsound.core.smartpa.model.AmpFilterType,
        newFreqHz: Double,
        newGainDb: Double,
        newQ: Double,
        newBypassed: Boolean,
    ) -> Unit = { _, _, _, _, _, _, _, _, _ -> },
    onFlattenBqfbChannel: (com.nlsound.core.smartpa.model.AmpDspEqBank, Int?) -> Unit = { _, _ -> },
    onResetBqfbChannel: (com.nlsound.core.smartpa.model.AmpDspEqBank, Int?) -> Unit = { _, _ -> },
    onUpdateSpeakerProtFlag: (com.nlsound.core.smartpa.model.AmpSpeakerProtSummary, com.nlsound.core.smartpa.model.AmpSpeakerProtFlag, Boolean) -> Unit = { _, _, _ -> },
    onUpdateSpeakerProtWord: (sourcePath: String, poolHex: String, keyPrefix: String, wordIndex: Int, newValue: Int, stockValue: Int) -> Unit = { _, _, _, _, _, _ -> },
    onResetSpeakerProtBlock: (com.nlsound.core.smartpa.model.AmpSpeakerProtSummary) -> Unit = {},
    onUpdateDspModuleToggle: (com.nlsound.core.smartpa.model.AmpDspModuleToggle, Boolean) -> Unit = { _, _ -> },
    onUpdatePostEffectU32: (sourcePath: String, poolHex: String, offsets: List<Int>, newValue: Int, stockValue: Int) -> Unit = { _, _, _, _, _ -> },
    onUpdatePostEffectF32: (sourcePath: String, poolHex: String, offsets: List<Int>, newValue: Double, stockValue: Double) -> Unit = { _, _, _, _, _ -> },
    onUpdatePostEffectBiquad: (sourcePath: String, poolHex: String, entryOff: Int, filterTypeName: String, freqHz: Double, gainDb: Double, q: Double, bypassed: Boolean, isStock: Boolean) -> Unit = { _, _, _, _, _, _, _, _, _ -> },
    onResetPostEffectProfile: (com.nlsound.core.smartpa.model.AmpPostEffectProfile) -> Unit = {},
    onReviewAndApply: () -> Unit,
    detailedMode: Boolean = false,
    onOpenGraphInspector: (() -> Unit)? = null,
) {
    val haptics = rememberAppHaptics()
    val cs = MaterialTheme.colorScheme
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    val workspace = state.workspace
    val tractSnap = state.activeTractSnapshot
    val tractDraft = state.activeTractDraft
    val hasSmartPaAcdbEdits = remember(smartPaRecipe) {
        smartPaRecipe?.binaryOps?.any { it.enabled && it.targetPath.endsWith(".acdb", ignoreCase = true) } == true
    }
    val hasAnyEdits = state.draftBundle.hasAnyEdits || hasSmartPaAcdbEdits
    val compiledOpsCount = remember(state.draftBundle, smartPaRecipe) {
        val acdbOps = AcdbTunerRecipeCodec.toRecipe(state.draftBundle).enabledOperations.size
        val smartPaAcdbOps = smartPaRecipe?.binaryOps
            ?.count { it.enabled && it.targetPath.endsWith(".acdb", ignoreCase = true) }
            ?: 0
        acdbOps + smartPaAcdbOps
    }

    val subtitleText = workspace?.let { ws ->
        val genLabel = when (ws.generation) {
            AcdbGeneration.AUDIO_REACH -> "AudioReach"
            AcdbGeneration.LEGACY_QCMSNDDB -> "Legacy AudioDB"
            AcdbGeneration.UNKNOWN -> "ACDB"
        }
        stringResource(R.string.acdb_tuner_subtitle, genLabel, ws.parsedFileCount)
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = cs.background,
        topBar = {
            ExpressiveScreenTopBar(
                title = stringResource(R.string.acdb_tuner_title),
                subtitle = subtitleText,
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    com.nlsound.app.ui.components.ExpressiveTopBarBackButton(onClick = onBack)
                },
                actions = {
                    if (hasAnyEdits) {
                        com.nlsound.app.ui.components.ExpressiveTopBarIconButton(
                            onClick = { haptics.click(); onResetAll() },
                            icon = AppIcons.Restore,
                            contentDescription = stringResource(R.string.acdb_tuner_reset_all),
                        )
                    }
                    if (detailedMode && onOpenGraphInspector != null) {
                        com.nlsound.app.ui.components.ExpressiveTopBarIconButton(
                            onClick = onOpenGraphInspector,
                            icon = AppIcons.Code,
                            contentDescription = stringResource(R.string.acdb_insp_open_expert),
                        )
                    }
                },
            )
        },
        bottomBar = {
            AnimatedVisibility(
                visible = hasPendingChanges,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
            ) {
                Surface(
                    tonalElevation = 3.dp,
                    shadowElevation = 6.dp,
                    color = cs.surfaceContainerHigh,
                    border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.25f)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                text = if (compiledOpsCount > 0) {
                                    stringResource(R.string.acdb_tuner_pending_ops, compiledOpsCount)
                                } else {
                                    stringResource(R.string.acdb_tuner_pending_reset_stock)
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        val applyInteraction = remember { MutableInteractionSource() }
                        Button(
                            onClick = { haptics.click(); onReviewAndApply() },
                            interactionSource = applyInteraction,
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier.expressivePressScale(applyInteraction, pressedScale = ExpressivePressScale.COMPACT),
                        ) {
                            Text(stringResource(R.string.acdb_tuner_review_apply))
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        AdaptiveContentContainer(modifier = Modifier.padding(innerPadding)) {
            when {
                state.isLoading && workspace == null -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            ExpressiveLoadingIndicator(size = 48.dp)
                            Text(
                                text = stringResource(R.string.acdb_tuner_loading),
                                style = MaterialTheme.typography.bodyMedium,
                                color = cs.onSurfaceVariant,
                            )
                        }
                    }
                }

                workspace == null || workspace.tracts.isEmpty() -> {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        BentoCard(modifier = Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = stringResource(R.string.acdb_tuner_empty_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = state.errorMessage ?: stringResource(R.string.acdb_tuner_empty_desc),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = cs.onSurfaceVariant,
                                )
                                Spacer(Modifier.height(4.dp))
                                OutlinedButton(onClick = { haptics.click(); onRefresh() }) {
                                    Text(stringResource(R.string.action_rescan))
                                }
                            }
                        }
                    }
                }

                else -> {
                    val activeOemCloneId = tractSnap?.let {
                        state.draftBundle.activeOemCloneProfileId(state.selectedTract, it.oemCloneProfiles)
                    }
                    val hasTractResettableEdits = tractDraft.hasAnyEdits || activeOemCloneId != null
                    val globalResamp = workspace.globalResampler
                    val sharedStream = workspace.sharedStreamPp
                    val hasGlobalControls = globalResamp != null ||
                        sharedStream?.let { it.hasDeepBufferControls || it.hasOffloadEffects } == true
                    val isGlobalSelected = state.isGlobalTabSelected && hasGlobalControls
                    val hasGlobalEdits = state.draftBundle.globalResamplerPreset != null ||
                        state.draftBundle.sharedStreamDraft.hasAnyEdits
                    val cardPad = Modifier.padding(horizontal = 16.dp)

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            top = 8.dp,
                            bottom = 24.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        // 1. Tract selector (edge-to-edge scroll without viewport clipping)
                        item(key = "tract_selector") {
                            TractSelectorRow(
                                workspaceTracts = workspace.tracts,
                                tractAliases = workspace.tractAliases,
                                selectedTract = state.selectedTract,
                                isGlobalSelected = isGlobalSelected,
                                hasGlobalControls = hasGlobalControls,
                                draftBundle = state.draftBundle,
                                onSelectTract = onSelectTract,
                                onSelectGlobalTab = onSelectGlobalTab,
                            )
                        }

                        if (isGlobalSelected) {
                            // Global tab: Graph-wide DSP Resampler, Shared Deep Buffer / PCM, Offload StreamPP
                            if (globalResamp != null) {
                                item(key = "global_resampler_section") {
                                    Box(modifier = cardPad) {
                                        GlobalResamplerSection(
                                            snapshot = globalResamp,
                                            selectedPreset = state.draftBundle.globalResamplerPreset,
                                            onSelectPreset = onSelectGlobalResamplerPreset,
                                            detailedMode = detailedMode,
                                        )
                                    }
                                }
                            }

                            if (sharedStream != null && sharedStream.hasDeepBufferControls) {
                                item(key = "shared_deep_buffer_section") {
                                    Box(modifier = cardPad) {
                                        SharedDeepBufferSection(
                                            sharedSnap = sharedStream,
                                            draft = state.draftBundle.sharedStreamDraft,
                                            onUpdateDraft = onUpdateSharedStreamDraft,
                                            detailedMode = detailedMode,
                                        )
                                    }
                                }
                            }

                            if (sharedStream != null && sharedStream.hasOffloadEffects) {
                                item(key = "shared_stream_pp_section") {
                                    Box(modifier = cardPad) {
                                        SharedStreamPpSection(
                                            sharedSnap = sharedStream,
                                            draft = state.draftBundle.sharedStreamDraft,
                                            selectedEqBandIndex = state.selectedSharedEqBandIndex,
                                            onSelectEqBand = onSelectSharedEqBand,
                                            onUpdateDraft = onUpdateSharedStreamDraft,
                                            detailedMode = detailedMode,
                                        )
                                    }
                                }
                            }

                            if (hasGlobalEdits) {
                                item(key = "global_reset") {
                                    OutlinedButton(
                                        onClick = { haptics.click(); onResetTract() },
                                        modifier = cardPad.fillMaxWidth(),
                                    ) {
                                        Icon(AppIcons.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.size(8.dp))
                                        Text(stringResource(R.string.acdb_tuner_reset_global))
                                    }
                                }
                            }
                        } else {
                        // 2. Channel scope selector (only when the tract has split per-channel MBDRC/IIR banks)
                        if (tractSnap != null && tractSnap.hasSplitStereoChannels) {
                            item(key = "channel_selector") {
                                Box(modifier = cardPad) {
                                    ChannelScopeCard(
                                        tract = tractSnap.category,
                                        availableScopes = tractSnap.availableChannelScopes,
                                        selectedScope = tractDraft.channelScope,
                                        onSelectChannel = onSelectChannel,
                                    )
                                }
                            }
                        }

                        // 4. Tract content
                        if (tractSnap == null || !tractSnap.hasAnyDsp) {
                            item(key = "tract_empty") {
                                BentoCard(modifier = cardPad.fillMaxWidth()) {
                                    Text(
                                        text = stringResource(R.string.acdb_tuner_tract_no_dsp),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = cs.onSurfaceVariant,
                                    )
                                }
                            }
                        } else {
                            // 4.0. Output RX Pipeline Summary Chips (technical overview — detailed mode only)
                            if (detailedMode && tractSnap.devicePipelineBlocks.isNotEmpty()) {
                                item(key = "pipeline_summary") {
                                    Box(modifier = cardPad) {
                                        PipelineSummaryCard(
                                            blocks = tractSnap.devicePipelineBlocks,
                                            hasSharedStreamPp = workspace.sharedStreamPp != null,
                                        )
                                    }
                                }
                            }

                            // 4.1. OEM / SmartPA Processing Card (+ ADSP MSPP toggle)
                            val showOemCard = (detailedMode && tractSnap.vendorModules.isNotEmpty()) ||
                                tractSnap.oemCloneProfiles.size >= 2
                            val showMsppControl = tractSnap.msppEnabled != null
                            if (showOemCard) {
                                item(key = "oem_smartpa_section") {
                                    Box(modifier = cardPad) {
                                        OemSmartPaSection(
                                            tractSnap = tractSnap,
                                            draft = tractDraft,
                                            onUpdateDraft = onUpdateTractDraft,
                                            activeCloneProfileId = activeOemCloneId,
                                            onSelectCloneProfile = onSelectOemCloneProfile,
                                            detailedMode = detailedMode,
                                            onOpenGraphInspector = onOpenGraphInspector,
                                        )
                                    }
                                }
                            } else if (showMsppControl) {
                                item(key = "mspp_standalone") {
                                    BentoCard(modifier = cardPad.fillMaxWidth()) {
                                        MsppToggleRow(
                                            stockEnabled = tractSnap.msppEnabled!!,
                                            overrideEnabled = tractDraft.msppEnabledOverride,
                                            detailedMode = detailedMode,
                                            onUpdateDraft = onUpdateTractDraft,
                                        )
                                    }
                                }
                            }

                            // 4A.0. Noise reduction & echo cancellation modules (Mic / Voice)
                            if (tractSnap.noiseReductionModules.isNotEmpty()) {
                                item(key = "noise_reduction_section") {
                                    Box(modifier = cardPad) {
                                        SpecialModuleToggleSection(
                                            title = stringResource(R.string.acdb_tuner_ns_title),
                                            subtitle = stringResource(R.string.acdb_tuner_ns_desc),
                                            modules = tractSnap.noiseReductionModules,
                                            overrides = tractDraft.moduleEnableOverrides,
                                            detailedMode = detailedMode,
                                            onToggleModule = { mid, stockOn, nextOn ->
                                                onUpdateTractDraft { cur ->
                                                    val nextMap = cur.moduleEnableOverrides.toMutableMap()
                                                    if (nextOn == stockOn) {
                                                        nextMap.remove(mid)
                                                    } else {
                                                        nextMap[mid] = nextOn
                                                    }
                                                    cur.copy(moduleEnableOverrides = nextMap)
                                                }
                                            },
                                        )
                                    }
                                }
                            }

                            // 4A.0b. Automatic Input/Output Gain Control (AIG / AGC)
                            val aigSnap = tractSnap.aig
                            if (aigSnap != null) {
                                item(key = "aig_section") {
                                    val isMicOrVoice = tractSnap.category == AcdbTractCategory.CAPTURE_MIC ||
                                        tractSnap.category == AcdbTractCategory.HANDSET_VOICE
                                    val aigOn = tractDraft.aigEnabledOverride ?: aigSnap.enabled
                                    BentoCard(modifier = cardPad.fillMaxWidth()) {
                                        SwitchRow(
                                            title = stringResource(
                                                if (isMicOrVoice) R.string.acdb_tuner_aig_mic_title else R.string.acdb_tuner_aig_title,
                                            ),
                                            subtitle = stringResource(
                                                when {
                                                    detailedMode && isMicOrVoice -> R.string.acdb_tuner_aig_mic_desc_detailed
                                                    detailedMode -> R.string.acdb_tuner_aig_desc_detailed
                                                    isMicOrVoice -> R.string.acdb_tuner_aig_mic_desc
                                                    else -> R.string.acdb_tuner_aig_desc
                                                },
                                            ),
                                            checked = aigOn,
                                            onCheckedChange = { on ->
                                                onUpdateTractDraft { cur ->
                                                    cur.copy(aigEnabledOverride = if (on == aigSnap.enabled) null else on)
                                                }
                                            },
                                        )
                                    }
                                }
                            }

                            // 4A.0c. Voice call enhancement modules (Wide Voice, Pop Suppressor, AVC)
                            if (tractSnap.voiceEnhancementModules.isNotEmpty()) {
                                item(key = "voice_enhancement_section") {
                                    Box(modifier = cardPad) {
                                        SpecialModuleToggleSection(
                                            title = stringResource(R.string.acdb_tuner_voice_enh_title),
                                            subtitle = stringResource(R.string.acdb_tuner_voice_enh_desc),
                                            modules = tractSnap.voiceEnhancementModules,
                                            overrides = tractDraft.moduleEnableOverrides,
                                            detailedMode = detailedMode,
                                            onToggleModule = { mid, stockOn, nextOn ->
                                                onUpdateTractDraft { cur ->
                                                    val nextMap = cur.moduleEnableOverrides.toMutableMap()
                                                    if (nextOn == stockOn) {
                                                        nextMap.remove(mid)
                                                    } else {
                                                        nextMap[mid] = nextOn
                                                    }
                                                    cur.copy(moduleEnableOverrides = nextMap)
                                                }
                                            },
                                        )
                                    }
                                }
                            }

                            // 4A.0d. Xiaomi MMISOUND speaker-FX wrapper (rendered only when the
                            // 0x1000A100 module is actually present in the loaded ACDB)
                            if (tractSnap.speakerFxModules.isNotEmpty()) {
                                item(key = "speaker_fx_section") {
                                    Box(modifier = cardPad) {
                                        SpecialModuleToggleSection(
                                            title = stringResource(R.string.acdb_tuner_spkfx_title),
                                            subtitle = stringResource(R.string.acdb_tuner_spkfx_desc),
                                            modules = tractSnap.speakerFxModules,
                                            overrides = tractDraft.moduleEnableOverrides,
                                            detailedMode = detailedMode,
                                            onToggleModule = { mid, stockOn, nextOn ->
                                                onUpdateTractDraft { cur ->
                                                    val nextMap = cur.moduleEnableOverrides.toMutableMap()
                                                    if (nextOn == stockOn) {
                                                        nextMap.remove(mid)
                                                    } else {
                                                        nextMap[mid] = nextOn
                                                    }
                                                    cur.copy(moduleEnableOverrides = nextMap)
                                                }
                                            },
                                        )
                                    }
                                }
                            }

                            // 4A. Dynamics & Limiter (Chart 1 + conditional Chart 2 when numBands > 1)
                            if (tractSnap.mbdrc != null || tractSnap.sal != null) {
                                item(key = "dynamics_section") {
                                    Box(modifier = cardPad) {
                                        DynamicsAndMbdrcSection(
                                            tractSnap = tractSnap,
                                            draft = tractDraft,
                                            selectedBandIndex = state.selectedMbdrcBandIndex,
                                            onSelectBand = onSelectMbdrcBand,
                                            onUpdateDraft = onUpdateTractDraft,
                                            detailedMode = detailedMode,
                                        )
                                    }
                                }
                            }

                            // 4A.5. Qualcomm Feedback Speaker Protection V2 (Legacy MID 0x0001025F)
                            tractSnap.speakerProtection?.let { spSnap ->
                                item(key = "speaker_protection_section") {
                                    Box(modifier = cardPad) {
                                        SpeakerProtectionSection(
                                            sp = spSnap,
                                            draft = tractDraft,
                                            onUpdateDraft = onUpdateTractDraft,
                                            detailedMode = detailedMode,
                                        )
                                    }
                                }
                            }

                            // 4A.6. Vendor SmartPA DSP embedded inside ACDB (TFA2 SpeakerBoost / Awinic SKTune v6/v7)
                            tractSnap.vendorSmartPaDsp?.let { vendorWs ->
                                if (vendorWs.dspEqBanks.isNotEmpty()) {
                                    item(key = "acdb_vendor_smartpa_eq") {
                                        Box(modifier = cardPad) {
                                            SpeakerParametricEqCard(
                                                banks = vendorWs.dspEqBanks,
                                                currentRecipe = smartPaRecipe,
                                                detailedMode = detailedMode,
                                                onUpdateBand = onUpdateBqfbBand,
                                                onFlattenChannel = onFlattenBqfbChannel,
                                                onResetChannel = onResetBqfbChannel,
                                            )
                                        }
                                    }
                                }
                                if (vendorWs.speakerProtBlocks.isNotEmpty()) {
                                    item(key = "acdb_vendor_smartpa_prot") {
                                        Box(modifier = cardPad) {
                                            SpeakerProtCard(
                                                blocks = vendorWs.speakerProtBlocks,
                                                currentRecipe = smartPaRecipe,
                                                detailedMode = detailedMode,
                                                onUpdateFlag = onUpdateSpeakerProtFlag,
                                                onUpdateWord = onUpdateSpeakerProtWord,
                                                onResetBlock = onResetSpeakerProtBlock,
                                            )
                                        }
                                    }
                                }
                                if (vendorWs.postEffectProfiles.isNotEmpty()) {
                                    item(key = "acdb_vendor_smartpa_post_effect") {
                                        Box(modifier = cardPad) {
                                            DspPostEffectCard(
                                                profiles = vendorWs.postEffectProfiles,
                                                moduleToggles = vendorWs.dspModuleToggles,
                                                currentRecipe = smartPaRecipe,
                                                detailedMode = detailedMode,
                                                onUpdateModuleToggle = onUpdateDspModuleToggle,
                                                onUpdateU32 = onUpdatePostEffectU32,
                                                onUpdateF32 = onUpdatePostEffectF32,
                                                onUpdateBiquad = onUpdatePostEffectBiquad,
                                                onResetProfile = onResetPostEffectProfile,
                                            )
                                        }
                                    }
                                } else if (vendorWs.dspModuleToggles.isNotEmpty()) {
                                    item(key = "acdb_vendor_smartpa_toggles") {
                                        BentoCard(modifier = cardPad.fillMaxWidth()) {
                                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                vendorWs.dspModuleToggles.forEach { toggle ->
                                                    val effOn = smartPaRecipe?.binaryOps
                                                        ?.firstOrNull { it.id == toggle.id && it.enabled }
                                                        ?.let { (it.intValue ?: 0L) != 0L }
                                                        ?: toggle.enabled
                                                    SwitchRow(
                                                        title = stringResource(R.string.amp_tuner_post_effect_title),
                                                        subtitle = if (detailedMode) "${toggle.moduleHex} · ${toggle.paramHex}" else "",
                                                        checked = effOn,
                                                        onCheckedChange = { onUpdateDspModuleToggle(toggle, it) },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // 4B. Parametric EQ / MSIIR / Legacy IIR (Chart 3)
                            if (tractSnap.iir != null) {
                                item(key = "eq_section") {
                                    Box(modifier = cardPad) {
                                        ParametricIirEqSection(
                                            tractSnap = tractSnap,
                                            draft = tractDraft,
                                            selectedBandIndex = state.selectedEqBandIndex,
                                            onSelectBand = onSelectEqBand,
                                            onUpdateDraft = onUpdateTractDraft,
                                            detailedMode = detailedMode,
                                        )
                                    }
                                }
                            }

                            // 4C. DSP Media Format Converter (MFC: compact toggle group + dropdown matching PcmFormatTuningCard)
                            if (tractSnap.mfc != null) {
                                item(key = "mfc_format_section") {
                                    Box(modifier = cardPad) {
                                        MfcFormatSection(
                                            mfc = tractSnap.mfc!!,
                                            draft = tractDraft,
                                            onUpdateDraft = onUpdateTractDraft,
                                            detailedMode = detailedMode,
                                        )
                                    }
                                }
                            }

                            // 4C2. Legacy QDSP6 THD Resampler mode (0x10719 / 0x10911)
                            val legacyResampler = tractSnap.legacyResampler
                            if (legacyResampler != null) {
                                item(key = "legacy_resampler_section") {
                                    Box(modifier = cardPad) {
                                        LegacyThdResamplerSection(
                                            legacyResampler = legacyResampler,
                                            draft = tractDraft,
                                            onUpdateDraft = onUpdateTractDraft,
                                            detailedMode = detailedMode,
                                        )
                                    }
                                }
                            }

                            // 4D. Gain / Volume Steps Curve / Stereo Balance / VOL_CTRL Ramp / Per-Device Bass
                            if (tractSnap.gain != null || tractSnap.pbe != null) {
                                item(key = "gain_bass_section") {
                                    Box(modifier = cardPad) {
                                        GainAndBassSection(
                                            tractSnap = tractSnap,
                                            draft = tractDraft,
                                            onUpdateDraft = onUpdateTractDraft,
                                            detailedMode = detailedMode,
                                        )
                                    }
                                }
                            }

                            // 4D2. Qualcomm AudioSphere speaker spatializer (0x07001063)
                            val audioSphere = tractSnap.audioSphere
                            if (audioSphere != null) {
                                item(key = "audiosphere_section") {
                                    Box(modifier = cardPad) {
                                        AudioSphereSection(
                                            audioSphere = audioSphere,
                                            draft = tractDraft,
                                            onUpdateDraft = onUpdateTractDraft,
                                            detailedMode = detailedMode,
                                        )
                                    }
                                }
                            }

                            // 4E. Tract reset button
                            if (hasTractResettableEdits) {
                                item(key = "tract_reset") {
                                    OutlinedButton(
                                        onClick = { haptics.click(); onResetTract() },
                                        modifier = cardPad.fillMaxWidth(),
                                    ) {
                                        Icon(AppIcons.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.size(8.dp))
                                        Text(stringResource(R.string.acdb_tuner_reset_tract))
                                    }
                                }
                            }
                        }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TractSelectorRow(
    workspaceTracts: Map<AcdbTractCategory, AcdbTractSnapshot>,
    tractAliases: Map<AcdbTractCategory, Set<AcdbTractCategory>>,
    selectedTract: AcdbTractCategory,
    isGlobalSelected: Boolean,
    hasGlobalControls: Boolean,
    draftBundle: AcdbTunerDraftBundle,
    onSelectTract: (AcdbTractCategory) -> Unit,
    onSelectGlobalTab: () -> Unit,
) {
    val haptics = rememberAppHaptics()
    val hasGlobalEdits = draftBundle.globalResamplerPreset != null || draftBundle.sharedStreamDraft.hasAnyEdits
    val aliasedOut = remember(tractAliases) {
        tractAliases.values.flatten().toSet()
    }
    val visibleTracts = remember(workspaceTracts, aliasedOut) {
        FRIENDLY_ACDB_TRACTS.filter { cat ->
            when {
                cat in aliasedOut -> false
                cat == AcdbTractCategory.CAPTURE_MIC || cat == AcdbTractCategory.HANDSET_VOICE ->
                    workspaceTracts[cat]?.hasAnyDsp == true
                else -> true
            }
        }
    }
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(visibleTracts, key = { it.name }) { cat ->
            val snap = workspaceTracts[cat]
            val available = snap?.hasAnyDsp == true
            val hasOemClone = snap != null && draftBundle.activeOemCloneProfileId(cat, snap.oemCloneProfiles) != null
            val hasEdits = draftBundle.tracts[cat]?.hasAnyEdits == true || hasOemClone
            val aliasesForCat = tractAliases[cat].orEmpty()
            val label = if (cat == AcdbTractCategory.HEADPHONES && AcdbTractCategory.USB in aliasesForCat) {
                stringResource(R.string.acdb_tuner_tract_headphones_usb)
            } else {
                stringResource(tractLabelRes(cat))
            }
            FilterChip(
                selected = !isGlobalSelected && selectedTract == cat,
                enabled = available,
                onClick = {
                    haptics.tick()
                    onSelectTract(cat)
                },
                leadingIcon = {
                    Icon(
                        imageVector = tractIcon(cat),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
                label = {
                    Text(if (hasEdits) "$label •" else label)
                },
            )
        }
        if (hasGlobalControls) {
            item(key = "GLOBAL_SHARED_TAB") {
                val label = stringResource(R.string.acdb_tuner_tract_global)
                FilterChip(
                    selected = isGlobalSelected,
                    onClick = {
                        haptics.tick()
                        onSelectGlobalTab()
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = AppIcons.Tune,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    label = {
                        Text(if (hasGlobalEdits) "$label •" else label)
                    },
                )
            }
        }
    }
}

@Composable
private fun AcdbBlockPill(
    text: String,
    isVendorCustom: Boolean = false,
    stockEnabled: Boolean? = null,
) {
    val cs = MaterialTheme.colorScheme
    if (stockEnabled == false) {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = Color.Transparent,
            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.55f)),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall.tabularMono(),
                color = cs.onSurfaceVariant.copy(alpha = 0.72f),
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    } else {
        val (fg, bg) = if (isVendorCustom) {
            cs.onTertiaryContainer to cs.tertiaryContainer
        } else {
            cs.onSecondaryContainer to cs.secondaryContainer
        }
        StatusPill(
            text = text,
            color = fg,
            containerColor = bg,
            mono = true,
        )
    }
}

@Composable
private fun PipelineSummaryCard(
    blocks: List<AcdbPipelineBlockSummary>,
    hasSharedStreamPp: Boolean,
) {
    val cs = MaterialTheme.colorScheme
    val onLabel = stringResource(R.string.acdb_tuner_stock_on)
    val offLabel = stringResource(R.string.acdb_tuner_stock_off)

    BentoCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = cs.surfaceContainerLow,
        contentPadding = PaddingValues(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.acdb_tuner_pipeline_title),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                blocks.forEach { blk ->
                    val localizedDetail = when {
                        blk.stageCount != null -> stringResource(R.string.acdb_tuner_badge_stages, blk.stageCount!!)
                        blk.stepCount != null -> stringResource(R.string.acdb_tuner_badge_steps, blk.stepCount!!)
                        blk.paramCount != null -> stringResource(R.string.acdb_tuner_badge_params, blk.paramCount!!)
                        blk.detailBadge.isNotBlank() -> blk.detailBadge
                        else -> ""
                    }
                    val suffix = buildList {
                        when (blk.stockEnabled) {
                            true -> add(onLabel)
                            false -> add(offLabel)
                            null -> Unit
                        }
                        if (localizedDetail.isNotEmpty()) add(localizedDetail)
                    }.joinToString(" · ")
                    val chipText = if (suffix.isNotEmpty()) "${blk.shortName} · $suffix" else blk.shortName
                    AcdbBlockPill(
                        text = chipText,
                        isVendorCustom = blk.isVendorCustom,
                        stockEnabled = blk.stockEnabled,
                    )
                }
            }
            if (hasSharedStreamPp) {
                Text(
                    text = stringResource(R.string.acdb_tuner_pipeline_shared_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun MsppToggleRow(
    stockEnabled: Boolean,
    overrideEnabled: Boolean?,
    detailedMode: Boolean,
    onUpdateDraft: ((AcdbTractTunerDraft) -> AcdbTractTunerDraft) -> Unit,
) {
    val isActive = overrideEnabled ?: stockEnabled
    SwitchRow(
        title = stringResource(
            if (detailedMode) R.string.acdb_tuner_mspp_enable else R.string.acdb_tuner_mspp_enable_friendly,
        ),
        subtitle = stringResource(
            if (detailedMode) R.string.acdb_tuner_mspp_enable_desc else R.string.acdb_tuner_mspp_enable_desc_friendly,
        ),
        checked = isActive,
        onCheckedChange = { on ->
            onUpdateDraft { cur ->
                cur.copy(msppEnabledOverride = if (on == stockEnabled) null else on)
            }
        },
    )
}

@Composable
private fun OemSmartPaSection(
    tractSnap: AcdbTractSnapshot,
    draft: AcdbTractTunerDraft,
    onUpdateDraft: ((AcdbTractTunerDraft) -> AcdbTractTunerDraft) -> Unit,
    activeCloneProfileId: String?,
    onSelectCloneProfile: (AcdbOemCloneProfileOption?) -> Unit,
    detailedMode: Boolean,
    onOpenGraphInspector: (() -> Unit)?,
) {
    val cs = MaterialTheme.colorScheme
    val haptics = rememberAppHaptics()
    val vendorHexList = remember(tractSnap.vendorModules) {
        tractSnap.vendorModules.joinToString(", ") { it.moduleHexId }
    }
    val isPrimaryOemChain = tractSnap.mbdrc == null && tractSnap.iir == null
    val hasRotationCal = remember(tractSnap.vendorModules) {
        tractSnap.vendorModules.any { it.hasOrientationCalibrations }
    }

    BentoCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.acdb_tuner_oem_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                if (detailedMode) {
                    StatusPill(
                        text = stringResource(R.string.acdb_insp_badge_oem),
                        color = cs.onTertiaryContainer,
                        containerColor = cs.tertiaryContainer,
                        mono = true,
                    )
                }
            }

            if (detailedMode) {
                Text(
                    text = stringResource(
                        if (isPrimaryOemChain) {
                            R.string.acdb_tuner_oem_desc_primary
                        } else {
                            R.string.acdb_tuner_oem_desc_auxiliary
                        },
                        vendorHexList,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    tractSnap.vendorModules.forEach { vm ->
                        Text(
                            text = stringResource(
                                R.string.acdb_tuner_oem_meta_line,
                                vm.moduleHexId,
                                vm.subgraphHexIds.take(4).joinToString("/"),
                                vm.totalParamCount,
                                vm.distinctCkvCount,
                            ),
                            style = MaterialTheme.typography.labelSmall.tabularMono(),
                            color = cs.onSurfaceVariant,
                        )
                    }
                }

                if (hasRotationCal) {
                    Text(
                        text = stringResource(R.string.acdb_tuner_oem_rotation_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                }
            }

            if (tractSnap.oemCloneProfiles.size >= 2) {
                if (detailedMode) {
                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.25f))
                }
                Text(
                    text = stringResource(R.string.acdb_tuner_oem_clone_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                val stockLabel = stringResource(R.string.acdb_tuner_oem_clone_stock)
                val localizedCloneLabels = tractSnap.oemCloneProfiles.map { opt ->
                    localizeOemCloneLabel(opt.displayLabel)
                }
                val cloneOptions = remember(tractSnap.oemCloneProfiles, stockLabel, localizedCloneLabels, detailedMode) {
                    listOf(
                        ExpressiveDropdownOption<String?>(
                            value = null,
                            label = stockLabel,
                        ),
                    ) + tractSnap.oemCloneProfiles.mapIndexed { idx, opt ->
                        ExpressiveDropdownOption<String?>(
                            value = opt.profileId,
                            label = localizedCloneLabels[idx],
                            subtitle = if (detailedMode) opt.subtitle else null,
                        )
                    }
                }
                ExpressiveDropdownSelector(
                    options = cloneOptions,
                    selectedValue = activeCloneProfileId,
                    onSelected = { selectedId ->
                        val match = tractSnap.oemCloneProfiles.firstOrNull { it.profileId == selectedId }
                        onSelectCloneProfile(match)
                    },
                    leadingIcon = AppIcons.Tune,
                )
            }

            if (tractSnap.msppEnabled != null) {
                HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.25f))
                MsppToggleRow(
                    stockEnabled = tractSnap.msppEnabled!!,
                    overrideEnabled = draft.msppEnabledOverride,
                    detailedMode = detailedMode,
                    onUpdateDraft = onUpdateDraft,
                )
            }

            if (detailedMode && onOpenGraphInspector != null) {
                TextButton(
                    onClick = { haptics.click(); onOpenGraphInspector() },
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                ) {
                    Icon(AppIcons.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(6.dp))
                    Text(stringResource(R.string.acdb_insp_open_expert))
                }
            }
        }
    }
}

@Composable
private fun ChannelScopeCard(
    tract: AcdbTractCategory,
    availableScopes: List<AcdbChannelScope>,
    selectedScope: AcdbChannelScope,
    onSelectChannel: (AcdbChannelScope) -> Unit,
) {
    val displayScopes = if (tract == AcdbTractCategory.SPEAKER) {
        availableScopes
    } else {
        buildList {
            if (AcdbChannelScope.ALL_CHANNELS in availableScopes) add(AcdbChannelScope.ALL_CHANNELS)
            if (AcdbChannelScope.CHANNEL_L_PRIMARY in availableScopes) add(AcdbChannelScope.CHANNEL_L_PRIMARY)
            if (AcdbChannelScope.CHANNEL_R_SECONDARY in availableScopes) add(AcdbChannelScope.CHANNEL_R_SECONDARY)
            if (AcdbChannelScope.CHANNEL_C_TERTIARY in availableScopes) add(AcdbChannelScope.CHANNEL_C_TERTIARY)
            if (AcdbChannelScope.CHANNEL_4_QUATERNARY in availableScopes) add(AcdbChannelScope.CHANNEL_4_QUATERNARY)
            availableScopes.filterTo(this) { it !in this }
        }
    }
    val useShortAll = displayScopes.size >= 4
    val titleRes = when (tract) {
        AcdbTractCategory.SPEAKER -> R.string.acdb_tuner_channel_scope_title
        AcdbTractCategory.CAPTURE_MIC -> R.string.acdb_tuner_channel_scope_mic_title
        else -> R.string.acdb_tuner_channel_scope_generic_title
    }
    val labels = displayScopes.map { scope ->
        when (scope) {
            AcdbChannelScope.ALL_CHANNELS -> when {
                useShortAll -> stringResource(R.string.acdb_tuner_ch_all_short)
                tract == AcdbTractCategory.CAPTURE_MIC || tract == AcdbTractCategory.HANDSET_VOICE ->
                    stringResource(R.string.acdb_tuner_ch_all_generic)
                else -> stringResource(R.string.acdb_tuner_ch_all)
            }
            AcdbChannelScope.CHANNEL_L_PRIMARY -> if (tract == AcdbTractCategory.SPEAKER) {
                stringResource(R.string.acdb_tuner_ch_left_top)
            } else {
                stringResource(R.string.acdb_tuner_ch_left)
            }
            AcdbChannelScope.CHANNEL_R_SECONDARY -> if (tract == AcdbTractCategory.SPEAKER) {
                stringResource(R.string.acdb_tuner_ch_right_bottom)
            } else {
                stringResource(R.string.acdb_tuner_ch_right)
            }
            AcdbChannelScope.CHANNEL_C_TERTIARY -> stringResource(R.string.acdb_tuner_ch_aux)
            AcdbChannelScope.CHANNEL_4_QUATERNARY -> stringResource(R.string.acdb_tuner_ch_fourth)
            else -> scope.name
        }
    }
    val selectedIdx = displayScopes.indexOf(selectedScope).coerceAtLeast(0)
    BentoCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(titleRes),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            ExpressiveConnectedToggleGroup(
                options = labels,
                selectedIndex = selectedIdx,
                onSelected = { idx -> displayScopes.getOrNull(idx)?.let(onSelectChannel) },
            )
        }
    }
}

@Composable
private fun DynamicsAndMbdrcSection(
    tractSnap: AcdbTractSnapshot,
    draft: AcdbTractTunerDraft,
    selectedBandIndex: Int,
    onSelectBand: (Int) -> Unit,
    onUpdateDraft: ((AcdbTractTunerDraft) -> AcdbTractTunerDraft) -> Unit,
    detailedMode: Boolean,
) {
    val cs = MaterialTheme.colorScheme
    val haptics = rememberAppHaptics()
    val unitDb = stringResource(R.string.acdb_unit_db)
    val unitDbfs = stringResource(R.string.acdb_unit_dbfs)
    val mbdrc = tractSnap.mbdrc
    val sal = tractSnap.sal

    val dynModel = remember(mbdrc, sal, draft, selectedBandIndex) {
        AcdbTunerCurveMath.computeDynamicsTransfer(mbdrc, sal, draft, selectedBandIndex)
    }
    val bandsModel = remember(mbdrc, draft) {
        AcdbTunerCurveMath.computeMbdrcBands(mbdrc, draft)
    }
    val safeBandIdx = dynModel.activeBandIndex
    val activeBandVis = bandsModel.bands.getOrNull(safeBandIdx)
    val isMbdrcActive = mbdrc != null && draft.effectiveMbdrcEnabled(mbdrc)
    val isSalActive = sal != null && draft.effectiveSalEnabled(sal)
    val isHeaderModuleOn = if (mbdrc != null) isMbdrcActive else isSalActive

    fun toggleSal(on: Boolean) {
        val stockSal = sal ?: return
        onUpdateDraft { cur ->
            if (on) {
                if (stockSal.enabled) {
                    cur.copy(salBypass = false, salEnabledOverride = null)
                } else {
                    cur.copy(salBypass = false, salEnabledOverride = true)
                }
            } else {
                if (stockSal.enabled) {
                    cur.copy(salBypass = true, salEnabledOverride = false)
                } else {
                    cur.copy(
                        salBypass = false,
                        salEnabledOverride = null,
                        salThresholdDbfs = null,
                        salMakeupGainDb = null,
                    )
                }
            }
        }
    }

    fun toggleMbdrc(on: Boolean) {
        val stockMbdrc = mbdrc ?: return
        onUpdateDraft { cur ->
            if (on) {
                cur.copy(
                    mbdrcEnabledOverride = if (stockMbdrc.moduleEnabled) null else true,
                )
            } else {
                if (stockMbdrc.moduleEnabled) {
                    cur.copy(mbdrcEnabledOverride = false)
                } else {
                    cur.copy(
                        mbdrcEnabledOverride = null,
                        bypassLimiter = false,
                        bypassSubbandCompression = false,
                        limiterThresholdDbfs = null,
                        limiterMakeupGainDb = null,
                        bandOverrides = emptyMap(),
                        crossoverFreqsHz = null,
                    )
                }
            }
        }
    }

    BentoCard(modifier = Modifier.fillMaxWidth()) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = stringResource(R.string.acdb_tuner_dynamics_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = stringResource(
                            if (detailedMode) {
                                R.string.acdb_tuner_dynamics_subtitle
                            } else {
                                R.string.acdb_tuner_dynamics_subtitle_friendly
                            },
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                }
                ExpressiveSwitch(
                    checked = isHeaderModuleOn,
                    onCheckedChange = { on ->
                        if (mbdrc != null) toggleMbdrc(on) else toggleSal(on)
                    },
                )
            }

            ExpressiveExpandable(visible = isHeaderModuleOn) {
                Column(
                    modifier = Modifier.padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // Chart 1: Transfer Curve
                    AcdbDynamicsTransferChart(
                        model = dynModel,
                        isLimiterBypassed = !dynModel.activeLimiterEnabled,
                        hasBandControls = activeBandVis != null,
                        onLimiterThresholdChange = { newThr ->
                            onUpdateDraft { cur ->
                                if (mbdrc != null) {
                                    cur.copy(bypassLimiter = false, limiterThresholdDbfs = newThr)
                                } else {
                                    cur.copy(salBypass = false, salEnabledOverride = true, salThresholdDbfs = newThr)
                                }
                            }
                        },
                        onBandThresholdAndMakeupChange = { newThr, newMakeup ->
                            onUpdateDraft { cur ->
                                val next = cur.bandOverrides.toMutableMap()
                                val prev = next[safeBandIdx] ?: AcdbMbdrcBandDraft()
                                next[safeBandIdx] = prev.copy(
                                    downCompThresholdDbfs = newThr,
                                    makeupGainDb = newMakeup,
                                )
                                cur.copy(bandOverrides = next)
                            }
                        },
                    )

                    // Quick bypass switches
                    if (mbdrc != null) {
                        SwitchRow(
                            title = stringResource(R.string.acdb_tuner_bypass_limiter),
                            subtitle = stringResource(R.string.acdb_tuner_bypass_limiter_desc),
                            checked = draft.bypassLimiter,
                            onCheckedChange = { on ->
                                onUpdateDraft { it.copy(bypassLimiter = on) }
                            },
                        )
                        SwitchRow(
                            title = stringResource(R.string.acdb_tuner_bypass_subband_drc),
                            subtitle = stringResource(R.string.acdb_tuner_bypass_subband_drc_desc),
                            checked = draft.bypassSubbandCompression,
                            onCheckedChange = { on ->
                                onUpdateDraft { it.copy(bypassSubbandCompression = on) }
                            },
                        )

                        // Limiter threshold & makeup sliders when limiter is not bypassed
                        ExpressiveExpandable(visible = !draft.bypassLimiter) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                val limThr = (draft.limiterThresholdDbfs ?: mbdrc.channelFor(draft.channelScope)?.limiterThresholdDbfs ?: 0.0)
                                    .toFloat().coerceIn(-24f, 0f)
                                LabeledSliderRow(
                                    label = stringResource(R.string.acdb_tuner_limiter_threshold),
                                    valueText = "${formatDbValue(limThr, signed = false)}\u00A0$unitDbfs",
                                    value = limThr,
                                    range = -24f..0f,
                                    onValueChange = { v ->
                                        val snapped = (v * 2f).roundToInt() / 2.0
                                        onUpdateDraft { it.copy(limiterThresholdDbfs = snapped) }
                                    },
                                )
                                val limMakeup = (draft.limiterMakeupGainDb ?: mbdrc.channelFor(draft.channelScope)?.limiterMakeupGainDb ?: 0.0)
                                    .toFloat().coerceIn(-6f, 12f)
                                LabeledSliderRow(
                                    label = stringResource(R.string.acdb_tuner_limiter_makeup),
                                    valueText = "${formatSignedDbValue(limMakeup)}\u00A0$unitDb",
                                    value = limMakeup,
                                    range = -6f..12f,
                                    onValueChange = { v ->
                                        val snapped = (v * 2f).roundToInt() / 2.0
                                        onUpdateDraft { it.copy(limiterMakeupGainDb = snapped) }
                                    },
                                )
                            }
                        }
                    }

                    // Chart 2: Multi-band Crossovers & Makeup Map (shown ONLY when numBands > 1)
                    if (bandsModel.bands.size > 1) {
                        HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.25f))
                        Text(
                            text = stringResource(R.string.acdb_tuner_mbdrc_bands_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        AcdbMbdrcBandsChart(
                            model = bandsModel,
                            selectedBandIndex = safeBandIdx,
                            onSelectBand = onSelectBand,
                            onBandMakeupChange = { idx, makeupDb ->
                                onSelectBand(idx)
                                onUpdateDraft { cur ->
                                    val next = cur.bandOverrides.toMutableMap()
                                    val prev = next[idx] ?: AcdbMbdrcBandDraft()
                                    next[idx] = prev.copy(makeupGainDb = makeupDb)
                                    cur.copy(bandOverrides = next)
                                }
                            },
                            onCrossoverFreqChange = { xoIdx, newHz ->
                                onUpdateDraft { cur ->
                                    val base = (cur.crossoverFreqsHz ?: bandsModel.crossoverFreqsHz).toMutableList()
                                    if (xoIdx in base.indices) {
                                        base[xoIdx] = newHz
                                        cur.copy(crossoverFreqsHz = base)
                                    } else {
                                        cur
                                    }
                                }
                            },
                        )
                        Text(
                            text = stringResource(
                                if (bandsModel.hasEditableCrossovers) {
                                    R.string.acdb_tuner_mbdrc_xover_hint_editable
                                } else {
                                    R.string.acdb_tuner_mbdrc_xover_hint_fixed
                                },
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                        )

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(bandsModel.bands, key = { it.index }) { b ->
                                val rangeText = "${formatFrequencyValue(b.lowFreqHz.toFloat(), 0, compact = true, trimWholeKhz = true, hzSuffix = false)}–" +
                                    formatFrequencyValue(b.highFreqHz.toFloat(), 0, compact = true, trimWholeKhz = true, hzSuffix = false)
                                FilterChip(
                                    selected = b.index == safeBandIdx,
                                    onClick = { haptics.tick(); onSelectBand(b.index) },
                                    label = { Text("B${b.index + 1} · $rangeText") },
                                )
                            }
                        }
                    }

                    // Band compression sliders (works cleanly for both single-band wideband and multi-band selected band)
                    if (activeBandVis != null) {
                        HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.25f))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.acdb_tuner_band_drc_enable, safeBandIdx + 1),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            ExpressiveSwitch(
                                checked = activeBandVis.activeDrcEnabled,
                                onCheckedChange = { on ->
                                    onUpdateDraft { cur ->
                                        val next = cur.bandOverrides.toMutableMap()
                                        val prev = next[safeBandIdx] ?: AcdbMbdrcBandDraft()
                                        next[safeBandIdx] = prev.copy(drcEnabled = on)
                                        cur.copy(bandOverrides = next)
                                    }
                                },
                            )
                        }

                        LabeledSliderRow(
                            label = stringResource(R.string.acdb_tuner_band_makeup),
                            valueText = "${formatSignedDbValue(activeBandVis.activeMakeupDb.toFloat())}\u00A0$unitDb",
                            value = activeBandVis.activeMakeupDb.toFloat().coerceIn(-12f, 12f),
                            range = -12f..12f,
                            onValueChange = { v ->
                                val snapped = (v * 2f).roundToInt() / 2.0
                                onUpdateDraft { cur ->
                                    val next = cur.bandOverrides.toMutableMap()
                                    val prev = next[safeBandIdx] ?: AcdbMbdrcBandDraft()
                                    next[safeBandIdx] = prev.copy(makeupGainDb = snapped)
                                    cur.copy(bandOverrides = next)
                                }
                            },
                        )
                        AnimatedVisibility(
                            visible = activeBandVis.activeDrcEnabled,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut(),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                LabeledSliderRow(
                                    label = stringResource(R.string.acdb_tuner_band_threshold),
                                    valueText = "${activeBandVis.activeThresholdDbfs.roundToInt()}\u00A0$unitDbfs",
                                    value = activeBandVis.activeThresholdDbfs.toFloat().coerceIn(-60f, 0f),
                                    range = -60f..0f,
                                    onValueChange = { v ->
                                        val snapped = v.roundToInt().toDouble()
                                        onUpdateDraft { cur ->
                                            val next = cur.bandOverrides.toMutableMap()
                                            val prev = next[safeBandIdx] ?: AcdbMbdrcBandDraft()
                                            next[safeBandIdx] = prev.copy(downCompThresholdDbfs = snapped)
                                            cur.copy(bandOverrides = next)
                                        }
                                    },
                                )
                                LabeledSliderRow(
                                    label = stringResource(R.string.acdb_tuner_band_ratio),
                                    valueText = String.format(Locale.US, "%.1f:1", activeBandVis.activeRatio.coerceIn(1.0, 20.0)),
                                    value = activeBandVis.activeRatio.toFloat().coerceIn(1f, 20f),
                                    range = 1f..20f,
                                    onValueChange = { v ->
                                        val snapped = (v * 2f).roundToInt() / 2.0
                                        onUpdateDraft { cur ->
                                            val next = cur.bandOverrides.toMutableMap()
                                            val prev = next[safeBandIdx] ?: AcdbMbdrcBandDraft()
                                            next[safeBandIdx] = prev.copy(downCompRatio = snapped)
                                            cur.copy(bandOverrides = next)
                                        }
                                    },
                                )
                            }
                        }
                    }

                    // SAL threshold when SAL is the sole dynamics block (header switch toggles SAL)
                    if (mbdrc == null && sal != null) {
                        val salLim = sal.limiter
                        if (salLim != null) {
                            val salThr = (draft.salThresholdDbfs ?: salLim.thresholdDbfs).toFloat().coerceIn(-24f, 0f)
                            LabeledSliderRow(
                                label = stringResource(R.string.acdb_tuner_sal_threshold),
                                valueText = "${formatDbValue(salThr, signed = false)}\u00A0$unitDbfs",
                                value = salThr,
                                range = -24f..0f,
                                onValueChange = { v ->
                                    val snapped = (v * 2f).roundToInt() / 2.0
                                    onUpdateDraft { it.copy(salBypass = false, salThresholdDbfs = snapped) }
                                },
                            )
                        }
                    }
                }
            }

            // Independent SAL Limiter sub-block when both MBDRC and SAL exist on the tract
            if (mbdrc != null && sal != null) {
                HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.25f))
                SwitchRow(
                    title = stringResource(
                        if (detailedMode) R.string.acdb_tuner_sal_active else R.string.acdb_tuner_sal_active_friendly,
                    ),
                    subtitle = stringResource(
                        if (detailedMode) R.string.acdb_tuner_sal_active_desc else R.string.acdb_tuner_sal_active_desc_friendly,
                    ),
                    checked = isSalActive,
                    onCheckedChange = ::toggleSal,
                )
                val salLim = sal.limiter
                AnimatedVisibility(
                    visible = isSalActive && salLim != null,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    if (salLim != null) {
                        val salThr = (draft.salThresholdDbfs ?: salLim.thresholdDbfs).toFloat().coerceIn(-24f, 0f)
                        LabeledSliderRow(
                            label = stringResource(R.string.acdb_tuner_sal_threshold),
                            valueText = "${formatDbValue(salThr, signed = false)}\u00A0$unitDbfs",
                            value = salThr,
                            range = -24f..0f,
                            onValueChange = { v ->
                                val snapped = (v * 2f).roundToInt() / 2.0
                                onUpdateDraft { it.copy(salBypass = false, salThresholdDbfs = snapped) }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SpeakerProtectionSection(
    sp: AcdbSpeakerProtectionSnapshot,
    draft: AcdbTractTunerDraft,
    onUpdateDraft: ((AcdbTractTunerDraft) -> AcdbTractTunerDraft) -> Unit,
    detailedMode: Boolean,
) {
    val cs = MaterialTheme.colorScheme
    val unitDb = stringResource(R.string.acdb_unit_db)
    val unitMm = stringResource(R.string.acdb_tuner_sp_unit_mm)
    val unitC = stringResource(R.string.acdb_tuner_sp_unit_c)
    val unitW = stringResource(R.string.acdb_tuner_sp_unit_w)

    // Disabling speaker protection is safety-critical: require explicit confirmation (ROADMAP danger rule).
    var showSpDisableConfirm by remember { mutableStateOf(false) }

    val masterOn = draft.spMasterEnabledOverride ?: sp.masterEnabled
    val hpfFeatOn = draft.spHpfEnabledOverride ?: sp.hpfFeatureEnabled
    val thFeatOn = draft.spThermalEnabledOverride ?: sp.thermalFeatureEnabled
    val exFeatOn = draft.spExcursionEnabledOverride ?: sp.excursionFeatureEnabled
    val acmFeatOn = draft.spAcmEnabledOverride ?: sp.acmFeatureEnabled
    val dcExFeatOn = draft.spDcExcursionEnabledOverride ?: (sp.dcExcursionFeatureEnabled ?: false)
    val dcFbFeatOn = draft.spDcFeedbackEnabledOverride ?: (sp.dcFeedbackFeatureEnabled ?: false)
    val linFeatOn = draft.spLinearizationEnabledOverride ?: (sp.linearizationFeatureEnabled ?: false)

    val effectiveOrder = draft.spHpfOrder ?: sp.stockHpfOrder
    val effectiveCutoffHz = draft.spHpfCutoffHz ?: sp.stockHpfCutoffHz ?: 100.0
    val effectiveXmaxMm = draft.spXmaxMm ?: sp.stockXmaxMm ?: 0.5
    val effectiveScaleDb = draft.spExcursionModelScaleDb ?: 0.0
    val effectiveExGainLimitDb = draft.spExcursionGainLimitDb ?: sp.stockExGainLimitDb ?: (if (sp.isAudioReach) -12.0 else -0.5)
    val effectiveTmaxC = draft.spTmaxCelsius ?: sp.stockTmaxCelsius ?: 110.0
    val effectiveTmarginC = draft.spTmarginCelsius ?: sp.stockTmarginCelsius ?: 10.0
    val effectiveMaxPowerW = draft.spMaxPowerWatts ?: sp.stockMaxPowerWatts ?: 4.0
    val effectivePowLimMode = draft.spPowerLimiterMode ?: sp.stockPowerLimiterMode ?: 0

    val chartModel = remember(sp, draft) {
        AcdbTunerCurveMath.computeSpeakerProtectionChart(sp, draft)
    }

    val summarySubtitle = if (!masterOn) {
        stringResource(R.string.acdb_tuner_sp_disabled_desc)
    } else {
        buildList {
            if (hpfFeatOn && effectiveOrder > 0) {
                add("HPF ${effectiveCutoffHz.roundToInt()}\u00A0Hz")
            } else {
                add("HPF ${stringResource(R.string.acdb_tuner_sp_hpf_bypass)}")
            }
            if (sp.hasExcursionModel) {
                add(String.format(Locale.US, "Xmax %.2f\u00A0%s", effectiveXmaxMm, unitMm))
            }
            if (sp.hasThermalModel) {
                add(String.format(Locale.US, "%.0f\u00A0%s", effectiveTmaxC, unitC))
            }
            if (sp.stockMaxPowerWatts != null) {
                add(String.format(Locale.US, "%.1f\u00A0%s", effectiveMaxPowerW, unitW))
            }
        }.joinToString(" · ")
    }

    BentoCard(modifier = Modifier.fillMaxWidth()) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (detailedMode) {
                            stringResource(R.string.acdb_tuner_sp_title_detailed_fmt, sp.spVersionLabel, sp.moduleHexId)
                        } else {
                            stringResource(R.string.acdb_tuner_sp_title)
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = summarySubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                }
                ExpressiveSwitch(
                    checked = masterOn,
                    onCheckedChange = { on ->
                        if (!on && sp.masterEnabled) {
                            // Safety-critical: never disable speaker protection in one tap.
                            showSpDisableConfirm = true
                        } else {
                            onUpdateDraft {
                                it.copy(spMasterEnabledOverride = if (on == sp.masterEnabled) null else on)
                            }
                        }
                    },
                )
            }

            ExpressiveExpandable(visible = masterOn) {
                Column(
                    modifier = Modifier.padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AcdbSpeakerProtectionChart(
                        model = chartModel,
                        isEditable = masterOn,
                        onCutoffFreqChange = { snappedHz ->
                            onUpdateDraft { it.copy(spHpfCutoffHz = snappedHz) }
                        },
                    )

                    // HPF slope selector (Bypass / 12 dB/oct / 24 dB/oct)
                if (sp.hpfConfig != null) {
                    val slopeOptions = listOf(
                        0 to stringResource(R.string.acdb_tuner_sp_hpf_bypass),
                        2 to stringResource(R.string.acdb_tuner_sp_hpf_12db),
                        4 to stringResource(R.string.acdb_tuner_sp_hpf_24db),
                    )
                    val selectedSlopeIdx = slopeOptions.indexOfFirst { it.first == effectiveOrder }.coerceAtLeast(0)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(R.string.acdb_tuner_sp_hpf_slope_label),
                            style = MaterialTheme.typography.labelMedium,
                            color = cs.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold,
                        )
                        ExpressiveConnectedToggleGroup(
                            options = slopeOptions.map { it.second },
                            selectedIndex = selectedSlopeIdx,
                            onSelected = { idx ->
                                val nextOrd = slopeOptions[idx].first
                                onUpdateDraft {
                                    it.copy(
                                        spHpfOrder = nextOrd,
                                        spHpfEnabledOverride = if (nextOrd > 0 && !hpfFeatOn) true else it.spHpfEnabledOverride,
                                    )
                                }
                            },
                        )
                    }

                    if (effectiveOrder > 0 && hpfFeatOn) {
                        LabeledSliderRow(
                            label = stringResource(R.string.acdb_tuner_sp_hpf_cutoff_label),
                            valueText = "${effectiveCutoffHz.roundToInt()}\u00A0Hz",
                            value = effectiveCutoffHz.toFloat().coerceIn(20f, 300f),
                            range = 20f..300f,
                            onValueChange = { v ->
                                val snapped = ((v / 5f).roundToInt() * 5.0).coerceIn(20.0, 300.0)
                                onUpdateDraft { it.copy(spHpfCutoffHz = snapped) }
                            },
                        )
                    }
                }

                // Excursion model parameters (Xmax & model scale)
                if (sp.hasExcursionModel) {
                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.25f))
                    LabeledSliderRow(
                        label = stringResource(R.string.acdb_tuner_sp_xmax_label),
                        valueText = String.format(Locale.US, "%.2f\u00A0%s", effectiveXmaxMm, unitMm),
                        value = effectiveXmaxMm.toFloat().coerceIn(0.20f, 2.00f),
                        range = 0.20f..2.00f,
                        onValueChange = { v ->
                            val snapped = ((v * 50f).roundToInt() / 50.0).coerceIn(0.20, 2.00)
                            onUpdateDraft { it.copy(spXmaxMm = snapped) }
                        },
                    )
                    if (sp.supportsExcursionModelScale) {
                        LabeledSliderRow(
                            label = stringResource(
                                if (sp.isAudioReach) R.string.acdb_tuner_sp_ex_scale_ar_label else R.string.acdb_tuner_sp_ex_scale_label,
                            ),
                            valueText = "${formatSignedDbValue(effectiveScaleDb.toFloat())}\u00A0$unitDb",
                            value = effectiveScaleDb.toFloat().coerceIn(-12f, 12f),
                            range = -12f..12f,
                            onValueChange = { v ->
                                val snapped = (v * 2f).roundToInt() / 2.0
                                onUpdateDraft {
                                    it.copy(spExcursionModelScaleDb = snapped.takeIf { abs(it) >= 0.05 })
                                }
                            },
                        )
                    }
                    if (detailedMode || draft.spExcursionGainLimitDb != null) {
                        val minLim = if (sp.isAudioReach) -24f else -12f
                        LabeledSliderRow(
                            label = stringResource(R.string.acdb_tuner_sp_ex_gain_limit_label),
                            valueText = "${formatSignedDbValue(effectiveExGainLimitDb.toFloat())}\u00A0$unitDb",
                            value = effectiveExGainLimitDb.toFloat().coerceIn(minLim, 0f),
                            range = minLim..0f,
                            onValueChange = { v ->
                                val snapped = (v * 2f).roundToInt() / 2.0
                                onUpdateDraft { it.copy(spExcursionGainLimitDb = snapped) }
                            },
                        )
                    }
                }

                // Thermal model parameters (Tmax / Ttgt & Legacy Tmargin)
                if (sp.hasThermalModel) {
                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.25f))
                    LabeledSliderRow(
                        label = stringResource(
                            if (sp.isAudioReach) R.string.acdb_tuner_sp_ttgt_label else R.string.acdb_tuner_sp_tmax_label,
                        ),
                        valueText = String.format(Locale.US, "%.0f\u00A0%s", effectiveTmaxC, unitC),
                        value = effectiveTmaxC.toFloat().coerceIn(60f, 200f),
                        range = 60f..200f,
                        onValueChange = { v ->
                            val snapped = ((v / 5f).roundToInt() * 5.0).coerceIn(60.0, 200.0)
                            onUpdateDraft { it.copy(spTmaxCelsius = snapped) }
                        },
                    )
                    if (detailedMode && sp.acmConfig != null) {
                        LabeledSliderRow(
                            label = stringResource(R.string.acdb_tuner_sp_tmargin_label),
                            valueText = String.format(Locale.US, "%.0f\u00A0%s", effectiveTmarginC, unitC),
                            value = effectiveTmarginC.toFloat().coerceIn(0f, 40f),
                            range = 0f..40f,
                            onValueChange = { v ->
                                val snapped = v.roundToInt().toDouble().coerceIn(0.0, 40.0)
                                onUpdateDraft { it.copy(spTmarginCelsius = snapped) }
                            },
                        )
                        Text(
                            text = stringResource(
                                R.string.acdb_tuner_sp_tmargin_hint,
                                (effectiveTmaxC - effectiveTmarginC).roundToInt(),
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant,
                        )
                    }
                }

                // AudioReach SP V4/V5/V7 Power Ceiling & Power Limiter Mode
                if (sp.isAudioReach && (sp.stockMaxPowerWatts != null || sp.stockPowerLimiterMode != null)) {
                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.25f))
                    if (sp.stockMaxPowerWatts != null) {
                        LabeledSliderRow(
                            label = stringResource(R.string.acdb_tuner_sp_pmax_label),
                            valueText = String.format(Locale.US, "%.1f\u00A0%s", effectiveMaxPowerW, unitW),
                            value = effectiveMaxPowerW.toFloat().coerceIn(0.5f, 15.0f),
                            range = 0.5f..15.0f,
                            onValueChange = { v ->
                                val snapped = ((v * 2f).roundToInt() / 2.0).coerceIn(0.5, 15.0)
                                onUpdateDraft { it.copy(spMaxPowerWatts = snapped) }
                            },
                        )
                    }
                    val stockPowLim = sp.stockPowerLimiterMode
                    if (stockPowLim != null) {
                        val stockBadge = stringResource(R.string.acdb_tuner_mfc_opt_stock)
                        Text(
                            text = stringResource(R.string.acdb_tuner_sp_powlim_label),
                            style = MaterialTheme.typography.labelMedium,
                            color = cs.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold,
                        )
                        val powLimOptions = listOf(
                            0 to stringResource(R.string.acdb_tuner_sp_powlim_off),
                            1 to stringResource(R.string.acdb_tuner_sp_powlim_mode1),
                            2 to stringResource(R.string.acdb_tuner_sp_powlim_temp),
                            3 to stringResource(R.string.acdb_tuner_sp_powlim_charging),
                        ).map { (modeVal, label) ->
                            ExpressiveDropdownOption(
                                value = modeVal,
                                label = label,
                                badge = if (modeVal == stockPowLim) stockBadge else null,
                            )
                        }
                        ExpressiveDropdownSelector(
                            options = powLimOptions,
                            selectedValue = effectivePowLimMode,
                            onSelected = { modeVal ->
                                onUpdateDraft {
                                    it.copy(spPowerLimiterMode = if (modeVal == stockPowLim) null else modeVal)
                                }
                            },
                            leadingIcon = AppIcons.Tune,
                        )
                    }
                }

                // Protection subsystem bitmask toggles (always available in Friendly & Detailed modes)
                HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.25f))
                Text(
                    text = stringResource(R.string.acdb_tuner_sp_subsystems_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = cs.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                )
                SwitchRow(
                    title = stringResource(R.string.acdb_tuner_sp_feat_hpf),
                    subtitle = stringResource(
                        if (detailedMode) R.string.acdb_tuner_sp_feat_hpf_desc else R.string.acdb_tuner_sp_feat_hpf_desc_friendly,
                    ),
                    checked = hpfFeatOn,
                    onCheckedChange = { on ->
                        onUpdateDraft {
                            it.copy(spHpfEnabledOverride = if (on == sp.hpfFeatureEnabled) null else on)
                        }
                    },
                )
                SwitchRow(
                    title = stringResource(R.string.acdb_tuner_sp_feat_excursion),
                    subtitle = stringResource(
                        when {
                            sp.isAudioReach -> R.string.acdb_tuner_sp_feat_excursion_desc_ar
                            detailedMode -> R.string.acdb_tuner_sp_feat_excursion_desc
                            else -> R.string.acdb_tuner_sp_feat_excursion_desc_friendly
                        },
                    ),
                    checked = exFeatOn,
                    onCheckedChange = { on ->
                        onUpdateDraft {
                            it.copy(spExcursionEnabledOverride = if (on == sp.excursionFeatureEnabled) null else on)
                        }
                    },
                )
                SwitchRow(
                    title = stringResource(R.string.acdb_tuner_sp_feat_thermal),
                    subtitle = stringResource(
                        if (detailedMode) R.string.acdb_tuner_sp_feat_thermal_desc else R.string.acdb_tuner_sp_feat_thermal_desc_friendly,
                    ),
                    checked = thFeatOn,
                    onCheckedChange = { on ->
                        onUpdateDraft {
                            it.copy(spThermalEnabledOverride = if (on == sp.thermalFeatureEnabled) null else on)
                        }
                    },
                )
                if (!sp.isAudioReach) {
                    SwitchRow(
                        title = stringResource(R.string.acdb_tuner_sp_feat_acm),
                        subtitle = stringResource(
                            if (detailedMode) R.string.acdb_tuner_sp_feat_acm_desc else R.string.acdb_tuner_sp_feat_acm_desc_friendly,
                        ),
                        checked = acmFeatOn,
                        onCheckedChange = { on ->
                            onUpdateDraft {
                                it.copy(spAcmEnabledOverride = if (on == sp.acmFeatureEnabled) null else on)
                            }
                        },
                    )
                } else {
                    sp.dcExcursionFeatureEnabled?.let { stockDcEx ->
                        if (detailedMode || draft.spDcExcursionEnabledOverride != null) {
                            SwitchRow(
                                title = stringResource(R.string.acdb_tuner_sp_feat_dc_ex),
                                subtitle = stringResource(R.string.acdb_tuner_sp_feat_dc_ex_desc),
                                checked = dcExFeatOn,
                                onCheckedChange = { on ->
                                    onUpdateDraft {
                                        it.copy(spDcExcursionEnabledOverride = if (on == stockDcEx) null else on)
                                    }
                                },
                            )
                        }
                    }
                    sp.dcFeedbackFeatureEnabled?.let { stockDcFb ->
                        if (detailedMode || draft.spDcFeedbackEnabledOverride != null) {
                            SwitchRow(
                                title = stringResource(R.string.acdb_tuner_sp_feat_dc_fb),
                                subtitle = stringResource(R.string.acdb_tuner_sp_feat_dc_fb_desc),
                                checked = dcFbFeatOn,
                                onCheckedChange = { on ->
                                    onUpdateDraft {
                                        it.copy(spDcFeedbackEnabledOverride = if (on == stockDcFb) null else on)
                                    }
                                },
                            )
                        }
                    }
                    sp.linearizationFeatureEnabled?.let { stockLin ->
                        if (detailedMode || draft.spLinearizationEnabledOverride != null) {
                            SwitchRow(
                                title = stringResource(R.string.acdb_tuner_sp_feat_lin),
                                subtitle = stringResource(R.string.acdb_tuner_sp_feat_lin_desc),
                                checked = linFeatOn,
                                onCheckedChange = { on ->
                                    onUpdateDraft {
                                        it.copy(spLinearizationEnabledOverride = if (on == stockLin) null else on)
                                    }
                                },
                            )
                        }
                    }
                }
                }
            }
        }
    }

    if (showSpDisableConfirm) {
        AppAdaptiveDialog(
            title = stringResource(R.string.acdb_tuner_sp_disable_confirm_title),
            text = stringResource(R.string.acdb_tuner_sp_disable_confirm_body),
            confirmLabel = stringResource(R.string.acdb_tuner_sp_disable_confirm_action),
            onConfirm = {
                showSpDisableConfirm = false
                onUpdateDraft { it.copy(spMasterEnabledOverride = false) }
            },
            dismissLabel = stringResource(R.string.action_cancel),
            onDismiss = { showSpDisableConfirm = false },
            isDestructive = true,
            icon = AppIcons.Shield,
        )
    }
}

@Composable
private fun ParametricIirEqSection(
    tractSnap: AcdbTractSnapshot,
    draft: AcdbTractTunerDraft,
    selectedBandIndex: Int?,
    onSelectBand: (Int?) -> Unit,
    onUpdateDraft: ((AcdbTractTunerDraft) -> AcdbTractTunerDraft) -> Unit,
    detailedMode: Boolean,
) {
    val iir = tractSnap.iir ?: return
    val safeSelectedIdx = selectedBandIndex?.takeIf { it in draft.eqBands.indices }
        ?: if (draft.eqBands.isNotEmpty()) 0 else null

    val eqModel = remember(iir, draft, safeSelectedIdx) {
        AcdbTunerCurveMath.computeEqResponse(iir, draft, safeSelectedIdx)
    }
    val targetModuleLabel = when (iir.kind) {
        AcdbIirKind.AUDIO_REACH_MSIIR -> stringResource(R.string.acdb_tuner_eq_target_msiir)
        AcdbIirKind.POPLESS_EQ -> stringResource(R.string.acdb_tuner_eq_target_popless)
        AcdbIirKind.LEGACY_IIR -> stringResource(R.string.acdb_tuner_eq_target_legacy)
    }

    val isEqModuleOn = draft.effectiveEqEnabled(iir)
    BentoCard(modifier = Modifier.fillMaxWidth()) {
        IirEqEditorBody(
            title = stringResource(R.string.acdb_tuner_eq_title),
            iir = iir,
            targetBadgeLabel = targetModuleLabel,
            eqModel = eqModel,
            isModuleEnabled = isEqModuleOn,
            eqMode = draft.eqMode,
            eqPregainDeltaDb = draft.eqPregainDeltaDb,
            eqBands = draft.eqBands,
            selectedBandIndex = safeSelectedIdx,
            detailedMode = detailedMode,
            onSelectBand = onSelectBand,
            onToggleModule = { on ->
                onUpdateDraft { cur ->
                    val stockOn = iir.isStockEffectivelyEnabled
                    if (on) {
                        cur.copy(
                            eqEnabledOverride = if (stockOn) null else true,
                            eqActive = true,
                        )
                    } else {
                        if (stockOn) {
                            cur.copy(eqEnabledOverride = false, eqActive = false)
                        } else {
                            cur.copy(
                                eqEnabledOverride = null,
                                eqActive = false,
                                eqPregainDeltaDb = 0.0,
                                eqBands = emptyList(),
                            )
                        }
                    }
                }
            },
            onChangeMode = { nextMode -> onUpdateDraft { it.copy(eqActive = true, eqMode = nextMode) } },
            onChangePregain = { snapped -> onUpdateDraft { it.copy(eqActive = true, eqPregainDeltaDb = snapped) } },
            onChangeBands = { nextBands -> onUpdateDraft { it.copy(eqActive = true, eqBands = nextBands) } },
            onQuickFlatten = {
                onUpdateDraft {
                    it.copy(
                        eqActive = true,
                        eqMode = AcdbIirPatchMode.FLATTEN_BYPASS,
                    )
                }
            },
        )
    }
}

@Composable
private fun IirEqEditorBody(
    title: String,
    iir: AcdbIirSnapshot,
    targetBadgeLabel: String,
    eqModel: AcdbEqChartModel,
    isModuleEnabled: Boolean,
    eqMode: AcdbIirPatchMode,
    eqPregainDeltaDb: Double,
    eqBands: List<RbjFilterSpec>,
    selectedBandIndex: Int?,
    detailedMode: Boolean,
    onSelectBand: (Int?) -> Unit,
    onToggleModule: (Boolean) -> Unit,
    onChangeMode: (AcdbIirPatchMode) -> Unit,
    onChangePregain: (Double) -> Unit,
    onChangeBands: (List<RbjFilterSpec>) -> Unit,
    onQuickFlatten: (() -> Unit)? = null,
) {
    val cs = MaterialTheme.colorScheme
    val haptics = rememberAppHaptics()
    val unitDb = stringResource(R.string.acdb_unit_db)
    val safeSelectedIdx = selectedBandIndex?.takeIf { it in eqBands.indices }
        ?: if (eqBands.isNotEmpty()) 0 else null
    val isEditableBands = isModuleEnabled && eqMode != AcdbIirPatchMode.FLATTEN_BYPASS

    val stockStatusText = if (isModuleEnabled && iir.activeStockStageCount > 0) {
        stringResource(R.string.acdb_tuner_eq_stock_stages, iir.activeStockStageCount)
    } else {
        null
    }

    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                if (stockStatusText != null) {
                    Text(
                        text = stockStatusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                }
                if (detailedMode) {
                    AcdbBlockPill(
                        text = targetBadgeLabel,
                        stockEnabled = isModuleEnabled,
                    )
                }
            }
            ExpressiveSwitch(
                checked = isModuleEnabled,
                onCheckedChange = onToggleModule,
            )
        }

        ExpressiveExpandable(visible = isModuleEnabled) {
            Column(
                modifier = Modifier.padding(top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AcdbIirResponseChart(
                    model = eqModel,
                    userBands = if (isEditableBands) eqBands else emptyList(),
                    selectedBandIndex = safeSelectedIdx,
                    isEditable = isEditableBands,
                    onSelectBand = { onSelectBand(it) },
                    onDragBand = { idx, freqHz, gainDb ->
                        val list = eqBands.toMutableList()
                        if (idx in list.indices) {
                            list[idx] = list[idx].copy(frequencyHz = freqHz, gainDb = gainDb)
                            onChangeBands(list)
                        }
                    },
                )

                if (iir.isStockEffectivelyEnabled && iir.activeStockStageCount > 0 && eqMode != AcdbIirPatchMode.FLATTEN_BYPASS && onQuickFlatten != null) {
                    FilledTonalButton(
                        onClick = {
                            haptics.click()
                            onQuickFlatten()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Icon(AppIcons.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.acdb_tuner_eq_quick_flatten))
                    }
                }

                if (detailedMode || iir.activeStockStageCount > 0 || eqMode == AcdbIirPatchMode.FLATTEN_BYPASS) {
                val modes = listOf(
                    AcdbIirPatchMode.APPEND_CASCADE to stringResource(R.string.acdb_tuner_eq_mode_append),
                    AcdbIirPatchMode.REPLACE_CASCADE to stringResource(R.string.acdb_tuner_eq_mode_replace),
                    AcdbIirPatchMode.FLATTEN_BYPASS to stringResource(R.string.acdb_tuner_eq_mode_flatten),
                )
                val selectedModeIdx = modes.indexOfFirst { it.first == eqMode }.coerceAtLeast(0)
                ExpressiveConnectedToggleGroup(
                    options = modes.map { it.second },
                    selectedIndex = selectedModeIdx,
                    onSelected = { idx -> onChangeMode(modes[idx].first) },
                )
            }

            LabeledSliderRow(
                label = stringResource(R.string.acdb_tuner_eq_pregain),
                valueText = "${formatSignedDbValue(eqPregainDeltaDb.toFloat())}\u00A0$unitDb",
                value = eqPregainDeltaDb.toFloat().coerceIn(-12f, 12f),
                range = -12f..12f,
                onValueChange = { v ->
                    val snapped = (v * 2f).roundToInt() / 2.0
                    onChangePregain(snapped)
                },
            )

            if (isEditableBands) {
                val addBandAction = {
                    haptics.click()
                    val newIdx = eqBands.size
                    val defaultFreq = NEW_BAND_DEFAULT_FREQS.getOrElse(newIdx) { 1000.0 }
                    onChangeBands(
                        eqBands + RbjFilterSpec(
                            type = RbjFilterType.PEAKING,
                            frequencyHz = defaultFreq,
                            gainDb = 0.0,
                            q = 1.0,
                        ),
                    )
                    onSelectBand(newIdx)
                }

                if (eqBands.isEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.acdb_tuner_eq_empty_flat_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                        )
                        FilledTonalButton(
                            onClick = addBandAction,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text(stringResource(R.string.acdb_tuner_eq_add_band))
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LazyRow(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            itemsIndexed(
                                items = eqBands,
                                key = { idx, _ -> "eq_band_$idx" },
                                contentType = { _, _ -> "eq_band" },
                            ) { idx, spec ->
                                FilterChip(
                                    selected = idx == safeSelectedIdx,
                                    onClick = { haptics.tick(); onSelectBand(idx) },
                                    label = {
                                        Text(
                                            "#${idx + 1} · ${formatFrequencyValue(spec.frequencyHz.toFloat(), 0, compact = true, trimWholeKhz = true, hzSuffix = false)}",
                                        )
                                    },
                                )
                            }
                        }
                        if (eqBands.size < 8) {
                            IconButton(onClick = addBandAction) {
                                Icon(AppIcons.Add, contentDescription = stringResource(R.string.acdb_tuner_eq_add_band))
                            }
                        }
                    }
                }

                if (safeSelectedIdx != null && safeSelectedIdx in eqBands.indices) {
                    val spec = eqBands[safeSelectedIdx]
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = cs.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.acdb_tuner_eq_band_header, safeSelectedIdx + 1),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                IconButton(
                                    onClick = {
                                        haptics.click()
                                        val remainingCount = (eqBands.size - 1).coerceAtLeast(0)
                                        val next = eqBands.toMutableList()
                                        if (safeSelectedIdx in next.indices) next.removeAt(safeSelectedIdx)
                                        onChangeBands(next)
                                        onSelectBand(if (remainingCount > 0) (safeSelectedIdx - 1).coerceAtLeast(0) else null)
                                    },
                                ) {
                                    Icon(AppIcons.Delete, contentDescription = stringResource(R.string.acdb_tuner_eq_remove_band))
                                }
                            }

                            Text(
                                text = stringResource(R.string.acdb_tuner_eq_filter_type_label),
                                style = MaterialTheme.typography.labelMedium,
                                color = cs.onSurfaceVariant,
                                fontWeight = FontWeight.SemiBold,
                            )
                            val filterOptions = FRIENDLY_FILTER_TYPES.map { ft ->
                                ExpressiveDropdownOption(
                                    value = ft,
                                    label = stringResource(filterTypeLabelRes(ft)),
                                )
                            }
                            ExpressiveDropdownSelector(
                                options = filterOptions,
                                selectedValue = spec.type,
                                onSelected = { ft ->
                                    val list = eqBands.toMutableList()
                                    if (safeSelectedIdx in list.indices) {
                                        list[safeSelectedIdx] = list[safeSelectedIdx].copy(type = ft)
                                        onChangeBands(list)
                                    }
                                },
                                leadingIcon = AppIcons.Tune,
                            )

                            val logMin = ln(20.0)
                            val logMax = ln(20_000.0)
                            val freqNorm = ((ln(spec.frequencyHz.coerceIn(20.0, 20_000.0)) - logMin) / (logMax - logMin))
                                .toFloat().coerceIn(0f, 1f)
                            LabeledSliderRow(
                                label = stringResource(R.string.acdb_tuner_eq_freq),
                                valueText = formatFrequencyValue(spec.frequencyHz.toFloat(), 1, trimWholeKhz = true),
                                value = freqNorm,
                                range = 0f..1f,
                                onValueChange = { t ->
                                    val raw = exp(logMin + t.toDouble() * (logMax - logMin))
                                    val snapped = when {
                                        raw >= 2000.0 -> (raw / 50.0).roundToInt() * 50.0
                                        raw >= 500.0 -> (raw / 10.0).roundToInt() * 10.0
                                        else -> raw.roundToInt().toDouble()
                                    }.coerceIn(20.0, 20_000.0)
                                    val list = eqBands.toMutableList()
                                    if (safeSelectedIdx in list.indices) {
                                        list[safeSelectedIdx] = list[safeSelectedIdx].copy(frequencyHz = snapped)
                                        onChangeBands(list)
                                    }
                                },
                            )

                            val supportsGain = spec.type in setOf(
                                RbjFilterType.PEAKING,
                                RbjFilterType.LOW_SHELF,
                                RbjFilterType.HIGH_SHELF,
                            )
                            if (supportsGain) {
                                LabeledSliderRow(
                                    label = stringResource(R.string.acdb_tuner_eq_gain),
                                    valueText = "${formatSignedDbValue(spec.gainDb.toFloat())}\u00A0$unitDb",
                                    value = spec.gainDb.toFloat().coerceIn(-18f, 18f),
                                    range = -18f..18f,
                                    onValueChange = { v ->
                                        val snapped = (v * 10f).roundToInt() / 10.0
                                        val list = eqBands.toMutableList()
                                        if (safeSelectedIdx in list.indices) {
                                            list[safeSelectedIdx] = list[safeSelectedIdx].copy(gainDb = snapped)
                                            onChangeBands(list)
                                        }
                                    },
                                )
                            }

                            LabeledSliderRow(
                                label = stringResource(R.string.acdb_tuner_eq_q),
                                valueText = String.format(Locale.US, "%.2f", spec.q.coerceIn(0.3, 10.0)),
                                value = spec.q.toFloat().coerceIn(0.3f, 10f),
                                range = 0.3f..10f,
                                onValueChange = { v ->
                                    val snapped = (v * 20f).roundToInt() / 20.0
                                    val list = eqBands.toMutableList()
                                    if (safeSelectedIdx in list.indices) {
                                        list[safeSelectedIdx] = list[safeSelectedIdx].copy(q = snapped)
                                        onChangeBands(list)
                                    }
                                },
                            )
                        }
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun MfcFormatSection(
    mfc: AcdbMfcSnapshot,
    draft: AcdbTractTunerDraft,
    onUpdateDraft: ((AcdbTractTunerDraft) -> AcdbTractTunerDraft) -> Unit,
    detailedMode: Boolean,
) {
    val cs = MaterialTheme.colorScheme

    val normalizedStockBit = if (mfc.stockBitWidth <= 0) -1 else mfc.stockBitWidth
    val normalizedStockRate = if (mfc.stockSampleRateHz <= 0) -1 else mfc.stockSampleRateHz

    val stockRateText = if (normalizedStockRate <= 0) {
        stringResource(R.string.acdb_tuner_mfc_opt_auto)
    } else {
        formatFrequencyValue(normalizedStockRate.toFloat(), decimals = 1, trimWholeKhz = true)
    }
    val stockBitsText = if (normalizedStockBit <= 0) {
        stringResource(R.string.acdb_tuner_mfc_opt_auto)
    } else {
        stringResource(R.string.acdb_tuner_mfc_bits_fmt, normalizedStockBit)
    }

    val bitOptions = remember(normalizedStockBit) {
        if (normalizedStockBit in MFC_BIT_CANDIDATES) {
            MFC_BIT_CANDIDATES.map<Int, Int?> { it }
        } else {
            listOf<Int?>(null) + MFC_BIT_CANDIDATES
        }
    }
    val rateOptions = remember(normalizedStockRate) {
        if (normalizedStockRate in MFC_RATE_CANDIDATES) {
            MFC_RATE_CANDIDATES.map<Int, Int?> { it }
        } else {
            listOf<Int?>(null) + MFC_RATE_CANDIDATES
        }
    }

    val stockBadgeText = stringResource(R.string.acdb_tuner_mfc_opt_stock)
    val autoShortText = stringResource(R.string.acdb_tuner_mfc_opt_auto_short)
    val autoLongText = stringResource(R.string.acdb_tuner_mfc_opt_auto)

    val effectiveBit = draft.mfcBitWidth ?: if (normalizedStockBit in MFC_BIT_CANDIDATES) normalizedStockBit else null
    val selectedBitIndex = bitOptions.indexOf(effectiveBit).coerceAtLeast(0)

    val effectiveRate = draft.mfcSampleRateHz ?: if (normalizedStockRate in MFC_RATE_CANDIDATES) normalizedStockRate else null

    val showAdvancedResampler = (mfc.stockDynamicResampler != null || mfc.stockResamplerQuality != null) &&
        (detailedMode || draft.mfcDynamicResampler != null || draft.mfcResamplerQuality != null)

    BentoCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(
                        if (detailedMode) R.string.acdb_tuner_mfc_title else R.string.acdb_tuner_mfc_title_friendly,
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = if (detailedMode && mfc.clampedViaMtluTag) {
                        stringResource(R.string.acdb_tuner_mfc_stock_fmt_mtlu, stockRateText, stockBitsText)
                    } else {
                        stringResource(R.string.acdb_tuner_mfc_stock_fmt, stockRateText, stockBitsText)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
            }

            Text(
                text = stringResource(R.string.acdb_tuner_mfc_bit_label),
                style = MaterialTheme.typography.labelMedium,
                color = cs.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold,
            )
            ExpressiveConnectedToggleGroup(
                options = bitOptions.map { bw ->
                    when (bw) {
                        null -> stockBadgeText
                        -1 -> autoShortText
                        else -> bw.toString()
                    }
                },
                selectedIndex = selectedBitIndex,
                onSelected = { idx ->
                    val bw = bitOptions.getOrNull(idx)
                    val isStockOpt = bw == null || bw == normalizedStockBit
                    onUpdateDraft { it.copy(mfcBitWidth = if (isStockOpt) null else bw) }
                },
                height = 40.dp,
            )

            Spacer(Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.acdb_tuner_mfc_rate_label),
                style = MaterialTheme.typography.labelMedium,
                color = cs.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold,
            )
            val rateDropdownOptions = rateOptions.map { sr ->
                val isStockOpt = sr == normalizedStockRate
                val label = when (sr) {
                    null -> stockBadgeText
                    -1 -> autoLongText
                    else -> formatFrequencyValue(sr.toFloat(), decimals = 1, trimWholeKhz = true)
                }
                val badge = when {
                    sr != null && sr >= 96_000 -> "Hi-Res"
                    isStockOpt -> stockBadgeText
                    else -> null
                }
                val subtitle = if (isStockOpt && badge != stockBadgeText) stockBadgeText else null
                ExpressiveDropdownOption(
                    value = sr,
                    label = label,
                    subtitle = subtitle,
                    badge = badge,
                )
            }
            ExpressiveDropdownSelector(
                options = rateDropdownOptions,
                selectedValue = effectiveRate,
                onSelected = { sr ->
                    val isStockOpt = sr == null || sr == normalizedStockRate
                    onUpdateDraft { it.copy(mfcSampleRateHz = if (isStockOpt) null else sr) }
                },
                leadingIcon = AppIcons.GraphicEq,
                monoValue = true,
            )

            if (showAdvancedResampler) {
                HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.25f))
                val stockDyn = mfc.stockDynamicResampler
                if (stockDyn != null) {
                    Text(
                        text = stringResource(R.string.acdb_tuner_mfc_dyn_resamp_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = cs.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold,
                    )
                    val curDyn = draft.mfcDynamicResampler ?: stockDyn
                    ExpressiveConnectedToggleGroup(
                        options = MFC_DYN_RESAMP_CANDIDATES.map { mode ->
                            val base = stringResource(
                                if (mode == 0) R.string.acdb_tuner_mfc_dyn_off else R.string.acdb_tuner_mfc_dyn_on,
                            )
                            if (mode == stockDyn) stringResource(R.string.acdb_tuner_chip_with_stock, base) else base
                        },
                        selectedIndex = MFC_DYN_RESAMP_CANDIDATES.indexOf(curDyn).coerceAtLeast(0),
                        onSelected = { idx ->
                            val mode = MFC_DYN_RESAMP_CANDIDATES.getOrElse(idx) { stockDyn }
                            onUpdateDraft { it.copy(mfcDynamicResampler = if (mode == stockDyn) null else mode) }
                        },
                        height = 40.dp,
                    )
                }

                val stockQual = mfc.stockResamplerQuality
                if (stockQual != null) {
                    Text(
                        text = stringResource(R.string.acdb_tuner_mfc_quality_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = cs.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold,
                    )
                    val curQual = draft.mfcResamplerQuality ?: stockQual
                    ExpressiveConnectedToggleGroup(
                        options = MFC_QUALITY_CANDIDATES.map { q ->
                            val base = when (q) {
                                0 -> "FIR"
                                1 -> "IIR"
                                2 -> stringResource(R.string.acdb_tuner_mfc_quality_iir_pref)
                                else -> stringResource(R.string.acdb_tuner_mfc_quality_fmt, q)
                            }
                            if (q == stockQual) "$base*" else base
                        },
                        selectedIndex = MFC_QUALITY_CANDIDATES.indexOf(curQual).coerceAtLeast(0),
                        onSelected = { idx ->
                            val q = MFC_QUALITY_CANDIDATES.getOrElse(idx) { stockQual }
                            onUpdateDraft { it.copy(mfcResamplerQuality = if (q == stockQual) null else q) }
                        },
                        height = 40.dp,
                    )
                }
            }
        }
    }
}

@Composable
private fun LegacyThdResamplerSection(
    legacyResampler: AcdbLegacyResamplerSnapshot,
    draft: AcdbTractTunerDraft,
    onUpdateDraft: ((AcdbTractTunerDraft) -> AcdbTractTunerDraft) -> Unit,
    detailedMode: Boolean,
) {
    val cs = MaterialTheme.colorScheme
    val stockMode = legacyResampler.stockDynamicMode
    val stockDelay = legacyResampler.stockDelayType

    val stockModeLabel = stringResource(
        if (stockMode == 0) R.string.acdb_tuner_legacy_resamp_mode_generic
        else R.string.acdb_tuner_legacy_resamp_mode_dynamic,
    )
    val stockDelayLabel = stringResource(
        if (stockDelay == 0) R.string.acdb_tuner_legacy_resamp_delay_high
        else R.string.acdb_tuner_legacy_resamp_delay_low,
    )

    val effectiveMode = draft.legacyResamplerMode ?: stockMode

    BentoCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.acdb_tuner_legacy_resamp_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = stringResource(
                        R.string.acdb_tuner_legacy_resamp_stock_fmt,
                        stockModeLabel,
                        stockDelayLabel,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
                if (detailedMode) {
                    Text(
                        text = stringResource(R.string.acdb_tuner_legacy_resamp_module_fmt),
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                }
            }

            Text(
                text = stringResource(R.string.acdb_tuner_legacy_resamp_mode_label),
                style = MaterialTheme.typography.labelMedium,
                color = cs.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold,
            )
            ExpressiveConnectedToggleGroup(
                options = LEGACY_RESAMP_MODE_CANDIDATES.map { mode ->
                    val base = stringResource(
                        if (mode == 0) R.string.acdb_tuner_legacy_resamp_mode_generic
                        else R.string.acdb_tuner_legacy_resamp_mode_dynamic,
                    )
                    if (mode == stockMode) stringResource(R.string.acdb_tuner_chip_with_stock, base) else base
                },
                selectedIndex = LEGACY_RESAMP_MODE_CANDIDATES.indexOf(effectiveMode).coerceAtLeast(0),
                onSelected = { idx ->
                    val mode = LEGACY_RESAMP_MODE_CANDIDATES.getOrElse(idx) { stockMode }
                    onUpdateDraft { it.copy(legacyResamplerMode = if (mode == stockMode) null else mode) }
                },
                height = 40.dp,
            )

            if (effectiveMode != 0) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.acdb_tuner_legacy_resamp_delay_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = cs.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                )
                val curDelay = draft.legacyResamplerDelayType ?: stockDelay
                ExpressiveConnectedToggleGroup(
                    options = LEGACY_RESAMP_DELAY_CANDIDATES.map { delay ->
                        val base = stringResource(
                            if (delay == 0) R.string.acdb_tuner_legacy_resamp_delay_high
                            else R.string.acdb_tuner_legacy_resamp_delay_low,
                        )
                        if (delay == stockDelay && legacyResampler.isStockDynamic) {
                            stringResource(R.string.acdb_tuner_chip_with_stock, base)
                        } else {
                            base
                        }
                    },
                    selectedIndex = LEGACY_RESAMP_DELAY_CANDIDATES.indexOf(curDelay).coerceAtLeast(0),
                    onSelected = { idx ->
                        val delay = LEGACY_RESAMP_DELAY_CANDIDATES.getOrElse(idx) { stockDelay }
                        onUpdateDraft {
                            it.copy(legacyResamplerDelayType = if (delay == stockDelay) null else delay)
                        }
                    },
                    height = 40.dp,
                )
            }
        }
    }
}

@Composable
private fun VolumeControlBody(
    gain: AcdbGainSnapshot,
    gainDeltaDb: Double,
    stereoBalanceDb: Double,
    volCurveMidLiftDb: Double,
    volRampPeriodMs: Int?,
    volRampCurve: Int?,
    isSpeakerTract: Boolean,
    detailedMode: Boolean,
    onChangeGainDelta: (Double) -> Unit,
    onChangeStereoBalance: (Double) -> Unit,
    onChangeVolCurveMidLift: (Double) -> Unit,
    onChangeVolRampPeriod: (Int?) -> Unit,
    onChangeVolRampCurve: (Int?) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val unitDb = stringResource(R.string.acdb_unit_db)
    val volCurveModel = remember(gain, volCurveMidLiftDb, gainDeltaDb) {
        AcdbTunerCurveMath.computeVolumeStepsCurve(gain, gainDeltaDb, volCurveMidLiftDb)
    }

    if (gain.supportsGainOffset) {
        LabeledSliderRow(
            label = stringResource(R.string.acdb_tuner_gain_offset),
            valueText = "${formatSignedDbValue(gainDeltaDb.toFloat())}\u00A0$unitDb",
            value = gainDeltaDb.toFloat().coerceIn(-12f, 12f),
            range = -12f..12f,
            onValueChange = { v ->
                val snapped = (v * 2f).roundToInt() / 2.0
                onChangeGainDelta(snapped)
            },
        )
        if (detailedMode) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(
                        R.string.acdb_tuner_gain_stock_hint,
                        formatSignedDbValue(gain.baselineGainDb.toFloat()),
                    ),
                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                    color = cs.onSurfaceVariant,
                )
                if (gain.volumeStepCount > 1 && gain.volumeMinDb != null && gain.volumeMaxDb != null) {
                    Text(
                        text = stringResource(
                            R.string.acdb_tuner_gain_vol_steps_hint,
                            gain.volumeStepCount,
                            formatSignedDbValue(gain.volumeMinDb!!.toFloat()),
                            formatSignedDbValue(gain.volumeMaxDb!!.toFloat()),
                        ),
                        style = MaterialTheme.typography.labelSmall.tabularMono(),
                        color = cs.onSurfaceVariant,
                    )
                }
            }
        }
    }

    if (gain.supportsStereoBalance) {
        val balVal = stereoBalanceDb.toFloat().coerceIn(-12f, 12f)
        val balText = when {
            abs(balVal) < 0.05f -> stringResource(R.string.acdb_tuner_stereo_balance_center)
            balVal < 0f -> "L +${formatDbValue(abs(balVal), signed = false)}\u00A0$unitDb"
            else -> "R +${formatDbValue(balVal, signed = false)}\u00A0$unitDb"
        }
        val balTitleRes = if (isSpeakerTract) {
            R.string.acdb_tuner_stereo_balance_spk
        } else {
            R.string.acdb_tuner_stereo_balance_lr
        }
        LabeledSliderRow(
            label = stringResource(balTitleRes),
            valueText = balText,
            value = balVal,
            range = -12f..12f,
            onValueChange = { v ->
                val snapped = (v * 2f).roundToInt() / 2.0
                onChangeStereoBalance(snapped)
            },
        )
    }

    if (volCurveModel.stockStepsDb.size >= 3) {
        HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.25f))
        Text(
            text = stringResource(R.string.acdb_tuner_vol_curve_title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        AcdbVolumeStepsChart(
            model = volCurveModel,
            onMidLiftChange = onChangeVolCurveMidLift,
        )
        LabeledSliderRow(
            label = stringResource(R.string.acdb_tuner_vol_curve_mid_lift),
            valueText = "${formatSignedDbValue(volCurveMidLiftDb.toFloat())}\u00A0$unitDb",
            value = volCurveMidLiftDb.toFloat().coerceIn(-12f, 12f),
            range = -12f..12f,
            onValueChange = { v ->
                val snapped = (v * 2f).roundToInt() / 2.0
                onChangeVolCurveMidLift(snapped)
            },
        )
    }

    val stockRampMs = gain.stockRampPeriodMs
    if (stockRampMs != null) {
        if (gain.supportsGainOffset || gain.supportsStereoBalance || volCurveModel.stockStepsDb.size >= 3) {
            HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.25f))
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = stringResource(
                    if (detailedMode) R.string.acdb_tuner_ramp_label else R.string.acdb_tuner_ramp_label_friendly,
                ),
                style = MaterialTheme.typography.labelMedium,
                color = cs.onSurface,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(R.string.acdb_tuner_ramp_hint),
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
            )
        }
        val rampOptions = remember(stockRampMs) {
            if (stockRampMs in VOL_RAMP_CANDIDATES_MS) {
                VOL_RAMP_CANDIDATES_MS.map<Int, Int?> { it }
            } else {
                listOf<Int?>(null) + VOL_RAMP_CANDIDATES_MS
            }
        }
        val stockBadge = stringResource(R.string.acdb_tuner_mfc_opt_stock)
        val effectiveRamp = volRampPeriodMs ?: if (stockRampMs in VOL_RAMP_CANDIDATES_MS) stockRampMs else null
        val rampDropdownOptions = rampOptions.map { ms ->
            val isStockOpt = ms == stockRampMs
            val label = when (ms) {
                null -> stringResource(R.string.acdb_tuner_ramp_stock_fmt, stockRampMs)
                0 -> stringResource(R.string.acdb_tuner_ramp_instant)
                else -> stringResource(R.string.acdb_tuner_ramp_ms_fmt, ms)
            }
            ExpressiveDropdownOption(
                value = ms,
                label = label,
                badge = if (isStockOpt) stockBadge else null,
            )
        }
        ExpressiveDropdownSelector(
            options = rampDropdownOptions,
            selectedValue = effectiveRamp,
            onSelected = { ms ->
                val isStockOpt = ms == null || ms == stockRampMs
                onChangeVolRampPeriod(if (isStockOpt) null else ms)
            },
            leadingIcon = AppIcons.Tune,
            monoValue = true,
        )

        val stockCurve = gain.stockRampCurve
        if (stockCurve != null && (detailedMode || volRampCurve != null)) {
            Text(
                text = stringResource(R.string.acdb_tuner_ramp_curve_label),
                style = MaterialTheme.typography.labelMedium,
                color = cs.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold,
            )
            val curCurve = volRampCurve ?: stockCurve
            ExpressiveConnectedToggleGroup(
                options = VOL_RAMP_CURVE_CANDIDATES.map { curve ->
                    val base = stringResource(
                        if (curve == 0) R.string.acdb_tuner_ramp_curve_linear else R.string.acdb_tuner_ramp_curve_exp_db,
                    )
                    if (curve == stockCurve) stringResource(R.string.acdb_tuner_chip_with_stock, base) else base
                },
                selectedIndex = VOL_RAMP_CURVE_CANDIDATES.indexOf(curCurve).coerceAtLeast(0),
                onSelected = { idx ->
                    val curve = VOL_RAMP_CURVE_CANDIDATES.getOrElse(idx) { stockCurve }
                    onChangeVolRampCurve(if (curve == stockCurve) null else curve)
                },
                height = 40.dp,
            )
        }
    }
}

@Composable
private fun GainAndBassSection(
    tractSnap: AcdbTractSnapshot,
    draft: AcdbTractTunerDraft,
    onUpdateDraft: ((AcdbTractTunerDraft) -> AcdbTractTunerDraft) -> Unit,
    detailedMode: Boolean,
) {
    val cs = MaterialTheme.colorScheme
    val unitDb = stringResource(R.string.acdb_unit_db)
    val gain = tractSnap.gain
    val pbe = tractSnap.pbe

    val sectionTitleRes = when {
        detailedMode -> R.string.acdb_tuner_gain_bass_title
        pbe != null -> R.string.acdb_tuner_gain_bass_title_friendly
        else -> R.string.acdb_tuner_gain_title_friendly
    }

    BentoCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = stringResource(sectionTitleRes),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )

            if (gain != null) {
                VolumeControlBody(
                    gain = gain,
                    gainDeltaDb = draft.gainDeltaDb,
                    stereoBalanceDb = draft.stereoBalanceDb,
                    volCurveMidLiftDb = draft.volCurveMidLiftDb,
                    volRampPeriodMs = draft.volRampPeriodMs,
                    volRampCurve = draft.volRampCurve,
                    isSpeakerTract = tractSnap.category == AcdbTractCategory.SPEAKER,
                    detailedMode = detailedMode,
                    onChangeGainDelta = { v -> onUpdateDraft { it.copy(gainDeltaDb = v) } },
                    onChangeStereoBalance = { v -> onUpdateDraft { it.copy(stereoBalanceDb = v) } },
                    onChangeVolCurveMidLift = { v -> onUpdateDraft { it.copy(volCurveMidLiftDb = v) } },
                    onChangeVolRampPeriod = { v -> onUpdateDraft { it.copy(volRampPeriodMs = v) } },
                    onChangeVolRampCurve = { v -> onUpdateDraft { it.copy(volRampCurve = v) } },
                )
            }

            if (pbe != null) {
                if (gain != null) HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.25f))

                val pbeCfg = pbe.pbeConfig
                if (pbeCfg != null || pbe.pbeEnabled != null) {
                    val stockPbeOn = pbe.pbeEnabled ?: false
                    val isPbeOn = draft.pbeEnabledOverride ?: stockPbeOn
                    SwitchRow(
                        title = stringResource(R.string.acdb_tuner_pbe_enable),
                        subtitle = stringResource(R.string.acdb_tuner_pbe_enable_desc),
                        checked = isPbeOn,
                        onCheckedChange = { on ->
                            onUpdateDraft { cur ->
                                if (!on && !stockPbeOn) {
                                    cur.copy(
                                        pbeEnabledOverride = null,
                                        pbeRealBassMixRatio = null,
                                        pbeBassColorRatio = null,
                                        pbeMakeupGainDb = null,
                                    )
                                } else {
                                    cur.copy(pbeEnabledOverride = if (on == stockPbeOn) null else on)
                                }
                            }
                        },
                    )
                        ExpressiveExpandable(visible = pbeCfg != null && isPbeOn) {
                            if (pbeCfg != null) {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    val mix = ((draft.pbeRealBassMixRatio ?: pbeCfg.realBassMixRatio) * 100.0).toFloat().coerceIn(0f, 100f)
                                    LabeledSliderRow(
                                        label = stringResource(R.string.acdb_tuner_pbe_mix),
                                        valueText = "${mix.roundToInt()}%",
                                        value = mix,
                                        range = 0f..100f,
                                        onValueChange = { v ->
                                            onUpdateDraft { it.copy(pbeRealBassMixRatio = v.roundToInt() / 100.0) }
                                        },
                                    )
                                    val color = ((draft.pbeBassColorRatio ?: pbeCfg.bassColorRatio) * 100.0).toFloat().coerceIn(0f, 100f)
                                    LabeledSliderRow(
                                        label = stringResource(R.string.acdb_tuner_pbe_color),
                                        valueText = "${color.roundToInt()}%",
                                        value = color,
                                        range = 0f..100f,
                                        onValueChange = { v ->
                                            onUpdateDraft { it.copy(pbeBassColorRatio = v.roundToInt() / 100.0) }
                                        },
                                    )
                                    val pbeMakeup = (draft.pbeMakeupGainDb ?: pbeCfg.makeupGainDb).toFloat().coerceIn(-6f, 18f)
                                    LabeledSliderRow(
                                        label = stringResource(R.string.acdb_tuner_pbe_makeup),
                                        valueText = "${formatSignedDbValue(pbeMakeup)}\u00A0$unitDb",
                                        value = pbeMakeup,
                                        range = -6f..18f,
                                        onValueChange = { v ->
                                            val snapped = (v * 2f).roundToInt() / 2.0
                                            onUpdateDraft { it.copy(pbeMakeupGainDb = snapped) }
                                        },
                                    )
                                }
                            }
                        }
                    }

                    val stockBassBoost = pbe.bassBoostStrength
                    if (stockBassBoost != null || pbe.bassBoostEnabled != null) {
                        val stockBbOn = pbe.bassBoostEnabled ?: false
                        val isBbOn = draft.bassBoostEnabledOverride ?: (if (draft.bassBoostStrength != null) true else stockBbOn)
                        SwitchRow(
                            title = stringResource(R.string.acdb_tuner_bass_boost_enable),
                            subtitle = stringResource(
                                if (detailedMode) R.string.acdb_tuner_bass_boost_enable_desc else R.string.acdb_tuner_bass_boost_enable_desc_friendly,
                            ),
                            checked = isBbOn,
                            onCheckedChange = { on ->
                                onUpdateDraft { cur ->
                                    if (!on && !stockBbOn) {
                                        cur.copy(bassBoostEnabledOverride = null, bassBoostStrength = null)
                                    } else {
                                        cur.copy(bassBoostEnabledOverride = if (on == stockBbOn) null else on)
                                    }
                                }
                            },
                        )
                        ExpressiveExpandable(visible = isBbOn && stockBassBoost != null) {
                            if (stockBassBoost != null) {
                                val bb = (draft.bassBoostStrength ?: stockBassBoost).toFloat().coerceIn(0f, 1000f)
                                LabeledSliderRow(
                                    label = stringResource(R.string.acdb_tuner_bass_boost_strength),
                                    valueText = "${bb.roundToInt()}",
                                    value = bb,
                                    range = 0f..1000f,
                                    onValueChange = { v ->
                                        val snapped = (v / 10f).roundToInt() * 10
                                        onUpdateDraft { it.copy(bassBoostEnabledOverride = true, bassBoostStrength = snapped) }
                                    },
                                )
                            }
                        }
                    }

                    val stockVirt = pbe.virtualizerStrength
                    if (stockVirt != null || pbe.virtualizerEnabled != null) {
                        val stockVirtOn = pbe.virtualizerEnabled ?: false
                        val isVirtOn = draft.virtualizerEnabledOverride ?: (if (draft.virtualizerStrength != null) true else stockVirtOn)
                        SwitchRow(
                            title = stringResource(R.string.acdb_tuner_virtualizer_enable),
                            subtitle = stringResource(
                                if (detailedMode) R.string.acdb_tuner_virtualizer_enable_desc else R.string.acdb_tuner_virtualizer_enable_desc_friendly,
                            ),
                            checked = isVirtOn,
                            onCheckedChange = { on ->
                                onUpdateDraft { cur ->
                                    if (!on && !stockVirtOn) {
                                        cur.copy(virtualizerEnabledOverride = null, virtualizerStrength = null)
                                    } else {
                                        cur.copy(virtualizerEnabledOverride = if (on == stockVirtOn) null else on)
                                    }
                                }
                            },
                        )
                        AnimatedVisibility(
                            visible = isVirtOn && stockVirt != null,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut(),
                        ) {
                            if (stockVirt != null) {
                                val virt = (draft.virtualizerStrength ?: stockVirt).toFloat().coerceIn(0f, 1000f)
                                LabeledSliderRow(
                                    label = stringResource(R.string.acdb_tuner_virtualizer_strength),
                                    valueText = "${virt.roundToInt()}",
                                    value = virt,
                                    range = 0f..1000f,
                                    onValueChange = { v ->
                                        val snapped = (v / 10f).roundToInt() * 10
                                        onUpdateDraft { it.copy(virtualizerEnabledOverride = true, virtualizerStrength = snapped) }
                                    },
                                )
                            }
                        }
                    }
            }
        }
    }
}

@Composable
private fun AudioSphereSection(
    audioSphere: AcdbAudioSphereSnapshot,
    draft: AcdbTractTunerDraft,
    onUpdateDraft: ((AcdbTractTunerDraft) -> AcdbTractTunerDraft) -> Unit,
    detailedMode: Boolean,
) {
    val cs = MaterialTheme.colorScheme
    val stockOn = audioSphere.enabled
    val isOn = draft.audioSphereEnabledOverride ?: (if (draft.audioSphereStrength != null) true else stockOn)

    BentoCard(modifier = Modifier.fillMaxWidth()) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = stringResource(R.string.acdb_tuner_audiosphere_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = stringResource(
                            if (detailedMode) {
                                R.string.acdb_tuner_audiosphere_desc_detailed
                            } else {
                                R.string.acdb_tuner_audiosphere_desc
                            },
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                }
                ExpressiveSwitch(
                    checked = isOn,
                    onCheckedChange = { on ->
                        onUpdateDraft { cur ->
                            if (!on && !stockOn) {
                                cur.copy(audioSphereEnabledOverride = null, audioSphereStrength = null)
                            } else {
                                cur.copy(audioSphereEnabledOverride = if (on == stockOn) null else on)
                            }
                        }
                    },
                )
            }

            ExpressiveExpandable(visible = isOn) {
                Box(modifier = Modifier.padding(top = 12.dp)) {
                    val strengthVal = (draft.audioSphereStrength ?: audioSphere.strength).toFloat().coerceIn(0f, 1000f)
                    LabeledSliderRow(
                        label = stringResource(R.string.acdb_tuner_audiosphere_strength),
                        valueText = "${strengthVal.roundToInt()}",
                        value = strengthVal,
                        range = 0f..1000f,
                        onValueChange = { v ->
                            val snapped = (v / 10f).roundToInt() * 10
                            onUpdateDraft { cur ->
                                cur.copy(
                                    audioSphereEnabledOverride = if (stockOn) cur.audioSphereEnabledOverride else true,
                                    audioSphereStrength = if (snapped == audioSphere.strength) null else snapped,
                                )
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun SharedDeepBufferSection(
    sharedSnap: AcdbSharedStreamPpSnapshot,
    draft: AcdbSharedStreamPpDraft,
    onUpdateDraft: ((AcdbSharedStreamPpDraft) -> AcdbSharedStreamPpDraft) -> Unit,
    detailedMode: Boolean,
) {
    val cs = MaterialTheme.colorScheme
    val haptics = rememberAppHaptics()
    val sgListText = remember(sharedSnap.subgraphHexIds) {
        sharedSnap.subgraphHexIds.take(4).joinToString(", ")
    }
    var expanded by rememberSaveable { mutableStateOf(draft.hasDeepBufferEdits) }

    BentoCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = cs.surfaceContainerLow,
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        haptics.tick()
                        expanded = !expanded
                    }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = stringResource(
                            if (detailedMode) {
                                R.string.acdb_tuner_shared_deep_title
                            } else {
                                R.string.acdb_tuner_shared_deep_title_friendly
                            },
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = if (detailedMode) {
                            stringResource(R.string.acdb_tuner_shared_deep_desc_detailed, sgListText)
                        } else {
                            stringResource(R.string.acdb_tuner_shared_deep_desc_friendly)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                }
                ExpressiveExpandChevron(
                    expanded = expanded,
                    tint = cs.onSurfaceVariant,
                    size = 20.dp,
                )
            }

            ExpressiveExpandable(visible = expanded) {
                Column(
                    modifier = Modifier.padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val sharedGain = sharedSnap.sharedGain
                    if (sharedGain != null) {
                        HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.25f))
                        VolumeControlBody(
                            gain = sharedGain,
                            gainDeltaDb = draft.gainDeltaDb,
                            stereoBalanceDb = draft.stereoBalanceDb,
                            volCurveMidLiftDb = draft.volCurveMidLiftDb,
                            volRampPeriodMs = draft.volRampPeriodMs,
                            volRampCurve = draft.volRampCurve,
                            isSpeakerTract = false,
                            detailedMode = detailedMode,
                            onChangeGainDelta = { v -> onUpdateDraft { it.copy(gainDeltaDb = v) } },
                            onChangeStereoBalance = { v -> onUpdateDraft { it.copy(stereoBalanceDb = v) } },
                            onChangeVolCurveMidLift = { v -> onUpdateDraft { it.copy(volCurveMidLiftDb = v) } },
                            onChangeVolRampPeriod = { v -> onUpdateDraft { it.copy(volRampPeriodMs = v) } },
                            onChangeVolRampCurve = { v -> onUpdateDraft { it.copy(volRampCurve = v) } },
                        )
                    }

                    val softPause = sharedSnap.softPause
                    if (softPause != null) {
                        HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.25f))
                        SoftPauseControlBody(
                            softPause = softPause,
                            rampMsOverride = draft.softPauseRampMs,
                            rampCurveOverride = draft.softPauseRampCurve,
                            detailedMode = detailedMode,
                            onChangeRampMs = { v -> onUpdateDraft { it.copy(softPauseRampMs = v) } },
                            onChangeRampCurve = { v -> onUpdateDraft { it.copy(softPauseRampCurve = v) } },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SoftPauseControlBody(
    softPause: AcdbSoftPauseSnapshot,
    rampMsOverride: Int?,
    rampCurveOverride: Int?,
    detailedMode: Boolean,
    onChangeRampMs: (Int?) -> Unit,
    onChangeRampCurve: (Int?) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val stockMs = softPause.rampDownMs.takeIf { it > 0 } ?: softPause.rampUpMs
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = stringResource(
                if (detailedMode) R.string.acdb_tuner_soft_pause_label_detailed else R.string.acdb_tuner_soft_pause_label,
            ),
            style = MaterialTheme.typography.labelMedium,
            color = cs.onSurface,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = stringResource(R.string.acdb_tuner_soft_pause_hint),
            style = MaterialTheme.typography.bodySmall,
            color = cs.onSurfaceVariant,
        )
    }
    val rampOptions = remember(stockMs) {
        if (stockMs in SOFT_PAUSE_RAMP_CANDIDATES_MS) {
            SOFT_PAUSE_RAMP_CANDIDATES_MS.map<Int, Int?> { it }
        } else {
            listOf<Int?>(null) + SOFT_PAUSE_RAMP_CANDIDATES_MS
        }
    }
    val stockBadge = stringResource(R.string.acdb_tuner_mfc_opt_stock)
    val effectiveMs = rampMsOverride ?: if (stockMs in SOFT_PAUSE_RAMP_CANDIDATES_MS) stockMs else null
    val dropdownOptions = rampOptions.map { ms ->
        val isStockOpt = ms == stockMs
        val label = when (ms) {
            null -> stringResource(R.string.acdb_tuner_ramp_stock_fmt, stockMs)
            0 -> stringResource(R.string.acdb_tuner_ramp_instant)
            else -> stringResource(R.string.acdb_tuner_ramp_ms_fmt, ms)
        }
        ExpressiveDropdownOption(
            value = ms,
            label = label,
            badge = if (isStockOpt) stockBadge else null,
        )
    }
    ExpressiveDropdownSelector(
        options = dropdownOptions,
        selectedValue = effectiveMs,
        onSelected = { ms ->
            val isStockOpt = ms == null || ms == stockMs
            onChangeRampMs(if (isStockOpt) null else ms)
        },
        leadingIcon = AppIcons.Pause,
        monoValue = true,
    )

    val stockCurve = softPause.rampDownCurve.coerceIn(0, 1)
    if (detailedMode || rampCurveOverride != null) {
        Text(
            text = stringResource(R.string.acdb_tuner_soft_pause_curve_label),
            style = MaterialTheme.typography.labelMedium,
            color = cs.onSurfaceVariant,
            fontWeight = FontWeight.SemiBold,
        )
        val curCurve = rampCurveOverride ?: stockCurve
        ExpressiveConnectedToggleGroup(
            options = VOL_RAMP_CURVE_CANDIDATES.map { curve ->
                val base = stringResource(
                    if (curve == 0) R.string.acdb_tuner_ramp_curve_linear else R.string.acdb_tuner_ramp_curve_exp_db,
                )
                if (curve == stockCurve) stringResource(R.string.acdb_tuner_chip_with_stock, base) else base
            },
            selectedIndex = VOL_RAMP_CURVE_CANDIDATES.indexOf(curCurve).coerceAtLeast(0),
            onSelected = { idx ->
                val curve = VOL_RAMP_CURVE_CANDIDATES.getOrElse(idx) { stockCurve }
                onChangeRampCurve(if (curve == stockCurve) null else curve)
            },
            height = 40.dp,
        )
    }
}

@Composable
private fun reverbPresetLabel(presetId: Int): String = when (presetId) {
    0 -> stringResource(R.string.acdb_tuner_reverb_preset_custom)
    3 -> stringResource(R.string.acdb_tuner_reverb_preset_concert_hall)
    14 -> stringResource(R.string.acdb_tuner_reverb_preset_living_room)
    15 -> stringResource(R.string.acdb_tuner_reverb_preset_small_room)
    16 -> stringResource(R.string.acdb_tuner_reverb_preset_medium_room)
    17 -> stringResource(R.string.acdb_tuner_reverb_preset_large_room)
    18 -> stringResource(R.string.acdb_tuner_reverb_preset_medium_hall)
    19 -> stringResource(R.string.acdb_tuner_reverb_preset_large_hall)
    20 -> stringResource(R.string.acdb_tuner_reverb_preset_plate)
    else -> stringResource(R.string.acdb_tuner_reverb_preset_id_fmt, presetId)
}

@Composable
private fun SharedStreamPpSection(
    sharedSnap: AcdbSharedStreamPpSnapshot,
    draft: AcdbSharedStreamPpDraft,
    selectedEqBandIndex: Int?,
    onSelectEqBand: (Int?) -> Unit,
    onUpdateDraft: ((AcdbSharedStreamPpDraft) -> AcdbSharedStreamPpDraft) -> Unit,
    detailedMode: Boolean,
) {
    val cs = MaterialTheme.colorScheme
    val haptics = rememberAppHaptics()
    val unitDb = stringResource(R.string.acdb_unit_db)
    val onLabel = stringResource(R.string.acdb_tuner_stock_on)
    val offLabel = stringResource(R.string.acdb_tuner_stock_off)
    val sgListText = remember(sharedSnap.subgraphHexIds) {
        sharedSnap.subgraphHexIds.take(4).joinToString(", ")
    }
    var expanded by rememberSaveable { mutableStateOf(draft.hasOffloadEdits) }

    BentoCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = cs.surfaceContainerLow,
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        haptics.tick()
                        expanded = !expanded
                    }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = stringResource(
                            if (detailedMode) {
                                R.string.acdb_tuner_shared_stream_title
                            } else {
                                R.string.acdb_tuner_shared_stream_title_friendly
                            },
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = if (detailedMode) {
                            stringResource(R.string.acdb_tuner_shared_stream_warn, sgListText)
                        } else {
                            stringResource(R.string.acdb_tuner_shared_stream_desc_friendly)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                }
                ExpressiveExpandChevron(
                    expanded = expanded,
                    tint = cs.onSurfaceVariant,
                    size = 20.dp,
                )
            }

            ExpressiveExpandable(visible = expanded) {
                Column(
                    modifier = Modifier.padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (detailedMode) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            sharedSnap.blocks.forEach { blk ->
                                val status = when (blk.stockEnabled) {
                                    true -> " · $onLabel"
                                    false -> " · $offLabel"
                                    null -> ""
                                }
                                AcdbBlockPill(
                                    text = "${blk.shortName}$status",
                                    isVendorCustom = blk.isVendorCustom,
                                    stockEnabled = blk.stockEnabled,
                                )
                            }
                        }
                    }

                    // 1. Offload Popless EQ interactive frequency response chart & RBJ editor
                    val sharedIir = sharedSnap.iir
                    if (sharedIir != null) {
                        HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.25f))
                        val safeSelectedIdx = selectedEqBandIndex?.takeIf { it in draft.eqBands.indices }
                            ?: if (draft.eqBands.isNotEmpty()) 0 else null
                        val sharedEqModel = remember(sharedIir, draft, safeSelectedIdx) {
                            AcdbTunerCurveMath.computeSharedEqResponse(sharedIir, draft, safeSelectedIdx)
                        }
                        IirEqEditorBody(
                            title = stringResource(
                                if (detailedMode) R.string.acdb_tuner_shared_eq_title else R.string.acdb_tuner_shared_eq_title_friendly,
                            ),
                            iir = sharedIir,
                            targetBadgeLabel = stringResource(R.string.acdb_tuner_shared_eq_scope_badge),
                            eqModel = sharedEqModel,
                            isModuleEnabled = draft.effectiveEqEnabled(sharedIir),
                            eqMode = draft.eqMode,
                            eqPregainDeltaDb = draft.eqPregainDeltaDb,
                            eqBands = draft.eqBands,
                            selectedBandIndex = safeSelectedIdx,
                            detailedMode = detailedMode,
                            onSelectBand = onSelectEqBand,
                            onToggleModule = { on ->
                                onUpdateDraft { cur ->
                                    val stockOn = sharedIir.isStockEffectivelyEnabled
                                    if (on) {
                                        cur.copy(
                                            eqEnabledOverride = if (stockOn) null else true,
                                            eqActive = true,
                                        )
                                    } else {
                                        if (stockOn) {
                                            cur.copy(eqEnabledOverride = false, eqActive = false)
                                        } else {
                                            cur.copy(
                                                eqEnabledOverride = null,
                                                eqActive = false,
                                                eqPregainDeltaDb = 0.0,
                                                eqBands = emptyList(),
                                            )
                                        }
                                    }
                                }
                            },
                            onChangeMode = { nextMode -> onUpdateDraft { it.copy(eqActive = true, eqMode = nextMode) } },
                            onChangePregain = { snapped -> onUpdateDraft { it.copy(eqActive = true, eqPregainDeltaDb = snapped) } },
                            onChangeBands = { nextBands -> onUpdateDraft { it.copy(eqActive = true, eqBands = nextBands) } },
                        )
                    }

                    val pbe = sharedSnap.pbe
                    if (pbe != null) {
                        HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.25f))
                        val pbeCfg = pbe.pbeConfig
                        if (pbeCfg != null || pbe.pbeEnabled != null) {
                            val stockPbeOn = pbe.pbeEnabled ?: false
                            val isPbeOn = draft.pbeEnabledOverride ?: stockPbeOn
                            SwitchRow(
                                title = stringResource(R.string.acdb_tuner_pbe_enable),
                                subtitle = stringResource(R.string.acdb_tuner_pbe_enable_desc),
                                checked = isPbeOn,
                                onCheckedChange = { on ->
                                    onUpdateDraft { cur ->
                                        if (!on && !stockPbeOn) {
                                            cur.copy(
                                                pbeEnabledOverride = null,
                                                pbeRealBassMixRatio = null,
                                                pbeBassColorRatio = null,
                                                pbeMakeupGainDb = null,
                                            )
                                        } else {
                                            cur.copy(pbeEnabledOverride = if (on == stockPbeOn) null else on)
                                        }
                                    }
                                },
                            )
                            AnimatedVisibility(
                                visible = pbeCfg != null && isPbeOn,
                                enter = expandVertically() + fadeIn(),
                                exit = shrinkVertically() + fadeOut(),
                            ) {
                                if (pbeCfg != null) {
                                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        val mix = ((draft.pbeRealBassMixRatio ?: pbeCfg.realBassMixRatio) * 100.0).toFloat().coerceIn(0f, 100f)
                                        LabeledSliderRow(
                                            label = stringResource(R.string.acdb_tuner_pbe_mix),
                                            valueText = "${mix.roundToInt()}%",
                                            value = mix,
                                            range = 0f..100f,
                                            onValueChange = { v ->
                                                onUpdateDraft { it.copy(pbeRealBassMixRatio = v.roundToInt() / 100.0) }
                                            },
                                        )
                                        val color = ((draft.pbeBassColorRatio ?: pbeCfg.bassColorRatio) * 100.0).toFloat().coerceIn(0f, 100f)
                                        LabeledSliderRow(
                                            label = stringResource(R.string.acdb_tuner_pbe_color),
                                            valueText = "${color.roundToInt()}%",
                                            value = color,
                                            range = 0f..100f,
                                            onValueChange = { v ->
                                                onUpdateDraft { it.copy(pbeBassColorRatio = v.roundToInt() / 100.0) }
                                            },
                                        )
                                        val pbeMakeup = (draft.pbeMakeupGainDb ?: pbeCfg.makeupGainDb).toFloat().coerceIn(-6f, 18f)
                                        LabeledSliderRow(
                                            label = stringResource(R.string.acdb_tuner_pbe_makeup),
                                            valueText = "${formatSignedDbValue(pbeMakeup)}\u00A0$unitDb",
                                            value = pbeMakeup,
                                            range = -6f..18f,
                                            onValueChange = { v ->
                                                val snapped = (v * 2f).roundToInt() / 2.0
                                                onUpdateDraft { it.copy(pbeMakeupGainDb = snapped) }
                                            },
                                        )
                                    }
                                }
                            }
                        }

                        // Explicit Bass Boost switch: hides strength 1000 slider while OFF
                        val stockBb = pbe.bassBoostStrength
                        if (stockBb != null || pbe.bassBoostEnabled != null) {
                            val stockBbOn = pbe.bassBoostEnabled ?: false
                            val isBbOn = draft.bassBoostEnabledOverride ?: (if (draft.bassBoostStrength != null) true else stockBbOn)
                            SwitchRow(
                                title = stringResource(R.string.acdb_tuner_bass_boost_enable),
                                subtitle = stringResource(
                                    if (detailedMode) {
                                        R.string.acdb_tuner_bass_boost_enable_desc
                                    } else {
                                        R.string.acdb_tuner_bass_boost_enable_desc_friendly
                                    },
                                ),
                                checked = isBbOn,
                                onCheckedChange = { on ->
                                    onUpdateDraft { cur ->
                                        if (!on && !stockBbOn) {
                                            cur.copy(bassBoostEnabledOverride = null, bassBoostStrength = null)
                                        } else {
                                            cur.copy(bassBoostEnabledOverride = if (on == stockBbOn) null else on)
                                        }
                                    }
                                },
                            )
                            AnimatedVisibility(
                                visible = isBbOn && stockBb != null,
                                enter = expandVertically() + fadeIn(),
                                exit = shrinkVertically() + fadeOut(),
                            ) {
                                if (stockBb != null) {
                                    val bb = (draft.bassBoostStrength ?: stockBb).toFloat().coerceIn(0f, 1000f)
                                    LabeledSliderRow(
                                        label = stringResource(R.string.acdb_tuner_bass_boost_strength),
                                        valueText = "${bb.roundToInt()}",
                                        value = bb,
                                        range = 0f..1000f,
                                        onValueChange = { v ->
                                            val snapped = (v / 10f).roundToInt() * 10
                                            onUpdateDraft { it.copy(bassBoostEnabledOverride = true, bassBoostStrength = snapped) }
                                        },
                                    )
                                }
                            }
                        }

                        // Explicit Virtualizer switch: hides strength 1000 slider while OFF
                        val stockVirt = pbe.virtualizerStrength
                        if (stockVirt != null || pbe.virtualizerEnabled != null) {
                            val stockVirtOn = pbe.virtualizerEnabled ?: false
                            val isVirtOn = draft.virtualizerEnabledOverride ?: (if (draft.virtualizerStrength != null) true else stockVirtOn)
                            SwitchRow(
                                title = stringResource(R.string.acdb_tuner_virtualizer_enable),
                                subtitle = stringResource(
                                    if (detailedMode) {
                                        R.string.acdb_tuner_virtualizer_enable_desc
                                    } else {
                                        R.string.acdb_tuner_virtualizer_enable_desc_friendly
                                    },
                                ),
                                checked = isVirtOn,
                                onCheckedChange = { on ->
                                    onUpdateDraft { cur ->
                                        if (!on && !stockVirtOn) {
                                            cur.copy(virtualizerEnabledOverride = null, virtualizerStrength = null)
                                        } else {
                                            cur.copy(virtualizerEnabledOverride = if (on == stockVirtOn) null else on)
                                        }
                                    }
                                },
                            )
                            AnimatedVisibility(
                                visible = isVirtOn && stockVirt != null,
                                enter = expandVertically() + fadeIn(),
                                exit = shrinkVertically() + fadeOut(),
                            ) {
                                if (stockVirt != null) {
                                    val virt = (draft.virtualizerStrength ?: stockVirt).toFloat().coerceIn(0f, 1000f)
                                    LabeledSliderRow(
                                        label = stringResource(R.string.acdb_tuner_virtualizer_strength),
                                        valueText = "${virt.roundToInt()}",
                                        value = virt,
                                        range = 0f..1000f,
                                        onValueChange = { v ->
                                            val snapped = (v / 10f).roundToInt() * 10
                                            onUpdateDraft { it.copy(virtualizerEnabledOverride = true, virtualizerStrength = snapped) }
                                        },
                                    )
                                }
                            }
                        }
                    }

                    // Hardware ADSP Reverb (0x07001059) with preset & wet mix controls
                    val reverb = sharedSnap.reverb
                    if (reverb != null) {
                        HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.25f))
                        val stockReverbOn = reverb.enabled
                        val isReverbOn = draft.reverbEnabledOverride
                            ?: (if (draft.reverbPreset != null || draft.reverbWetMix != null) true else stockReverbOn)
                        SwitchRow(
                            title = stringResource(R.string.acdb_tuner_reverb_enable),
                            subtitle = stringResource(
                                if (detailedMode) {
                                    R.string.acdb_tuner_reverb_enable_desc
                                } else {
                                    R.string.acdb_tuner_reverb_enable_desc_friendly
                                },
                            ),
                            checked = isReverbOn,
                            onCheckedChange = { on ->
                                onUpdateDraft { cur ->
                                    if (!on && !stockReverbOn) {
                                        cur.copy(
                                            reverbEnabledOverride = null,
                                            reverbPreset = null,
                                            reverbWetMix = null,
                                        )
                                    } else {
                                        cur.copy(reverbEnabledOverride = if (on == stockReverbOn) null else on)
                                    }
                                }
                            },
                        )
                        AnimatedVisibility(
                            visible = isReverbOn && (reverb.preset != null || reverb.wetMix != null),
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut(),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                val stockPreset = reverb.preset
                                if (stockPreset != null) {
                                    Text(
                                        text = stringResource(R.string.acdb_tuner_reverb_preset_label),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = cs.onSurfaceVariant,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    val stockBadge = stringResource(R.string.acdb_tuner_mfc_opt_stock)
                                    val presetList = remember(stockPreset) {
                                        if (stockPreset in REVERB_PRESET_CANDIDATES) {
                                            REVERB_PRESET_CANDIDATES
                                        } else {
                                            listOf(stockPreset) + REVERB_PRESET_CANDIDATES
                                        }
                                    }
                                    val curPreset = draft.reverbPreset ?: stockPreset
                                    val presetOptions = presetList.map { pid ->
                                        ExpressiveDropdownOption(
                                            value = pid,
                                            label = reverbPresetLabel(pid),
                                            badge = if (pid == stockPreset) stockBadge else null,
                                        )
                                    }
                                    ExpressiveDropdownSelector(
                                        options = presetOptions,
                                        selectedValue = curPreset,
                                        onSelected = { pid ->
                                            onUpdateDraft { cur ->
                                                cur.copy(
                                                    reverbEnabledOverride = if (stockReverbOn) cur.reverbEnabledOverride else true,
                                                    reverbPreset = if (pid == stockPreset) null else pid,
                                                )
                                            }
                                        },
                                        leadingIcon = AppIcons.Tune,
                                    )
                                }
                                val stockWet = reverb.wetMix
                                if (stockWet != null) {
                                    val wetVal = (draft.reverbWetMix ?: stockWet).toFloat().coerceIn(0f, 1000f)
                                    val wetPct = (wetVal / 10f).roundToInt()
                                    LabeledSliderRow(
                                        label = stringResource(R.string.acdb_tuner_reverb_wet_mix),
                                        valueText = "$wetPct%",
                                        value = wetVal,
                                        range = 0f..1000f,
                                        onValueChange = { v ->
                                            val snapped = (v / 10f).roundToInt() * 10
                                            onUpdateDraft { cur ->
                                                cur.copy(
                                                    reverbEnabledOverride = if (stockReverbOn) cur.reverbEnabledOverride else true,
                                                    reverbWetMix = if (snapped == stockWet) null else snapped,
                                                )
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        ExpressiveSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun LabeledSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium.tabularMono(),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
            )
        }
        ExpressiveSlider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
        )
    }
}

@Composable
private fun GlobalResamplerSection(
    snapshot: AcdbGlobalResamplerSnapshot,
    selectedPreset: AcdbGlobalResamplerPreset?,
    onSelectPreset: (AcdbGlobalResamplerPreset?) -> Unit,
    detailedMode: Boolean,
) {
    val cs = MaterialTheme.colorScheme
    val stockBadge = stringResource(R.string.acdb_tuner_mfc_opt_stock)
    val dominantLabel = resamplerPresetLabel(snapshot.dominantPreset)

    val options = listOf(
        ExpressiveDropdownOption<AcdbGlobalResamplerPreset?>(
            value = null,
            label = stringResource(R.string.acdb_tuner_global_resamp_opt_stock),
            subtitle = stringResource(R.string.acdb_tuner_global_resamp_stock_sub, dominantLabel),
            badge = stockBadge,
        ),
        ExpressiveDropdownOption<AcdbGlobalResamplerPreset?>(
            value = AcdbGlobalResamplerPreset.DYNAMIC_FIR_SMOOTH,
            label = stringResource(R.string.acdb_tuner_global_resamp_opt_dyn_smooth),
            subtitle = stringResource(R.string.acdb_tuner_global_resamp_opt_dyn_smooth_sub),
            badge = "Hi-Fi",
        ),
        ExpressiveDropdownOption<AcdbGlobalResamplerPreset?>(
            value = AcdbGlobalResamplerPreset.DYNAMIC_FIR_LOW_DELAY,
            label = stringResource(R.string.acdb_tuner_global_resamp_opt_dyn_low_delay),
            subtitle = stringResource(R.string.acdb_tuner_global_resamp_opt_dyn_low_delay_sub),
        ),
        ExpressiveDropdownOption<AcdbGlobalResamplerPreset?>(
            value = AcdbGlobalResamplerPreset.HW_FIR,
            label = stringResource(R.string.acdb_tuner_global_resamp_opt_hw_fir),
            subtitle = stringResource(R.string.acdb_tuner_global_resamp_opt_hw_fir_sub),
        ),
        ExpressiveDropdownOption<AcdbGlobalResamplerPreset?>(
            value = AcdbGlobalResamplerPreset.GENERIC_FIR,
            label = stringResource(R.string.acdb_tuner_global_resamp_opt_generic_fir),
        ),
        ExpressiveDropdownOption<AcdbGlobalResamplerPreset?>(
            value = AcdbGlobalResamplerPreset.IIR_LOW_POWER,
            label = stringResource(R.string.acdb_tuner_global_resamp_opt_iir),
            subtitle = stringResource(R.string.acdb_tuner_global_resamp_opt_iir_sub),
        ),
    )

    BentoCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(R.string.acdb_tuner_global_resamp_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = stringResource(
                            R.string.acdb_tuner_global_resamp_subtitle,
                            snapshot.totalPlaybackSubgraphs,
                            snapshot.totalPlaybackRecords,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                }
                if (selectedPreset != null) {
                    StatusPill(
                        text = stringResource(R.string.acdb_tuner_stock_on),
                        color = cs.onPrimaryContainer,
                        containerColor = cs.primaryContainer,
                    )
                }
            }

            ExpressiveDropdownSelector(
                options = options,
                selectedValue = selectedPreset,
                onSelected = onSelectPreset,
                leadingIcon = AppIcons.Tune,
            )

            Text(
                text = if (detailedMode) {
                    stringResource(
                        R.string.acdb_tuner_global_resamp_stats_detailed,
                        snapshot.stockGenericFirCount,
                        snapshot.stockDynamicFirCount,
                        snapshot.stockHwFirCount,
                        snapshot.stockIirCount,
                    )
                } else {
                    stringResource(R.string.acdb_tuner_global_resamp_scope_note)
                },
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun resamplerPresetLabel(preset: AcdbGlobalResamplerPreset): String = when (preset) {
    AcdbGlobalResamplerPreset.DYNAMIC_FIR_SMOOTH -> stringResource(R.string.acdb_tuner_global_resamp_opt_dyn_smooth)
    AcdbGlobalResamplerPreset.DYNAMIC_FIR_LOW_DELAY -> stringResource(R.string.acdb_tuner_global_resamp_opt_dyn_low_delay)
    AcdbGlobalResamplerPreset.HW_FIR -> stringResource(R.string.acdb_tuner_global_resamp_opt_hw_fir)
    AcdbGlobalResamplerPreset.GENERIC_FIR -> stringResource(R.string.acdb_tuner_global_resamp_opt_generic_fir)
    AcdbGlobalResamplerPreset.IIR_LOW_POWER -> stringResource(R.string.acdb_tuner_global_resamp_opt_iir)
}

@Composable
private fun SpecialModuleToggleSection(
    title: String,
    subtitle: String,
    modules: List<com.nlsound.core.audio.acdb.tuner.AcdbToggleModuleSnapshot>,
    overrides: Map<UInt, Boolean>,
    detailedMode: Boolean,
    onToggleModule: (moduleId: UInt, stockEnabled: Boolean, nextEnabled: Boolean) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    BentoCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
            }
            modules.forEachIndexed { idx, mod ->
                if (idx > 0) {
                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.25f))
                }
                val isOn = overrides[mod.moduleId] ?: mod.enabled
                val modTitle = specialModuleTitle(mod.kind)
                val baseDesc = specialModuleDesc(mod.kind)
                val modSub = if (detailedMode) {
                    "$baseDesc · 0x${mod.moduleId.toString(16)} (${mod.matchedRecordCount})"
                } else {
                    baseDesc
                }
                SwitchRow(
                    title = modTitle,
                    subtitle = modSub,
                    checked = isOn,
                    onCheckedChange = { next ->
                        onToggleModule(mod.moduleId, mod.enabled, next)
                    },
                )
            }
        }
    }
}

@Composable
private fun specialModuleTitle(kind: com.nlsound.core.audio.acdb.tuner.AcdbSpecialModuleKind): String =
    when (kind) {
        com.nlsound.core.audio.acdb.tuner.AcdbSpecialModuleKind.FFECNS -> stringResource(R.string.acdb_tuner_mod_ffecns)
        com.nlsound.core.audio.acdb.tuner.AcdbSpecialModuleKind.FFNS -> stringResource(R.string.acdb_tuner_mod_ffns)
        com.nlsound.core.audio.acdb.tuner.AcdbSpecialModuleKind.FLUENCE_NN -> stringResource(R.string.acdb_tuner_mod_fluence_nn)
        com.nlsound.core.audio.acdb.tuner.AcdbSpecialModuleKind.FLUENCE_NN_NS -> stringResource(R.string.acdb_tuner_mod_fluence_nn_ns)
        com.nlsound.core.audio.acdb.tuner.AcdbSpecialModuleKind.FLUENCE_EF -> stringResource(R.string.acdb_tuner_mod_fluence_ef)
        com.nlsound.core.audio.acdb.tuner.AcdbSpecialModuleKind.FLUENCE_SM_V2 -> stringResource(R.string.acdb_tuner_mod_fluence_sm)
        com.nlsound.core.audio.acdb.tuner.AcdbSpecialModuleKind.EANS -> stringResource(R.string.acdb_tuner_mod_eans)
        com.nlsound.core.audio.acdb.tuner.AcdbSpecialModuleKind.LEGACY_FLUENCE_QMIC -> stringResource(R.string.acdb_tuner_mod_fluence_qmic)
        com.nlsound.core.audio.acdb.tuner.AcdbSpecialModuleKind.LEGACY_FLUENCE_TMIC -> stringResource(R.string.acdb_tuner_mod_fluence_tmic)
        com.nlsound.core.audio.acdb.tuner.AcdbSpecialModuleKind.LEGACY_FLUENCE_BROADSIDE -> stringResource(R.string.acdb_tuner_mod_fluence_broadside)
        com.nlsound.core.audio.acdb.tuner.AcdbSpecialModuleKind.LEGACY_FLUENCE_EF -> stringResource(R.string.acdb_tuner_mod_fluence_ef)
        com.nlsound.core.audio.acdb.tuner.AcdbSpecialModuleKind.LEGACY_FLUENCE_DM -> stringResource(R.string.acdb_tuner_mod_fluence_dm)
        com.nlsound.core.audio.acdb.tuner.AcdbSpecialModuleKind.LEGACY_FLUENCE_SM -> stringResource(R.string.acdb_tuner_mod_fluence_sm)
        com.nlsound.core.audio.acdb.tuner.AcdbSpecialModuleKind.WIDE_VOICE -> stringResource(R.string.acdb_tuner_mod_wide_voice)
        com.nlsound.core.audio.acdb.tuner.AcdbSpecialModuleKind.POP_SUPPRESSOR -> stringResource(R.string.acdb_tuner_mod_pop_suppressor)
        com.nlsound.core.audio.acdb.tuner.AcdbSpecialModuleKind.AVC_RX -> stringResource(R.string.acdb_tuner_mod_avc_rx)
        com.nlsound.core.audio.acdb.tuner.AcdbSpecialModuleKind.MMISOUND_SPK_FX -> stringResource(R.string.acdb_tuner_mod_mmisound_spk)
    }

@Composable
private fun specialModuleDesc(kind: com.nlsound.core.audio.acdb.tuner.AcdbSpecialModuleKind): String =
    when (kind) {
        com.nlsound.core.audio.acdb.tuner.AcdbSpecialModuleKind.FFECNS -> stringResource(R.string.acdb_tuner_mod_ffecns_desc)
        com.nlsound.core.audio.acdb.tuner.AcdbSpecialModuleKind.FFNS -> stringResource(R.string.acdb_tuner_mod_ffns_desc)
        com.nlsound.core.audio.acdb.tuner.AcdbSpecialModuleKind.FLUENCE_NN -> stringResource(R.string.acdb_tuner_mod_fluence_nn_desc)
        com.nlsound.core.audio.acdb.tuner.AcdbSpecialModuleKind.FLUENCE_NN_NS -> stringResource(R.string.acdb_tuner_mod_fluence_nn_ns_desc)
        com.nlsound.core.audio.acdb.tuner.AcdbSpecialModuleKind.FLUENCE_EF -> stringResource(R.string.acdb_tuner_mod_fluence_ef_desc)
        com.nlsound.core.audio.acdb.tuner.AcdbSpecialModuleKind.FLUENCE_SM_V2 -> stringResource(R.string.acdb_tuner_mod_fluence_sm_desc)
        com.nlsound.core.audio.acdb.tuner.AcdbSpecialModuleKind.EANS -> stringResource(R.string.acdb_tuner_mod_eans_desc)
        com.nlsound.core.audio.acdb.tuner.AcdbSpecialModuleKind.LEGACY_FLUENCE_QMIC -> stringResource(R.string.acdb_tuner_mod_fluence_qmic_desc)
        com.nlsound.core.audio.acdb.tuner.AcdbSpecialModuleKind.LEGACY_FLUENCE_TMIC -> stringResource(R.string.acdb_tuner_mod_fluence_tmic_desc)
        com.nlsound.core.audio.acdb.tuner.AcdbSpecialModuleKind.LEGACY_FLUENCE_BROADSIDE -> stringResource(R.string.acdb_tuner_mod_fluence_broadside_desc)
        com.nlsound.core.audio.acdb.tuner.AcdbSpecialModuleKind.LEGACY_FLUENCE_EF -> stringResource(R.string.acdb_tuner_mod_fluence_ef_desc)
        com.nlsound.core.audio.acdb.tuner.AcdbSpecialModuleKind.LEGACY_FLUENCE_DM -> stringResource(R.string.acdb_tuner_mod_fluence_dm_desc)
        com.nlsound.core.audio.acdb.tuner.AcdbSpecialModuleKind.LEGACY_FLUENCE_SM -> stringResource(R.string.acdb_tuner_mod_fluence_sm_desc)
        com.nlsound.core.audio.acdb.tuner.AcdbSpecialModuleKind.WIDE_VOICE -> stringResource(R.string.acdb_tuner_mod_wide_voice_desc)
        com.nlsound.core.audio.acdb.tuner.AcdbSpecialModuleKind.POP_SUPPRESSOR -> stringResource(R.string.acdb_tuner_mod_pop_suppressor_desc)
        com.nlsound.core.audio.acdb.tuner.AcdbSpecialModuleKind.AVC_RX -> stringResource(R.string.acdb_tuner_mod_avc_rx_desc)
        com.nlsound.core.audio.acdb.tuner.AcdbSpecialModuleKind.MMISOUND_SPK_FX -> stringResource(R.string.acdb_tuner_mod_mmisound_spk_desc)
    }

@Composable
private fun localizeOemCloneLabel(rawLabel: String): String {
    val suffixMatch = Regex("""\s*(#\d+)$""").find(rawLabel)
    val base = if (suffixMatch != null) rawLabel.removeRange(suffixMatch.range).trim() else rawLabel.trim()
    val suffix = suffixMatch?.groupValues?.get(1)?.let { " · $it" }.orEmpty()
    val localizedBase = when (base) {
        "Deep Buffer" -> stringResource(R.string.acdb_tuner_oem_mode_deep_buffer)
        "Low Latency" -> stringResource(R.string.acdb_tuner_oem_mode_low_latency)
        "Ultra Low Latency" -> stringResource(R.string.acdb_tuner_oem_mode_ultra_low_latency)
        "Offload" -> stringResource(R.string.acdb_tuner_oem_mode_offload)
        "VoIP" -> stringResource(R.string.acdb_tuner_oem_mode_voip)
        "HFP" -> stringResource(R.string.acdb_tuner_oem_mode_hfp)
        "Voice" -> stringResource(R.string.acdb_tuner_oem_mode_voice)
        "Spatial" -> stringResource(R.string.acdb_tuner_oem_mode_spatial)
        "RAW" -> stringResource(R.string.acdb_tuner_oem_mode_raw)
        "Media" -> stringResource(R.string.acdb_tuner_oem_mode_media)
        "Video" -> stringResource(R.string.acdb_tuner_oem_mode_video)
        "Game" -> stringResource(R.string.acdb_tuner_oem_mode_game)
        "OEM Profile" -> stringResource(R.string.acdb_tuner_oem_mode_generic)
        else -> base
    }
    return localizedBase + suffix
}

private fun tractLabelRes(cat: AcdbTractCategory): Int = when (cat) {
    AcdbTractCategory.SPEAKER -> R.string.acdb_tuner_tract_speaker
    AcdbTractCategory.HEADPHONES -> R.string.acdb_tuner_tract_headphones
    AcdbTractCategory.BLUETOOTH -> R.string.acdb_tuner_tract_bluetooth
    AcdbTractCategory.USB -> R.string.acdb_tuner_tract_usb
    AcdbTractCategory.CAPTURE_MIC -> R.string.acdb_tuner_tract_mic
    AcdbTractCategory.HANDSET_VOICE -> R.string.acdb_tuner_tract_voice
    else -> R.string.acdb_tuner_tract_speaker
}

private fun tractIcon(cat: AcdbTractCategory): ImageVector = when (cat) {
    AcdbTractCategory.SPEAKER -> AppIcons.Speaker
    AcdbTractCategory.HEADPHONES -> AppIcons.Headphones
    AcdbTractCategory.BLUETOOTH -> AppIcons.Bluetooth
    AcdbTractCategory.USB -> AppIcons.Layers
    AcdbTractCategory.CAPTURE_MIC -> AppIcons.Mic
    AcdbTractCategory.HANDSET_VOICE -> AppIcons.Call
    else -> AppIcons.Speaker
}

private fun filterTypeLabelRes(type: RbjFilterType): Int = when (type) {
    RbjFilterType.PEAKING -> R.string.acdb_tuner_ft_peaking
    RbjFilterType.LOW_SHELF -> R.string.acdb_tuner_ft_low_shelf
    RbjFilterType.HIGH_SHELF -> R.string.acdb_tuner_ft_high_shelf
    RbjFilterType.HIGH_PASS -> R.string.acdb_tuner_ft_high_pass
    RbjFilterType.LOW_PASS -> R.string.acdb_tuner_ft_low_pass
    else -> R.string.acdb_tuner_ft_peaking
}
