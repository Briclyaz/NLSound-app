package com.nlsound.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.AppUiState
import com.nlsound.app.ui.TweakInspectId
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.BentoCard
import com.nlsound.app.ui.components.TonalIconContainer
import com.nlsound.app.ui.components.expressive.BadgeTone
import com.nlsound.app.ui.components.expressive.ExpressivePressScale
import com.nlsound.app.ui.components.expressive.StatusBadge
import com.nlsound.app.ui.components.expressive.expressivePressScale
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.infographics.DaxTextStyles
import com.nlsound.app.ui.theme.LocalStatusPalette
import com.nlsound.core.audio.BitDepthOption
import com.nlsound.core.audio.OnboardingWizardPlanner
import com.nlsound.core.audio.SampleRateOption
import com.nlsound.core.audio.TweakCheckId
import com.nlsound.core.audio.TweakConfig
import com.nlsound.core.audio.WizardAudioStepId
import com.nlsound.core.audio.WizardEffectsScheme
import com.nlsound.core.audio.WizardItemId
import com.nlsound.core.audio.WizardSessionPlan
import com.nlsound.core.audio.WizardSkipReason

@Composable
internal fun WizardAudioStepContent(
    stepId: WizardAudioStepId,
    stepIndex: Int,
    totalSteps: Int,
    uiState: AppUiState,
    isDolbyDetected: Boolean,
    draft: TweakConfig,
    plan: WizardSessionPlan,
    onInspectTweak: (TweakInspectId) -> Unit,
    onCheckRemoteAcdb: () -> Unit,
    onUpdateDraft: ((TweakConfig) -> TweakConfig) -> Unit,
) {
    val visibleItems = plan.visibleItemsByStep[stepId].orEmpty()
    val (titleRes, subtitleRes) = when (stepId) {
        WizardAudioStepId.VOLUME -> R.string.wizard_step_volume_title to R.string.wizard_step_volume_subtitle
        WizardAudioStepId.PCM -> R.string.wizard_step_pcm_title to R.string.wizard_step_pcm_subtitle
        WizardAudioStepId.EFFECTS_DOLBY -> R.string.wizard_step_effects_title to R.string.wizard_step_effects_subtitle
        WizardAudioStepId.LIMITERS_HAL -> R.string.wizard_step_limiters_title to R.string.wizard_step_limiters_subtitle
        WizardAudioStepId.ENGINE_BT -> R.string.wizard_step_engine_title to R.string.wizard_step_engine_subtitle
        WizardAudioStepId.HARDWARE_ALSA -> R.string.wizard_step_hardware_title to R.string.wizard_step_hardware_subtitle
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            StatusBadge(
                text = stringResource(R.string.wizard_step_counter, stepIndex + 1, totalSteps),
                tone = BadgeTone.INFO,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = stringResource(titleRes),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
            )
            Text(
                text = stringResource(subtitleRes),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        when (stepId) {
            WizardAudioStepId.VOLUME -> WizardVolumeStep(
                uiState = uiState,
                draft = draft,
                visibleItems = visibleItems,
                onUpdateDraft = onUpdateDraft,
            )
            WizardAudioStepId.PCM -> PcmFormatTuningCard(
                caps = uiState.hardware.capabilities,
                draft = draft,
                complianceMap = uiState.hardware.capabilities.compliance,
                useTechnicalLabels = true,
                onUpdateDraft = onUpdateDraft,
            )
            WizardAudioStepId.EFFECTS_DOLBY -> WizardEffectsStep(
                isDolbyDetected = isDolbyDetected,
                draft = draft,
                onUpdateDraft = onUpdateDraft,
            )
            WizardAudioStepId.LIMITERS_HAL -> WizardLimitersStep(
                uiState = uiState,
                draft = draft,
                visibleItems = visibleItems,
                onInspectTweak = onInspectTweak,
                onUpdateDraft = onUpdateDraft,
            )
            WizardAudioStepId.ENGINE_BT -> WizardEngineStep(
                uiState = uiState,
                draft = draft,
                visibleItems = visibleItems,
                onInspectTweak = onInspectTweak,
                onUpdateDraft = onUpdateDraft,
            )
            WizardAudioStepId.HARDWARE_ALSA -> WizardHardwareAlsaStep(
                uiState = uiState,
                draft = draft,
                visibleItems = visibleItems,
                dynamicAlsaRuleCount = plan.dynamicAlsaRuleCount,
                onInspectTweak = onInspectTweak,
                onCheckRemoteAcdb = onCheckRemoteAcdb,
                onUpdateDraft = onUpdateDraft,
            )
        }

        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun WizardVolumeStep(
    uiState: AppUiState,
    draft: TweakConfig,
    visibleItems: List<WizardItemId>,
    onUpdateDraft: ((TweakConfig) -> TweakConfig) -> Unit,
) {
    val caps = uiState.hardware.capabilities
    val expert = uiState.expertMode

    if (WizardItemId.VOLUME_STEPS in visibleItems) {
        VolumeStepsTuningCard(
            caps = caps,
            draft = draft,
            expert = expert,
            useTechnicalLabels = true,
            onUpdateDraft = onUpdateDraft,
        )
    }
    if (WizardItemId.RX_GAIN in visibleItems) {
        RxGainTuningCard(
            caps = caps,
            draft = draft,
            expert = expert,
            useTechnicalLabels = true,
            onUpdateDraft = onUpdateDraft,
        )
    }
    if (WizardItemId.MIC_GAIN in visibleItems) {
        MicGainTuningCard(
            caps = caps,
            draft = draft,
            expert = expert,
            useTechnicalLabels = true,
            onUpdateDraft = onUpdateDraft,
        )
    }
}

@Composable
private fun WizardEffectsStep(
    isDolbyDetected: Boolean,
    draft: TweakConfig,
    onUpdateDraft: ((TweakConfig) -> TweakConfig) -> Unit,
) {
    val activeScheme = OnboardingWizardPlanner.effectsSchemeOf(draft)
    val haptics = rememberAppHaptics()

    val schemes = listOf(
        Triple(
            WizardEffectsScheme.CLEAN_WITH_DOLBY,
            stringResource(
                if (isDolbyDetected) R.string.wizard_scheme_clean_dolby_title else R.string.wizard_scheme_clean_title,
            ),
            stringResource(
                if (isDolbyDetected) R.string.wizard_scheme_clean_dolby_desc else R.string.wizard_scheme_clean_desc,
            ),
        ),
        Triple(
            WizardEffectsScheme.STOCK,
            stringResource(R.string.wizard_scheme_stock_title),
            stringResource(R.string.wizard_scheme_stock_desc),
        ),
        Triple(
            WizardEffectsScheme.PURE_DIRECT,
            stringResource(R.string.wizard_scheme_pure_title),
            stringResource(R.string.wizard_scheme_pure_desc),
        ),
    )

    schemes.forEach { (scheme, title, desc) ->
        val selected = activeScheme == scheme
        val badgeText = when (scheme) {
            WizardEffectsScheme.CLEAN_WITH_DOLBY -> stringResource(R.string.wizard_badge_recommended)
            WizardEffectsScheme.STOCK -> stringResource(R.string.wizard_badge_safe)
            WizardEffectsScheme.PURE_DIRECT -> stringResource(R.string.wizard_badge_caution)
        }
        val badgeTone = when (scheme) {
            WizardEffectsScheme.CLEAN_WITH_DOLBY -> BadgeTone.SUCCESS
            WizardEffectsScheme.STOCK -> BadgeTone.INFO
            WizardEffectsScheme.PURE_DIRECT -> BadgeTone.WARNING
        }
        WizardSelectableCard(
            title = title,
            subtitle = desc,
            selected = selected,
            badgeText = badgeText,
            badgeTone = badgeTone,
            onClick = {
                haptics.click()
                onUpdateDraft { OnboardingWizardPlanner.applyEffectsScheme(it, scheme, isDolbyDetected) }
            },
        )
    }
}

@Composable
private fun WizardLimitersStep(
    uiState: AppUiState,
    draft: TweakConfig,
    visibleItems: List<WizardItemId>,
    onInspectTweak: (TweakInspectId) -> Unit,
    onUpdateDraft: ((TweakConfig) -> TweakConfig) -> Unit,
) {
    val complianceMap = uiState.hardware.capabilities.compliance
    val active = uiState.activeConfig
    val detailedMode = uiState.detailedMode

    if (WizardItemId.DRC_LIMITERS in visibleItems) {
        TweakSwitchCard(
            title = stringResource(R.string.tweak_drc_title),
            subtitle = stringResource(R.string.tweak_drc_desc),
            checked = draft.disableLimitersAndDrc,
            onChecked = { on -> onUpdateDraft { it.copy(disableLimitersAndDrc = on) } },
            onInspect = { onInspectTweak(TweakInspectId.DRC_LIMITERS) },
            compliance = complianceMap[TweakCheckId.DRC_LIMITERS],
            isAppliedByNlSound = active.disableLimitersAndDrc,
            detailedMode = detailedMode,
        )
    }
    if (WizardItemId.SAFE_VOLUME_AAC_DRC in visibleItems) {
        TweakSwitchCard(
            title = stringResource(R.string.tweak_safe_vol_aac_title),
            subtitle = stringResource(R.string.tweak_safe_vol_aac_desc),
            checked = draft.bypassSafeVolumeAndAacDrc,
            onChecked = { on -> onUpdateDraft { it.copy(bypassSafeVolumeAndAacDrc = on) } },
            onInspect = { onInspectTweak(TweakInspectId.SAFE_VOLUME_AAC_DRC) },
            compliance = complianceMap[TweakCheckId.SAFE_VOLUME_AAC_DRC],
            isAppliedByNlSound = active.bypassSafeVolumeAndAacDrc,
            detailedMode = detailedMode,
        )
    }
    if (WizardItemId.PAL_POWER_THROTTLING in visibleItems) {
        TweakSwitchCard(
            title = stringResource(R.string.tweak_pal_throttling_title),
            subtitle = stringResource(R.string.tweak_pal_throttling_desc),
            checked = draft.disablePalPowerThrottling,
            onChecked = { on -> onUpdateDraft { it.copy(disablePalPowerThrottling = on) } },
            onInspect = { onInspectTweak(TweakInspectId.PAL_POWER_THROTTLING) },
            compliance = complianceMap[TweakCheckId.PAL_POWER_THROTTLING],
            isAppliedByNlSound = active.disablePalPowerThrottling,
            detailedMode = detailedMode,
        )
    }
    if (WizardItemId.HAL_HIFI_OFFLOAD in visibleItems) {
        TweakSwitchCard(
            title = stringResource(R.string.tweak_hal_hifi_title),
            subtitle = stringResource(R.string.tweak_hal_hifi_desc),
            checked = draft.enableHalHifiAndOffload,
            onChecked = { on -> onUpdateDraft { it.copy(enableHalHifiAndOffload = on) } },
            onInspect = { onInspectTweak(TweakInspectId.HAL_HIFI_OFFLOAD) },
            compliance = complianceMap[TweakCheckId.HAL_HIFI_OFFLOAD],
            isAppliedByNlSound = active.enableHalHifiAndOffload,
            detailedMode = detailedMode,
        )
    }
    if (WizardItemId.HPF_4HZ in visibleItems) {
        TweakSwitchCard(
            title = stringResource(R.string.tweak_hpf_title),
            subtitle = stringResource(R.string.tweak_hpf_desc),
            checked = draft.headphoneHpf4Hz,
            onChecked = { on -> onUpdateDraft { it.copy(headphoneHpf4Hz = on) } },
            onInspect = { onInspectTweak(TweakInspectId.HPF_4HZ) },
            compliance = complianceMap[TweakCheckId.HPF_4HZ],
            isAppliedByNlSound = active.headphoneHpf4Hz,
            detailedMode = detailedMode,
        )
    }
    if (WizardItemId.HEADPHONE_ANALOG_HIFI in visibleItems) {
        TweakSwitchCard(
            title = stringResource(R.string.tweak_analog_hifi_title),
            subtitle = stringResource(R.string.tweak_analog_hifi_desc),
            checked = draft.headphoneAnalogHifi,
            onChecked = { on -> onUpdateDraft { it.copy(headphoneAnalogHifi = on) } },
            onInspect = { onInspectTweak(TweakInspectId.HEADPHONE_ANALOG_HIFI) },
            compliance = complianceMap[TweakCheckId.HEADPHONE_ANALOG_HIFI],
            isAppliedByNlSound = active.headphoneAnalogHifi,
            detailedMode = detailedMode,
        )
    }
    if (WizardItemId.VENDOR_FEATURES in visibleItems) {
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

@Composable
private fun WizardEngineStep(
    uiState: AppUiState,
    draft: TweakConfig,
    visibleItems: List<WizardItemId>,
    onInspectTweak: (TweakInspectId) -> Unit,
    onUpdateDraft: ((TweakConfig) -> TweakConfig) -> Unit,
) {
    val complianceMap = uiState.hardware.capabilities.compliance
    val active = uiState.activeConfig
    val detailedMode = uiState.detailedMode

    if (WizardItemId.BUILDPROP_RESAMPLER in visibleItems) {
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
    if (WizardItemId.BLUETOOTH_OPTIMIZATION in visibleItems) {
        TweakSwitchCard(
            title = stringResource(R.string.tweak_bluetooth_title),
            subtitle = stringResource(R.string.tweak_bluetooth_desc),
            checked = draft.bluetoothOptimization,
            onChecked = { on -> onUpdateDraft { it.copy(bluetoothOptimization = on) } },
            onInspect = { onInspectTweak(TweakInspectId.BLUETOOTH_OPTIMIZATION) },
            compliance = complianceMap[TweakCheckId.BLUETOOTH_OPTIMIZATION],
            isAppliedByNlSound = active.bluetoothOptimization,
            detailedMode = detailedMode,
        )
    }
    if (WizardItemId.DIRECT_PCM_ROUTING in visibleItems) {
        TweakSwitchCard(
            title = stringResource(R.string.tweak_direct_pcm_title),
            subtitle = stringResource(R.string.tweak_direct_pcm_desc),
            checked = draft.directPcmRouting,
            onChecked = { on -> onUpdateDraft { it.copy(directPcmRouting = on) } },
            onInspect = { onInspectTweak(TweakInspectId.DIRECT_PCM_ROUTING) },
            compliance = complianceMap[TweakCheckId.DIRECT_PCM_ROUTING],
            isAppliedByNlSound = active.directPcmRouting,
            detailedMode = detailedMode,
        )
    }
    if (WizardItemId.AAUDIO_MMAP in visibleItems) {
        TweakSwitchCard(
            title = stringResource(R.string.tweak_aaudio_mmap_title),
            subtitle = stringResource(R.string.tweak_aaudio_mmap_desc),
            checked = draft.aaudioMmapLowLatency,
            onChecked = { on -> onUpdateDraft { it.copy(aaudioMmapLowLatency = on) } },
            onInspect = { onInspectTweak(TweakInspectId.AAUDIO_MMAP) },
            compliance = complianceMap[TweakCheckId.AAUDIO_MMAP],
            isAppliedByNlSound = active.aaudioMmapLowLatency,
            detailedMode = detailedMode,
        )
    }
    if (WizardItemId.HIFI_DIRECT_PATH in visibleItems) {
        TweakSwitchCard(
            title = stringResource(R.string.tweak_hifi_direct_path_title),
            subtitle = stringResource(R.string.tweak_hifi_direct_path_desc),
            checked = draft.hifiDirectPathProps,
            onChecked = { on -> onUpdateDraft { it.copy(hifiDirectPathProps = on) } },
            onInspect = { onInspectTweak(TweakInspectId.HIFI_DIRECT_PATH) },
            compliance = complianceMap[TweakCheckId.HIFI_DIRECT_PATH],
            isAppliedByNlSound = active.hifiDirectPathProps,
            detailedMode = detailedMode,
        )
    }
}

@Composable
private fun WizardHardwareAlsaStep(
    uiState: AppUiState,
    draft: TweakConfig,
    visibleItems: List<WizardItemId>,
    dynamicAlsaRuleCount: Int,
    onInspectTweak: (TweakInspectId) -> Unit,
    onCheckRemoteAcdb: () -> Unit,
    onUpdateDraft: ((TweakConfig) -> TweakConfig) -> Unit,
) {
    val hw = uiState.hardware
    val complianceMap = hw.capabilities.compliance
    val active = uiState.activeConfig
    val detailedMode = uiState.detailedMode

    if (WizardItemId.HARDWARE_TINYMIX in visibleItems) {
        TweakSwitchCard(
            title = stringResource(R.string.tweak_tinymix_title),
            subtitle = if (dynamicAlsaRuleCount > 0) {
                stringResource(R.string.wizard_alsa_rules_preview, dynamicAlsaRuleCount)
            } else {
                stringResource(R.string.tweak_tinymix_desc)
            },
            checked = draft.hardwareTinymixTweaks,
            onChecked = { on -> onUpdateDraft { it.copy(hardwareTinymixTweaks = on) } },
            onInspect = { onInspectTweak(TweakInspectId.HARDWARE_TINYMIX) },
            compliance = complianceMap[TweakCheckId.HARDWARE_TINYMIX],
            isAppliedByNlSound = active.hardwareTinymixTweaks,
            detailedMode = detailedMode,
        )
    }

    if (WizardItemId.ACDB_MODE in visibleItems) {
        AcdbTuningCard(
            hw = hw,
            draft = draft,
            isCheckingRemoteAcdb = uiState.isCheckingRemoteAcdb,
            expert = uiState.expertMode,
            onCheckRemoteAcdb = onCheckRemoteAcdb,
            onUpdateDraft = onUpdateDraft,
        )
    }

    if (WizardItemId.USB_DAC_MIC_FIX in visibleItems) {
        TweakSwitchCard(
            title = stringResource(R.string.tweak_usb_mic_title),
            subtitle = stringResource(R.string.tweak_usb_mic_desc),
            checked = draft.usbDacMicFix,
            onChecked = { on -> onUpdateDraft { it.copy(usbDacMicFix = on) } },
            onInspect = { onInspectTweak(TweakInspectId.USB_DAC_MIC_FIX) },
            compliance = complianceMap[TweakCheckId.USB_DAC_MIC_FIX],
            isAppliedByNlSound = active.usbDacMicFix,
            detailedMode = detailedMode,
        )
    }
}

@Composable
internal fun WizardSummaryStep(
    baseConfig: TweakConfig,
    draft: TweakConfig,
    plan: WizardSessionPlan,
    detailedMode: Boolean = false,
) {
    val cs = MaterialTheme.colorScheme
    val palette = LocalStatusPalette.current
    val haptics = rememberAppHaptics()
    val changedItems = remember(baseConfig, draft) {
        OnboardingWizardPlanner.summarizeChangedItems(baseConfig, draft)
    }
    var skippedExpanded by remember { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (skippedExpanded) 180f else 0f,
        label = "wizardSkippedChevron",
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(R.string.wizard_summary_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
            )
            Text(
                text = stringResource(R.string.wizard_summary_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant,
            )
        }

        if (changedItems.isEmpty()) {
            BentoCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.wizard_summary_no_changes),
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant,
                )
            }
        } else {
            BentoCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TonalIconContainer(
                        icon = AppIcons.Shield,
                        containerColor = palette.okContainer,
                        contentColor = palette.ok,
                        size = 40.dp,
                        iconSize = 20.dp,
                    )
                    Text(
                        text = stringResource(R.string.wizard_summary_backup_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            BentoCard(modifier = Modifier.fillMaxWidth()) {
                changedItems.forEachIndexed { idx, item ->
                    if (idx > 0) Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = AppIcons.Check,
                            contentDescription = null,
                            tint = palette.ok,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = wizardItemLabel(item),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        if (detailedMode && plan.skippedItems.isNotEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = cs.surfaceContainerLow,
                border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.25f)),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                haptics.tick()
                                skippedExpanded = !skippedExpanded
                            }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.wizard_summary_skipped_header, plan.skippedItems.size),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = cs.onSurfaceVariant,
                        )
                        Icon(
                            imageVector = AppIcons.ChevronDown,
                            contentDescription = null,
                            tint = cs.onSurfaceVariant,
                            modifier = Modifier
                                .size(20.dp)
                                .graphicsLayer { rotationZ = chevronRotation },
                        )
                    }
                    AnimatedVisibility(
                        visible = skippedExpanded,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            plan.skippedItems.forEach { skipped ->
                                val reasonRes = when (skipped.reason) {
                                    WizardSkipReason.ALREADY_ACTIVE_IN_ROM -> R.string.wizard_skip_reason_already
                                    WizardSkipReason.UNSUPPORTED_BY_HARDWARE -> R.string.wizard_skip_reason_unsupported
                                    WizardSkipReason.PROTECTED_FOR_DOLBY -> R.string.wizard_skip_reason_dolby
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = wizardItemLabel(skipped.itemId),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = cs.onSurface,
                                    )
                                    Text(
                                        text = stringResource(reasonRes) +
                                            if (skipped.detail.isNotBlank()) " · ${skipped.detail}" else "",
                                        style = DaxTextStyles.monoLabelSmall,
                                        color = cs.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
    }
}

@Composable
internal fun WizardSelectableCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    badgeText: String? = null,
    badgeTone: BadgeTone = BadgeTone.INFO,
) {
    val cs = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .expressivePressScale(interaction, pressedScale = ExpressivePressScale.CARD)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = if (selected) cs.primaryContainer.copy(alpha = 0.72f) else cs.surfaceContainerLow,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) cs.primary else cs.outlineVariant.copy(alpha = 0.25f),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (selected) cs.onPrimaryContainer else cs.onSurface,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                )
                if (badgeText != null) {
                    StatusBadge(text = badgeText, tone = badgeTone)
                }
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (selected) cs.onPrimaryContainer.copy(alpha = 0.85f) else cs.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun wizardItemLabel(id: WizardItemId): String = when (id) {
    WizardItemId.VOLUME_STEPS -> stringResource(R.string.tweak_volume_steps_title)
    WizardItemId.RX_GAIN -> stringResource(R.string.tweak_rx_gain_title)
    WizardItemId.MIC_GAIN -> stringResource(R.string.tweak_mic_gain_title)
    WizardItemId.PCM_RESOLUTION -> stringResource(R.string.wizard_step_pcm_title)
    WizardItemId.EFFECTS_SCHEME -> stringResource(R.string.wizard_step_effects_title)
    WizardItemId.DRC_LIMITERS -> stringResource(R.string.tweak_drc_title)
    WizardItemId.SAFE_VOLUME_AAC_DRC -> stringResource(R.string.tweak_safe_vol_aac_title)
    WizardItemId.PAL_POWER_THROTTLING -> stringResource(R.string.tweak_pal_throttling_title)
    WizardItemId.HAL_HIFI_OFFLOAD -> stringResource(R.string.tweak_hal_hifi_title)
    WizardItemId.HPF_4HZ -> stringResource(R.string.tweak_hpf_title)
    WizardItemId.HEADPHONE_ANALOG_HIFI -> stringResource(R.string.tweak_analog_hifi_title)
    WizardItemId.VENDOR_FEATURES -> stringResource(R.string.tweak_vendor_features_title)
    WizardItemId.BUILDPROP_RESAMPLER -> stringResource(R.string.tweak_buildprop_title)
    WizardItemId.BLUETOOTH_OPTIMIZATION -> stringResource(R.string.tweak_bluetooth_title)
    WizardItemId.DIRECT_PCM_ROUTING -> stringResource(R.string.tweak_direct_pcm_title)
    WizardItemId.AAUDIO_MMAP -> stringResource(R.string.tweak_aaudio_mmap_title)
    WizardItemId.HIFI_DIRECT_PATH -> stringResource(R.string.tweak_hifi_direct_path_title)
    WizardItemId.HARDWARE_TINYMIX -> stringResource(R.string.tweak_tinymix_title)
    WizardItemId.ACDB_MODE -> stringResource(R.string.tweak_acdb_title)
    WizardItemId.USB_DAC_MIC_FIX -> stringResource(R.string.tweak_usb_mic_title)
}

internal fun formatBitDepthLabel(opt: BitDepthOption): String = when (opt) {
    BitDepthOption.STOCK -> "Stock"
    BitDepthOption.BIT_16 -> "16-bit"
    BitDepthOption.BIT_24 -> "24-bit"
    BitDepthOption.BIT_32 -> "32-bit"
    BitDepthOption.FLOAT -> "32-bit Float"
}

internal fun formatSampleRateLabel(opt: SampleRateOption): String = when (opt) {
    SampleRateOption.STOCK -> "Stock"
    SampleRateOption.HZ_44100 -> "44.1 kHz"
    SampleRateOption.HZ_48000 -> "48 kHz"
    SampleRateOption.HZ_96000 -> "96 kHz"
    SampleRateOption.HZ_192000 -> "192 kHz"
    SampleRateOption.HZ_384000 -> "384 kHz"
}
