package com.nlsound.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.AppUiState
import com.nlsound.app.ui.components.AdaptiveContentContainer
import com.nlsound.app.ui.components.AdaptiveKeyValueRow
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.BentoCard
import com.nlsound.app.ui.components.DaxSwitchRow
import com.nlsound.app.ui.components.ExpressiveActionButtonGroup
import com.nlsound.app.ui.components.ExpressiveActionItem
import com.nlsound.app.ui.components.ExpressiveButtonStyle
import com.nlsound.app.ui.components.ExpressiveConnectedToggleGroup
import com.nlsound.app.ui.components.ExpressiveLoadingIndicator
import com.nlsound.app.ui.components.ExpressiveSwitch
import com.nlsound.app.ui.components.StatusPill
import com.nlsound.app.ui.components.expressiveSubTabTransition
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.components.rememberSystemAnimationsEnabled
import com.nlsound.app.ui.infographics.DolbyProfileTilesGrid
import com.nlsound.app.ui.state.AudioRouteKind
import com.nlsound.app.ui.state.DaxTuneStateHolder
import com.nlsound.app.ui.state.QuickToggleId
import com.nlsound.app.ui.theme.LocalStatusPalette
import com.nlsound.app.ui.theme.tabularMono
import com.nlsound.core.root.DolbyHealthIssue
import com.nlsound.core.root.DolbyHealthReport
import com.nlsound.core.root.DolbyHealthSeverity
import com.nlsound.core.root.DolbyIssueCode

private enum class DolbySubTab { REMOTE, DSP, PRESETS }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DolbyTuningContent(
    uiState: AppUiState,
    dax: DaxTuneStateHolder,
    onOpenSystemTuning: () -> Unit = {},
) {
    var subTab by rememberSaveable { mutableStateOf(DolbySubTab.REMOTE) }
    val subTabStates = rememberSaveableStateHolder()
    val animationsEnabled = rememberSystemAnimationsEnabled()

    val health = remember(dax.env, dax.dolbyProcessingEnabled, uiState.activeConfig, uiState.draftConfig) {
        dax.buildEffectiveHealthReport(uiState.activeConfig, uiState.draftConfig)
    }

    AdaptiveContentContainer {
        if (dax.isLoading && dax.workingDocument == null) {
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ExpressiveLoadingIndicator(size = 56.dp)
                Text(stringResource(R.string.dax_status_probing), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@AdaptiveContentContainer
        }

            if (!dax.isDolbyDetected) {
                val hasSystemTweakCause = health.issues.any {
                    it.code == DolbyIssueCode.NLSOUND_DISABLE_ALL_EFFECTS ||
                        it.code == DolbyIssueCode.NLSOUND_BYPASS_PROPS_ACTIVE ||
                        it.code == DolbyIssueCode.DIRECT_PCM_BYPASS_WARNING ||
                        it.code == DolbyIssueCode.BLOCKING_SYSTEM_PROPS
                }
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    BentoCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = if (dax.isDolbyPresentOnDevice) AppIcons.Warning else AppIcons.SurroundSound,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp),
                            )
                            Text(
                                text = stringResource(
                                    if (dax.isDolbyPresentOnDevice) R.string.dax_xml_load_error_title
                                    else R.string.dax_unavailable_title,
                                ),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = if (dax.isDolbyPresentOnDevice) {
                                dax.errorMessage ?: dax.env?.activeXmlPath.orEmpty().ifBlank {
                                    stringResource(R.string.dax_unavailable_body)
                                }
                            } else {
                                stringResource(R.string.dax_unavailable_body)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (hasSystemTweakCause) {
                            Spacer(Modifier.height(12.dp))
                            Button(
                                onClick = onOpenSystemTuning,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(stringResource(R.string.dax_health_open_system_tweaks))
                            }
                        }
                    }
                }
                return@AdaptiveContentContainer
            }

            Column(modifier = Modifier.fillMaxSize()) {
                // 3 DaxTune subtabs: Пульт | DSP Тюнер | Пресеты
                ExpressiveConnectedToggleGroup(
                    options = listOf(
                        stringResource(R.string.dax_subtab_remote),
                        stringResource(R.string.dax_subtab_dsp),
                        stringResource(R.string.dax_subtab_presets),
                    ),
                    selectedIndex = subTab.ordinal,
                    onSelected = { subTab = DolbySubTab.entries[it] },
                    height = 40.dp,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 6.dp),
                )

                val motion = MaterialTheme.motionScheme
                AnimatedContent(
                    targetState = subTab,
                    transitionSpec = { expressiveSubTabTransition(targetState.ordinal - initialState.ordinal, motion, animationsEnabled) },
                    modifier = Modifier.weight(1f),
                    label = "dolbySubTabTransition",
                ) { activeSub ->
                    subTabStates.SaveableStateProvider(activeSub.name) {
                        when (activeSub) {
                            DolbySubTab.REMOTE -> DolbyRemoteSubScreen(dax, health, onOpenSystemTuning)
                            DolbySubTab.DSP -> DolbyDspSubScreen(dax)
                            DolbySubTab.PRESETS -> DolbyPresetsSubScreen(dax)
                        }
                    }
                }
            }
        }
}

private data class DolbyHealthVisual(
    val label: String,
    val accent: Color,
    val container: Color,
    val title: String,
)

@Composable
private fun dolbyHealthVisual(severity: DolbyHealthSeverity): DolbyHealthVisual {
    val palette = LocalStatusPalette.current
    val labelRes = when (severity) {
        DolbyHealthSeverity.OK -> R.string.dax_health_ok
        DolbyHealthSeverity.BYPASSED -> R.string.dax_health_bypassed
        DolbyHealthSeverity.DEGRADED -> R.string.dax_health_degraded
        DolbyHealthSeverity.BROKEN -> R.string.dax_health_broken
        DolbyHealthSeverity.ABSENT -> R.string.dax_health_absent
    }
    val titleRes = when (severity) {
        DolbyHealthSeverity.OK -> R.string.dax_health_title_ok
        DolbyHealthSeverity.BYPASSED -> R.string.dax_health_title_bypassed
        DolbyHealthSeverity.DEGRADED -> R.string.dax_health_title_degraded
        DolbyHealthSeverity.BROKEN -> R.string.dax_health_title_broken
        DolbyHealthSeverity.ABSENT -> R.string.dax_unavailable_title
    }
    val (accent, container) = when (severity) {
        DolbyHealthSeverity.OK -> palette.ok to palette.okContainer
        DolbyHealthSeverity.BYPASSED -> palette.info to palette.infoContainer
        DolbyHealthSeverity.DEGRADED -> palette.warn to palette.warnContainer
        DolbyHealthSeverity.BROKEN -> palette.error to palette.errorContainer
        DolbyHealthSeverity.ABSENT -> MaterialTheme.colorScheme.onSurfaceVariant to MaterialTheme.colorScheme.surfaceContainerHigh
    }
    return DolbyHealthVisual(
        label = stringResource(labelRes),
        accent = accent,
        container = container,
        title = stringResource(titleRes),
    )
}

@Composable
fun DolbyHealthDiagnosticCard(
    health: DolbyHealthReport,
    extraError: String? = null,
    alwaysShowChecklist: Boolean = false,
    compactBanner: Boolean = false,
    onRescan: (() -> Unit)? = null,
    onOpenSystemTuning: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalStatusPalette.current
    val haptics = rememberAppHaptics()
    var expanded by remember(health.severity) { mutableStateOf(!compactBanner) }

    val healthVisual = dolbyHealthVisual(health.severity)
    val statusLabel = healthVisual.label
    val accent = healthVisual.accent
    val container = healthVisual.container
    val titleText = healthVisual.title

    val hasSystemTweakCause = health.issues.any {
        it.code == DolbyIssueCode.NLSOUND_DISABLE_ALL_EFFECTS ||
            it.code == DolbyIssueCode.NLSOUND_BYPASS_PROPS_ACTIVE ||
            it.code == DolbyIssueCode.DIRECT_PCM_BYPASS_WARNING ||
            it.code == DolbyIssueCode.BLOCKING_SYSTEM_PROPS
    }

    BentoCard(
        modifier = modifier.fillMaxWidth(),
        containerColor = container,
        contentPadding = PaddingValues(if (compactBanner && !expanded) 14.dp else 16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = if (health.severity == DolbyHealthSeverity.OK) AppIcons.SurroundSound else AppIcons.Warning,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = titleText,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            StatusPill(text = statusLabel, color = accent, containerColor = container)
        }

        if (compactBanner) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.dax_health_issues_count, health.issues.size),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(
                    onClick = { haptics.click(); expanded = !expanded },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                ) {
                    Text(if (expanded) stringResource(R.string.action_collapse) else stringResource(R.string.action_expand))
                }
            }
        }

        if (expanded) {
            if (!extraError.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = extraError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else if (health.issues.isEmpty() && health.severity == DolbyHealthSeverity.ABSENT) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.dax_unavailable_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (health.issues.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    health.issues.forEach { issue ->
                        DolbyIssueRow(issue = issue)
                    }
                }
            }

            if (alwaysShowChecklist) {
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.dax_health_checklist_title),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    DolbyCheckItem(stringResource(R.string.dax_check_xml), health.xmlFound)
                    DolbyCheckItem(stringResource(R.string.dax_check_libs), health.libsFound)
                    DolbyCheckItem(stringResource(R.string.dax_check_hal), health.halRunning)
                    DolbyCheckItem(stringResource(R.string.dax_check_audio_effect), health.audioEffectAttached)
                    DolbyCheckItem(stringResource(R.string.dax_check_effects_xml), health.effectsXmlHasDap)
                    DolbyCheckItem(stringResource(R.string.dax_check_props_clean), health.blockingProps.isEmpty())
                }
            }

            if (onRescan != null || (hasSystemTweakCause && onOpenSystemTuning != null)) {
                Spacer(Modifier.height(12.dp))
                val actions = buildList {
                    if (hasSystemTweakCause && onOpenSystemTuning != null) {
                        add(
                            ExpressiveActionItem(
                                label = stringResource(R.string.dax_health_open_system_tweaks),
                                style = ExpressiveButtonStyle.FILLED,
                                onClick = onOpenSystemTuning,
                            ),
                        )
                    }
                    if (onRescan != null) {
                        add(
                            ExpressiveActionItem(
                                label = stringResource(R.string.action_rescan),
                                style = ExpressiveButtonStyle.TONAL,
                                onClick = onRescan,
                            ),
                        )
                    }
                }
                ExpressiveActionButtonGroup(items = actions, height = 40.dp)
            }
        }
    }
}

@Composable
private fun DolbyCheckItem(label: String, ok: Boolean) {
    val palette = LocalStatusPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        StatusPill(
            text = if (ok) stringResource(R.string.diag_tinymix_ok) else stringResource(R.string.dax_check_fail),
            color = if (ok) palette.ok else palette.error,
            containerColor = if (ok) palette.okContainer else palette.errorContainer,
            mono = true,
        )
    }
}

@Composable
private fun DolbyIssueRow(issue: DolbyHealthIssue) {
    val palette = LocalStatusPalette.current
    val (titleRes, bodyRes) = when (issue.code) {
        DolbyIssueCode.NO_XML_AND_NO_LIBS -> R.string.dax_issue_absent_title to R.string.dax_issue_absent_body
        DolbyIssueCode.EFFECT_NOT_LOADED_IN_AUDIOFLINGER -> R.string.dax_issue_effect_title to R.string.dax_issue_effect_body
        DolbyIssueCode.HAL_SERVICE_NOT_RUNNING -> R.string.dax_issue_hal_title to R.string.dax_issue_hal_body
        DolbyIssueCode.BLOCKING_SYSTEM_PROPS -> R.string.dax_issue_blocking_props_title to R.string.dax_issue_blocking_props_body
        DolbyIssueCode.EFFECTS_XML_STRIPPED -> R.string.dax_issue_effects_xml_title to R.string.dax_issue_effects_xml_body
        DolbyIssueCode.DOLBY_PACKAGE_DISABLED -> R.string.dax_issue_pkg_disabled_title to R.string.dax_issue_pkg_disabled_body
        DolbyIssueCode.NLSOUND_DISABLE_ALL_EFFECTS -> R.string.dax_issue_nl_disable_all_title to R.string.dax_issue_nl_disable_all_body
        DolbyIssueCode.NLSOUND_BYPASS_PROPS_ACTIVE -> R.string.dax_issue_nl_bypass_props_title to R.string.dax_issue_nl_bypass_props_body
        DolbyIssueCode.DIRECT_PCM_BYPASS_WARNING -> R.string.dax_issue_direct_pcm_title to R.string.dax_issue_direct_pcm_body
        DolbyIssueCode.EXTERNAL_MOD_CONFLICT -> R.string.dax_issue_ext_mod_title to R.string.dax_issue_ext_mod_body
        DolbyIssueCode.DOLBY_BYPASSED_BY_USER -> R.string.dax_issue_bypassed_title to R.string.dax_issue_bypassed_body
    }
    val issueAccent = when (issue.severity) {
        DolbyHealthSeverity.BROKEN -> palette.error
        DolbyHealthSeverity.DEGRADED -> palette.warn
        DolbyHealthSeverity.BYPASSED -> palette.info
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = stringResource(titleRes),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = issueAccent,
            )
            Text(
                text = stringResource(bodyRes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (issue.details.isNotBlank()) {
                Text(
                    text = issue.details,
                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
internal fun localizedRouteLabel(kind: AudioRouteKind): String = when (kind) {
    AudioRouteKind.SPEAKER -> stringResource(R.string.dax_route_speaker)
    AudioRouteKind.WIRED_HEADPHONES -> stringResource(R.string.dax_route_wired)
    AudioRouteKind.USB_AUDIO -> stringResource(R.string.dax_route_usb)
    AudioRouteKind.BLUETOOTH_A2DP -> stringResource(R.string.dax_route_bt_a2dp)
    AudioRouteKind.BLUETOOTH_BLE -> stringResource(R.string.dax_route_bt_ble)
}

@Composable
internal fun localizedQuickToggleLabel(id: QuickToggleId): String = when (id) {
    QuickToggleId.BASS -> stringResource(R.string.dax_qt_bass)
    QuickToggleId.SURROUND -> stringResource(R.string.dax_qt_surround)
    QuickToggleId.DIALOGUE -> stringResource(R.string.dax_qt_dialogue)
    QuickToggleId.LEVELER -> stringResource(R.string.dax_qt_leveler)
    QuickToggleId.GEQ -> "GEQ"
    QuickToggleId.PEQ -> "PEQ"
    QuickToggleId.IEQ -> "IEQ"
    QuickToggleId.OPTIMIZER -> stringResource(R.string.dax_qt_optimizer)
    QuickToggleId.VIRTUAL_BASS -> stringResource(R.string.dax_qt_virtual_bass)
    QuickToggleId.SURROUND_DECODER -> stringResource(R.string.dax_qt_surround_decoder)
    QuickToggleId.BASS_MBDRC -> stringResource(R.string.dax_qt_bass_mbdrc)
    QuickToggleId.VOLUME_MODELER -> stringResource(R.string.dax_qt_volume_modeler)
}

// =================================================================================================
// SUBTAB 1: REMOTE (Пульт — Hero Atmos switch, 2x2 Profile Tiles, Customizable Quick Toggles, Base)
// =================================================================================================
@Composable
private fun DolbyRemoteSubScreen(
    dax: DaxTuneStateHolder,
    health: DolbyHealthReport,
    onOpenSystemTuning: () -> Unit,
) {
    val haptics = rememberAppHaptics()
    val palette = LocalStatusPalette.current
    val doc = dax.workingDocument ?: return
    val env = dax.env
    val diffCount = dax.currentDiff.entries.size
    val routeLabel = localizedRouteLabel(dax.detectedRouteKind)

    val hasWarnings = health.issues.isNotEmpty() &&
        (health.severity == DolbyHealthSeverity.BROKEN || health.severity == DolbyHealthSeverity.DEGRADED)
    val hasSystemTweakCause = health.issues.any {
        it.code == DolbyIssueCode.NLSOUND_DISABLE_ALL_EFFECTS ||
            it.code == DolbyIssueCode.NLSOUND_BYPASS_PROPS_ACTIVE ||
            it.code == DolbyIssueCode.DIRECT_PCM_BYPASS_WARNING ||
            it.code == DolbyIssueCode.BLOCKING_SYSTEM_PROPS
    }
    var warningExpanded by remember(health.severity, health.issues.size) { mutableStateOf(false) }

    var showCustomizeToggles by rememberSaveable { mutableStateOf(false) }
    val panicMsg = stringResource(R.string.dax_panic_done)
    val commitMsg = stringResource(R.string.dax_committed_banner)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Hero Dolby Atmos Master Card (clickable to expand warnings when present)
        BentoCard(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (hasWarnings) {
                        Modifier.clickable { haptics.click(); warningExpanded = !warningExpanded }
                    } else {
                        Modifier
                    },
                ),
            containerColor = MaterialTheme.colorScheme.primaryContainer,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.dolby_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                        text = "$routeLabel · ${dax.realActiveTuningName.ifBlank { dax.selectedTuningName }}",
                        style = MaterialTheme.typography.labelMedium.tabularMono(),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                ExpressiveSwitch(
                    checked = dax.dolbyProcessingEnabled,
                    enabled = !dax.isTogglingDolby,
                    onCheckedChange = { on -> dax.toggleDolbyProcessing(on) },
                )
            }

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val healthVisual = dolbyHealthVisual(health.severity)
                StatusPill(healthVisual.label, healthVisual.accent, healthVisual.container, mono = true)
                if (env != null && env.daxVersion.isNotBlank()) {
                    StatusPill(env.daxVersion, MaterialTheme.colorScheme.onSecondaryContainer, MaterialTheme.colorScheme.secondaryContainer, mono = true)
                }
                if (dax.isAutoSaving) {
                    StatusPill(stringResource(R.string.dax_autosaving), palette.info, palette.infoContainer)
                } else if (diffCount > 0) {
                    StatusPill(stringResource(R.string.dax_pending_edits, diffCount), palette.warn, palette.warnContainer, mono = true)
                }
                if (hasWarnings) {
                    Spacer(Modifier.weight(1f))
                    Icon(
                        imageVector = if (warningExpanded) AppIcons.ChevronUp else AppIcons.ChevronDown,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            AnimatedVisibility(visible = hasWarnings && warningExpanded) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val healthVisual = dolbyHealthVisual(health.severity)
                    HorizontalDivider(color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.16f))
                    Text(
                        text = healthVisual.title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    health.issues.forEach { issue ->
                        DolbyIssueRow(issue = issue)
                    }
                    if (hasSystemTweakCause) {
                        Button(
                            onClick = { haptics.click(); onOpenSystemTuning() },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.dax_health_open_system_tweaks))
                        }
                    }
                }
            }

            if (!dax.autoPersistEnabled && diffCount > 0) {
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { haptics.click(); dax.commitManuallyNow(commitMsg) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.dax_commit_manual_btn, diffCount))
                }
            }
        }

        // 2x2 Native Dolby Profile Tiles
        DolbyProfileTilesGrid(
            profiles = doc.profiles,
            selectedProfileId = dax.selectedProfileId,
            showUnusedProfiles = dax.showUnusedProfiles,
            onSelectProfile = { profile -> dax.selectProfileAndMatchTuning(profile.id, profile.name) },
        )

        // Customizable Quick Sound Toggles
        BentoCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.dax_quick_toggles_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { haptics.click(); showCustomizeToggles = true }) {
                    Text(stringResource(R.string.action_customize))
                }
            }
            if (dax.quickToggleIds.isEmpty()) {
                Text(stringResource(R.string.dax_quick_toggles_empty), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                dax.quickToggleIds.forEachIndexed { idx, id ->
                    if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    DaxSwitchRow(
                        title = localizedQuickToggleLabel(id),
                        checked = dax.isQuickToggleChecked(id),
                        onCheckedChange = { dax.setQuickToggleChecked(id, it) },
                    )
                }
            }
        }

        // Base Layer (Active/External Mod vs True OEM Stock) & Instant Panic Restore
        BentoCard(modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.dax_base_layer_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            if (!dax.oemStockXmlRaw.isNullOrBlank()) {
                ExpressiveConnectedToggleGroup(
                    options = listOf(stringResource(R.string.dax_base_active), stringResource(R.string.dax_base_oem)),
                    selectedIndex = if (dax.useOemStockAsBase) 1 else 0,
                    onSelected = { dax.switchBaseLayer(it == 1) },
                    height = 40.dp,
                )
                Spacer(Modifier.height(10.dp))
            }
            if (env != null) {
                AdaptiveKeyValueRow(
                    label = stringResource(R.string.dax_source_label),
                    value = env.externalMod.moduleId.ifBlank { env.externalMod.sourceType.name },
                    monoValue = true,
                )
                Spacer(Modifier.height(4.dp))
                AdaptiveKeyValueRow(
                    label = stringResource(R.string.dax_xml_path_label),
                    value = env.activeXmlPath.substringAfterLast('/'),
                    monoValue = true,
                )
            }
            Spacer(Modifier.height(12.dp))
            ExpressiveActionButtonGroup(
                items = listOf(
                    ExpressiveActionItem(
                        label = stringResource(R.string.dax_action_panic_restore),
                        style = ExpressiveButtonStyle.OUTLINED_ERROR,
                        enabled = diffCount > 0,
                        isDestructive = true,
                        onClick = { dax.panicRestoreLive(panicMsg) },
                    ),
                ),
                height = 42.dp,
            )
        }
        Spacer(Modifier.height(12.dp))
    }

    if (showCustomizeToggles) {
        DolbyQuickToggleSheet(dax, onDismiss = { showCustomizeToggles = false })
    }
}
