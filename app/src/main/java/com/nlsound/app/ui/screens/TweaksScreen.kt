package com.nlsound.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.core.engine.AcdbModeOption
import com.nlsound.app.core.engine.BitDepthOption
import com.nlsound.app.core.engine.EffectsPolicyOption
import com.nlsound.app.core.engine.MixerGainOption
import com.nlsound.app.core.engine.SampleRateOption
import com.nlsound.app.core.engine.TweakConfig
import com.nlsound.app.core.engine.VolumeStepsOption
import com.nlsound.app.ui.AppUiState
import com.nlsound.app.ui.components.FlatSectionCard
import com.nlsound.app.ui.components.ScreenTitleHeader
import com.nlsound.app.ui.components.StatusPill
import com.nlsound.app.ui.components.StatusTone

private enum class TweakCategory {
    FORMAT,
    VOLUME,
    EFFECTS,
    HARDWARE,
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TweaksScreen(
    state: AppUiState,
    onUpdateDraft: ((TweakConfig) -> TweakConfig) -> Unit,
    onOpenPlan: () -> Unit,
    onDiscardDraft: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedCategory by rememberSaveable { mutableStateOf(TweakCategory.FORMAT) }
    val draft = state.draftConfig
    val applied = state.appliedConfig
    val hw = state.hardware
    val hasPending = state.pendingChangesCount > 0

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                bottom = if (hasPending) 180.dp else 112.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                ScreenTitleHeader(
                    title = stringResource(R.string.nav_tweaks),
                    subtitle = stringResource(R.string.overview_active_tweaks, applied.activeCount),
                )
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(TweakCategory.entries) { cat ->
                        val label = when (cat) {
                            TweakCategory.FORMAT -> stringResource(R.string.cat_format)
                            TweakCategory.VOLUME -> stringResource(R.string.cat_volume)
                            TweakCategory.EFFECTS -> stringResource(R.string.cat_effects)
                            TweakCategory.HARDWARE -> stringResource(R.string.cat_hardware)
                        }
                        val selected = selectedCategory == cat
                        FilterChip(
                            selected = selected,
                            onClick = { selectedCategory = cat },
                            label = { Text(label, style = MaterialTheme.typography.labelLarge) },
                            shape = RoundedCornerShape(14.dp),
                            border = null,
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                        )
                    }
                }
            }

            when (selectedCategory) {
                TweakCategory.FORMAT -> {
                    item {
                        ChoiceTweakCard(
                            title = stringResource(R.string.tweak_bit_depth_title),
                            description = stringResource(R.string.tweak_bit_depth_desc),
                            isModified = draft.bitDepth != applied.bitDepth,
                            needsReboot = true,
                            options = BitDepthOption.entries.map { opt ->
                                val label = when (opt) {
                                    BitDepthOption.STOCK -> stringResource(R.string.option_stock)
                                    BitDepthOption.BIT_16 -> "16 bit"
                                    BitDepthOption.BIT_24 -> "24 bit"
                                    BitDepthOption.BIT_32 -> "32 bit"
                                    BitDepthOption.FLOAT -> "Float"
                                }
                                opt to label
                            },
                            selected = draft.bitDepth,
                            onSelect = { opt -> onUpdateDraft { it.copy(bitDepth = opt) } },
                        )
                    }

                    item {
                        ChoiceTweakCard(
                            title = stringResource(R.string.tweak_sample_rate_title),
                            description = stringResource(R.string.tweak_sample_rate_desc),
                            isModified = draft.sampleRate != applied.sampleRate,
                            needsReboot = true,
                            options = SampleRateOption.entries.map { opt ->
                                val label = when (opt) {
                                    SampleRateOption.STOCK -> stringResource(R.string.option_stock)
                                    SampleRateOption.HZ_44100 -> "44.1 kHz"
                                    SampleRateOption.HZ_48000 -> "48 kHz"
                                    SampleRateOption.HZ_96000 -> "96 kHz"
                                    SampleRateOption.HZ_192000 -> "192 kHz"
                                    SampleRateOption.HZ_384000 -> "384 kHz"
                                }
                                opt to label
                            },
                            selected = draft.sampleRate,
                            onSelect = { opt -> onUpdateDraft { it.copy(sampleRate = opt) } },
                        )
                    }

                    item {
                        SwitchTweakCard(
                            title = stringResource(R.string.tweak_direct_pcm_title),
                            description = stringResource(R.string.tweak_direct_pcm_desc),
                            checked = draft.directPcmRouting,
                            enabled = hw.inventory.hasDirectPcmPolicies,
                            unavailableTag = if (!hw.inventory.hasDirectPcmPolicies) {
                                stringResource(R.string.tag_unavailable)
                            } else null,
                            isModified = draft.directPcmRouting != applied.directPcmRouting,
                            needsReboot = false,
                            onCheckedChange = { v -> onUpdateDraft { it.copy(directPcmRouting = v) } },
                        )
                    }

                    item {
                        SwitchTweakCard(
                            title = stringResource(R.string.tweak_build_prop_title),
                            description = stringResource(R.string.tweak_build_prop_desc),
                            checked = draft.buildPropEngineTweaks,
                            enabled = true,
                            isModified = draft.buildPropEngineTweaks != applied.buildPropEngineTweaks,
                            needsReboot = true,
                            onCheckedChange = { v -> onUpdateDraft { it.copy(buildPropEngineTweaks = v) } },
                        )
                    }
                }

                TweakCategory.VOLUME -> {
                    item {
                        ChoiceTweakCard(
                            title = stringResource(R.string.tweak_vol_steps_title),
                            description = stringResource(R.string.tweak_vol_steps_desc),
                            enabled = !hw.isVolumeStepsProtected,
                            unavailableTag = if (hw.isVolumeStepsProtected) {
                                stringResource(R.string.tag_protected)
                            } else null,
                            isModified = draft.volumeSteps != applied.volumeSteps,
                            needsReboot = true,
                            options = VolumeStepsOption.entries.map { opt ->
                                val label = opt.steps?.toString() ?: stringResource(R.string.option_stock)
                                opt to label
                            },
                            selected = draft.volumeSteps,
                            onSelect = { opt -> onUpdateDraft { it.copy(volumeSteps = opt) } },
                        )
                    }

                    item {
                        ChoiceTweakCard(
                            title = stringResource(R.string.tweak_vol_media_title),
                            description = stringResource(R.string.tweak_vol_media_desc),
                            isModified = draft.mediaVolumeGain != applied.mediaVolumeGain,
                            needsReboot = false,
                            cautionBadge = (draft.mediaVolumeGain.level ?: 0) > 96,
                            options = MixerGainOption.entries.map { opt ->
                                val label = opt.level?.toString() ?: stringResource(R.string.option_stock)
                                opt to label
                            },
                            selected = draft.mediaVolumeGain,
                            onSelect = { opt -> onUpdateDraft { it.copy(mediaVolumeGain = opt) } },
                        )
                    }

                    item {
                        ChoiceTweakCard(
                            title = stringResource(R.string.tweak_vol_mic_title),
                            description = stringResource(R.string.tweak_vol_mic_desc),
                            isModified = draft.micSensitivityGain != applied.micSensitivityGain,
                            needsReboot = false,
                            options = MixerGainOption.entries.map { opt ->
                                val label = opt.level?.toString() ?: stringResource(R.string.option_stock)
                                opt to label
                            },
                            selected = draft.micSensitivityGain,
                            onSelect = { opt -> onUpdateDraft { it.copy(micSensitivityGain = opt) } },
                        )
                    }

                    item {
                        SwitchTweakCard(
                            title = stringResource(R.string.tweak_disable_drc_title),
                            description = stringResource(R.string.tweak_disable_drc_desc),
                            checked = draft.disableLimitersAndDrc,
                            enabled = true,
                            isModified = draft.disableLimitersAndDrc != applied.disableLimitersAndDrc,
                            needsReboot = false,
                            cautionBadge = draft.disableLimitersAndDrc,
                            onCheckedChange = { v -> onUpdateDraft { it.copy(disableLimitersAndDrc = v) } },
                        )
                    }

                    item {
                        SwitchTweakCard(
                            title = stringResource(R.string.tweak_hpf_title),
                            description = stringResource(R.string.tweak_hpf_desc),
                            checked = draft.headphoneHpf4Hz,
                            enabled = true,
                            isModified = draft.headphoneHpf4Hz != applied.headphoneHpf4Hz,
                            needsReboot = false,
                            onCheckedChange = { v -> onUpdateDraft { it.copy(headphoneHpf4Hz = v) } },
                        )
                    }
                }

                TweakCategory.EFFECTS -> {
                    item {
                        ChoiceTweakCard(
                            title = stringResource(R.string.tweak_effects_title),
                            description = stringResource(R.string.tweak_effects_desc),
                            isModified = draft.effectsPolicy != applied.effectsPolicy,
                            needsReboot = true,
                            options = listOf(
                                EffectsPolicyOption.STOCK to stringResource(R.string.effects_keep),
                                EffectsPolicyOption.PARTIAL to stringResource(R.string.effects_part),
                                EffectsPolicyOption.DISABLE_ALL to stringResource(R.string.effects_full),
                            ),
                            selected = draft.effectsPolicy,
                            onSelect = { opt -> onUpdateDraft { it.copy(effectsPolicy = opt) } },
                        )
                    }

                    item {
                        val dolbyEnabled = hw.inventory.hasDolbyFiles &&
                            draft.effectsPolicy != EffectsPolicyOption.DISABLE_ALL
                        SwitchTweakCard(
                            title = stringResource(R.string.tweak_dolby_title),
                            description = stringResource(R.string.tweak_dolby_desc),
                            checked = draft.dolbyAtmosTuning && dolbyEnabled,
                            enabled = dolbyEnabled,
                            unavailableTag = if (!dolbyEnabled) stringResource(R.string.tag_unavailable) else null,
                            isModified = draft.dolbyAtmosTuning != applied.dolbyAtmosTuning,
                            needsReboot = true,
                            onCheckedChange = { v -> onUpdateDraft { it.copy(dolbyAtmosTuning = v) } },
                        )
                    }

                    item {
                        SwitchTweakCard(
                            title = stringResource(R.string.tweak_vendor_features_title),
                            description = stringResource(R.string.tweak_vendor_features_desc),
                            checked = draft.unlockVendorFeatures,
                            enabled = hw.inventory.hasVendorFeatures,
                            unavailableTag = if (!hw.inventory.hasVendorFeatures) {
                                stringResource(R.string.tag_unavailable)
                            } else null,
                            isModified = draft.unlockVendorFeatures != applied.unlockVendorFeatures,
                            needsReboot = true,
                            onCheckedChange = { v -> onUpdateDraft { it.copy(unlockVendorFeatures = v) } },
                        )
                    }
                }

                TweakCategory.HARDWARE -> {
                    item {
                        SwitchTweakCard(
                            title = stringResource(R.string.tweak_hw_tinymix_title),
                            description = stringResource(R.string.tweak_hw_tinymix_desc) +
                                (hw.matchedTinymixProfileId?.let { " (Profile: $it)" } ?: ""),
                            checked = draft.hardwareTinymixTweaks,
                            enabled = true,
                            isModified = draft.hardwareTinymixTweaks != applied.hardwareTinymixTweaks,
                            needsReboot = false,
                            onCheckedChange = { v -> onUpdateDraft { it.copy(hardwareTinymixTweaks = v) } },
                        )
                    }

                    item {
                        SwitchTweakCard(
                            title = stringResource(R.string.tweak_bluetooth_title),
                            description = stringResource(R.string.tweak_bluetooth_desc),
                            checked = draft.bluetoothOptimization,
                            enabled = true,
                            isModified = draft.bluetoothOptimization != applied.bluetoothOptimization,
                            needsReboot = true,
                            onCheckedChange = { v -> onUpdateDraft { it.copy(bluetoothOptimization = v) } },
                        )
                    }

                    item {
                        SwitchTweakCard(
                            title = stringResource(R.string.tweak_usb_mic_title),
                            description = stringResource(R.string.tweak_usb_mic_desc),
                            checked = draft.usbDacMicFix,
                            enabled = hw.inventory.audioPolicies.isNotEmpty(),
                            unavailableTag = if (hw.inventory.audioPolicies.isEmpty()) {
                                stringResource(R.string.tag_unavailable)
                            } else null,
                            isModified = draft.usbDacMicFix != applied.usbDacMicFix,
                            needsReboot = false,
                            onCheckedChange = { v -> onUpdateDraft { it.copy(usbDacMicFix = v) } },
                        )
                    }

                    item {
                        val hasZeroAcdb = hw.inventory.acdbFiles.isNotEmpty()
                        val hasDownloadAcdb = hw.supportsPrePatchedAcdb
                        val acdbOptions = buildList {
                            add(AcdbModeOption.STOCK to stringResource(R.string.acdb_stock))
                            if (hasZeroAcdb) {
                                add(AcdbModeOption.ZERO_BASIC to stringResource(R.string.acdb_basic))
                                add(AcdbModeOption.ZERO_GENERAL to stringResource(R.string.acdb_general))
                                add(AcdbModeOption.ZERO_SPEAKER to stringResource(R.string.acdb_speaker))
                            }
                            if (hasDownloadAcdb) {
                                add(AcdbModeOption.PREPATCHED_GITHUB to stringResource(R.string.acdb_download))
                            }
                        }
                        ChoiceTweakCard(
                            title = stringResource(R.string.tweak_acdb_title),
                            description = stringResource(R.string.tweak_acdb_desc),
                            enabled = hasZeroAcdb || hasDownloadAcdb,
                            unavailableTag = if (!hasZeroAcdb && !hasDownloadAcdb) {
                                stringResource(R.string.tag_unavailable)
                            } else null,
                            isModified = draft.acdbMode != applied.acdbMode,
                            needsReboot = true,
                            cautionBadge = draft.acdbMode == AcdbModeOption.ZERO_SPEAKER,
                            options = acdbOptions,
                            selected = draft.acdbMode,
                            onSelect = { opt -> onUpdateDraft { it.copy(acdbMode = opt) } },
                        )
                    }
                }
            }
        }

        // Floating pending-changes capsule positioned cleanly ABOVE the floating dock
        AnimatedVisibility(
            visible = hasPending,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, bottom = 84.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                shadowElevation = 8.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.plan_bar_pending, state.pendingChangesCount),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onDiscardDraft) {
                        Text(stringResource(R.string.plan_discard))
                    }
                    Button(
                        onClick = onOpenPlan,
                        enabled = !state.isBuildingPlan && !state.isApplying,
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Text(stringResource(R.string.plan_review_button))
                    }
                }
            }
        }
    }
}

@Composable
private fun SwitchTweakCard(
    title: String,
    description: String,
    checked: Boolean,
    enabled: Boolean,
    isModified: Boolean,
    needsReboot: Boolean,
    unavailableTag: String? = null,
    cautionBadge: Boolean = false,
    onCheckedChange: (Boolean) -> Unit,
) {
    FlatSectionCard(
        cornerRadius = 22.dp,
        border = if (isModified) {
            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f))
        } else null,
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (enabled) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.weight(1f).padding(end = 12.dp),
                )
                Switch(
                    checked = checked,
                    enabled = enabled,
                    onCheckedChange = onCheckedChange,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            TweakTagsRow(
                isModified = isModified,
                needsReboot = needsReboot,
                unavailableTag = unavailableTag,
                cautionBadge = cautionBadge,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> ChoiceTweakCard(
    title: String,
    description: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    isModified: Boolean,
    needsReboot: Boolean,
    enabled: Boolean = true,
    unavailableTag: String? = null,
    cautionBadge: Boolean = false,
) {
    FlatSectionCard(
        cornerRadius = 22.dp,
        border = if (isModified) {
            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f))
        } else null,
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for ((value, label) in options) {
                    val isSel = value == selected
                    FilterChip(
                        selected = isSel,
                        enabled = enabled,
                        onClick = { onSelect(value) },
                        label = { Text(label) },
                        shape = RoundedCornerShape(12.dp),
                        border = null,
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            TweakTagsRow(
                isModified = isModified,
                needsReboot = needsReboot,
                unavailableTag = unavailableTag,
                cautionBadge = cautionBadge,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TweakTagsRow(
    isModified: Boolean,
    needsReboot: Boolean,
    unavailableTag: String?,
    cautionBadge: Boolean,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (unavailableTag != null) {
            StatusPill(unavailableTag, StatusTone.NEUTRAL)
        } else {
            StatusPill(
                text = stringResource(if (needsReboot) R.string.tag_reboot else R.string.tag_live),
                tone = if (needsReboot) StatusTone.WARN else StatusTone.OK,
            )
        }
        if (isModified) {
            StatusPill(stringResource(R.string.tag_modified), StatusTone.ACCENT)
        }
        if (cautionBadge) {
            StatusPill(stringResource(R.string.tag_caution), StatusTone.ERROR)
        }
    }
}
