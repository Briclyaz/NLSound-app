package com.nlsound.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.TweakInspectId
import com.nlsound.app.ui.TweakInspectionState
import com.nlsound.app.ui.components.AppAdaptiveBottomSheet
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.ExpressiveActionButtonGroup
import com.nlsound.app.ui.components.ExpressiveActionItem
import com.nlsound.app.ui.components.ExpressiveButtonStyle
import com.nlsound.app.ui.components.ExpressiveLoadingIndicator
import com.nlsound.app.ui.components.ReadableDiffView
import com.nlsound.app.ui.components.StatusPill
import com.nlsound.app.ui.components.TonalIconContainer
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.theme.LocalStatusPalette
import com.nlsound.app.ui.theme.tabularMono

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TweakInspectorSheet(
    state: TweakInspectionState,
    hasDolby: Boolean,
    onToggleTweak: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalStatusPalette.current
    val haptics = rememberAppHaptics()
    var expandedFilePath by remember(state.tweakId) { mutableStateOf<String?>(null) }

    val meta = tweakInspectMeta(state.tweakId, hasDolby)
    val statusText: String
    val statusFg: androidx.compose.ui.graphics.Color
    val statusBg: androidx.compose.ui.graphics.Color
    when {
        state.isActiveInSystem && state.isEnabledInDraft -> {
            statusText = stringResource(R.string.tweak_inspect_status_active)
            statusFg = palette.ok
            statusBg = palette.okContainer
        }
        state.isEnabledInDraft -> {
            statusText = stringResource(R.string.tweak_inspect_status_staged)
            statusFg = MaterialTheme.colorScheme.onPrimaryContainer
            statusBg = MaterialTheme.colorScheme.primaryContainer
        }
        else -> {
            statusText = stringResource(R.string.tweak_inspect_status_preview)
            statusFg = MaterialTheme.colorScheme.onSurfaceVariant
            statusBg = MaterialTheme.colorScheme.surfaceContainerHighest
        }
    }

    AppAdaptiveBottomSheet(
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TonalIconContainer(
                    icon = meta.icon,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    size = 46.dp,
                    iconSize = 22.dp,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = stringResource(meta.titleRes),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    StatusPill(
                        text = statusText,
                        color = statusFg,
                        containerColor = statusBg,
                    )
                }
            }

            Text(
                text = stringResource(meta.descRes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // Body: loading or lazy list of exact system changes
            val plan = state.plan
            if (state.isLoading || plan == null) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ExpressiveLoadingIndicator(size = 28.dp, contained = false)
                        Text(
                            text = stringResource(R.string.tweak_inspect_loading),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                val totalChanges = plan.fileChanges.size +
                    plan.propChanges.size +
                    plan.alsaChanges.size +
                    plan.sysfsChanges.size +
                    plan.packageChanges.size

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusPill(
                        text = stringResource(
                            R.string.plan_review_summary,
                            plan.fileChanges.size,
                            plan.propChanges.size,
                            plan.alsaChanges.size + plan.sysfsChanges.size,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        mono = true,
                    )
                    if (plan.requiresReboot) {
                        StatusPill(
                            text = stringResource(R.string.plan_reboot_needed),
                            color = palette.warn,
                            containerColor = palette.warnContainer,
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (totalChanges == 0) {
                        item(key = "empty") {
                            Surface(
                                shape = MaterialTheme.shapes.large,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = stringResource(R.string.tweak_inspect_empty),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(14.dp),
                                )
                            }
                        }
                    }

                    if (plan.fileChanges.isNotEmpty()) {
                        items(plan.fileChanges, key = { "insp_fc_${it.originalPath}" }) { fc ->
                            val expanded = expandedFilePath == fc.originalPath || plan.fileChanges.size == 1
                            Surface(
                                onClick = {
                                    haptics.tick()
                                    expandedFilePath = if (expandedFilePath == fc.originalPath) null else fc.originalPath
                                },
                                shape = MaterialTheme.shapes.large,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = fc.originalPath,
                                            style = MaterialTheme.typography.bodySmall.tabularMono(),
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = if (expanded) 3 else 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        StatusPill(
                                            text = fc.action,
                                            color = MaterialTheme.colorScheme.primary,
                                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                                            mono = true,
                                        )
                                    }
                                    if (expanded && fc.unifiedDiff.isNotBlank()) {
                                        ReadableDiffView(unifiedDiff = fc.unifiedDiff, maxLines = 45)
                                    } else if (fc.unifiedDiff.isNotBlank()) {
                                        Text(
                                            text = stringResource(R.string.tweak_inspect_tap_diff_hint),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (plan.propChanges.isNotEmpty()) {
                        item(key = "insp_props") {
                            Surface(
                                shape = MaterialTheme.shapes.large,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.plan_section_props, plan.propChanges.size),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    plan.propChanges.forEach { p ->
                                        Text(
                                            text = "${p.key}: ${p.beforeValue ?: "∅"} → ${p.afterValue ?: "∅"}",
                                            style = MaterialTheme.typography.bodySmall.tabularMono(),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (plan.alsaChanges.isNotEmpty() || plan.sysfsChanges.isNotEmpty()) {
                        item(key = "insp_runtime") {
                            Surface(
                                shape = MaterialTheme.shapes.large,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.plan_section_runtime, plan.alsaChanges.size + plan.sysfsChanges.size),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    plan.alsaChanges.forEach { a ->
                                        Text(
                                            text = "ALSA ${a.control}: ${a.beforeValue ?: "∅"} → ${a.afterValue ?: "∅"}",
                                            style = MaterialTheme.typography.bodySmall.tabularMono(),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    plan.sysfsChanges.forEach { s ->
                                        Text(
                                            text = "sysfs ${s.path.substringAfterLast('/')}: ${s.beforeValue ?: "∅"} → ${s.afterValue ?: "∅"}",
                                            style = MaterialTheme.typography.bodySmall.tabularMono(),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (plan.packageChanges.isNotEmpty()) {
                        item(key = "insp_pkgs") {
                            Surface(
                                shape = MaterialTheme.shapes.large,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.plan_section_packages, plan.packageChanges.size),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    plan.packageChanges.forEach { pkg ->
                                        Text(
                                            text = "${pkg.packageName}: ${if (pkg.disabledAfter) "DISABLE" else "ENABLE"}",
                                            style = MaterialTheme.typography.bodySmall.tabularMono(),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(2.dp))
            ExpressiveActionButtonGroup(
                items = listOf(
                    ExpressiveActionItem(
                        label = stringResource(R.string.action_close),
                        style = ExpressiveButtonStyle.OUTLINED,
                        weight = 0.65f,
                        onClick = onDismiss,
                    ),
                    ExpressiveActionItem(
                        label = stringResource(
                            if (state.isEnabledInDraft) R.string.tweak_inspect_action_disable
                            else R.string.tweak_inspect_action_enable,
                        ),
                        style = ExpressiveButtonStyle.FILLED,
                        onClick = {
                            haptics.toggle(!state.isEnabledInDraft)
                            onToggleTweak()
                        },
                    ),
                ),
                height = 46.dp,
            )
        }
    }
}

private data class TweakInspectMeta(
    val titleRes: Int,
    val descRes: Int,
    val icon: ImageVector,
)

private fun tweakInspectMeta(id: TweakInspectId, hasDolby: Boolean): TweakInspectMeta = when (id) {
    TweakInspectId.DRC_LIMITERS -> TweakInspectMeta(R.string.tweak_drc_title, R.string.tweak_drc_desc, AppIcons.GraphicEq)
    TweakInspectId.SAFE_VOLUME_AAC_DRC -> TweakInspectMeta(R.string.tweak_safe_vol_aac_title, R.string.tweak_safe_vol_aac_desc, AppIcons.Speaker)
    TweakInspectId.PAL_POWER_THROTTLING -> TweakInspectMeta(R.string.tweak_pal_throttling_title, R.string.tweak_pal_throttling_desc, AppIcons.Memory)
    TweakInspectId.HAL_HIFI_OFFLOAD -> TweakInspectMeta(R.string.tweak_hal_hifi_title, R.string.tweak_hal_hifi_desc, AppIcons.Sparkle)
    TweakInspectId.HPF_4HZ -> TweakInspectMeta(R.string.tweak_hpf_title, R.string.tweak_hpf_desc, AppIcons.Headphones)
    TweakInspectId.HEADPHONE_ANALOG_HIFI -> TweakInspectMeta(R.string.tweak_analog_hifi_title, R.string.tweak_analog_hifi_desc, AppIcons.Headphones)
    TweakInspectId.BLUETOOTH_OPTIMIZATION -> TweakInspectMeta(R.string.tweak_bluetooth_title, R.string.tweak_bluetooth_desc, AppIcons.Bluetooth)
    TweakInspectId.USB_DAC_MIC_FIX -> TweakInspectMeta(R.string.tweak_usb_mic_title, R.string.tweak_usb_mic_desc, AppIcons.Mic)
    TweakInspectId.DISABLE_SPATIALIZER -> TweakInspectMeta(R.string.tweak_disable_spatializer_title, R.string.tweak_disable_spatializer_desc, AppIcons.SurroundSound)
    TweakInspectId.DISABLE_OEM_EFFECTS -> TweakInspectMeta(R.string.tweak_disable_oem_fx_title, R.string.tweak_disable_oem_fx_desc, AppIcons.SurroundSound)
    TweakInspectId.AAUDIO_MMAP -> TweakInspectMeta(R.string.tweak_aaudio_mmap_title, R.string.tweak_aaudio_mmap_desc, AppIcons.Layers)
    TweakInspectId.HIFI_DIRECT_PATH -> TweakInspectMeta(R.string.tweak_hifi_direct_path_title, R.string.tweak_hifi_direct_path_desc, AppIcons.Layers)
    TweakInspectId.DIRECT_PCM_ROUTING -> TweakInspectMeta(R.string.tweak_direct_pcm_title, R.string.tweak_direct_pcm_desc, AppIcons.Layers)
    TweakInspectId.DISABLE_ALL_EFFECTS -> TweakInspectMeta(
        if (hasDolby) R.string.tweak_disable_all_fx_title else R.string.tweak_disable_all_fx_title_no_dolby,
        if (hasDolby) R.string.tweak_disable_all_fx_desc else R.string.tweak_disable_all_fx_desc_no_dolby,
        AppIcons.SurroundSound,
    )
    TweakInspectId.BUILDPROP_RESAMPLER -> TweakInspectMeta(R.string.tweak_buildprop_title, R.string.tweak_buildprop_desc, AppIcons.Tune)
    TweakInspectId.HARDWARE_TINYMIX -> TweakInspectMeta(R.string.tweak_tinymix_title, R.string.tweak_tinymix_desc, AppIcons.Memory)
    TweakInspectId.VENDOR_FEATURES -> TweakInspectMeta(R.string.tweak_vendor_features_title, R.string.tweak_vendor_features_desc, AppIcons.Sparkle)
}
