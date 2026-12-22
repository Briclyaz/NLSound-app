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
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.AppUiState
import com.nlsound.app.ui.TweakInspectId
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
    hasDolby: Boolean = false,
    onUpdateDraft: ((TweakConfig) -> TweakConfig) -> Unit,
    onResetDraftToStock: () -> Unit,
    onDiscardDraft: () -> Unit,
    onOpenPlanReview: () -> Unit,
    onCheckRemoteAcdb: () -> Unit,
    onInspectTweak: (TweakInspectId) -> Unit = {},
    onOpenTinymixManager: () -> Unit = {},
) {
    val haptics = rememberAppHaptics()
    val palette = LocalStatusPalette.current
    val hw = uiState.hardware
    val caps = hw.capabilities
    val complianceMap = caps.compliance
    val active = uiState.activeConfig
    val draft = uiState.draftConfig
    val expert = uiState.expertMode
    val pendingCount = uiState.pendingSystemChangeCount

    var selectedCategory by rememberSaveable { mutableStateOf<SoundCategoryId?>(null) }
    var showUnavailable by remember { mutableStateOf(false) }

    fun isCheckAvailable(id: TweakCheckId): Boolean =
        complianceMap[id]?.state != TweakComplianceState.UNAVAILABLE

    fun categoryAllDoneInRom(checkIds: List<TweakCheckId>): Boolean {
        val visible = checkIds.mapNotNull { complianceMap[it] }.filter { it.state != TweakComplianceState.UNAVAILABLE }
        return visible.isNotEmpty() && visible.all { it.state == TweakComplianceState.ALREADY_DONE }
    }

    // Per-tweak availability flags
    val showRxGain = caps.hasRxVolumeControl || hw.inventory.mixerPaths.isNotEmpty()
    val showMicGain = caps.hasMicVolumeControl || hw.inventory.mixerPaths.isNotEmpty()
    val showVolSteps = !hw.isVolumeStepsProtected

    val showDrc = isCheckAvailable(TweakCheckId.DRC_LIMITERS)
    val showSafeVol = isCheckAvailable(TweakCheckId.SAFE_VOLUME_AAC_DRC)
    val showPalPower = isCheckAvailable(TweakCheckId.PAL_POWER_THROTTLING)
    val showHalHifi = isCheckAvailable(TweakCheckId.HAL_HIFI_OFFLOAD)

    val showHpf = caps.hasHpfSupport && isCheckAvailable(TweakCheckId.HPF_4HZ)
    val showAnalogHifi = isCheckAvailable(TweakCheckId.HEADPHONE_ANALOG_HIFI)
    val showBluetooth = isCheckAvailable(TweakCheckId.BLUETOOTH_OPTIMIZATION)
    val showUsbMic = isCheckAvailable(TweakCheckId.USB_DAC_MIC_FIX)

    val showSpatializer = isCheckAvailable(TweakCheckId.DISABLE_SPATIALIZER)
    val showOemFx = isCheckAvailable(TweakCheckId.DISABLE_OEM_EFFECTS)
    val showAaudio = isCheckAvailable(TweakCheckId.AAUDIO_MMAP)
    val showHifiDirect = isCheckAvailable(TweakCheckId.HIFI_DIRECT_PATH)
    val showDirectPcm = hw.inventory.hasDirectPcmPolicies && isCheckAvailable(TweakCheckId.DIRECT_PCM_ROUTING)
    val showDisableAll = isCheckAvailable(TweakCheckId.DISABLE_ALL_EFFECTS)

    val showResampler = isCheckAvailable(TweakCheckId.BUILDPROP_RESAMPLER)
    val showTinymix = isCheckAvailable(TweakCheckId.HARDWARE_TINYMIX)
    val showVendorFeat = hw.inventory.hasVendorFeatures && isCheckAvailable(TweakCheckId.VENDOR_FEATURES)
    val showAcdb = hw.inventory.acdbFiles.isNotEmpty() || hw.supportsPrePatchedAcdb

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

    val engineeringCategory = if (engTotal > 0) {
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

    AdaptiveContentContainer {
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
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = bottomPadding),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        // Live prop truth scan indicator with real progress
                        item(key = "prop_truth_progress") {
                            ExpressiveExpandable(visible = uiState.isScanningPropTruth) {
                                val scanProgress = uiState.propTruthProgress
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
                                            style = MaterialTheme.typography.labelMedium,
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

                        // Top clean summary header + Reset to stock action
                        item(key = "hub_summary") {
                            val totalActive = draft.activeCount
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 2.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top,
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    ExpressiveRollingLabel(
                                        text = if (totalActive > 0) {
                                            stringResource(R.string.sound_hub_active_title, totalActive)
                                        } else {
                                            stringResource(R.string.sound_hub_stock_title)
                                        },
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onBackground,
                                    )
                                    Text(
                                        text = stringResource(R.string.sound_hub_subtitle),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.extendedColors.secondaryText,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (!draft.isAllStock) {
                                    Spacer(Modifier.width(10.dp))
                                    val resetInteraction = remember { MutableInteractionSource() }
                                    Surface(
                                        onClick = {
                                            haptics.reset()
                                            onResetDraftToStock()
                                        },
                                        interactionSource = resetInteraction,
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        border = BorderStroke(1.dp, MaterialTheme.extendedColors.cardBorder),
                                        modifier = Modifier.expressivePressScale(resetInteraction, pressedScale = ExpressivePressScale.COMPACT),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.compliance_action_reset_stock),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                        )
                                    }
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

                        // Unavailable tweaks disclosure (Expert Mode only)
                        if (expert && unavailableItems.isNotEmpty()) {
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
                } else {
                    // === DEDICATED CATEGORY DETAIL SCREEN ===
                    val meta = (mainCategories + listOfNotNull(engineeringCategory))
                        .firstOrNull { it.id == currentCat }
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = bottomPadding),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        // Category Detail Header with Back Button + Illustration
                        if (meta != null) {
                            item(key = "detail_header") {
                                CategoryDetailHeaderCard(
                                    meta = meta,
                                    onBack = {
                                        haptics.click()
                                        selectedCategory = null
                                    },
                                )
                            }
                        }

                        when (currentCat) {
                            SoundCategoryId.VOLUME_BALANCE -> {
                                if (showRxGain) {
                                    item(key = "rx_gain") {
                                        val rxScale = caps.volumeTruth.rxScale
                                        val rxMax = if (expert) caps.rxVolumeMax else caps.rxSafeCap.coerceAtMost(caps.rxVolumeMax)
                                        val rxEnabled = draft.mediaVolumeGain != null
                                        val rxVal = (draft.mediaVolumeGain ?: caps.stockRxVolume).coerceIn(caps.rxVolumeMin, rxMax)
                                        var localRx by remember(rxVal) { mutableFloatStateOf(rxVal.toFloat()) }

                                        BentoCard(modifier = Modifier.fillMaxWidth()) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Column(modifier = Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    Text(
                                                        text = stringResource(if (expert) R.string.tweak_rx_gain_title else R.string.tweak_friendly_rx_gain_title),
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = FontWeight.Bold,
                                                    )
                                                    Text(
                                                        text = if (expert) {
                                                            if (rxScale.isDbScaleKnown && rxScale.zeroDbRaw != null) {
                                                                stringResource(
                                                                    R.string.tweak_gain_db_meta,
                                                                    caps.stockRxVolume,
                                                                    formatSignedDb(rxScale.rawToAbsoluteDb(caps.stockRxVolume) ?: 0f),
                                                                    rxScale.zeroDbRaw!!,
                                                                    formatStepDb(rxScale.stepDb!!),
                                                                )
                                                            } else {
                                                                stringResource(R.string.tweak_rx_gain_dynamic_meta, caps.stockRxVolume, caps.rxVolumeMin, rxMax)
                                                            }
                                                        } else {
                                                            stringResource(R.string.tweak_friendly_rx_gain_desc)
                                                        },
                                                        style = if (expert) MaterialTheme.typography.labelSmall.tabularMono() else MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                                ExpressiveSwitch(
                                                    checked = rxEnabled,
                                                    onCheckedChange = { on ->
                                                        onUpdateDraft { it.copy(mediaVolumeGain = if (on) (caps.stockRxVolume + 6).coerceIn(caps.rxVolumeMin, rxMax) else null) }
                                                    },
                                                )
                                            }
                                            if (rxEnabled) {
                                                Spacer(Modifier.height(12.dp))
                                                val displayRx = localRx.roundToInt()
                                                val aboveZeroWarn = rxScale.isAboveDigitalZero(displayRx) && displayRx > rxScale.stockRaw
                                                val labelText = formatGainValue(rxScale, displayRx, caps.stockRxVolume, expert)
                                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                    Text(
                                                        text = stringResource(R.string.label_target_value),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                    Text(
                                                        text = labelText,
                                                        style = MaterialTheme.typography.labelLarge.tabularMono(),
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (displayRx > caps.rxSafeCap || aboveZeroWarn) palette.warn else MaterialTheme.colorScheme.primary,
                                                    )
                                                }
                                                ExpressiveSlider(
                                                    value = localRx,
                                                    onValueChange = { v -> localRx = v },
                                                    onValueChangeFinished = {
                                                        onUpdateDraft { it.copy(mediaVolumeGain = localRx.roundToInt()) }
                                                    },
                                                    valueRange = caps.rxVolumeMin.toFloat()..rxMax.toFloat(),
                                                    safeCapValue = if (expert) caps.rxSafeCap.toFloat() else null,
                                                )
                                                if (aboveZeroWarn) {
                                                    Text(
                                                        text = stringResource(R.string.tweak_gain_above_zero_db_hint),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = palette.warn,
                                                    )
                                                } else if (!expert && caps.rxVolumeMax > caps.rxSafeCap) {
                                                    Text(
                                                        text = stringResource(R.string.tweak_friendly_safe_cap_hint),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                if (showMicGain) {
                                    item(key = "mic_gain") {
                                        val micScale = caps.volumeTruth.micScale
                                        val micMax = if (expert) caps.micVolumeMax else caps.micSafeCap.coerceAtMost(caps.micVolumeMax)
                                        val micEnabled = draft.micSensitivityGain != null
                                        val micVal = (draft.micSensitivityGain ?: caps.stockMicVolume).coerceIn(caps.micVolumeMin, micMax)
                                        var localMic by remember(micVal) { mutableFloatStateOf(micVal.toFloat()) }

                                        BentoCard(modifier = Modifier.fillMaxWidth()) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Column(modifier = Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    Text(
                                                        text = stringResource(if (expert) R.string.tweak_mic_gain_title else R.string.tweak_friendly_mic_gain_title),
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = FontWeight.Bold,
                                                    )
                                                    Text(
                                                        text = if (expert) {
                                                            if (micScale.isDbScaleKnown && micScale.zeroDbRaw != null) {
                                                                stringResource(
                                                                    R.string.tweak_gain_db_meta,
                                                                    caps.stockMicVolume,
                                                                    formatSignedDb(micScale.rawToAbsoluteDb(caps.stockMicVolume) ?: 0f),
                                                                    micScale.zeroDbRaw!!,
                                                                    formatStepDb(micScale.stepDb!!),
                                                                )
                                                            } else {
                                                                stringResource(R.string.tweak_rx_gain_dynamic_meta, caps.stockMicVolume, caps.micVolumeMin, micMax)
                                                            }
                                                        } else {
                                                            stringResource(R.string.tweak_friendly_mic_gain_desc)
                                                        },
                                                        style = if (expert) MaterialTheme.typography.labelSmall.tabularMono() else MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                                ExpressiveSwitch(
                                                    checked = micEnabled,
                                                    onCheckedChange = { on ->
                                                        onUpdateDraft { it.copy(micSensitivityGain = if (on) (caps.stockMicVolume + 4).coerceIn(caps.micVolumeMin, micMax) else null) }
                                                    },
                                                )
                                            }
                                            if (micEnabled) {
                                                Spacer(Modifier.height(12.dp))
                                                val displayMic = localMic.roundToInt()
                                                val aboveZeroWarn = micScale.isAboveDigitalZero(displayMic) && displayMic > micScale.stockRaw
                                                val labelText = formatGainValue(micScale, displayMic, caps.stockMicVolume, expert)
                                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                    Text(stringResource(R.string.label_target_value), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                    Text(
                                                        text = labelText,
                                                        style = MaterialTheme.typography.labelLarge.tabularMono(),
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (displayMic > caps.micSafeCap || aboveZeroWarn) palette.warn else MaterialTheme.colorScheme.primary,
                                                    )
                                                }
                                                ExpressiveSlider(
                                                    value = localMic,
                                                    onValueChange = { v -> localMic = v },
                                                    onValueChangeFinished = {
                                                        onUpdateDraft { it.copy(micSensitivityGain = localMic.roundToInt()) }
                                                    },
                                                    valueRange = caps.micVolumeMin.toFloat()..micMax.toFloat(),
                                                    safeCapValue = if (expert) caps.micSafeCap.toFloat() else null,
                                                )
                                                if (aboveZeroWarn) {
                                                    Text(
                                                        text = stringResource(R.string.tweak_gain_above_zero_db_hint),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = palette.warn,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                if (showVolSteps) {
                                    item(key = "vol_steps") {
                                        val volEnabled = draft.volumeSteps != null
                                        val romCap = caps.volumeTruth.romMaxStepsCap
                                        val sliderMaxSteps = maxOf(
                                            caps.volumeTruth.effectiveMaxVolumeSteps,
                                            caps.stockVolumeSteps.coerceAtMost(TweakConfig.VOLUME_STEPS_MAX),
                                        ).coerceAtLeast(TweakConfig.VOLUME_STEPS_MIN)
                                        val defaultTargetSteps = 30.coerceIn(TweakConfig.VOLUME_STEPS_MIN, sliderMaxSteps)
                                        val stepPresets = when {
                                            sliderMaxSteps >= 60 -> listOf(25, 30, 45, 60)
                                            sliderMaxSteps >= 30 -> (
                                                listOf(20, 25, 30) +
                                                    if (sliderMaxSteps >= 40) listOf(sliderMaxSteps) else emptyList()
                                                ).distinct()
                                            else -> listOf(
                                                TweakConfig.VOLUME_STEPS_MIN,
                                                (TweakConfig.VOLUME_STEPS_MIN + sliderMaxSteps) / 2,
                                                sliderMaxSteps,
                                            ).distinct()
                                        }
                                        val stepsVal = (draft.volumeSteps ?: defaultTargetSteps)
                                            .coerceIn(TweakConfig.VOLUME_STEPS_MIN, sliderMaxSteps)
                                        var localSteps by remember(stepsVal) { mutableFloatStateOf(stepsVal.toFloat()) }
                                        val patchedCurve = remember(caps.stockHeadsetCurve, caps.volumeCurveMaxIndex) {
                                            InfographicMath.computePatchedVolumeCurve(caps.stockHeadsetCurve, caps.volumeCurveMaxIndex, isSpeaker = false)
                                        }
                                        val subStepFactor = caps.volumeTruth.detectedSubStepFactor

                                        BentoCard(modifier = Modifier.fillMaxWidth()) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Column(modifier = Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    Text(
                                                        text = stringResource(if (expert) R.string.tweak_volume_steps_title else R.string.tweak_friendly_vol_steps_title),
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = FontWeight.Bold,
                                                    )
                                                    Text(
                                                        text = when {
                                                            !expert -> stringResource(R.string.tweak_friendly_vol_steps_desc, caps.stockVolumeSteps)
                                                            romCap != null -> stringResource(R.string.tweak_volume_steps_stock_cap_meta, caps.stockVolumeSteps, romCap)
                                                            else -> stringResource(R.string.tweak_volume_steps_stock_meta, caps.stockVolumeSteps)
                                                        },
                                                        style = if (expert) MaterialTheme.typography.labelSmall.tabularMono() else MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                                ExpressiveSwitch(
                                                    checked = volEnabled,
                                                    onCheckedChange = { on ->
                                                        onUpdateDraft {
                                                            it.copy(volumeSteps = if (on) defaultTargetSteps else null)
                                                        }
                                                    },
                                                )
                                            }
                                            if (volEnabled) {
                                                Spacer(Modifier.height(12.dp))
                                                val displaySteps = localSteps.roundToInt()
                                                ExpressiveConnectedToggleGroup(
                                                    options = stepPresets.map { it.toString() },
                                                    selectedIndex = stepPresets.indexOf(displaySteps),
                                                    onSelected = { idx ->
                                                        val chosen = stepPresets[idx]
                                                        localSteps = chosen.toFloat()
                                                        onUpdateDraft { it.copy(volumeSteps = chosen) }
                                                    },
                                                    height = 40.dp,
                                                )
                                                Spacer(Modifier.height(6.dp))
                                                ExpressiveSlider(
                                                    value = localSteps,
                                                    onValueChange = { v -> localSteps = v },
                                                    onValueChangeFinished = {
                                                        onUpdateDraft { it.copy(volumeSteps = localSteps.roundToInt()) }
                                                    },
                                                    valueRange = TweakConfig.VOLUME_STEPS_MIN.toFloat()..sliderMaxSteps.toFloat(),
                                                )
                                                Text(
                                                    text = if (subStepFactor > 1) {
                                                        stringResource(
                                                            R.string.tweak_volume_steps_selected_with_fine,
                                                            displaySteps,
                                                            displaySteps * subStepFactor,
                                                        )
                                                    } else {
                                                        stringResource(R.string.tweak_volume_steps_selected, displaySteps)
                                                    },
                                                    style = MaterialTheme.typography.labelMedium.tabularMono(),
                                                    color = MaterialTheme.colorScheme.primary,
                                                )
                                                if (romCap != null) {
                                                    Spacer(Modifier.height(2.dp))
                                                    Text(
                                                        text = stringResource(R.string.tweak_volume_steps_rom_cap_hint, romCap),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                            }
                                            if (caps.stockHeadsetCurve.isNotEmpty()) {
                                                Spacer(Modifier.height(12.dp))
                                                VolumeCurveChart(
                                                    stockPoints = caps.stockHeadsetCurve,
                                                    patchedPoints = patchedCurve,
                                                    maxIndex = caps.volumeCurveMaxIndex,
                                                    isPatchedActive = volEnabled,
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            SoundCategoryId.CLARITY_DYNAMICS -> {
                                item(key = "format_card") {
                                    val isDrcEffectivelyOff = draft.disableLimitersAndDrc ||
                                        complianceMap[TweakCheckId.DRC_LIMITERS]?.state == TweakComplianceState.ALREADY_DONE

                                    BentoCard(modifier = Modifier.fillMaxWidth()) {
                                        var showPcmProofSheet by remember { mutableStateOf(false) }
                                        var showPerRouteEditor by rememberSaveable {
                                            mutableStateOf(draft.hasPerRoutePcmOverrides)
                                        }
                                        val pcmTruth = caps.pcmTruth

                                        if (showPcmProofSheet) {
                                            PcmResolutionProofSheet(
                                                pcmTruth = pcmTruth,
                                                onDismiss = { showPcmProofSheet = false },
                                            )
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = stringResource(if (expert) R.string.tweak_bit_depth_title else R.string.tweak_friendly_bit_depth_title),
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                )
                                                Text(
                                                    text = stringResource(R.string.tweak_friendly_bit_depth_desc),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            androidx.compose.material3.IconButton(
                                                onClick = { showPcmProofSheet = true },
                                            ) {
                                                Icon(
                                                    imageVector = AppIcons.Info,
                                                    contentDescription = stringResource(R.string.pcm_proof_title),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                        Spacer(Modifier.height(10.dp))
                                        val bitsList = caps.supportedBitDepths
                                        ExpressiveConnectedToggleGroup(
                                            options = bitsList.map { opt ->
                                                when (opt) {
                                                    BitDepthOption.STOCK -> stringResource(R.string.option_stock)
                                                    BitDepthOption.BIT_16 -> "16"
                                                    BitDepthOption.BIT_24 -> "24"
                                                    BitDepthOption.BIT_32 -> "32"
                                                    BitDepthOption.FLOAT -> "Float"
                                                }
                                            },
                                            selectedIndex = bitsList.indexOf(draft.bitDepth).coerceAtLeast(0),
                                            onSelected = { idx -> onUpdateDraft { it.copy(bitDepth = bitsList[idx]) } },
                                            height = 40.dp,
                                        )

                                        Spacer(Modifier.height(16.dp))
                                        Text(
                                            text = stringResource(if (expert) R.string.tweak_sample_rate_title else R.string.tweak_friendly_sample_rate_title),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Spacer(Modifier.height(8.dp))
                                        val sampleRateOptions = caps.supportedSampleRates.map { rate ->
                                            val lbl = when (rate) {
                                                SampleRateOption.STOCK -> stringResource(R.string.option_stock)
                                                SampleRateOption.HZ_44100 -> "44.1 kHz"
                                                SampleRateOption.HZ_48000 -> "48 kHz"
                                                SampleRateOption.HZ_96000 -> "96 kHz"
                                                SampleRateOption.HZ_192000 -> "192 kHz"
                                                SampleRateOption.HZ_384000 -> "384 kHz"
                                            }
                                            val badge = when (rate) {
                                                SampleRateOption.HZ_96000,
                                                SampleRateOption.HZ_192000,
                                                SampleRateOption.HZ_384000,
                                                -> "Hi-Res"
                                                else -> null
                                            }
                                            ExpressiveDropdownOption(
                                                value = rate,
                                                label = lbl,
                                                badge = badge,
                                            )
                                        }
                                        ExpressiveDropdownSelector(
                                            options = sampleRateOptions,
                                            selectedValue = draft.sampleRate,
                                            onSelected = { rate -> onUpdateDraft { it.copy(sampleRate = rate) } },
                                            leadingIcon = AppIcons.GraphicEq,
                                            monoValue = true,
                                        )

                                        // Compact per-output summary ("How it will apply")
                                        if (pcmTruth.routes.isNotEmpty()) {
                                            Spacer(Modifier.height(12.dp))
                                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Text(
                                                    text = stringResource(R.string.pcm_route_summary_title),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    fontWeight = FontWeight.SemiBold,
                                                )
                                                listOf(PcmOutputRoute.WIRED, PcmOutputRoute.SPEAKER, PcmOutputRoute.USB).forEach { route ->
                                                    val rCap = pcmTruth.routes[route] ?: return@forEach
                                                    val requestedBit = when (route) {
                                                        PcmOutputRoute.WIRED -> draft.wiredBitDepth
                                                        PcmOutputRoute.SPEAKER -> draft.speakerBitDepth
                                                        PcmOutputRoute.USB -> draft.usbBitDepth
                                                    } ?: draft.bitDepth
                                                    val requestedRate = when (route) {
                                                        PcmOutputRoute.WIRED -> draft.wiredSampleRate
                                                        PcmOutputRoute.SPEAKER -> draft.speakerSampleRate
                                                        PcmOutputRoute.USB -> draft.usbSampleRate
                                                    } ?: draft.sampleRate
                                                    val effBit = if (route == PcmOutputRoute.USB && rCap.connectedDeviceName != null) {
                                                        pcmTruth.runtimeBitDepthFor(requestedBit, route)
                                                    } else {
                                                        draft.resolvedBitDepthFor(route, pcmTruth)
                                                    }
                                                    val effRate = if (route == PcmOutputRoute.USB && rCap.connectedDeviceName != null) {
                                                        pcmTruth.runtimeSampleRateFor(requestedRate, route)
                                                    } else {
                                                        draft.resolvedSampleRateFor(route, pcmTruth)
                                                    }
                                                    val clampedRate = pcmTruth.isClampedSampleRate(requestedRate, route) ||
                                                        (route == PcmOutputRoute.USB && rCap.connectedDeviceName != null && effRate != requestedRate && requestedRate != SampleRateOption.STOCK)
                                                    val clampedBit = pcmTruth.isClampedBitDepth(requestedBit, route) ||
                                                        (route == PcmOutputRoute.USB && rCap.connectedDeviceName != null && effBit != requestedBit && requestedBit != BitDepthOption.STOCK)
                                                    val routeLabel = when (route) {
                                                        PcmOutputRoute.WIRED -> stringResource(R.string.pcm_route_wired)
                                                        PcmOutputRoute.SPEAKER -> stringResource(R.string.pcm_route_speaker)
                                                        PcmOutputRoute.USB -> stringResource(R.string.pcm_route_usb)
                                                    }
                                                    val routeIcon = when (route) {
                                                        PcmOutputRoute.WIRED -> AppIcons.Headphones
                                                        PcmOutputRoute.SPEAKER -> AppIcons.Speaker
                                                        PcmOutputRoute.USB -> AppIcons.Memory
                                                    }
                                                    val effLabel = buildList {
                                                        if (effBit != BitDepthOption.STOCK) add("${effBit.bitWidth ?: "16"}-bit")
                                                        if (effRate != SampleRateOption.STOCK) {
                                                            add(
                                                                when (effRate) {
                                                                    SampleRateOption.HZ_44100 -> "44.1 kHz"
                                                                    SampleRateOption.HZ_48000 -> "48 kHz"
                                                                    SampleRateOption.HZ_96000 -> "96 kHz"
                                                                    SampleRateOption.HZ_192000 -> "192 kHz"
                                                                    SampleRateOption.HZ_384000 -> "384 kHz"
                                                                    SampleRateOption.STOCK -> ""
                                                                },
                                                            )
                                                        }
                                                    }.joinToString(" · ").ifBlank { stringResource(R.string.option_stock) }

                                                    val maxRateLabel = when (rCap.maxSampleRate) {
                                                        SampleRateOption.HZ_44100 -> "44.1 kHz"
                                                        SampleRateOption.HZ_48000 -> "48 kHz"
                                                        SampleRateOption.HZ_96000 -> "96 kHz"
                                                        SampleRateOption.HZ_192000 -> "192 kHz"
                                                        SampleRateOption.HZ_384000 -> "384 kHz"
                                                        SampleRateOption.STOCK -> "48 kHz"
                                                    }

                                                    val subtitleText = when {
                                                        route == PcmOutputRoute.USB && rCap.connectedDeviceName != null -> {
                                                            val dacRateStr = when (rCap.connectedMaxSampleRate) {
                                                                SampleRateOption.HZ_44100 -> "44.1 kHz"
                                                                SampleRateOption.HZ_48000 -> "48 kHz"
                                                                SampleRateOption.HZ_96000 -> "96 kHz"
                                                                SampleRateOption.HZ_192000 -> "192 kHz"
                                                                SampleRateOption.HZ_384000 -> "384 kHz"
                                                                else -> "48 kHz"
                                                            }
                                                            if (clampedRate || clampedBit) {
                                                                val limitStr = if (clampedBit) {
                                                                    "${rCap.connectedMaxBitDepth?.bitWidth ?: "16"}-bit · $dacRateStr"
                                                                } else {
                                                                    dacRateStr
                                                                }
                                                                stringResource(R.string.pcm_route_dac_limit, limitStr)
                                                            } else {
                                                                stringResource(R.string.pcm_route_up_to, dacRateStr)
                                                            }
                                                        }
                                                        route == PcmOutputRoute.USB -> {
                                                            stringResource(R.string.pcm_route_up_to, maxRateLabel)
                                                        }
                                                        clampedRate || clampedBit -> {
                                                            stringResource(R.string.pcm_route_driver_limit, maxRateLabel)
                                                        }
                                                        else -> {
                                                            stringResource(R.string.pcm_route_up_to, maxRateLabel)
                                                        }
                                                    }

                                                    Surface(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        shape = RoundedCornerShape(12.dp),
                                                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.45f),
                                                    ) {
                                                        Row(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .padding(horizontal = 12.dp, vertical = 8.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                        ) {
                                                            Icon(
                                                                imageVector = routeIcon,
                                                                contentDescription = null,
                                                                tint = MaterialTheme.colorScheme.primary,
                                                                modifier = Modifier.size(16.dp),
                                                            )
                                                            Column(modifier = Modifier.weight(1f)) {
                                                                Text(
                                                                    text = routeLabel,
                                                                    style = MaterialTheme.typography.bodySmall,
                                                                    fontWeight = FontWeight.SemiBold,
                                                                )
                                                                Text(
                                                                    text = subtitleText,
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    color = if (clampedRate || clampedBit) {
                                                                        palette.warn
                                                                    } else {
                                                                        MaterialTheme.colorScheme.onSurfaceVariant
                                                                    },
                                                                )
                                                            }
                                                            Text(
                                                                text = effLabel,
                                                                style = MaterialTheme.typography.labelMedium.tabularMono(),
                                                                fontWeight = FontWeight.SemiBold,
                                                                color = MaterialTheme.colorScheme.onSurface,
                                                            )
                                                        }
                                                    }
                                                }
                                            }

                                            // Expandable per-output customization
                                            Spacer(Modifier.height(6.dp))
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .clickable { showPerRouteEditor = !showPerRouteEditor }
                                                    .padding(horizontal = 4.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.pcm_route_customize),
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    fontWeight = FontWeight.SemiBold,
                                                )
                                                ExpressiveExpandChevron(
                                                    expanded = showPerRouteEditor,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    size = 18.dp,
                                                )
                                            }

                                            AnimatedVisibility(visible = showPerRouteEditor) {
                                                Column(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(top = 6.dp),
                                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                                ) {
                                                    listOf(PcmOutputRoute.WIRED, PcmOutputRoute.SPEAKER, PcmOutputRoute.USB).forEach { route ->
                                                        val rCap = pcmTruth.routes[route] ?: return@forEach
                                                        val routeTitle = when (route) {
                                                            PcmOutputRoute.WIRED -> stringResource(R.string.pcm_route_wired)
                                                            PcmOutputRoute.SPEAKER -> stringResource(R.string.pcm_route_speaker)
                                                            PcmOutputRoute.USB -> stringResource(R.string.pcm_route_usb)
                                                        }
                                                        val curBit: BitDepthOption? = when (route) {
                                                            PcmOutputRoute.WIRED -> draft.wiredBitDepth
                                                            PcmOutputRoute.SPEAKER -> draft.speakerBitDepth
                                                            PcmOutputRoute.USB -> draft.usbBitDepth
                                                        }
                                                        val curRate: SampleRateOption? = when (route) {
                                                            PcmOutputRoute.WIRED -> draft.wiredSampleRate
                                                            PcmOutputRoute.SPEAKER -> draft.speakerSampleRate
                                                            PcmOutputRoute.USB -> draft.usbSampleRate
                                                        }
                                                        val autoLabel = stringResource(R.string.pcm_route_auto)
                                                        val bitChoices: List<BitDepthOption?> = listOf(null) + rCap.supportedBitDepths
                                                        val rateChoices: List<SampleRateOption?> = listOf(null) + rCap.supportedSampleRates

                                                        Surface(
                                                            modifier = Modifier.fillMaxWidth(),
                                                            shape = RoundedCornerShape(12.dp),
                                                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                                                        ) {
                                                            Column(
                                                                modifier = Modifier.padding(10.dp),
                                                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                                            ) {
                                                                Text(
                                                                    text = routeTitle,
                                                                    style = MaterialTheme.typography.labelLarge,
                                                                    fontWeight = FontWeight.Bold,
                                                                )
                                                                Row(
                                                                    modifier = Modifier.fillMaxWidth(),
                                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                                ) {
                                                                    Box(modifier = Modifier.weight(1f)) {
                                                                        ExpressiveDropdownSelector(
                                                                            options = bitChoices.map { opt ->
                                                                                ExpressiveDropdownOption(
                                                                                    value = opt,
                                                                                    label = when (opt) {
                                                                                        null -> autoLabel
                                                                                        BitDepthOption.STOCK -> stringResource(R.string.option_stock)
                                                                                        BitDepthOption.BIT_16 -> "16-bit"
                                                                                        BitDepthOption.BIT_24 -> "24-bit"
                                                                                        BitDepthOption.BIT_32 -> "32-bit"
                                                                                        BitDepthOption.FLOAT -> "Float"
                                                                                    },
                                                                                )
                                                                            },
                                                                            selectedValue = curBit,
                                                                            onSelected = { sel ->
                                                                                onUpdateDraft { c ->
                                                                                    when (route) {
                                                                                        PcmOutputRoute.WIRED -> c.copy(wiredBitDepth = sel)
                                                                                        PcmOutputRoute.SPEAKER -> c.copy(speakerBitDepth = sel)
                                                                                        PcmOutputRoute.USB -> c.copy(usbBitDepth = sel)
                                                                                    }
                                                                                }
                                                                            },
                                                                            monoValue = true,
                                                                        )
                                                                    }
                                                                    Box(modifier = Modifier.weight(1f)) {
                                                                        ExpressiveDropdownSelector(
                                                                            options = rateChoices.map { opt ->
                                                                                ExpressiveDropdownOption(
                                                                                    value = opt,
                                                                                    label = when (opt) {
                                                                                        null -> autoLabel
                                                                                        SampleRateOption.STOCK -> stringResource(R.string.option_stock)
                                                                                        SampleRateOption.HZ_44100 -> "44.1 kHz"
                                                                                        SampleRateOption.HZ_48000 -> "48 kHz"
                                                                                        SampleRateOption.HZ_96000 -> "96 kHz"
                                                                                        SampleRateOption.HZ_192000 -> "192 kHz"
                                                                                        SampleRateOption.HZ_384000 -> "384 kHz"
                                                                                    },
                                                                                )
                                                                            },
                                                                            selectedValue = curRate,
                                                                            onSelected = { sel ->
                                                                                onUpdateDraft { c ->
                                                                                    when (route) {
                                                                                        PcmOutputRoute.WIRED -> c.copy(wiredSampleRate = sel)
                                                                                        PcmOutputRoute.SPEAKER -> c.copy(speakerSampleRate = sel)
                                                                                        PcmOutputRoute.USB -> c.copy(usbSampleRate = sel)
                                                                                    }
                                                                                }
                                                                            },
                                                                            monoValue = true,
                                                                        )
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                    if (draft.hasPerRoutePcmOverrides) {
                                                        TextButton(
                                                            onClick = {
                                                                onUpdateDraft {
                                                                    it.copy(
                                                                        wiredBitDepth = null,
                                                                        wiredSampleRate = null,
                                                                        speakerBitDepth = null,
                                                                        speakerSampleRate = null,
                                                                        usbBitDepth = null,
                                                                        usbSampleRate = null,
                                                                    )
                                                                }
                                                            },
                                                        ) {
                                                            Text(text = stringResource(R.string.pcm_route_reset_auto))
                                                        }
                                                    }
                                                }
                                            }
                                        }

                                        Spacer(Modifier.height(12.dp))
                                        BitDepthDrcChart(
                                            selectedBitDepth = draft.bitDepth,
                                            drcDisabled = isDrcEffectivelyOff,
                                        )
                                    }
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
                                            expertMode = expert,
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
                                            expertMode = expert,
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
                                            expertMode = expert,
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
                                            expertMode = expert,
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
                                                expertMode = expert,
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
                                            expertMode = expert,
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
                                            expertMode = expert,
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
                                            expertMode = expert,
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
                                            expertMode = expert,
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
                                            expertMode = expert,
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
                                            expertMode = expert,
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
                                            expertMode = expert,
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
                                            expertMode = expert,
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
                                            expertMode = expert,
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
                                            expertMode = true,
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
                                            expertMode = true,
                                        )
                                    }
                                }
                                item(key = "tinymix_manager") {
                                    BentoCard(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                haptics.click()
                                                onOpenTinymixManager()
                                            },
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
                                            expertMode = true,
                                        )
                                    }
                                }
                                if (showAcdb) {
                                    item(key = "acdb") {
                                        BentoCard(modifier = Modifier.fillMaxWidth()) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    Text(stringResource(R.string.tweak_acdb_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                                    Text(
                                                        text = stringResource(R.string.tweak_acdb_files_meta, hw.inventory.acdbFiles.size),
                                                        style = MaterialTheme.typography.labelSmall.tabularMono(),
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                    hw.capabilities.remoteAcdbArchiveName?.takeIf { it.isNotBlank() }?.let { archive ->
                                                        Text(
                                                            text = stringResource(R.string.tweak_acdb_github_found, archive),
                                                            style = MaterialTheme.typography.labelSmall.tabularMono(),
                                                            color = palette.ok,
                                                        )
                                                    }
                                                }
                                                if (uiState.isCheckingRemoteAcdb) {
                                                    ExpressiveLoadingIndicator(size = 32.dp)
                                                } else {
                                                    val acdbInteraction = remember { MutableInteractionSource() }
                                                    OutlinedButton(
                                                        onClick = { haptics.click(); onCheckRemoteAcdb() },
                                                        interactionSource = acdbInteraction,
                                                        shapes = ButtonDefaults.shapes(),
                                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                                        modifier = Modifier.expressivePressScale(
                                                            acdbInteraction,
                                                            pressedScale = ExpressivePressScale.COMPACT,
                                                        ),
                                                    ) {
                                                        Text(stringResource(R.string.action_check_github_acdb), style = MaterialTheme.typography.labelSmall)
                                                    }
                                                }
                                            }
                                            Spacer(Modifier.height(10.dp))
                                            val acdbDropdownOptions = buildList {
                                                add(
                                                    ExpressiveDropdownOption(
                                                        value = AcdbModeOption.STOCK,
                                                        label = stringResource(R.string.option_stock),
                                                    ),
                                                )
                                                if (hw.inventory.hasLegacyAcdbFiles) {
                                                    add(
                                                        ExpressiveDropdownOption(
                                                            value = AcdbModeOption.ZERO_BASIC,
                                                            label = stringResource(R.string.acdb_zero_basic),
                                                        ),
                                                    )
                                                    add(
                                                        ExpressiveDropdownOption(
                                                            value = AcdbModeOption.ZERO_GENERAL,
                                                            label = stringResource(R.string.acdb_zero_general),
                                                        ),
                                                    )
                                                    if (expert) {
                                                        add(
                                                            ExpressiveDropdownOption(
                                                                value = AcdbModeOption.ZERO_SPEAKER,
                                                                label = stringResource(R.string.acdb_zero_speaker),
                                                            ),
                                                        )
                                                    }
                                                }
                                                if (hw.supportsPrePatchedAcdb) {
                                                    add(
                                                        ExpressiveDropdownOption(
                                                            value = AcdbModeOption.PREPATCHED_GITHUB,
                                                            label = stringResource(R.string.acdb_prepatched),
                                                            badge = "GitHub",
                                                        ),
                                                    )
                                                }
                                            }
                                            ExpressiveDropdownSelector(
                                                options = acdbDropdownOptions,
                                                selectedValue = draft.acdbMode,
                                                onSelected = { mode -> onUpdateDraft { it.copy(acdbMode = mode) } },
                                                leadingIcon = AppIcons.Layers,
                                            )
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
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                ExpressiveCard(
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
private fun TweakSwitchCard(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChecked: (Boolean) -> Unit,
    onInspect: (() -> Unit)? = null,
    enabled: Boolean = true,
    warningBadge: String? = null,
    compliance: TweakComplianceItem? = null,
    isAppliedByNlSound: Boolean = false,
    expertMode: Boolean = false,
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
            expertMode = expertMode,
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
    expertMode: Boolean = false,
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

        if (compliance != null && compliance.state != TweakComplianceState.UNAVAILABLE) {
            if (isLockedByStock) {
                StatusPill(
                    text = stringResource(R.string.compliance_badge_done_rom),
                    color = palette.ok,
                    containerColor = palette.okContainer,
                    leadingIcon = AppIcons.Check,
                )
            } else if (expertMode) {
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

private fun formatSignedDb(db: Float): String {
    val formatted = java.util.Locale.US.let { String.format(it, "%.1f", db) }
    return if (db > 0f) "+$formatted dB" else "$formatted dB"
}

private fun formatStepDb(stepDb: Float): String =
    java.util.Locale.US.let { String.format(it, "%.1f", stepDb) }

private fun formatGainValue(
    scale: com.nlsound.core.audio.GainScaleTruth,
    raw: Int,
    stockRaw: Int,
    expert: Boolean,
): String {
    val delta = raw - stockRaw
    val signRaw = if (delta >= 0) "+$delta" else "$delta"
    if (!scale.isDbScaleKnown) {
        return if (expert) "$raw ($signRaw)" else signRaw
    }
    val deltaDbStr = formatSignedDb(scale.deltaDbFromStock(raw) ?: 0f)
    return if (expert) {
        val absDb = scale.rawToAbsoluteDb(raw)
        if (absDb != null) "$raw ($deltaDbStr · ${formatSignedDb(absDb)})" else "$raw ($deltaDbStr)"
    } else {
        deltaDbStr
    }
}
