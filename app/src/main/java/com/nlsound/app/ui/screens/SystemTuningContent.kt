package com.nlsound.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nlsound.app.R
import com.nlsound.app.ui.AppUiState
import com.nlsound.app.ui.PropTruthScanUiState
import com.nlsound.app.ui.TweakInspectId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import com.nlsound.app.ui.components.AdaptiveBentoPair
import com.nlsound.app.ui.components.AdaptiveContentContainer
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.BentoCard
import com.nlsound.app.ui.components.DaxSwitchRow
import com.nlsound.app.ui.components.ExpressiveActionButtonGroup
import com.nlsound.app.ui.components.ExpressiveActionItem
import com.nlsound.app.ui.components.ExpressiveButtonStyle
import com.nlsound.app.ui.components.ExpressiveConnectedToggleGroup
import com.nlsound.app.ui.components.ExpressiveDropdownOption
import com.nlsound.app.ui.components.ExpressiveDropdownSelector
import com.nlsound.app.ui.components.ExpressiveLoadingIndicator
import com.nlsound.app.ui.components.ExpressiveRollingLabel
import com.nlsound.app.ui.components.ExpressiveSlider
import com.nlsound.app.ui.components.ExpressiveSwitch
import com.nlsound.app.ui.components.PredictiveBackDrillHost
import com.nlsound.app.ui.components.StatusPill
import com.nlsound.app.ui.components.TonalIconContainer
import com.nlsound.app.ui.components.expressive.BadgeTone
import com.nlsound.app.ui.components.expressive.ExpressiveCard
import com.nlsound.app.ui.components.expressive.ExpressiveMotionSpecs
import androidx.compose.material3.ButtonDefaults
import com.nlsound.app.ui.components.expressive.ExpressiveExpandChevron
import com.nlsound.app.ui.components.expressive.ExpressiveExpandable
import com.nlsound.app.ui.components.expressive.ExpressivePressScale
import com.nlsound.app.ui.components.expressive.StatusBadge
import com.nlsound.app.ui.components.expressive.expressivePressScale
import com.nlsound.app.ui.components.expressive.expressivePressScale
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.components.rememberSystemAnimationsEnabled
import com.nlsound.app.ui.infographics.BitDepthDrcChart
import com.nlsound.app.ui.infographics.HpfResponseChart
import com.nlsound.app.ui.infographics.SoundCategoryArt
import com.nlsound.app.ui.infographics.SoundCategoryIllustration
import com.nlsound.app.ui.infographics.VolumeCurveChart
import com.nlsound.app.ui.theme.AppMonoTypography
import com.nlsound.app.ui.theme.LocalStatusPalette
import com.nlsound.app.ui.theme.LocalSurfaceStyle
import com.nlsound.app.ui.theme.extendedColors
import com.nlsound.app.ui.theme.tabularMono
import com.nlsound.core.audio.AcdbModeOption
import com.nlsound.core.audio.BitDepthOption
import com.nlsound.core.audio.EffectsPolicyOption
import com.nlsound.core.audio.InfographicMath
import com.nlsound.core.audio.PcmOutputRoute
import com.nlsound.core.audio.SampleRateOption
import com.nlsound.core.audio.TweakCheckId
import com.nlsound.core.audio.TweakComplianceItem
import com.nlsound.core.audio.TweakComplianceState
import com.nlsound.core.audio.TweakConfig
import kotlin.math.roundToInt

private enum class SoundCategoryId {
    VOLUME_BALANCE,
    CLARITY_DYNAMICS,
    HEADPHONES_IO,
    PURE_DIRECT,
    ENGINEERING,
}

private data class SoundCategoryMeta(
    val id: SoundCategoryId,
    val titleRes: Int,
    val subtitleRes: Int,
    val art: SoundCategoryArt,
    val activeCount: Int,
    val totalCount: Int,
    val allDoneInRom: Boolean,
    val isEngineering: Boolean = false,
)

/**
 * M3 Expressive Sound Tuning Hub & Dedicated Category Detail Views.
 * Groups tweaks by audible outcome with bespoke illustrations, plain-language copy by default,
 * inline acoustic charts, and deep technical details revealed in Expert Mode.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SystemTuningContent(
    uiState: AppUiState,
    propTruthScanState: StateFlow<PropTruthScanUiState> = MutableStateFlow(PropTruthScanUiState()),
    hasDolby: Boolean = false,
    onUpdateDraft: ((TweakConfig) -> TweakConfig) -> Unit,
    onResetDraftToStock: () -> Unit,
    onDiscardDraft: () -> Unit,
    onOpenPlanReview: () -> Unit,
    onCheckRemoteAcdb: () -> Unit,
    onInspectTweak: (TweakInspectId) -> Unit = {},
    onOpenTinymixManager: () -> Unit = {},
    onOpenOverridifyCenter: () -> Unit = {},
    onOpenAcdbTuner: () -> Unit = {},
    onOpenAcdbGraphInspector: () -> Unit = {},
    onOpenAmpTuner: () -> Unit = {},
    onOpenAmpInspector: () -> Unit = {},
) {
    val haptics = rememberAppHaptics()
    val palette = LocalStatusPalette.current
    val hw = uiState.hardware
    val caps = hw.capabilities
    val complianceMap = caps.compliance
    val active = uiState.activeConfig
    val draft = uiState.draftConfig
    val expert = uiState.expertMode
    val detailedMode = uiState.detailedMode
    val pendingCount = uiState.pendingSystemChangeCount

    var selectedCategory by rememberSaveable { mutableStateOf<SoundCategoryId?>(null) }
    var showUnavailable by remember { mutableStateOf(false) }

    fun isCheckAvailable(id: TweakCheckId): Boolean =
        complianceMap[id]?.state != TweakComplianceState.UNAVAILABLE

    fun isCheckVisible(
        id: TweakCheckId,
        isAppliedByNlSound: Boolean,
        isEnabledInDraft: Boolean,
    ): Boolean {
        val state = complianceMap[id]?.state
        if (state == TweakComplianceState.UNAVAILABLE) return false
        if (!detailedMode && state == TweakComplianceState.ALREADY_DONE && !isAppliedByNlSound && !isEnabledInDraft) {
            return false
        }
        return true
    }

    fun categoryAllDoneInRom(checkIds: List<TweakCheckId>): Boolean {
        if (!detailedMode) return false
        val visible = checkIds.mapNotNull { complianceMap[it] }.filter { it.state != TweakComplianceState.UNAVAILABLE }
        return visible.isNotEmpty() && visible.all { it.state == TweakComplianceState.ALREADY_DONE }
    }

    // Per-tweak availability flags
    val showRxGain = caps.hasRxVolumeControl || hw.inventory.mixerPaths.isNotEmpty()
    val showMicGain = caps.hasMicVolumeControl || hw.inventory.mixerPaths.isNotEmpty()
    val showVolSteps = !hw.isVolumeStepsProtected

    val showDrc = isCheckVisible(TweakCheckId.DRC_LIMITERS, active.disableLimitersAndDrc, draft.disableLimitersAndDrc)
    val showSafeVol = isCheckVisible(TweakCheckId.SAFE_VOLUME_AAC_DRC, active.bypassSafeVolumeAndAacDrc, draft.bypassSafeVolumeAndAacDrc)
    val showPalPower = isCheckVisible(TweakCheckId.PAL_POWER_THROTTLING, active.disablePalPowerThrottling, draft.disablePalPowerThrottling)
    val showHalHifi = isCheckVisible(TweakCheckId.HAL_HIFI_OFFLOAD, active.enableHalHifiAndOffload, draft.enableHalHifiAndOffload)

    val showHpf = caps.hasHpfSupport && isCheckVisible(TweakCheckId.HPF_4HZ, active.headphoneHpf4Hz, draft.headphoneHpf4Hz)
    val showAnalogHifi = isCheckVisible(TweakCheckId.HEADPHONE_ANALOG_HIFI, active.headphoneAnalogHifi, draft.headphoneAnalogHifi)
    val showBluetooth = isCheckVisible(TweakCheckId.BLUETOOTH_OPTIMIZATION, active.bluetoothOptimization, draft.bluetoothOptimization)
    val showUsbMic = isCheckVisible(TweakCheckId.USB_DAC_MIC_FIX, active.usbDacMicFix, draft.usbDacMicFix)

    val showSpatializer = isCheckVisible(TweakCheckId.DISABLE_SPATIALIZER, active.effectiveDisableSpatializer, draft.effectiveDisableSpatializer)
    val showOemFx = isCheckVisible(TweakCheckId.DISABLE_OEM_EFFECTS, active.effectiveDisableOemEffects, draft.effectiveDisableOemEffects)
    val showAaudio = isCheckVisible(TweakCheckId.AAUDIO_MMAP, active.aaudioMmapLowLatency, draft.aaudioMmapLowLatency)
    val showHifiDirect = isCheckVisible(TweakCheckId.HIFI_DIRECT_PATH, active.hifiDirectPathProps, draft.hifiDirectPathProps)
    val showDirectPcm = hw.inventory.hasDirectPcmPolicies && isCheckVisible(TweakCheckId.DIRECT_PCM_ROUTING, active.directPcmRouting, draft.directPcmRouting)
    val showDisableAll = isCheckVisible(TweakCheckId.DISABLE_ALL_EFFECTS, active.isDisableAllEffects, draft.isDisableAllEffects)

    val showResampler = isCheckVisible(TweakCheckId.BUILDPROP_RESAMPLER, active.buildPropEngineTweaks, draft.buildPropEngineTweaks)
    val showTinymix = isCheckVisible(TweakCheckId.HARDWARE_TINYMIX, active.hardwareTinymixTweaks, draft.hardwareTinymixTweaks)
    val showVendorFeat = hw.inventory.hasVendorFeatures && isCheckVisible(TweakCheckId.VENDOR_FEATURES, active.unlockVendorFeatures, draft.unlockVendorFeatures)
    val showAcdb = hw.inventory.acdbFiles.isNotEmpty() || hw.supportsPrePatchedAcdb
    val showSmartPa = hw.ampVendor != com.nlsound.core.audio.AmpVendor.NONE || hw.inventory.hasSmartPaFirmwares

    // Build visible categories
    val volTotal = listOf(showRxGain, showMicGain, showVolSteps).count { it }
    val volActive = listOf(
        showRxGain && draft.mediaVolumeGain != null,
        showMicGain && draft.micSensitivityGain != null,
        showVolSteps && draft.volumeSteps != null,
    ).count { it }

    val clarityTotal = 2 + listOf(showDrc, showSafeVol, showPalPower, showHalHifi).count { it }
    val clarityActive = listOf(
        draft.bitDepth != BitDepthOption.STOCK,
        draft.sampleRate != SampleRateOption.STOCK,
        showDrc && draft.disableLimitersAndDrc,
        showSafeVol && draft.bypassSafeVolumeAndAacDrc,
        showPalPower && draft.disablePalPowerThrottling,
        showHalHifi && draft.enableHalHifiAndOffload,
    ).count { it }

    val hpTotal = listOf(showHpf, showAnalogHifi, showBluetooth, showUsbMic).count { it }
    val hpActive = listOf(
        showHpf && draft.headphoneHpf4Hz,
        showAnalogHifi && draft.headphoneAnalogHifi,
        showBluetooth && draft.bluetoothOptimization,
        showUsbMic && draft.usbDacMicFix,
    ).count { it }

    val pureTotal = listOf(showSpatializer, showOemFx, showAaudio, showHifiDirect, showDirectPcm, showDisableAll).count { it }
    val pureActive = listOf(
        showSpatializer && draft.effectiveDisableSpatializer,
        showOemFx && draft.effectiveDisableOemEffects,
        showAaudio && draft.aaudioMmapLowLatency,
        showHifiDirect && draft.hifiDirectPathProps,
        showDirectPcm && draft.directPcmRouting,
        showDisableAll && draft.isDisableAllEffects,
    ).count { it }

    val engTotal = listOf(showResampler, showTinymix, showVendorFeat, showAcdb).count { it }
    val engActive = listOf(
        showResampler && draft.buildPropEngineTweaks,
        showTinymix && draft.hardwareTinymixTweaks,
        showVendorFeat && draft.unlockVendorFeatures,
        showAcdb && draft.acdbMode != AcdbModeOption.STOCK,
    ).count { it }

    val mainCategories = buildList {
        if (volTotal > 0) {
            add(
                SoundCategoryMeta(
                    id = SoundCategoryId.VOLUME_BALANCE,
                    titleRes = R.string.sound_cat_volume_title,
                    subtitleRes = R.string.sound_cat_volume_sub,
                    art = SoundCategoryArt.VOLUME_BALANCE,
                    activeCount = volActive,
                    totalCount = volTotal,
                    allDoneInRom = false,
                ),
            )
        }
        add(
            SoundCategoryMeta(
                id = SoundCategoryId.CLARITY_DYNAMICS,
                titleRes = R.string.sound_cat_clarity_title,
                subtitleRes = R.string.sound_cat_clarity_sub,
                art = SoundCategoryArt.CLARITY_DYNAMICS,
                activeCount = clarityActive,
                totalCount = clarityTotal,
                allDoneInRom = false,
            ),
        )
        if (hpTotal > 0) {
            add(
                SoundCategoryMeta(
                    id = SoundCategoryId.HEADPHONES_IO,
                    titleRes = R.string.sound_cat_headphones_title,
                    subtitleRes = R.string.sound_cat_headphones_sub,
                    art = SoundCategoryArt.HEADPHONES_IO,
                    activeCount = hpActive,
                    totalCount = hpTotal,
                    allDoneInRom = categoryAllDoneInRom(
                        listOf(
                            TweakCheckId.HPF_4HZ,
                            TweakCheckId.HEADPHONE_ANALOG_HIFI,
                            TweakCheckId.BLUETOOTH_OPTIMIZATION,
                            TweakCheckId.USB_DAC_MIC_FIX,
                        ),
                    ),
                ),
            )
        }
        if (pureTotal > 0) {
            add(
                SoundCategoryMeta(
                    id = SoundCategoryId.PURE_DIRECT,
                    titleRes = R.string.sound_cat_pure_title,
                    subtitleRes = R.string.sound_cat_pure_sub,
                    art = SoundCategoryArt.PURE_DIRECT,
                    activeCount = pureActive,
                    totalCount = pureTotal,
                    allDoneInRom = categoryAllDoneInRom(
                        listOf(
                            TweakCheckId.DISABLE_SPATIALIZER,
                            TweakCheckId.DISABLE_OEM_EFFECTS,
                            TweakCheckId.AAUDIO_MMAP,
                            TweakCheckId.HIFI_DIRECT_PATH,
                            TweakCheckId.DIRECT_PCM_ROUTING,
                            TweakCheckId.DISABLE_ALL_EFFECTS,
                        ),
                    ),
                ),
            )
        }
    }

    val engineeringCategory = if (engTotal > 0 || hw.alsaControls.isNotEmpty()) {
        SoundCategoryMeta(
            id = SoundCategoryId.ENGINEERING,
            titleRes = R.string.sound_cat_engineering_title,
            subtitleRes = R.string.sound_cat_engineering_sub,
            art = SoundCategoryArt.ENGINEERING,
            activeCount = engActive,
            totalCount = engTotal,
            allDoneInRom = false,
            isEngineering = true,
        )
    } else null

    val unavailableItems = remember(hw, complianceMap) {
        buildList {
            if (hw.isVolumeStepsProtected) add(R.string.tweak_volume_steps_title)
            if (!caps.hasRxVolumeControl && hw.inventory.mixerPaths.isEmpty()) add(R.string.tweak_rx_gain_title)
            if (!caps.hasMicVolumeControl && hw.inventory.mixerPaths.isEmpty()) add(R.string.tweak_mic_gain_title)
            if (!isCheckAvailable(TweakCheckId.DRC_LIMITERS)) add(R.string.tweak_drc_title)
            if (!isCheckAvailable(TweakCheckId.PAL_POWER_THROTTLING)) add(R.string.tweak_pal_throttling_title)
            if (!isCheckAvailable(TweakCheckId.HAL_HIFI_OFFLOAD)) add(R.string.tweak_hal_hifi_title)
            if (!caps.hasHpfSupport || !isCheckAvailable(TweakCheckId.HPF_4HZ)) add(R.string.tweak_hpf_title)
            if (!isCheckAvailable(TweakCheckId.HEADPHONE_ANALOG_HIFI)) add(R.string.tweak_analog_hifi_title)
            if (!isCheckAvailable(TweakCheckId.HARDWARE_TINYMIX)) add(R.string.tweak_tinymix_title)
            if (!hw.inventory.hasVendorFeatures || !isCheckAvailable(TweakCheckId.VENDOR_FEATURES)) add(R.string.tweak_vendor_features_title)
            if (!isCheckAvailable(TweakCheckId.USB_DAC_MIC_FIX)) add(R.string.tweak_usb_mic_title)
            if (!isCheckAvailable(TweakCheckId.DISABLE_SPATIALIZER)) add(R.string.tweak_disable_spatializer_title)
            if (!isCheckAvailable(TweakCheckId.DISABLE_OEM_EFFECTS)) add(R.string.tweak_disable_oem_fx_title)
            if (!isCheckAvailable(TweakCheckId.HIFI_DIRECT_PATH)) add(R.string.tweak_hifi_direct_path_title)
            if (!hw.inventory.hasDirectPcmPolicies || !isCheckAvailable(TweakCheckId.DIRECT_PCM_ROUTING)) add(R.string.tweak_direct_pcm_title)
            if (!isCheckAvailable(TweakCheckId.DISABLE_ALL_EFFECTS)) add(R.string.tweak_disable_all_fx_title)
            if (hw.inventory.acdbFiles.isEmpty() && !hw.supportsPrePatchedAcdb) add(R.string.tweak_acdb_title)
        }
    }

    val bottomPadding = 20.dp
    val animationsEnabled = rememberSystemAnimationsEnabled()
    val motion = MaterialTheme.motionScheme
    val surfaceStyle = LocalSurfaceStyle.current

    @OptIn(ExperimentalMaterial3Api::class)
    Column(modifier = Modifier.fillMaxSize()) {
        PredictiveBackDrillHost(
            current = selectedCategory,
            canGoBack = selectedCategory != null,
            backTarget = null,
            onBackCommit = { selectedCategory = null },
            isForward = { _, to -> to != null },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) { currentCat ->
            if (currentCat == null) {
                // === VISUAL CATEGORY HUB ===
                val totalActive = draft.activeCount
                val hubScrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
                Scaffold(
                    modifier = Modifier.nestedScroll(hubScrollBehavior.nestedScrollConnection),
                    containerColor = MaterialTheme.colorScheme.background,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    topBar = {
                        com.nlsound.app.ui.components.ExpressiveScreenTopBar(
                            title = if (totalActive > 0) {
                                stringResource(R.string.sound_hub_active_title, totalActive)
                            } else {
                                stringResource(R.string.sound_hub_stock_title)
                            },
                            subtitle = stringResource(R.string.sound_hub_subtitle),
                            scrollBehavior = hubScrollBehavior,
                            actions = {
                                if (!draft.isAllStock) {
                                    com.nlsound.app.ui.components.ExpressiveTopBarIconButton(
                                        onClick = onResetDraftToStock,
                                        icon = AppIcons.Restore,
                                        contentDescription = stringResource(R.string.compliance_action_reset_stock),
                                        useResetHaptic = true,
                                    )
                                }
                            },
                        )
                    },
                ) { innerPadding ->
                    AdaptiveContentContainer(modifier = Modifier.padding(innerPadding)) {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomPadding),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                        // Live prop truth scan indicator with real progress (isolated StateFlow avoids root recompositions)
                        item(key = "prop_truth_progress", contentType = "prop_truth_progress") {
                            val propScan by propTruthScanState.collectAsStateWithLifecycle()
                            ExpressiveExpandable(visible = propScan.isScanning) {
                                val scanProgress = propScan.progress
                                val rawFraction = (scanProgress?.fraction ?: 0.02f).coerceIn(0.02f, 1f)
                                val animatedFraction by animateFloatAsState(
                                    targetValue = rawFraction,
                                    animationSpec = if (animationsEnabled) motion.defaultEffectsSpec() else snap(),
                                    label = "propTruthProgress",
                                )
                                val stageLabel = when (scanProgress?.stage) {
                                    com.nlsound.core.audio.PropScanStage.COLLECT -> stringResource(R.string.prop_truth_stage_collect)
                                    com.nlsound.core.audio.PropScanStage.FINALIZING -> stringResource(R.string.prop_truth_stage_finalizing)
                                    else -> stringResource(R.string.prop_truth_scanning)
                                }
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 4.dp, vertical = 2.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = stageLabel,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.extendedColors.secondaryText,
                                        )
                                        Text(
                                            text = "${(animatedFraction * 100f).toInt()}%",
                                            style = MaterialTheme.typography.labelMedium.tabularMono(),
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                    com.nlsound.app.ui.components.ExpressiveWavyLinearProgress(
                                        progress = { animatedFraction },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }

                        // 2x2 Bento grid of categories with equal height rows
                        val pairs = mainCategories.chunked(2)
                        pairs.forEachIndexed { pairIdx, pair ->
                            item(key = "cat_pair_$pairIdx") {
                                if (pair.size == 2) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(IntrinsicSize.Max),
                                        horizontalArrangement = Arrangement.spacedBy(surfaceStyle.bentoSpacing),
                                    ) {
                                        SoundCategoryHubCard(
                                            meta = pair[0],
                                            onClick = {
                                                selectedCategory = pair[0].id
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight(),
                                        )
                                        SoundCategoryHubCard(
                                            meta = pair[1],
                                            onClick = {
                                                selectedCategory = pair[1].id
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight(),
                                        )
                                    }
                                } else {
                                    SoundCategoryHubCard(
                                        meta = pair[0],
                                        onClick = {
                                            selectedCategory = pair[0].id
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }

                        // Wide Engineering / Pro settings card
                        if (engineeringCategory != null) {
                            item(key = "cat_engineering") {
                                val cs = MaterialTheme.colorScheme
                                val ext = MaterialTheme.extendedColors
                                ExpressiveCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentPadding = PaddingValues(16.dp),
                                    onClick = {
                                        selectedCategory = SoundCategoryId.ENGINEERING
                                    },
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clip(RoundedCornerShape(surfaceStyle.iconContainerRadius))
                                                .background(cs.surfaceContainer),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = AppIcons.Diagnostics,
                                                contentDescription = null,
                                                tint = cs.primary,
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(3.dp),
                                        ) {
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    text = stringResource(engineeringCategory.titleRes),
                                                    style = MaterialTheme.typography.titleMedium,
                                                    color = cs.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                StatusBadge(
                                                    text = stringResource(R.string.sound_cat_pro_badge),
                                                    tone = BadgeTone.PRIMARY,
                                                )
                                            }
                                            Text(
                                                text = stringResource(engineeringCategory.subtitleRes),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = ext.secondaryText,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        if (engineeringCategory.activeCount > 0) {
                                            Surface(
                                                shape = CircleShape,
                                                color = cs.primary,
                                                modifier = Modifier.size(26.dp),
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Text(
                                                        text = engineeringCategory.activeCount.toString(),
                                                        style = AppMonoTypography.caption,
                                                        fontWeight = FontWeight.Bold,
                                                        color = cs.onPrimary,
                                                    )
                                                }
                                            }
                                        } else {
                                            Icon(
                                                imageVector = AppIcons.ChevronRight,
                                                contentDescription = null,
                                                tint = ext.secondaryText,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Unavailable tweaks disclosure (Detailed Mode only)
                        if (detailedMode && unavailableItems.isNotEmpty()) {
                            item(key = "unavailable_card") {
                                ExpressiveCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = { showUnavailable = !showUnavailable },
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = stringResource(R.string.tuning_unavailable_count, unavailableItems.size),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.extendedColors.secondaryText,
                                        )
                                        ExpressiveExpandChevron(
                                            expanded = showUnavailable,
                                            tint = MaterialTheme.extendedColors.secondaryText,
                                            size = 20.dp,
                                        )
                                    }
                                    ExpressiveExpandable(visible = showUnavailable) {
                                        Column(modifier = Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text(
                                                text = stringResource(R.string.tuning_unavailable_reason),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.extendedColors.secondaryText,
                                            )
                                            unavailableItems.forEach { resId ->
                                                Text("• ${stringResource(resId)}", style = MaterialTheme.typography.bodySmall)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    }
                    }
                } else {
                    // === DEDICATED CATEGORY DETAIL SCREEN ===
                    val meta = (mainCategories + listOfNotNull(engineeringCategory))
                        .firstOrNull { it.id == currentCat }
                    val detailScrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
                    Scaffold(
                        modifier = Modifier.nestedScroll(detailScrollBehavior.nestedScrollConnection),
                        containerColor = MaterialTheme.colorScheme.background,
                        contentWindowInsets = WindowInsets(0, 0, 0, 0),
                        topBar = {
                            com.nlsound.app.ui.components.ExpressiveScreenTopBar(
                                title = meta?.let { stringResource(it.titleRes) }.orEmpty(),
                                subtitle = meta?.let { stringResource(it.subtitleRes) },
                                scrollBehavior = detailScrollBehavior,
                                navigationIcon = {
                                    com.nlsound.app.ui.components.ExpressiveTopBarBackButton(
                                        onClick = { selectedCategory = null },
                                    )
                                },
                            )
                        },
                    ) { innerPadding ->
                        AdaptiveContentContainer(modifier = Modifier.padding(innerPadding)) {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomPadding),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {

                        when (currentCat) {
                            SoundCategoryId.VOLUME_BALANCE -> {
                                if (showRxGain) {
                                    item(key = "rx_gain") {
                                        RxGainTuningCard(
                                            caps = caps,
                                            draft = draft,
                                            expert = expert,
                                            useTechnicalLabels = expert,
                                            onUpdateDraft = onUpdateDraft,
                                        )
                                    }
                                }

                                if (showMicGain) {
                                    item(key = "mic_gain") {
                                        MicGainTuningCard(
                                            caps = caps,
                                            draft = draft,
                                            expert = expert,
                                            useTechnicalLabels = expert,
                                            onUpdateDraft = onUpdateDraft,
                                        )
                                    }
                                }

                                if (showVolSteps) {
                                    item(key = "vol_steps") {
                                        VolumeStepsTuningCard(
                                            caps = caps,
                                            draft = draft,
                                            expert = expert,
                                            useTechnicalLabels = expert,
                                            onUpdateDraft = onUpdateDraft,
                                        )
                                    }
                                }
                            }

                            SoundCategoryId.CLARITY_DYNAMICS -> {
                                item(key = "format_card") {
                                    PcmFormatTuningCard(
                                        caps = caps,
                                        draft = draft,
                                        complianceMap = complianceMap,
                                        useTechnicalLabels = expert,
                                        hasDolby = hasDolby,
                                        onUpdateDraft = onUpdateDraft,
                                    )
                                }

                                if (showDrc) {
                                    item(key = "drc") {
                                        TweakSwitchCard(
                                            title = stringResource(if (expert) R.string.tweak_drc_title else R.string.tweak_friendly_drc_title),
                                            subtitle = stringResource(if (expert) R.string.tweak_drc_desc else R.string.tweak_friendly_drc_desc),
                                            checked = draft.disableLimitersAndDrc,
                                            onChecked = { on -> onUpdateDraft { it.copy(disableLimitersAndDrc = on) } },
                                            onInspect = { onInspectTweak(TweakInspectId.DRC_LIMITERS) },
                                            compliance = complianceMap[TweakCheckId.DRC_LIMITERS],
                                            isAppliedByNlSound = active.disableLimitersAndDrc,
                                            detailedMode = detailedMode,
                                        )
                                    }
                                }
                                if (showSafeVol) {
                                    item(key = "safe_vol") {
                                        TweakSwitchCard(
                                            title = stringResource(if (expert) R.string.tweak_safe_vol_aac_title else R.string.tweak_friendly_safe_vol_title),
                                            subtitle = stringResource(if (expert) R.string.tweak_safe_vol_aac_desc else R.string.tweak_friendly_safe_vol_desc),
                                            checked = draft.bypassSafeVolumeAndAacDrc,
                                            onChecked = { on -> onUpdateDraft { it.copy(bypassSafeVolumeAndAacDrc = on) } },
                                            onInspect = { onInspectTweak(TweakInspectId.SAFE_VOLUME_AAC_DRC) },
                                            compliance = complianceMap[TweakCheckId.SAFE_VOLUME_AAC_DRC],
                                            isAppliedByNlSound = active.bypassSafeVolumeAndAacDrc,
                                            detailedMode = detailedMode,
                                        )
                                    }
                                }
                                if (showPalPower) {
                                    item(key = "pal_power") {
                                        TweakSwitchCard(
                                            title = stringResource(if (expert) R.string.tweak_pal_throttling_title else R.string.tweak_friendly_pal_title),
                                            subtitle = stringResource(if (expert) R.string.tweak_pal_throttling_desc else R.string.tweak_friendly_pal_desc),
                                            checked = draft.disablePalPowerThrottling,
                                            onChecked = { on -> onUpdateDraft { it.copy(disablePalPowerThrottling = on) } },
                                            onInspect = { onInspectTweak(TweakInspectId.PAL_POWER_THROTTLING) },
                                            compliance = complianceMap[TweakCheckId.PAL_POWER_THROTTLING],
                                            isAppliedByNlSound = active.disablePalPowerThrottling,
                                            detailedMode = detailedMode,
                                        )
                                    }
                                }
                                if (showHalHifi) {
                                    item(key = "hal_hifi") {
                                        TweakSwitchCard(
                                            title = stringResource(if (expert) R.string.tweak_hal_hifi_title else R.string.tweak_friendly_hal_hifi_title),
                                            subtitle = stringResource(if (expert) R.string.tweak_hal_hifi_desc else R.string.tweak_friendly_hal_hifi_desc),
                                            checked = draft.enableHalHifiAndOffload,
                                            onChecked = { on -> onUpdateDraft { it.copy(enableHalHifiAndOffload = on) } },
                                            onInspect = { onInspectTweak(TweakInspectId.HAL_HIFI_OFFLOAD) },
                                            compliance = complianceMap[TweakCheckId.HAL_HIFI_OFFLOAD],
                                            isAppliedByNlSound = active.enableHalHifiAndOffload,
                                            detailedMode = detailedMode,
                                        )
                                    }
                                }
                            }

                            SoundCategoryId.HEADPHONES_IO -> {
                                if (showHpf) {
                                    item(key = "hpf") {
                                        val isHpfEffectively4Hz = draft.headphoneHpf4Hz ||
                                            complianceMap[TweakCheckId.HPF_4HZ]?.state == TweakComplianceState.ALREADY_DONE
                                        BentoCard(
                                            modifier = Modifier.fillMaxWidth(),
                                            onClick = { onInspectTweak(TweakInspectId.HPF_4HZ) },
                                        ) {
                                            InlineSwitchRow(
                                                title = stringResource(if (expert) R.string.tweak_hpf_title else R.string.tweak_friendly_hpf_title),
                                                subtitle = stringResource(if (expert) R.string.tweak_hpf_desc else R.string.tweak_friendly_hpf_desc),
                                                checked = draft.headphoneHpf4Hz,
                                                onChecked = { on -> onUpdateDraft { it.copy(headphoneHpf4Hz = on) } },
                                                compliance = complianceMap[TweakCheckId.HPF_4HZ],
                                                isAppliedByNlSound = active.headphoneHpf4Hz,
                                                detailedMode = detailedMode,
                                            )
                                            Spacer(Modifier.height(10.dp))
                                            HpfResponseChart(is4HzActive = isHpfEffectively4Hz)
                                        }
                                    }
                                }
                                if (showAnalogHifi) {
                                    item(key = "analog_hifi") {
                                        TweakSwitchCard(
                                            title = stringResource(if (expert) R.string.tweak_analog_hifi_title else R.string.tweak_friendly_analog_hifi_title),
                                            subtitle = stringResource(if (expert) R.string.tweak_analog_hifi_desc else R.string.tweak_friendly_analog_hifi_desc),
                                            checked = draft.headphoneAnalogHifi,
                                            onChecked = { on -> onUpdateDraft { it.copy(headphoneAnalogHifi = on) } },
                                            onInspect = { onInspectTweak(TweakInspectId.HEADPHONE_ANALOG_HIFI) },
                                            compliance = complianceMap[TweakCheckId.HEADPHONE_ANALOG_HIFI],
                                            isAppliedByNlSound = active.headphoneAnalogHifi,
                                            detailedMode = detailedMode,
                                        )
                                    }
                                }
                                if (showBluetooth) {
                                    item(key = "bluetooth") {
                                        TweakSwitchCard(
                                            title = stringResource(if (expert) R.string.tweak_bluetooth_title else R.string.tweak_friendly_bt_title),
                                            subtitle = stringResource(if (expert) R.string.tweak_bluetooth_desc else R.string.tweak_friendly_bt_desc),
                                            checked = draft.bluetoothOptimization,
                                            onChecked = { on -> onUpdateDraft { it.copy(bluetoothOptimization = on) } },
                                            onInspect = { onInspectTweak(TweakInspectId.BLUETOOTH_OPTIMIZATION) },
                                            compliance = complianceMap[TweakCheckId.BLUETOOTH_OPTIMIZATION],
                                            isAppliedByNlSound = active.bluetoothOptimization,
                                            detailedMode = detailedMode,
                                        )
                                    }
                                }
                                if (showUsbMic) {
                                    item(key = "usb_mic") {
                                        TweakSwitchCard(
                                            title = stringResource(if (expert) R.string.tweak_usb_mic_title else R.string.overview_usb_mic_friendly_title),
                                            subtitle = stringResource(if (expert) R.string.tweak_usb_mic_desc else R.string.tweak_friendly_usb_mic_desc),
                                            checked = draft.usbDacMicFix,
                                            onChecked = { on -> onUpdateDraft { it.copy(usbDacMicFix = on) } },
                                            onInspect = { onInspectTweak(TweakInspectId.USB_DAC_MIC_FIX) },
                                            compliance = complianceMap[TweakCheckId.USB_DAC_MIC_FIX],
                                            isAppliedByNlSound = active.usbDacMicFix,
                                            detailedMode = detailedMode,
                                        )
                                    }
                                }
                            }

                            SoundCategoryId.PURE_DIRECT -> {
                                if (showSpatializer) {
                                    item(key = "spatializer") {
                                        TweakSwitchCard(
                                            title = stringResource(if (expert) R.string.tweak_disable_spatializer_title else R.string.tweak_friendly_spatializer_title),
                                            subtitle = stringResource(if (expert) R.string.tweak_disable_spatializer_desc else R.string.tweak_friendly_spatializer_desc),
                                            checked = draft.effectiveDisableSpatializer,
                                            enabled = !draft.isDisableAllEffects,
                                            onChecked = { on ->
                                                onUpdateDraft {
                                                    it.copy(
                                                        disableSpatializer = on,
                                                        effectsPolicy = if (!on && it.effectsPolicy == EffectsPolicyOption.PARTIAL) EffectsPolicyOption.STOCK else it.effectsPolicy,
                                                    )
                                                }
                                            },
                                            onInspect = { onInspectTweak(TweakInspectId.DISABLE_SPATIALIZER) },
                                            compliance = complianceMap[TweakCheckId.DISABLE_SPATIALIZER],
                                            isAppliedByNlSound = active.effectiveDisableSpatializer,
                                            detailedMode = detailedMode,
                                        )
                                    }
                                }
                                if (showOemFx) {
                                    item(key = "oem_fx") {
                                        TweakSwitchCard(
                                            title = stringResource(if (expert) R.string.tweak_disable_oem_fx_title else R.string.tweak_friendly_oem_fx_title),
                                            subtitle = stringResource(if (expert) R.string.tweak_disable_oem_fx_desc else R.string.tweak_friendly_oem_fx_desc),
                                            checked = draft.effectiveDisableOemEffects,
                                            enabled = !draft.isDisableAllEffects,
                                            onChecked = { on ->
                                                onUpdateDraft {
                                                    it.copy(
                                                        disableOemEffects = on,
                                                        effectsPolicy = if (!on && it.effectsPolicy == EffectsPolicyOption.PARTIAL) EffectsPolicyOption.STOCK else it.effectsPolicy,
                                                    )
                                                }
                                            },
                                            onInspect = { onInspectTweak(TweakInspectId.DISABLE_OEM_EFFECTS) },
                                            compliance = complianceMap[TweakCheckId.DISABLE_OEM_EFFECTS],
                                            isAppliedByNlSound = active.effectiveDisableOemEffects,
                                            detailedMode = detailedMode,
                                        )
                                    }
                                }
                                if (showAaudio) {
                                    item(key = "aaudio") {
                                        TweakSwitchCard(
                                            title = stringResource(if (expert) R.string.tweak_aaudio_mmap_title else R.string.tweak_friendly_aaudio_title),
                                            subtitle = stringResource(if (expert) R.string.tweak_aaudio_mmap_desc else R.string.tweak_friendly_aaudio_desc),
                                            checked = draft.aaudioMmapLowLatency,
                                            onChecked = { on -> onUpdateDraft { it.copy(aaudioMmapLowLatency = on) } },
                                            onInspect = { onInspectTweak(TweakInspectId.AAUDIO_MMAP) },
                                            warningBadge = if (hasDolby && draft.aaudioMmapLowLatency) stringResource(R.string.tweak_dolby_bypass_badge) else null,
                                            compliance = complianceMap[TweakCheckId.AAUDIO_MMAP],
                                            isAppliedByNlSound = active.aaudioMmapLowLatency,
                                            detailedMode = detailedMode,
                                        )
                                    }
                                }
                                if (showHifiDirect) {
                                    item(key = "hifi_direct") {
                                        TweakSwitchCard(
                                            title = stringResource(if (expert) R.string.tweak_hifi_direct_path_title else R.string.tweak_friendly_hifi_direct_title),
                                            subtitle = stringResource(if (expert) R.string.tweak_hifi_direct_path_desc else R.string.tweak_friendly_hifi_direct_desc),
                                            checked = draft.hifiDirectPathProps,
                                            onChecked = { on -> onUpdateDraft { it.copy(hifiDirectPathProps = on) } },
                                            onInspect = { onInspectTweak(TweakInspectId.HIFI_DIRECT_PATH) },
                                            compliance = complianceMap[TweakCheckId.HIFI_DIRECT_PATH],
                                            isAppliedByNlSound = active.hifiDirectPathProps,
                                            detailedMode = detailedMode,
                                        )
                                    }
                                }
                                if (showDirectPcm) {
                                    item(key = "direct_pcm") {
                                        TweakSwitchCard(
                                            title = stringResource(if (expert) R.string.tweak_direct_pcm_title else R.string.tweak_friendly_direct_pcm_title),
                                            subtitle = stringResource(if (expert) R.string.tweak_direct_pcm_desc else R.string.tweak_friendly_direct_pcm_desc),
                                            checked = draft.directPcmRouting,
                                            onChecked = { on -> onUpdateDraft { it.copy(directPcmRouting = on) } },
                                            onInspect = { onInspectTweak(TweakInspectId.DIRECT_PCM_ROUTING) },
                                            compliance = complianceMap[TweakCheckId.DIRECT_PCM_ROUTING],
                                            isAppliedByNlSound = active.directPcmRouting,
                                            detailedMode = detailedMode,
                                        )
                                    }
                                }
                                if (showDisableAll) {
                                    item(key = "disable_all") {
                                        TweakSwitchCard(
                                            title = stringResource(
                                                when {
                                                    !expert -> R.string.tweak_friendly_disable_all_title
                                                    hasDolby -> R.string.tweak_disable_all_fx_title
                                                    else -> R.string.tweak_disable_all_fx_title_no_dolby
                                                },
                                            ),
                                            subtitle = stringResource(
                                                when {
                                                    !expert -> R.string.tweak_friendly_disable_all_desc
                                                    hasDolby -> R.string.tweak_disable_all_fx_desc
                                                    else -> R.string.tweak_disable_all_fx_desc_no_dolby
                                                },
                                            ),
                                            checked = draft.isDisableAllEffects,
                                            onChecked = { on ->
                                                onUpdateDraft {
                                                    it.copy(effectsPolicy = if (on) EffectsPolicyOption.DISABLE_ALL else EffectsPolicyOption.STOCK)
                                                }
                                            },
                                            onInspect = { onInspectTweak(TweakInspectId.DISABLE_ALL_EFFECTS) },
                                            warningBadge = if (hasDolby && draft.isDisableAllEffects) stringResource(R.string.effects_disable_dolby_note) else null,
                                            compliance = complianceMap[TweakCheckId.DISABLE_ALL_EFFECTS],
                                            isAppliedByNlSound = active.isDisableAllEffects,
                                            detailedMode = detailedMode,
                                        )
                                    }
                                }
                            }

                            SoundCategoryId.ENGINEERING -> {
                                if (showResampler) {
                                    item(key = "resampler") {
                                        TweakSwitchCard(
                                            title = stringResource(R.string.tweak_buildprop_title),
                                            subtitle = stringResource(R.string.tweak_buildprop_desc),
                                            checked = draft.buildPropEngineTweaks,
                                            onChecked = { on -> onUpdateDraft { it.copy(buildPropEngineTweaks = on) } },
                                            onInspect = { onInspectTweak(TweakInspectId.BUILDPROP_RESAMPLER) },
                                            compliance = complianceMap[TweakCheckId.BUILDPROP_RESAMPLER],
                                            isAppliedByNlSound = active.buildPropEngineTweaks,
                                            detailedMode = detailedMode,
                                        )
                                    }
                                }
                                if (showTinymix) {
                                    item(key = "tinymix") {
                                        TweakSwitchCard(
                                            title = stringResource(R.string.tweak_tinymix_title),
                                            subtitle = stringResource(R.string.tweak_tinymix_desc),
                                            checked = draft.hardwareTinymixTweaks,
                                            onChecked = { on -> onUpdateDraft { it.copy(hardwareTinymixTweaks = on) } },
                                            onInspect = { onInspectTweak(TweakInspectId.HARDWARE_TINYMIX) },
                                            compliance = complianceMap[TweakCheckId.HARDWARE_TINYMIX],
                                            isAppliedByNlSound = active.hardwareTinymixTweaks,
                                            detailedMode = detailedMode,
                                        )
                                    }
                                }
                                item(key = "tinymix_manager") {
                                    BentoCard(
                                        onClick = onOpenTinymixManager,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Text(
                                                    text = stringResource(R.string.tinymix_mgr_entry_title),
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                )
                                                Text(
                                                    text = stringResource(
                                                        R.string.tinymix_mgr_entry_desc,
                                                        hw.activeAlsaCardId,
                                                        hw.alsaControls.size,
                                                        draft.customTinymixRules.size,
                                                    ),
                                                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            Icon(
                                                imageVector = AppIcons.ChevronRight,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                                item(key = "overridify_center") {
                                    BentoCard(
                                        onClick = onOpenOverridifyCenter,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Text(
                                                    text = stringResource(R.string.overridify_entry_title),
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                )
                                                Text(
                                                    text = stringResource(
                                                        R.string.overridify_entry_desc,
                                                        hw.propTruth?.allAlivePropKeysCount ?: 0,
                                                        draft.customSystemProps.size,
                                                    ),
                                                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            Icon(
                                                imageVector = AppIcons.ChevronRight,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                                if (showVendorFeat) {
                                    item(key = "vendor_feat") {
                                        TweakSwitchCard(
                                            title = stringResource(R.string.tweak_vendor_features_title),
                                            subtitle = stringResource(R.string.tweak_vendor_features_desc),
                                            checked = draft.unlockVendorFeatures,
                                            onChecked = { on -> onUpdateDraft { it.copy(unlockVendorFeatures = on) } },
                                            onInspect = { onInspectTweak(TweakInspectId.VENDOR_FEATURES) },
                                            compliance = complianceMap[TweakCheckId.VENDOR_FEATURES],
                                            isAppliedByNlSound = active.unlockVendorFeatures,
                                            detailedMode = detailedMode,
                                        )
                                    }
                                }
                                if (showAcdb) {
                                    item(key = "acdb") {
                                        AcdbTuningCard(
                                            hw = hw,
                                            draft = draft,
                                            isCheckingRemoteAcdb = uiState.isCheckingRemoteAcdb,
                                            expert = expert,
                                            onCheckRemoteAcdb = onCheckRemoteAcdb,
                                            onUpdateDraft = onUpdateDraft,
                                            detailedMode = detailedMode,
                                            onOpenAcdbTuner = onOpenAcdbTuner,
                                            onOpenAcdbGraphInspector = onOpenAcdbGraphInspector,
                                        )
                                    }
                                }
                                if (showSmartPa) {
                                    item(key = "smartpa") {
                                        SmartPaTuningCard(
                                            hw = hw,
                                            draft = draft,
                                            detailedMode = detailedMode,
                                            onOpenAmpTuner = onOpenAmpTuner,
                                            onOpenAmpInspector = onOpenAmpInspector,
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

            // Non-overlapping Docked Pending Changes Action Bar
            AnimatedVisibility(
                visible = pendingCount > 0,
                enter = if (animationsEnabled) {
                    expandVertically(ExpressiveMotionSpecs.spatialSpring()) + fadeIn()
                } else {
                    fadeIn(snap<Float>())
                },
                exit = if (animationsEnabled) {
                    shrinkVertically(ExpressiveMotionSpecs.spatialSpring()) + fadeOut()
                } else {
                    fadeOut(snap<Float>())
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                AdaptiveContentContainer {
                ExpressiveCard(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = AppIcons.Tune,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.tuning_pending_title, pendingCount),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val plan = uiState.pendingPlan
                                val metaText = when {
                                    uiState.isBuildingPlan -> stringResource(R.string.tuning_plan_calculating)
                                    expert && plan != null -> stringResource(
                                        R.string.tuning_pending_plan_meta,
                                        plan.fileChanges.size,
                                        plan.propChanges.size,
                                        plan.alsaChanges.size,
                                    )
                                    else -> stringResource(R.string.sound_pending_friendly_meta)
                                }
                                Text(
                                    text = metaText,
                                    style = if (expert) AppMonoTypography.caption else MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.extendedColors.secondaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        ExpressiveActionButtonGroup(
                            items = listOf(
                                ExpressiveActionItem(
                                    label = stringResource(R.string.action_review_apply),
                                    style = ExpressiveButtonStyle.FILLED,
                                    onClick = onOpenPlanReview,
                                ),
                                ExpressiveActionItem(
                                    label = stringResource(R.string.action_discard),
                                    style = ExpressiveButtonStyle.OUTLINED,
                                    isDestructive = true,
                                    weight = 0.58f,
                                    onClick = onDiscardDraft,
                                ),
                            ),
                            height = 42.dp,
                        )
                    }
                }
                }
            }
        }
}

@Composable
private fun soundCategoryColors(art: SoundCategoryArt): Pair<Color, Color> = when (art) {
    SoundCategoryArt.VOLUME_BALANCE -> MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.primaryContainer
    SoundCategoryArt.CLARITY_DYNAMICS -> MaterialTheme.colorScheme.tertiary to MaterialTheme.colorScheme.tertiaryContainer
    SoundCategoryArt.HEADPHONES_IO -> MaterialTheme.colorScheme.secondary to MaterialTheme.colorScheme.secondaryContainer
    SoundCategoryArt.PURE_DIRECT -> MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.secondaryContainer
    SoundCategoryArt.ENGINEERING -> MaterialTheme.colorScheme.secondary to MaterialTheme.colorScheme.surfaceContainerHighest
}

@Composable
private fun SoundCategoryHubCard(
    meta: SoundCategoryMeta,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val ext = MaterialTheme.extendedColors
    val surfaceStyle = LocalSurfaceStyle.current
    val icon = when (meta.art) {
        SoundCategoryArt.VOLUME_BALANCE -> AppIcons.Speaker
        SoundCategoryArt.CLARITY_DYNAMICS -> AppIcons.GraphicEq
        SoundCategoryArt.HEADPHONES_IO -> AppIcons.Headphones
        SoundCategoryArt.PURE_DIRECT -> AppIcons.Sparkle
        SoundCategoryArt.ENGINEERING -> AppIcons.Diagnostics
    }

    ExpressiveCard(
        modifier = modifier,
        containerColor = cs.surfaceContainerLow,
        borderColor = if (meta.activeCount > 0) cs.primary.copy(alpha = 0.28f) else ext.cardBorder,
        contentPadding = PaddingValues(14.dp),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(surfaceStyle.iconContainerRadius))
                    .background(cs.surfaceContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (meta.activeCount > 0) cs.primary else cs.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
            when {
                meta.activeCount > 0 -> StatusBadge(
                    text = stringResource(R.string.tuning_cat_active_count, meta.activeCount),
                    customContentColor = cs.onPrimary,
                    customContainerColor = cs.primary,
                    mono = true,
                )
                meta.allDoneInRom -> StatusBadge(
                    text = stringResource(R.string.diag_tinymix_ok),
                    tone = BadgeTone.SUCCESS,
                    leadingIcon = AppIcons.Check,
                )
                else -> Icon(
                    imageVector = AppIcons.ChevronRight,
                    contentDescription = null,
                    tint = ext.secondaryText,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        Text(
            text = stringResource(meta.titleRes),
            style = MaterialTheme.typography.titleMedium,
            color = cs.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(meta.subtitleRes),
            style = MaterialTheme.typography.bodySmall,
            color = ext.secondaryText,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CategoryDetailHeaderCard(
    meta: SoundCategoryMeta,
    onBack: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val ext = MaterialTheme.extendedColors
    val haptics = rememberAppHaptics()
    val backInteraction = remember { MutableInteractionSource() }
    val (accent, container) = soundCategoryColors(meta.art)

    ExpressiveCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                onClick = {
                    haptics.click()
                    onBack()
                },
                interactionSource = backInteraction,
                shape = CircleShape,
                color = cs.surfaceContainerHigh,
                border = BorderStroke(1.dp, ext.cardBorder),
                modifier = Modifier
                    .size(38.dp)
                    .expressivePressScale(backInteraction, pressedScale = ExpressivePressScale.COMPACT),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = AppIcons.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                        tint = cs.onSurface,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(meta.titleRes),
                    style = MaterialTheme.typography.titleLarge,
                    color = cs.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(meta.subtitleRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.secondaryText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            SoundCategoryIllustration(
                art = meta.art,
                accentColor = accent,
                containerColor = container,
                modifier = Modifier.size(46.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TweakSwitchCard(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChecked: (Boolean) -> Unit,
    onInspect: (() -> Unit)? = null,
    enabled: Boolean = true,
    warningBadge: String? = null,
    compliance: TweakComplianceItem? = null,
    isAppliedByNlSound: Boolean = false,
    detailedMode: Boolean = false,
) {
    val animationsEnabled = rememberSystemAnimationsEnabled()
    val cs = MaterialTheme.colorScheme
    val ext = MaterialTheme.extendedColors
    val cardColor by animateColorAsState(
        targetValue = if (checked) cs.surfaceContainer else cs.surfaceContainerLow,
        animationSpec = if (animationsEnabled) ExpressiveMotionSpecs.fastSpring<Color>() else snap<Color>(),
        label = "tweakCardBg",
    )
    ExpressiveCard(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = if (animationsEnabled) {
                    ExpressiveMotionSpecs.spatialSpring<androidx.compose.ui.unit.IntSize>()
                } else {
                    snap<androidx.compose.ui.unit.IntSize>()
                },
            ),
        containerColor = cardColor,
        borderColor = if (checked) cs.primary.copy(alpha = 0.28f) else ext.cardBorder,
        onClick = onInspect,
    ) {
        InlineSwitchRow(
            title = title,
            subtitle = subtitle,
            checked = checked,
            onChecked = onChecked,
            enabled = enabled,
            warningBadge = warningBadge,
            compliance = compliance,
            isAppliedByNlSound = isAppliedByNlSound,
            detailedMode = detailedMode,
        )
    }
}

@Composable
private fun InlineSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChecked: (Boolean) -> Unit,
    enabled: Boolean = true,
    warningBadge: String? = null,
    compliance: TweakComplianceItem? = null,
    isAppliedByNlSound: Boolean = false,
    detailedMode: Boolean = false,
) {
    val palette = LocalStatusPalette.current
    val isLockedByStock = compliance?.state == TweakComplianceState.ALREADY_DONE && !isAppliedByNlSound
    val effectiveEnabled = enabled && !isLockedByStock
    val effectiveChecked = if (isLockedByStock) true else checked

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DaxSwitchRow(
            title = title,
            subtitle = if (isLockedByStock) stringResource(R.string.compliance_desc_done_rom) else subtitle,
            checked = effectiveChecked,
            onCheckedChange = onChecked,
            enabled = effectiveEnabled,
        )

        if (detailedMode && compliance != null && compliance.state != TweakComplianceState.UNAVAILABLE) {
            if (isLockedByStock) {
                StatusPill(
                    text = stringResource(R.string.compliance_badge_done_rom),
                    color = palette.ok,
                    containerColor = palette.okContainer,
                    leadingIcon = AppIcons.Check,
                )
            } else {
                TweakComplianceIndicator(
                    compliance = compliance,
                    isLockedByStock = false,
                    isAppliedByNlSound = isAppliedByNlSound,
                )
            }
        }

        if (!warningBadge.isNullOrBlank()) {
            StatusPill(
                text = warningBadge,
                color = palette.warn,
                containerColor = palette.warnContainer,
            )
        }
    }
}

@Composable
private fun TweakComplianceIndicator(
    compliance: TweakComplianceItem,
    isLockedByStock: Boolean,
    isAppliedByNlSound: Boolean,
) {
    val palette = LocalStatusPalette.current

    when {
        isLockedByStock -> Unit
        isAppliedByNlSound && compliance.state == TweakComplianceState.ALREADY_DONE -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusPill(
                    text = stringResource(R.string.compliance_badge_done_nlsound),
                    color = palette.ok,
                    containerColor = palette.okContainer,
                    leadingIcon = AppIcons.Check,
                )
                if (compliance.evidence.isNotBlank()) {
                    Text(
                        text = compliance.evidence,
                        style = MaterialTheme.typography.labelSmall.tabularMono(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        compliance.isMultiParam -> {
            val fraction = compliance.progressFraction
            val barColor = when {
                fraction >= 0.75f -> palette.ok
                fraction > 0f -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.outline
            }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (compliance.satisfiedCount > 0) {
                            stringResource(
                                R.string.compliance_progress_label,
                                compliance.satisfiedCount,
                                compliance.totalCount,
                                compliance.percent,
                            )
                        } else {
                            stringResource(R.string.compliance_recommended_multi, compliance.totalCount)
                        },
                        style = MaterialTheme.typography.labelSmall.tabularMono(),
                        fontWeight = FontWeight.Medium,
                        color = if (compliance.satisfiedCount > 0) barColor else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (compliance.evidence.isNotBlank()) {
                        Text(
                            text = compliance.evidence,
                            style = MaterialTheme.typography.labelSmall.tabularMono(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                ) {
                    if (fraction > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(fraction.coerceIn(0.03f, 1f))
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(50))
                                .background(barColor),
                        )
                    }
                }
            }
        }

        else -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.compliance_recommended_single),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (compliance.evidence.isNotBlank()) {
                    Text(
                        text = "· ${compliance.evidence}",
                        style = MaterialTheme.typography.labelSmall.tabularMono(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
