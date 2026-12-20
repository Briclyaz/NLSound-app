package com.nlsound.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.AppUiState
import com.nlsound.app.ui.components.AdaptiveContentContainer
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.DolbyQuickToggleIcons
import com.nlsound.app.ui.components.ExpressiveActionButtonGroup
import com.nlsound.app.ui.components.ExpressiveActionItem
import com.nlsound.app.ui.components.ExpressiveButtonStyle
import com.nlsound.app.ui.components.ExpressiveLoadingIndicator
import com.nlsound.app.ui.components.ExpressiveSwitch
import com.nlsound.app.ui.components.expressive.BadgeTone
import com.nlsound.app.ui.components.expressive.ExpressiveCard
import com.nlsound.app.ui.components.expressive.KeyValueMonoRow
import com.nlsound.app.ui.components.expressive.SegmentedPillBar
import com.nlsound.app.ui.components.expressive.SettingsGroupCard
import com.nlsound.app.ui.components.expressive.SettingsGroupDivider
import com.nlsound.app.ui.components.expressive.SettingsSwitchRow
import com.nlsound.app.ui.components.expressive.StatusBadge
import com.nlsound.app.ui.components.expressive.expressivePressScale
import com.nlsound.app.ui.components.expressiveSubTabTransition
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.components.rememberSystemAnimationsEnabled
import com.nlsound.app.ui.infographics.DolbyProfileTilesGrid
import com.nlsound.app.ui.state.AudioRouteKind
import com.nlsound.app.ui.state.DaxTuneStateHolder
import com.nlsound.app.ui.state.QuickToggleId
import com.nlsound.app.ui.theme.AppMonoTypography
import com.nlsound.app.ui.theme.LocalSurfaceStyle
import com.nlsound.app.ui.theme.extendedColors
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
    val haptics = rememberAppHaptics()

    BackHandler(enabled = subTab != DolbySubTab.REMOTE) {
        haptics.click()
        subTab = DolbySubTab.REMOTE
    }

    val health = remember(dax.env, dax.dolbyProcessingEnabled, uiState.activeConfig, uiState.draftConfig) {
        dax.buildEffectiveHealthReport(uiState.activeConfig, uiState.draftConfig)
    }

    AdaptiveContentContainer {
        if (dax.isLoading && dax.workingDocument == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ExpressiveLoadingIndicator(size = 56.dp)
                Text(
                    text = stringResource(R.string.dax_status_probing),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.extendedColors.secondaryText,
                )
            }
            return@AdaptiveContentContainer
        }

        if (!dax.isDolbyDetected) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                DolbyHealthDiagnosticCard(
                    health = health,
                    extraError = dax.errorMessage,
                    alwaysShowChecklist = true,
                    onRescan = { dax.refreshAll() },
                    onOpenSystemTuning = onOpenSystemTuning,
                )
            }
            return@AdaptiveContentContainer
        }

        Column(modifier = Modifier.fillMaxSize()) {
            // Collapsible health banner when Dolby is BROKEN or DEGRADED
            if (health.severity == DolbyHealthSeverity.BROKEN || health.severity == DolbyHealthSeverity.DEGRADED) {
                DolbyHealthDiagnosticCard(
                    health = health,
                    extraError = dax.errorMessage,
                    alwaysShowChecklist = health.severity == DolbyHealthSeverity.BROKEN,
                    compactBanner = true,
                    onRescan = { dax.refreshAll() },
                    onOpenSystemTuning = onOpenSystemTuning,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }

            // 3 DaxTune subtabs: Dolby | DSP Тюнер | Пресеты
            SegmentedPillBar(
                options = listOf(
                    stringResource(R.string.nav_dolby),
                    stringResource(R.string.dax_subtab_dsp),
                    stringResource(R.string.dax_subtab_presets),
                ),
                selectedIndex = subTab.ordinal,
                onSelected = { subTab = DolbySubTab.entries[it] },
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
            )

            val motion = MaterialTheme.motionScheme
            AnimatedContent(
                targetState = subTab,
                transitionSpec = {
                    expressiveSubTabTransition(
                        targetState.ordinal - initialState.ordinal,
                        motion,
                        animationsEnabled,
                    )
                },
                modifier = Modifier.weight(1f),
                label = "dolbySubTabTransition",
            ) { activeSub ->
                subTabStates.SaveableStateProvider(activeSub.name) {
                    when (activeSub) {
                        DolbySubTab.REMOTE -> DolbyRemoteSubScreen(dax, health)
                        DolbySubTab.DSP -> DolbyDspSubScreen(dax)
                        DolbySubTab.PRESETS -> DolbyPresetsSubScreen(dax)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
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
    val cs = MaterialTheme.colorScheme
    val ext = MaterialTheme.extendedColors
    val haptics = rememberAppHaptics()
    var expanded by remember(health.severity) { mutableStateOf(!compactBanner) }

    val (statusLabel, tone, accent, container) = when (health.severity) {
        DolbyHealthSeverity.OK -> Quad(stringResource(R.string.dax_health_ok), BadgeTone.SUCCESS, ext.statusSuccess, ext.statusSuccessContainer)
        DolbyHealthSeverity.BYPASSED -> Quad(stringResource(R.string.dax_health_bypassed), BadgeTone.INFO, ext.statusInfo, ext.statusInfoContainer)
        DolbyHealthSeverity.DEGRADED -> Quad(stringResource(R.string.dax_health_degraded), BadgeTone.WARNING, ext.statusWarning, ext.statusWarningContainer)
        DolbyHealthSeverity.BROKEN -> Quad(stringResource(R.string.dax_health_broken), BadgeTone.ERROR, ext.statusError, ext.statusErrorContainer)
        DolbyHealthSeverity.ABSENT -> Quad(stringResource(R.string.dax_health_absent), BadgeTone.NEUTRAL, cs.onSurfaceVariant, cs.surfaceContainerLow)
    }

    val titleText = when (health.severity) {
        DolbyHealthSeverity.OK -> stringResource(R.string.dax_health_title_ok)
        DolbyHealthSeverity.BYPASSED -> stringResource(R.string.dax_health_title_bypassed)
        DolbyHealthSeverity.DEGRADED -> stringResource(R.string.dax_health_title_degraded)
        DolbyHealthSeverity.BROKEN -> stringResource(R.string.dax_health_title_broken)
        DolbyHealthSeverity.ABSENT -> stringResource(R.string.dax_unavailable_title)
    }

    val hasSystemTweakCause = health.issues.any {
        it.code == DolbyIssueCode.NLSOUND_DISABLE_ALL_EFFECTS ||
            it.code == DolbyIssueCode.NLSOUND_BYPASS_PROPS_ACTIVE ||
            it.code == DolbyIssueCode.DIRECT_PCM_BYPASS_WARNING ||
            it.code == DolbyIssueCode.BLOCKING_SYSTEM_PROPS
    }

    ExpressiveCard(
        modifier = modifier.fillMaxWidth(),
        containerColor = if (health.severity == DolbyHealthSeverity.OK) cs.surfaceContainerLow else container,
        borderColor = accent.copy(alpha = 0.28f),
        contentPadding = PaddingValues(if (compactBanner && !expanded) 14.dp else 16.dp),
    ) {
        // Subtle green/semantic header strip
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
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = titleText,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = cs.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            StatusBadge(
                text = statusLabel,
                tone = tone,
                showDot = health.severity == DolbyHealthSeverity.OK || health.severity == DolbyHealthSeverity.BROKEN,
            )
        }

        if (compactBanner) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.dax_health_issues_count, health.issues.size),
                    style = MaterialTheme.typography.labelSmall,
                    color = ext.secondaryText,
                )
                TextButton(
                    onClick = {
                        haptics.click()
                        expanded = !expanded
                    },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                ) {
                    Text(if (expanded) stringResource(R.string.action_collapse) else stringResource(R.string.action_expand))
                }
            }
        }

        if (expanded) {
            if (health.issues.isEmpty() && health.severity == DolbyHealthSeverity.ABSENT) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = extraError ?: stringResource(R.string.dax_unavailable_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.secondaryText,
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
                HorizontalDivider(thickness = 0.5.dp, color = ext.dividerSubtle)
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    DolbyCheckChip("XML", health.xmlFound)
                    DolbyCheckChip("Libs", health.libsFound)
                    DolbyCheckChip("HAL", health.halRunning)
                    DolbyCheckChip("FX", health.audioEffectAttached)
                    DolbyCheckChip("effects.xml", health.effectsXmlHasDap)
                    DolbyCheckChip("Props", health.blockingProps.isEmpty())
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

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

@Composable
private fun DolbyCheckChip(label: String, ok: Boolean) {
    StatusBadge(
        text = "$label ${if (ok) "OK" else "FAIL"}",
        tone = if (ok) BadgeTone.SUCCESS else BadgeTone.ERROR,
        showDot = true,
        mono = true,
    )
}

@Composable
private fun DolbyIssueRow(issue: DolbyHealthIssue) {
    val ext = MaterialTheme.extendedColors
    val cs = MaterialTheme.colorScheme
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
        DolbyHealthSeverity.BROKEN -> ext.statusError
        DolbyHealthSeverity.DEGRADED -> ext.statusWarning
        DolbyHealthSeverity.BYPASSED -> ext.statusInfo
        else -> cs.onSurfaceVariant
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = cs.surfaceContainer,
        border = BorderStroke(1.dp, ext.cardBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = stringResource(titleRes),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = issueAccent,
            )
            Text(
                text = stringResource(bodyRes),
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurface,
            )
            if (issue.details.isNotBlank()) {
                Text(
                    text = issue.details,
                    style = AppMonoTypography.caption,
                    color = ext.secondaryText,
                )
            }
        }
    }
}

@Composable
internal fun localizedRouteLabel(kind: AudioRouteKind): String = when (kind) {
    AudioRouteKind.SPEAKER -> stringResource(R.string.pipeline_out_speaker)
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
    QuickToggleId.OPTIMIZER -> stringResource(R.string.dsp_tuner_audio_optimizer)
    QuickToggleId.VIRTUAL_BASS -> stringResource(R.string.dsp_vb_title)
    QuickToggleId.SURROUND_DECODER -> stringResource(R.string.dax_qt_surround_decoder)
    QuickToggleId.BASS_MBDRC -> stringResource(R.string.dax_qt_bass_mbdrc)
    QuickToggleId.VOLUME_MODELER -> stringResource(R.string.dax_qt_volume_modeler)
}

// =================================================================================================
// SUBTAB 1: REMOTE (Пульт — Status Card, 2x2 Profile Tiles, Quick DSP Toggles, Base XML Layer)
// =================================================================================================
@Composable
private fun DolbyRemoteSubScreen(
    dax: DaxTuneStateHolder,
    health: DolbyHealthReport,
) {
    val cs = MaterialTheme.colorScheme
    val ext = MaterialTheme.extendedColors
    val surfaceStyle = LocalSurfaceStyle.current
    val haptics = rememberAppHaptics()
    val doc = dax.workingDocument ?: return
    val env = dax.env
    val diffCount = dax.currentDiff.entries.size
    val routeLabel = localizedRouteLabel(dax.detectedRouteKind)

    var showCustomizeToggles by rememberSaveable { mutableStateOf(false) }
    val panicMsg = stringResource(R.string.dax_panic_done)
    val commitMsg = stringResource(R.string.dax_committed_banner)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 1. Dolby Atmos Status Card
        ExpressiveCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(surfaceStyle.iconContainerRadius))
                        .background(if (dax.dolbyProcessingEnabled) cs.primaryContainer else cs.surfaceContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = AppIcons.SurroundSound,
                        contentDescription = null,
                        tint = if (dax.dolbyProcessingEnabled) cs.primary else cs.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(R.string.dolby_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = cs.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "$routeLabel · ${dax.realActiveTuningName.ifBlank { dax.selectedTuningName }}",
                        style = AppMonoTypography.caption,
                        color = ext.secondaryText,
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

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val (hLabel, hTone) = when (health.severity) {
                    DolbyHealthSeverity.OK -> stringResource(R.string.dax_health_ok) to BadgeTone.SUCCESS
                    DolbyHealthSeverity.BYPASSED -> stringResource(R.string.dax_health_bypassed) to BadgeTone.INFO
                    DolbyHealthSeverity.DEGRADED -> stringResource(R.string.dax_health_degraded) to BadgeTone.WARNING
                    DolbyHealthSeverity.BROKEN -> stringResource(R.string.dax_health_broken) to BadgeTone.ERROR
                    DolbyHealthSeverity.ABSENT -> stringResource(R.string.dax_health_absent) to BadgeTone.NEUTRAL
                }
                StatusBadge(
                    text = hLabel,
                    tone = hTone,
                    showDot = health.severity == DolbyHealthSeverity.OK,
                )
                val versionMeta = buildList {
                    if (env != null && env.daxVersion.isNotBlank()) add(env.daxVersion)
                    val xmlVer = doc.formatVersion.toString().takeIf { it.isNotBlank() }
                    if (xmlVer != null) add("XML $xmlVer")
                }.joinToString(" · ")
                if (versionMeta.isNotBlank()) {
                    Text(
                        text = versionMeta,
                        style = AppMonoTypography.caption,
                        color = ext.secondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                if (dax.isAutoSaving) {
                    StatusBadge(text = stringResource(R.string.dax_autosaving), tone = BadgeTone.INFO)
                } else if (diffCount > 0) {
                    StatusBadge(
                        text = stringResource(R.string.dax_pending_edits, diffCount),
                        tone = BadgeTone.WARNING,
                        mono = true,
                    )
                }
            }

            if (!dax.autoPersistEnabled && diffCount > 0) {
                Spacer(Modifier.height(12.dp))
                val commitInteraction = remember { MutableInteractionSource() }
                Button(
                    onClick = {
                        haptics.click()
                        dax.commitManuallyNow(commitMsg)
                    },
                    interactionSource = commitInteraction,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = cs.primary,
                        contentColor = cs.onPrimary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .expressivePressScale(commitInteraction),
                ) {
                    Text(
                        text = stringResource(R.string.dax_commit_manual_btn, diffCount),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // 2. 2x2 Dolby Profile Tiles
        DolbyProfileTilesGrid(
            profiles = doc.profiles,
            selectedProfileId = dax.selectedProfileId,
            showUnusedProfiles = dax.showUnusedProfiles,
            onSelectProfile = { profile -> dax.selectProfileAndMatchTuning(profile.id, profile.name) },
        )

        // 3. Quick DSP Switches (SettingsGroupCard)
        SettingsGroupCard(
            header = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.dax_quick_toggles_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = cs.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = {
                            haptics.click()
                            showCustomizeToggles = true
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.action_customize),
                            style = MaterialTheme.typography.labelMedium,
                            color = cs.primary,
                        )
                    }
                }
            },
        ) {
            if (dax.quickToggleIds.isEmpty()) {
                Text(
                    text = stringResource(R.string.dax_quick_toggles_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.secondaryText,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            } else {
                dax.quickToggleIds.forEachIndexed { idx, id ->
                    if (idx > 0) SettingsGroupDivider()
                    SettingsSwitchRow(
                        title = localizedQuickToggleLabel(id),
                        leadingIcon = DolbyQuickToggleIcons.forQuickToggle(id),
                        checked = dax.isQuickToggleChecked(id),
                        onCheckedChange = { dax.setQuickToggleChecked(id, it) },
                    )
                }
            }
        }

        // 4. Base XML Layer Card
        ExpressiveCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = stringResource(R.string.diag_dolby_source),
                style = MaterialTheme.typography.titleMedium,
                color = cs.onSurface,
            )
            Spacer(Modifier.height(10.dp))
            if (!dax.oemStockXmlRaw.isNullOrBlank()) {
                SegmentedPillBar(
                    options = listOf(
                        stringResource(R.string.dax_base_active),
                        stringResource(R.string.dax_base_oem),
                    ),
                    selectedIndex = if (dax.useOemStockAsBase) 1 else 0,
                    onSelected = { dax.switchBaseLayer(it == 1) },
                    height = 38.dp,
                )
                Spacer(Modifier.height(10.dp))
            }
            if (env != null) {
                KeyValueMonoRow(
                    label = stringResource(R.string.diag_dolby_source),
                    value = env.externalMod.moduleId.ifBlank { env.externalMod.sourceType.name },
                )
                KeyValueMonoRow(
                    label = stringResource(R.string.diag_dolby_xml),
                    value = env.activeXmlPath.substringAfterLast('/'),
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val panicInteraction = remember { MutableInteractionSource() }
                OutlinedButton(
                    onClick = {
                        haptics.reset()
                        dax.panicRestoreLive(panicMsg)
                    },
                    enabled = diffCount > 0,
                    interactionSource = panicInteraction,
                    shape = CircleShape,
                    border = BorderStroke(
                        1.dp,
                        if (diffCount > 0) ext.statusError.copy(alpha = 0.55f) else ext.cardBorder,
                    ),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = if (diffCount > 0) ext.statusError else ext.secondaryText,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .expressivePressScale(panicInteraction, enabled = diffCount > 0),
                ) {
                    Text(
                        text = stringResource(R.string.dax_action_panic_restore),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                val rescanInteraction = remember { MutableInteractionSource() }
                Surface(
                    onClick = {
                        haptics.click()
                        dax.refreshAll()
                    },
                    interactionSource = rescanInteraction,
                    shape = CircleShape,
                    color = cs.surfaceContainerHigh,
                    border = BorderStroke(1.dp, ext.cardBorder),
                    modifier = Modifier
                        .size(42.dp)
                        .expressivePressScale(rescanInteraction, pressedScale = 0.94f),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = AppIcons.Refresh,
                            contentDescription = stringResource(R.string.action_rescan),
                            tint = cs.onSurface,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
    }

    if (showCustomizeToggles) {
        DolbyQuickToggleSheet(dax, onDismiss = { showCustomizeToggles = false })
    }
}
