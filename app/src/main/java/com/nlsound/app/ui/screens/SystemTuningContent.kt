package com.nlsound.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.AppUiState
import com.nlsound.app.ui.components.AdaptiveContentContainer
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.BentoCard
import com.nlsound.app.ui.components.ExpressiveActionButtonGroup
import com.nlsound.app.ui.components.ExpressiveActionItem
import com.nlsound.app.ui.components.ExpressiveButtonStyle
import com.nlsound.app.ui.components.ExpressiveConnectedToggleGroup
import com.nlsound.app.ui.components.ExpressiveLoadingIndicator
import com.nlsound.app.ui.components.ExpressiveShapeBadge
import com.nlsound.app.ui.components.ExpressiveShapeKind
import com.nlsound.app.ui.components.ExpressiveSlider
import com.nlsound.app.ui.components.ExpressiveSwitch
import com.nlsound.app.ui.components.ReadableDiffView
import com.nlsound.app.ui.components.RememberScreenFirstOpenEffect
import com.nlsound.app.ui.components.StatusPill
import com.nlsound.app.ui.components.expressiveEntrance
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.infographics.BitDepthDrcChart
import com.nlsound.app.ui.infographics.HpfResponseChart
import com.nlsound.app.ui.infographics.VolumeCurveChart
import com.nlsound.app.ui.theme.LocalStatusPalette
import com.nlsound.app.ui.theme.tabularMono
import com.nlsound.core.audio.AcdbModeOption
import com.nlsound.core.audio.BitDepthOption
import com.nlsound.core.audio.EffectsPolicyOption
import com.nlsound.core.audio.InfographicMath
import com.nlsound.core.audio.SampleRateOption
import com.nlsound.core.audio.TweakCheckId
import com.nlsound.core.audio.TweakComplianceItem
import com.nlsound.core.audio.TweakComplianceState
import com.nlsound.core.audio.TweakConfig
import kotlin.math.roundToInt

private const val CAT_GAIN = "cat_gain"
private const val CAT_FORMAT = "cat_format"
private const val CAT_DRC_POWER = "cat_drc_power"
private const val CAT_HARDWARE = "cat_hardware"
private const val CAT_RESAMPLER_IO = "cat_resampler_io"
private const val CAT_EFFECTS_DIRECT = "cat_effects_direct"
private const val CAT_ACDB = "cat_acdb"

/**
 * Dynamic System Audio Tuning screen organized into clean collapsible categories with
 * live per-tweak compliance verification and a docked pending-changes bar.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SystemTuningContent(
    uiState: AppUiState,
    onUpdateDraft: ((TweakConfig) -> TweakConfig) -> Unit,
    onResetDraftToStock: () -> Unit,
    onDiscardDraft: () -> Unit,
    onOpenPlanReview: () -> Unit,
    onCheckRemoteAcdb: () -> Unit,
) {
    val haptics = rememberAppHaptics()
    val palette = LocalStatusPalette.current
    val screenKey = "sound"
    val hw = uiState.hardware
    val caps = hw.capabilities
    val complianceMap = caps.compliance
    val active = uiState.activeConfig
    val draft = uiState.draftConfig
    val expert = uiState.expertMode
    val pendingCount = uiState.pendingSystemChangeCount

    RememberScreenFirstOpenEffect(screenKey)

    val expandedCategories = remember { mutableStateMapOf<String, Boolean>() }
    var showVolumeChart by remember { mutableStateOf(false) }
    var showHpfChart by remember { mutableStateOf(false) }
    var showBitDepthChart by remember { mutableStateOf(false) }
    var showInlineDiff by remember { mutableStateOf(false) }
    var showUnavailable by remember { mutableStateOf(false) }

    LaunchedEffect(pendingCount) {
        if (pendingCount == 0) showInlineDiff = false
    }

    fun isCheckAvailable(id: TweakCheckId): Boolean =
        complianceMap[id]?.state != TweakComplianceState.UNAVAILABLE

    // Per-tweak availability flags (100% dynamic across Xiaomi/Realme/OnePlus/Oppo/Vivo/Samsung/Pixel/AOSP)
    val showRxGain = caps.hasRxVolumeControl || hw.inventory.mixerPaths.isNotEmpty()
    val showMicGain = caps.hasMicVolumeControl || hw.inventory.mixerPaths.isNotEmpty()
    val showVolSteps = !hw.isVolumeStepsProtected
    val showGainCategory = showRxGain || showMicGain || showVolSteps

    val showDrc = isCheckAvailable(TweakCheckId.DRC_LIMITERS)
    val showSafeVol = isCheckAvailable(TweakCheckId.SAFE_VOLUME_AAC_DRC)
    val showPalPower = isCheckAvailable(TweakCheckId.PAL_POWER_THROTTLING)
    val showHalHifi = isCheckAvailable(TweakCheckId.HAL_HIFI_OFFLOAD)
    val showDrcPowerCategory = showDrc || showSafeVol || showPalPower || showHalHifi

    val showHpf = caps.hasHpfSupport && isCheckAvailable(TweakCheckId.HPF_4HZ)
    val showAnalogHifi = isCheckAvailable(TweakCheckId.HEADPHONE_ANALOG_HIFI)
    val showTinymix = isCheckAvailable(TweakCheckId.HARDWARE_TINYMIX)
    val showVendorFeat = hw.inventory.hasVendorFeatures && isCheckAvailable(TweakCheckId.VENDOR_FEATURES)
    val showHardwareCategory = showHpf || showAnalogHifi || showTinymix || showVendorFeat

    val showResampler = isCheckAvailable(TweakCheckId.BUILDPROP_RESAMPLER)
    val showBluetooth = isCheckAvailable(TweakCheckId.BLUETOOTH_OPTIMIZATION)
    val showUsbMic = isCheckAvailable(TweakCheckId.USB_DAC_MIC_FIX)
    val showResamplerIoCategory = showResampler || showBluetooth || showUsbMic

    val showSpatializer = isCheckAvailable(TweakCheckId.DISABLE_SPATIALIZER)
    val showOemFx = isCheckAvailable(TweakCheckId.DISABLE_OEM_EFFECTS)
    val showAaudio = isCheckAvailable(TweakCheckId.AAUDIO_MMAP)
    val showHifiDirect = isCheckAvailable(TweakCheckId.HIFI_DIRECT_PATH)
    val showDirectPcm = hw.inventory.hasDirectPcmPolicies && isCheckAvailable(TweakCheckId.DIRECT_PCM_ROUTING)
    val showDisableAll = isCheckAvailable(TweakCheckId.DISABLE_ALL_EFFECTS)
    val showEffectsCategory = showSpatializer || showOemFx || showAaudio || showHifiDirect || showDirectPcm || showDisableAll

    val showAcdbCategory = hw.inventory.acdbFiles.isNotEmpty() || hw.supportsPrePatchedAcdb

    val visibleCategoryKeys = remember(
        showGainCategory,
        showDrcPowerCategory,
        showHardwareCategory,
        showResamplerIoCategory,
        showEffectsCategory,
        showAcdbCategory,
    ) {
        buildList {
            if (showGainCategory) add(CAT_GAIN)
            add(CAT_FORMAT)
            if (showDrcPowerCategory) add(CAT_DRC_POWER)
            if (showHardwareCategory) add(CAT_HARDWARE)
            if (showResamplerIoCategory) add(CAT_RESAMPLER_IO)
            if (showEffectsCategory) add(CAT_EFFECTS_DIRECT)
            if (showAcdbCategory) add(CAT_ACDB)
        }
    }
    val allExpanded = visibleCategoryKeys.isNotEmpty() && visibleCategoryKeys.all { expandedCategories[it] == true }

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

    val auditSummary = remember(complianceMap) {
        val visible = complianceMap.values.filter { it.state != TweakComplianceState.UNAVAILABLE }
        Triple(
            visible.count { it.state == TweakComplianceState.ALREADY_DONE },
            visible.count { it.state == TweakComplianceState.PARTIAL },
            visible.count { it.state == TweakComplianceState.RECOMMENDED },
        )
    }

    fun categoryAllDoneInRom(checkIds: List<TweakCheckId>): Boolean {
        val visible = checkIds.mapNotNull { complianceMap[it] }.filter { it.state != TweakComplianceState.UNAVAILABLE }
        return visible.isNotEmpty() && visible.all { it.state == TweakComplianceState.ALREADY_DONE }
    }

    AdaptiveContentContainer {
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 12.dp,
                    bottom = if (pendingCount > 0) 144.dp else 20.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Live System Audit Summary Card + Expand/Collapse All
                if (complianceMap.isNotEmpty() || !draft.isAllStock) {
                    item(key = "audit_summary") {
                        val (doneCount, partialCount, recCount) = auditSummary
                        BentoCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .expressiveEntrance(0, screenKey),
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(R.string.compliance_summary_title),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Text(
                                            text = stringResource(R.string.compliance_summary_counts, doneCount, partialCount, recCount),
                                            style = MaterialTheme.typography.labelSmall.tabularMono(),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        TextButton(
                                            onClick = {
                                                haptics.click()
                                                val target = !allExpanded
                                                visibleCategoryKeys.forEach { expandedCategories[it] = target }
                                            },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                        ) {
                                            Text(
                                                text = stringResource(
                                                    if (allExpanded) R.string.tuning_collapse_all else R.string.tuning_expand_all,
                                                ),
                                                style = MaterialTheme.typography.labelMedium,
                                            )
                                        }
                                        if (!draft.isAllStock) {
                                            TextButton(
                                                onClick = { haptics.reset(); onResetDraftToStock() },
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.compliance_action_reset_stock),
                                                    style = MaterialTheme.typography.labelMedium,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // === CATEGORY 1: Gain & Volume ===
                if (showGainCategory) {
                    item(key = CAT_GAIN) {
                        val gainItemCount = listOf(showRxGain, showMicGain, showVolSteps).count { it }
                        val gainActiveCount = listOf(
                            showRxGain && draft.mediaVolumeGain != null,
                            showMicGain && draft.micSensitivityGain != null,
                            showVolSteps && draft.volumeSteps != null,
                        ).count { it }

                        ExpandableTweakCategoryCard(
                            title = stringResource(R.string.tuning_section_gain),
                            subtitle = stringResource(R.string.tuning_section_gain_sub),
                            icon = AppIcons.Tune,
                            shapeKind = ExpressiveShapeKind.COOKIE_7,
                            iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            iconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            expanded = expandedCategories[CAT_GAIN] == true,
                            onToggle = { expandedCategories[CAT_GAIN] = !(expandedCategories[CAT_GAIN] == true) },
                            activeCount = gainActiveCount,
                            totalCount = gainItemCount,
                            allDoneInRom = false,
                            modifier = Modifier.expressiveEntrance(1, screenKey),
                        ) {
                            var added = false
                            if (showRxGain) {
                                val rxMax = if (expert) caps.rxVolumeMax else caps.rxSafeCap.coerceAtMost(caps.rxVolumeMax)
                                val rxEnabled = draft.mediaVolumeGain != null
                                val rxVal = (draft.mediaVolumeGain ?: caps.stockRxVolume).coerceIn(caps.rxVolumeMin, rxMax)
                                var localRx by remember(rxVal) { mutableFloatStateOf(rxVal.toFloat()) }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                        Text(stringResource(R.string.tweak_rx_gain_title), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            text = stringResource(R.string.tweak_rx_gain_dynamic_meta, caps.stockRxVolume, caps.rxVolumeMin, rxMax),
                                            style = MaterialTheme.typography.labelSmall.tabularMono(),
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
                                    Spacer(Modifier.height(8.dp))
                                    val displayRx = localRx.roundToInt()
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(stringResource(R.string.label_target_value), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        val delta = displayRx - caps.stockRxVolume
                                        val signStr = if (delta >= 0) "+$delta" else "$delta"
                                        Text(
                                            text = "$displayRx ($signStr)",
                                            style = MaterialTheme.typography.labelLarge.tabularMono(),
                                            fontWeight = FontWeight.Bold,
                                            color = if (displayRx > caps.rxSafeCap) palette.warn else MaterialTheme.colorScheme.primary,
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
                                    if (!expert && caps.rxVolumeMax > caps.rxSafeCap) {
                                        Text(
                                            text = stringResource(R.string.tweak_safe_cap_hint, caps.rxSafeCap),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                added = true
                            }

                            if (showMicGain) {
                                if (added) CategoryInnerDivider()
                                val micMax = if (expert) caps.micVolumeMax else caps.micSafeCap.coerceAtMost(caps.micVolumeMax)
                                val micEnabled = draft.micSensitivityGain != null
                                val micVal = (draft.micSensitivityGain ?: caps.stockMicVolume).coerceIn(caps.micVolumeMin, micMax)
                                var localMic by remember(micVal) { mutableFloatStateOf(micVal.toFloat()) }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                        Text(stringResource(R.string.tweak_mic_gain_title), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            text = stringResource(R.string.tweak_mic_gain_dynamic_meta, caps.stockMicVolume, caps.micVolumeMin, micMax),
                                            style = MaterialTheme.typography.labelSmall.tabularMono(),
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
                                    Spacer(Modifier.height(8.dp))
                                    val displayMic = localMic.roundToInt()
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(stringResource(R.string.label_target_value), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(
                                            text = displayMic.toString(),
                                            style = MaterialTheme.typography.labelLarge.tabularMono(),
                                            fontWeight = FontWeight.Bold,
                                            color = if (displayMic > caps.micSafeCap) palette.warn else MaterialTheme.colorScheme.primary,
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
                                }
                                added = true
                            }

                            if (showVolSteps) {
                                if (added) CategoryInnerDivider()
                                val volEnabled = draft.volumeSteps != null
                                val stepsVal = (draft.volumeSteps ?: 30).coerceIn(15, 100)
                                var localSteps by remember(stepsVal) { mutableFloatStateOf(stepsVal.toFloat()) }
                                val patchedCurve = remember(caps.stockHeadsetCurve, caps.volumeCurveMaxIndex) {
                                    InfographicMath.computePatchedVolumeCurve(caps.stockHeadsetCurve, caps.volumeCurveMaxIndex, isSpeaker = false)
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                        Text(stringResource(R.string.tweak_volume_steps_title), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            text = stringResource(R.string.tweak_volume_steps_stock_meta, caps.stockVolumeSteps),
                                            style = MaterialTheme.typography.labelSmall.tabularMono(),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    ExpressiveSwitch(
                                        checked = volEnabled,
                                        onCheckedChange = { on ->
                                            onUpdateDraft { it.copy(volumeSteps = if (on) 30 else null) }
                                        },
                                    )
                                }
                                if (volEnabled) {
                                    Spacer(Modifier.height(8.dp))
                                    val displaySteps = localSteps.roundToInt()
                                    ExpressiveConnectedToggleGroup(
                                        options = listOf("25", "30", "45", "60"),
                                        selectedIndex = listOf(25, 30, 45, 60).indexOf(displaySteps),
                                        onSelected = { idx ->
                                            val chosen = listOf(25, 30, 45, 60)[idx]
                                            localSteps = chosen.toFloat()
                                            onUpdateDraft { it.copy(volumeSteps = chosen) }
                                        },
                                        height = 38.dp,
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    ExpressiveSlider(
                                        value = localSteps,
                                        onValueChange = { v -> localSteps = v },
                                        onValueChangeFinished = {
                                            onUpdateDraft { it.copy(volumeSteps = localSteps.roundToInt()) }
                                        },
                                        valueRange = 15f..100f,
                                    )
                                    Text(
                                        text = stringResource(R.string.tweak_volume_steps_selected, displaySteps),
                                        style = MaterialTheme.typography.labelMedium.tabularMono(),
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                TextButton(
                                    onClick = { haptics.click(); showVolumeChart = !showVolumeChart },
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                                ) {
                                    Text(if (showVolumeChart) stringResource(R.string.action_hide_graph) else stringResource(R.string.action_show_volume_curve))
                                }
                                if (showVolumeChart) {
                                    VolumeCurveChart(
                                        stockPoints = caps.stockHeadsetCurve,
                                        patchedPoints = patchedCurve,
                                        maxIndex = caps.volumeCurveMaxIndex,
                                        isPatchedActive = volEnabled,
                                        modifier = Modifier.padding(top = 6.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // === CATEGORY 2: PCM Signal Format ===
                item(key = CAT_FORMAT) {
                    val formatActiveCount = listOf(
                        draft.bitDepth != BitDepthOption.STOCK,
                        draft.sampleRate != SampleRateOption.STOCK,
                    ).count { it }
                    val isDrcEffectivelyOff = draft.disableLimitersAndDrc ||
                        complianceMap[TweakCheckId.DRC_LIMITERS]?.state == TweakComplianceState.ALREADY_DONE

                    ExpandableTweakCategoryCard(
                        title = stringResource(R.string.tuning_section_format),
                        subtitle = stringResource(R.string.tuning_section_format_sub),
                        icon = AppIcons.GraphicEq,
                        shapeKind = ExpressiveShapeKind.CLOVER_4,
                        iconContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                        iconContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        expanded = expandedCategories[CAT_FORMAT] == true,
                        onToggle = { expandedCategories[CAT_FORMAT] = !(expandedCategories[CAT_FORMAT] == true) },
                        activeCount = formatActiveCount,
                        totalCount = 2,
                        allDoneInRom = false,
                        modifier = Modifier.expressiveEntrance(2, screenKey),
                    ) {
                        val stockBitsLabel = remember(caps.supportedBitDepths) {
                            caps.supportedBitDepths.filter { it != BitDepthOption.STOCK }.joinToString("/") {
                                when (it) {
                                    BitDepthOption.BIT_16 -> "16"
                                    BitDepthOption.BIT_24 -> "24"
                                    BitDepthOption.BIT_32 -> "32"
                                    BitDepthOption.FLOAT -> "Float"
                                    BitDepthOption.STOCK -> ""
                                }
                            } + "-bit"
                        }
                        val stockMaxRateLabel = remember(caps.supportedSampleRates) {
                            val maxHz = caps.supportedSampleRates.mapNotNull { it.hz }.maxOrNull() ?: 48000
                            if (maxHz % 1000 == 0) "${maxHz / 1000} kHz" else "${maxHz / 1000.0} kHz"
                        }
                        Text(stringResource(R.string.tweak_bit_depth_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            text = stringResource(R.string.compliance_stock_format_summary, stockBitsLabel, stockMaxRateLabel),
                            style = MaterialTheme.typography.labelSmall.tabularMono(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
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
                            height = 38.dp,
                        )

                        Spacer(Modifier.height(14.dp))
                        Text(stringResource(R.string.tweak_sample_rate_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            caps.supportedSampleRates.forEach { rate ->
                                val lbl = when (rate) {
                                    SampleRateOption.STOCK -> stringResource(R.string.option_stock)
                                    SampleRateOption.HZ_44100 -> "44.1 kHz"
                                    SampleRateOption.HZ_48000 -> "48 kHz"
                                    SampleRateOption.HZ_96000 -> "96 kHz"
                                    SampleRateOption.HZ_192000 -> "192 kHz"
                                    SampleRateOption.HZ_384000 -> "384 kHz"
                                }
                                FilterChip(
                                    selected = draft.sampleRate == rate,
                                    onClick = { haptics.click(); onUpdateDraft { it.copy(sampleRate = rate) } },
                                    shape = RoundedCornerShape(50),
                                    label = { Text(lbl, style = MaterialTheme.typography.labelMedium.tabularMono()) },
                                )
                            }
                        }

                        Spacer(Modifier.height(6.dp))
                        TextButton(
                            onClick = { haptics.click(); showBitDepthChart = !showBitDepthChart },
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                        ) {
                            Text(if (showBitDepthChart) stringResource(R.string.action_hide_graph) else stringResource(R.string.action_show_dr_graph))
                        }
                        if (showBitDepthChart) {
                            BitDepthDrcChart(
                                selectedBitDepth = draft.bitDepth,
                                drcDisabled = isDrcEffectivelyOff,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                    }
                }

                // === CATEGORY 3: DRC, Limiters & HAL Power ===
                if (showDrcPowerCategory) {
                    item(key = CAT_DRC_POWER) {
                        val drcIds = listOf(
                            TweakCheckId.DRC_LIMITERS,
                            TweakCheckId.SAFE_VOLUME_AAC_DRC,
                            TweakCheckId.PAL_POWER_THROTTLING,
                            TweakCheckId.HAL_HIFI_OFFLOAD,
                        )
                        val drcTotal = listOf(showDrc, showSafeVol, showPalPower, showHalHifi).count { it }
                        val drcActive = listOf(
                            showDrc && draft.disableLimitersAndDrc,
                            showSafeVol && draft.bypassSafeVolumeAndAacDrc,
                            showPalPower && draft.disablePalPowerThrottling,
                            showHalHifi && draft.enableHalHifiAndOffload,
                        ).count { it }

                        ExpandableTweakCategoryCard(
                            title = stringResource(R.string.tuning_section_drc_power),
                            subtitle = stringResource(R.string.tuning_section_drc_power_sub),
                            icon = AppIcons.Shield,
                            shapeKind = ExpressiveShapeKind.SUNNY,
                            iconContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            iconContentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            expanded = expandedCategories[CAT_DRC_POWER] == true,
                            onToggle = { expandedCategories[CAT_DRC_POWER] = !(expandedCategories[CAT_DRC_POWER] == true) },
                            activeCount = drcActive,
                            totalCount = drcTotal,
                            allDoneInRom = categoryAllDoneInRom(drcIds),
                            modifier = Modifier.expressiveEntrance(3, screenKey),
                        ) {
                            var added = false
                            if (showDrc) {
                                InlineSwitchRow(
                                    title = stringResource(R.string.tweak_drc_title),
                                    subtitle = stringResource(R.string.tweak_drc_desc),
                                    checked = draft.disableLimitersAndDrc,
                                    onChecked = { on -> onUpdateDraft { it.copy(disableLimitersAndDrc = on) } },
                                    compliance = complianceMap[TweakCheckId.DRC_LIMITERS],
                                    isAppliedByNlSound = active.disableLimitersAndDrc,
                                )
                                added = true
                            }
                            if (showSafeVol) {
                                if (added) CategoryInnerDivider()
                                InlineSwitchRow(
                                    title = stringResource(R.string.tweak_safe_vol_aac_title),
                                    subtitle = stringResource(R.string.tweak_safe_vol_aac_desc),
                                    checked = draft.bypassSafeVolumeAndAacDrc,
                                    onChecked = { on -> onUpdateDraft { it.copy(bypassSafeVolumeAndAacDrc = on) } },
                                    compliance = complianceMap[TweakCheckId.SAFE_VOLUME_AAC_DRC],
                                    isAppliedByNlSound = active.bypassSafeVolumeAndAacDrc,
                                )
                                added = true
                            }
                            if (showPalPower) {
                                if (added) CategoryInnerDivider()
                                InlineSwitchRow(
                                    title = stringResource(R.string.tweak_pal_throttling_title),
                                    subtitle = stringResource(R.string.tweak_pal_throttling_desc),
                                    checked = draft.disablePalPowerThrottling,
                                    onChecked = { on -> onUpdateDraft { it.copy(disablePalPowerThrottling = on) } },
                                    compliance = complianceMap[TweakCheckId.PAL_POWER_THROTTLING],
                                    isAppliedByNlSound = active.disablePalPowerThrottling,
                                )
                                added = true
                            }
                            if (showHalHifi) {
                                if (added) CategoryInnerDivider()
                                InlineSwitchRow(
                                    title = stringResource(R.string.tweak_hal_hifi_title),
                                    subtitle = stringResource(R.string.tweak_hal_hifi_desc),
                                    checked = draft.enableHalHifiAndOffload,
                                    onChecked = { on -> onUpdateDraft { it.copy(enableHalHifiAndOffload = on) } },
                                    compliance = complianceMap[TweakCheckId.HAL_HIFI_OFFLOAD],
                                    isAppliedByNlSound = active.enableHalHifiAndOffload,
                                )
                            }
                        }
                    }
                }

                // === CATEGORY 4: Codec, DAC & ALSA Hardware ===
                if (showHardwareCategory) {
                    item(key = CAT_HARDWARE) {
                        val hwIds = listOf(
                            TweakCheckId.HPF_4HZ,
                            TweakCheckId.HEADPHONE_ANALOG_HIFI,
                            TweakCheckId.HARDWARE_TINYMIX,
                            TweakCheckId.VENDOR_FEATURES,
                        )
                        val hwTotal = listOf(showHpf, showAnalogHifi, showTinymix, showVendorFeat).count { it }
                        val hwActive = listOf(
                            showHpf && draft.headphoneHpf4Hz,
                            showAnalogHifi && draft.headphoneAnalogHifi,
                            showTinymix && draft.hardwareTinymixTweaks,
                            showVendorFeat && draft.unlockVendorFeatures,
                        ).count { it }
                        val isHpfEffectively4Hz = draft.headphoneHpf4Hz ||
                            complianceMap[TweakCheckId.HPF_4HZ]?.state == TweakComplianceState.ALREADY_DONE

                        ExpandableTweakCategoryCard(
                            title = stringResource(R.string.tuning_section_hardware),
                            subtitle = stringResource(R.string.tuning_section_hardware_sub),
                            icon = AppIcons.Memory,
                            shapeKind = ExpressiveShapeKind.FLOWER,
                            iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            iconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            expanded = expandedCategories[CAT_HARDWARE] == true,
                            onToggle = { expandedCategories[CAT_HARDWARE] = !(expandedCategories[CAT_HARDWARE] == true) },
                            activeCount = hwActive,
                            totalCount = hwTotal,
                            allDoneInRom = categoryAllDoneInRom(hwIds),
                            modifier = Modifier.expressiveEntrance(4, screenKey),
                        ) {
                            var added = false
                            if (showHpf) {
                                InlineSwitchRow(
                                    title = stringResource(R.string.tweak_hpf_title),
                                    subtitle = stringResource(R.string.tweak_hpf_desc),
                                    checked = draft.headphoneHpf4Hz,
                                    onChecked = { on -> onUpdateDraft { it.copy(headphoneHpf4Hz = on) } },
                                    compliance = complianceMap[TweakCheckId.HPF_4HZ],
                                    isAppliedByNlSound = active.headphoneHpf4Hz,
                                )
                                TextButton(
                                    onClick = { haptics.click(); showHpfChart = !showHpfChart },
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                                ) {
                                    Text(if (showHpfChart) stringResource(R.string.action_hide_graph) else stringResource(R.string.action_show_hpf_graph))
                                }
                                if (showHpfChart) {
                                    HpfResponseChart(
                                        is4HzActive = isHpfEffectively4Hz,
                                        modifier = Modifier.padding(top = 4.dp, bottom = 4.dp),
                                    )
                                }
                                added = true
                            }
                            if (showAnalogHifi) {
                                if (added) CategoryInnerDivider()
                                InlineSwitchRow(
                                    title = stringResource(R.string.tweak_analog_hifi_title),
                                    subtitle = stringResource(R.string.tweak_analog_hifi_desc),
                                    checked = draft.headphoneAnalogHifi,
                                    onChecked = { on -> onUpdateDraft { it.copy(headphoneAnalogHifi = on) } },
                                    compliance = complianceMap[TweakCheckId.HEADPHONE_ANALOG_HIFI],
                                    isAppliedByNlSound = active.headphoneAnalogHifi,
                                )
                                added = true
                            }
                            if (showTinymix) {
                                if (added) CategoryInnerDivider()
                                InlineSwitchRow(
                                    title = stringResource(R.string.tweak_tinymix_title),
                                    subtitle = stringResource(R.string.tweak_tinymix_desc),
                                    checked = draft.hardwareTinymixTweaks,
                                    onChecked = { on -> onUpdateDraft { it.copy(hardwareTinymixTweaks = on) } },
                                    compliance = complianceMap[TweakCheckId.HARDWARE_TINYMIX],
                                    isAppliedByNlSound = active.hardwareTinymixTweaks,
                                )
                                added = true
                            }
                            if (showVendorFeat) {
                                if (added) CategoryInnerDivider()
                                InlineSwitchRow(
                                    title = stringResource(R.string.tweak_vendor_features_title),
                                    subtitle = stringResource(R.string.tweak_vendor_features_desc),
                                    checked = draft.unlockVendorFeatures,
                                    onChecked = { on -> onUpdateDraft { it.copy(unlockVendorFeatures = on) } },
                                    compliance = complianceMap[TweakCheckId.VENDOR_FEATURES],
                                    isAppliedByNlSound = active.unlockVendorFeatures,
                                )
                            }
                        }
                    }
                }

                // === CATEGORY 5: Resampler, Bluetooth & USB ===
                if (showResamplerIoCategory) {
                    item(key = CAT_RESAMPLER_IO) {
                        val ioIds = listOf(
                            TweakCheckId.BUILDPROP_RESAMPLER,
                            TweakCheckId.BLUETOOTH_OPTIMIZATION,
                            TweakCheckId.USB_DAC_MIC_FIX,
                        )
                        val ioTotal = listOf(showResampler, showBluetooth, showUsbMic).count { it }
                        val ioActive = listOf(
                            showResampler && draft.buildPropEngineTweaks,
                            showBluetooth && draft.bluetoothOptimization,
                            showUsbMic && draft.usbDacMicFix,
                        ).count { it }

                        ExpandableTweakCategoryCard(
                            title = stringResource(R.string.tuning_section_resampler_io),
                            subtitle = stringResource(R.string.tuning_section_resampler_io_sub),
                            icon = AppIcons.Bluetooth,
                            shapeKind = ExpressiveShapeKind.OVAL,
                            iconContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                            iconContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            expanded = expandedCategories[CAT_RESAMPLER_IO] == true,
                            onToggle = { expandedCategories[CAT_RESAMPLER_IO] = !(expandedCategories[CAT_RESAMPLER_IO] == true) },
                            activeCount = ioActive,
                            totalCount = ioTotal,
                            allDoneInRom = categoryAllDoneInRom(ioIds),
                            modifier = Modifier.expressiveEntrance(5, screenKey),
                        ) {
                            var added = false
                            if (showResampler) {
                                InlineSwitchRow(
                                    title = stringResource(R.string.tweak_buildprop_title),
                                    subtitle = stringResource(R.string.tweak_buildprop_desc),
                                    checked = draft.buildPropEngineTweaks,
                                    onChecked = { on -> onUpdateDraft { it.copy(buildPropEngineTweaks = on) } },
                                    compliance = complianceMap[TweakCheckId.BUILDPROP_RESAMPLER],
                                    isAppliedByNlSound = active.buildPropEngineTweaks,
                                )
                                added = true
                            }
                            if (showBluetooth) {
                                if (added) CategoryInnerDivider()
                                InlineSwitchRow(
                                    title = stringResource(R.string.tweak_bluetooth_title),
                                    subtitle = stringResource(R.string.tweak_bluetooth_desc),
                                    checked = draft.bluetoothOptimization,
                                    onChecked = { on -> onUpdateDraft { it.copy(bluetoothOptimization = on) } },
                                    compliance = complianceMap[TweakCheckId.BLUETOOTH_OPTIMIZATION],
                                    isAppliedByNlSound = active.bluetoothOptimization,
                                )
                                added = true
                            }
                            if (showUsbMic) {
                                if (added) CategoryInnerDivider()
                                InlineSwitchRow(
                                    title = stringResource(R.string.tweak_usb_mic_title),
                                    subtitle = stringResource(R.string.tweak_usb_mic_desc),
                                    checked = draft.usbDacMicFix,
                                    onChecked = { on -> onUpdateDraft { it.copy(usbDacMicFix = on) } },
                                    compliance = complianceMap[TweakCheckId.USB_DAC_MIC_FIX],
                                    isAppliedByNlSound = active.usbDacMicFix,
                                )
                            }
                        }
                    }
                }

                // === CATEGORY 6: Effects & Direct Path (DSP) ===
                if (showEffectsCategory) {
                    item(key = CAT_EFFECTS_DIRECT) {
                        val fxIds = listOf(
                            TweakCheckId.DISABLE_SPATIALIZER,
                            TweakCheckId.DISABLE_OEM_EFFECTS,
                            TweakCheckId.AAUDIO_MMAP,
                            TweakCheckId.HIFI_DIRECT_PATH,
                            TweakCheckId.DIRECT_PCM_ROUTING,
                            TweakCheckId.DISABLE_ALL_EFFECTS,
                        )
                        val fxTotal = listOf(
                            showSpatializer,
                            showOemFx,
                            showAaudio,
                            showHifiDirect,
                            showDirectPcm,
                            showDisableAll,
                        ).count { it }
                        val fxActive = listOf(
                            showSpatializer && draft.effectiveDisableSpatializer,
                            showOemFx && draft.effectiveDisableOemEffects,
                            showAaudio && draft.aaudioMmapLowLatency,
                            showHifiDirect && draft.hifiDirectPathProps,
                            showDirectPcm && draft.directPcmRouting,
                            showDisableAll && draft.isDisableAllEffects,
                        ).count { it }

                        ExpandableTweakCategoryCard(
                            title = stringResource(R.string.tuning_section_dsp_acdb),
                            subtitle = stringResource(R.string.tuning_section_dsp_acdb_sub),
                            icon = AppIcons.SurroundSound,
                            shapeKind = ExpressiveShapeKind.SOFT_BURST,
                            iconContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            iconContentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            expanded = expandedCategories[CAT_EFFECTS_DIRECT] == true,
                            onToggle = { expandedCategories[CAT_EFFECTS_DIRECT] = !(expandedCategories[CAT_EFFECTS_DIRECT] == true) },
                            activeCount = fxActive,
                            totalCount = fxTotal,
                            allDoneInRom = categoryAllDoneInRom(fxIds),
                            modifier = Modifier.expressiveEntrance(6, screenKey),
                        ) {
                            var added = false
                            if (showSpatializer) {
                                InlineSwitchRow(
                                    title = stringResource(R.string.tweak_disable_spatializer_title),
                                    subtitle = stringResource(R.string.tweak_disable_spatializer_desc),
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
                                    compliance = complianceMap[TweakCheckId.DISABLE_SPATIALIZER],
                                    isAppliedByNlSound = active.effectiveDisableSpatializer,
                                )
                                added = true
                            }
                            if (showOemFx) {
                                if (added) CategoryInnerDivider()
                                InlineSwitchRow(
                                    title = stringResource(R.string.tweak_disable_oem_fx_title),
                                    subtitle = stringResource(R.string.tweak_disable_oem_fx_desc),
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
                                    compliance = complianceMap[TweakCheckId.DISABLE_OEM_EFFECTS],
                                    isAppliedByNlSound = active.effectiveDisableOemEffects,
                                )
                                added = true
                            }
                            if (showAaudio) {
                                if (added) CategoryInnerDivider()
                                InlineSwitchRow(
                                    title = stringResource(R.string.tweak_aaudio_mmap_title),
                                    subtitle = stringResource(R.string.tweak_aaudio_mmap_desc),
                                    checked = draft.aaudioMmapLowLatency,
                                    onChecked = { on -> onUpdateDraft { it.copy(aaudioMmapLowLatency = on) } },
                                    warningBadge = if (draft.aaudioMmapLowLatency) stringResource(R.string.tweak_dolby_bypass_badge) else null,
                                    compliance = complianceMap[TweakCheckId.AAUDIO_MMAP],
                                    isAppliedByNlSound = active.aaudioMmapLowLatency,
                                )
                                added = true
                            }
                            if (showHifiDirect) {
                                if (added) CategoryInnerDivider()
                                InlineSwitchRow(
                                    title = stringResource(R.string.tweak_hifi_direct_path_title),
                                    subtitle = stringResource(R.string.tweak_hifi_direct_path_desc),
                                    checked = draft.hifiDirectPathProps,
                                    onChecked = { on -> onUpdateDraft { it.copy(hifiDirectPathProps = on) } },
                                    warningBadge = if (draft.hifiDirectPathProps) stringResource(R.string.tweak_dolby_risk_badge) else null,
                                    compliance = complianceMap[TweakCheckId.HIFI_DIRECT_PATH],
                                    isAppliedByNlSound = active.hifiDirectPathProps,
                                )
                                added = true
                            }
                            if (showDirectPcm) {
                                if (added) CategoryInnerDivider()
                                InlineSwitchRow(
                                    title = stringResource(R.string.tweak_direct_pcm_title),
                                    subtitle = stringResource(R.string.tweak_direct_pcm_desc),
                                    checked = draft.directPcmRouting,
                                    onChecked = { on -> onUpdateDraft { it.copy(directPcmRouting = on) } },
                                    compliance = complianceMap[TweakCheckId.DIRECT_PCM_ROUTING],
                                    isAppliedByNlSound = active.directPcmRouting,
                                )
                                added = true
                            }
                            if (showDisableAll) {
                                if (added) CategoryInnerDivider()
                                InlineSwitchRow(
                                    title = stringResource(R.string.tweak_disable_all_fx_title),
                                    subtitle = stringResource(R.string.tweak_disable_all_fx_desc),
                                    checked = draft.isDisableAllEffects,
                                    onChecked = { on ->
                                        onUpdateDraft {
                                            it.copy(
                                                effectsPolicy = if (on) EffectsPolicyOption.DISABLE_ALL else EffectsPolicyOption.STOCK,
                                            )
                                        }
                                    },
                                    warningBadge = if (draft.isDisableAllEffects) stringResource(R.string.effects_disable_dolby_note) else null,
                                    compliance = complianceMap[TweakCheckId.DISABLE_ALL_EFFECTS],
                                    isAppliedByNlSound = active.isDisableAllEffects,
                                )
                            }
                        }
                    }
                }

                // === CATEGORY 7: ACDB Calibration ===
                if (showAcdbCategory) {
                    item(key = CAT_ACDB) {
                        val acdbActive = if (draft.acdbMode != AcdbModeOption.STOCK) 1 else 0
                        ExpandableTweakCategoryCard(
                            title = stringResource(R.string.tuning_section_acdb),
                            subtitle = stringResource(R.string.tuning_section_acdb_sub),
                            icon = AppIcons.Layers,
                            shapeKind = ExpressiveShapeKind.COOKIE_7,
                            iconContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                            iconContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            expanded = expandedCategories[CAT_ACDB] == true,
                            onToggle = { expandedCategories[CAT_ACDB] = !(expandedCategories[CAT_ACDB] == true) },
                            activeCount = acdbActive,
                            totalCount = 1,
                            allDoneInRom = false,
                            modifier = Modifier.expressiveEntrance(7, screenKey),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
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
                                    OutlinedButton(
                                        onClick = { haptics.click(); onCheckRemoteAcdb() },
                                        shape = RoundedCornerShape(50),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                    ) {
                                        Text(stringResource(R.string.action_check_github_acdb), style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            val acdbOptions = buildList {
                                add(AcdbModeOption.STOCK to R.string.option_stock)
                                if (hw.inventory.hasLegacyAcdbFiles) {
                                    add(AcdbModeOption.ZERO_BASIC to R.string.acdb_zero_basic)
                                    add(AcdbModeOption.ZERO_GENERAL to R.string.acdb_zero_general)
                                    if (expert) add(AcdbModeOption.ZERO_SPEAKER to R.string.acdb_zero_speaker)
                                }
                                if (hw.supportsPrePatchedAcdb) add(AcdbModeOption.PREPATCHED_GITHUB to R.string.acdb_prepatched)
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                acdbOptions.forEach { (mode, lblRes) ->
                                    FilterChip(
                                        selected = draft.acdbMode == mode,
                                        onClick = { haptics.click(); onUpdateDraft { it.copy(acdbMode = mode) } },
                                        shape = RoundedCornerShape(50),
                                        label = { Text(stringResource(lblRes)) },
                                    )
                                }
                            }
                        }
                    }
                }

                // Collapsed Unavailable Tweaks explanation card
                if (unavailableItems.isNotEmpty()) {
                    item(key = "unavailable_card") {
                        BentoCard(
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
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Icon(
                                    imageVector = if (showUnavailable) AppIcons.ChevronUp else AppIcons.ChevronDown,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            if (showUnavailable) {
                                Column(modifier = Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = stringResource(R.string.tuning_unavailable_reason),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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

            // Docked Pending Changes Action Bar — pinned cleanly at the bottom so toggling NEVER shifts scroll position!
            AnimatedVisibility(
                visible = pendingCount > 0,
                enter = slideInVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) { it } + fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()),
                exit = slideOutVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) { it } + fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shadowElevation = 10.dp,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.tuning_pending_title, pendingCount),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                val plan = uiState.pendingPlan
                                val metaText = when {
                                    uiState.isBuildingPlan -> stringResource(R.string.tuning_plan_calculating)
                                    plan != null -> stringResource(R.string.tuning_pending_plan_meta, plan.fileChanges.size, plan.propChanges.size, plan.alsaChanges.size)
                                    else -> "—"
                                }
                                Text(
                                    text = metaText,
                                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(
                                enabled = !uiState.isBuildingPlan && uiState.pendingPlan != null,
                                onClick = { haptics.click(); showInlineDiff = !showInlineDiff },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Text(if (showInlineDiff) stringResource(R.string.action_hide_diff) else stringResource(R.string.action_live_diff))
                            }
                        }

                        if (showInlineDiff && uiState.pendingPlan != null) {
                            val firstDiff = uiState.pendingPlan.fileChanges.firstOrNull { it.unifiedDiff.isNotBlank() }
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (firstDiff != null) {
                                    Text(firstDiff.originalPath, style = MaterialTheme.typography.labelSmall.tabularMono(), color = MaterialTheme.colorScheme.primary)
                                    ReadableDiffView(unifiedDiff = firstDiff.unifiedDiff, maxLines = 18)
                                } else {
                                    Text(stringResource(R.string.tuning_diff_props_alsa_only), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ExpandableTweakCategoryCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    shapeKind: ExpressiveShapeKind,
    iconContainerColor: Color,
    iconContentColor: Color,
    expanded: Boolean,
    onToggle: () -> Unit,
    activeCount: Int,
    totalCount: Int,
    allDoneInRom: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val haptics = rememberAppHaptics()
    val palette = LocalStatusPalette.current
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "categoryChevron",
    )

    BentoCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(0.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    haptics.click()
                    onToggle()
                }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ExpressiveShapeBadge(
                icon = icon,
                kind = shapeKind,
                containerColor = iconContainerColor,
                contentColor = iconContentColor,
                size = 40.dp,
                iconSize = 20.dp,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                when {
                    activeCount > 0 -> StatusPill(
                        text = stringResource(R.string.tuning_cat_active_count, activeCount),
                        color = MaterialTheme.colorScheme.primary,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        mono = true,
                    )
                    allDoneInRom -> StatusPill(
                        text = "✓ ${stringResource(R.string.tuning_cat_done_rom)}",
                        color = palette.ok,
                        containerColor = palette.okContainer,
                        mono = true,
                    )
                    else -> Text(
                        text = totalCount.toString(),
                        style = MaterialTheme.typography.labelMedium.tabularMono(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    imageVector = AppIcons.ChevronDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(20.dp)
                        .graphicsLayer { rotationZ = chevronRotation },
                )
            }
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) +
                fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()),
            exit = shrinkVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) +
                fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            ) {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    modifier = Modifier.padding(bottom = 12.dp),
                )
                content()
            }
        }
    }
}

@Composable
private fun CategoryInnerDivider() {
    Spacer(Modifier.height(10.dp))
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
    Spacer(Modifier.height(10.dp))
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
) {
    val palette = LocalStatusPalette.current
    val isLockedByStock = compliance?.state == TweakComplianceState.ALREADY_DONE && !isAppliedByNlSound
    val effectiveEnabled = enabled && !isLockedByStock
    val effectiveChecked = if (isLockedByStock) true else checked

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (effectiveEnabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = if (isLockedByStock) stringResource(R.string.compliance_desc_done_rom) else subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            ExpressiveSwitch(
                checked = effectiveChecked,
                enabled = effectiveEnabled,
                onCheckedChange = onChecked,
            )
        }

        if (compliance != null && compliance.state != TweakComplianceState.UNAVAILABLE) {
            TweakComplianceIndicator(
                compliance = compliance,
                isLockedByStock = isLockedByStock,
                isAppliedByNlSound = isAppliedByNlSound,
            )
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
        isLockedByStock -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusPill(
                    text = "✓ ${stringResource(R.string.compliance_badge_done_rom)}",
                    color = palette.ok,
                    containerColor = palette.okContainer,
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

        isAppliedByNlSound && compliance.state == TweakComplianceState.ALREADY_DONE -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusPill(
                    text = "✓ ${stringResource(R.string.compliance_badge_done_nlsound)}",
                    color = palette.ok,
                    containerColor = palette.okContainer,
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
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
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
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.9f),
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
