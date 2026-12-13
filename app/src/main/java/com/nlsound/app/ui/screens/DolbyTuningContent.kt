package com.nlsound.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.daxtune.core.model.DaxScale
import com.daxtune.core.model.ParamUnit
import com.daxtune.core.model.ParameterRegistry
import com.daxtune.core.model.SemanticPatch
import com.nlsound.app.R
import com.nlsound.app.ui.AppUiState
import com.nlsound.app.ui.components.AdaptiveContentContainer
import com.nlsound.app.ui.components.AdaptiveKeyValueRow
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.BentoCard
import com.nlsound.app.ui.components.ExpressiveActionButtonGroup
import com.nlsound.app.ui.components.ExpressiveActionItem
import com.nlsound.app.ui.components.ExpressiveButtonStyle
import com.nlsound.app.ui.components.ExpressiveConnectedToggleGroup
import com.nlsound.app.ui.components.ExpressiveLoadingIndicator
import com.nlsound.app.ui.components.ExpressiveScreenTopBar
import com.nlsound.app.ui.components.ExpressiveSlider
import com.nlsound.app.ui.components.ExpressiveSwitch
import com.nlsound.app.ui.components.RememberScreenFirstOpenEffect
import com.nlsound.app.ui.components.StatusPill
import com.nlsound.app.ui.components.expressiveEntrance
import com.nlsound.app.ui.components.expressiveSubTabTransition
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.infographics.CurvePoint
import com.nlsound.app.ui.infographics.DolbyProfileTilesGrid
import com.nlsound.app.ui.infographics.DolbyRouteAndProfileSelector
import com.nlsound.app.ui.infographics.DspCurveCanvas
import com.nlsound.app.ui.infographics.EqualizerCardHeader
import com.nlsound.app.ui.infographics.localizedDolbyProfileName
import com.nlsound.app.ui.state.AudioRouteKind
import com.nlsound.app.ui.state.DaxTuneStateHolder
import com.nlsound.app.ui.state.QuickToggleId
import com.nlsound.app.ui.theme.LocalStatusPalette
import com.nlsound.app.ui.theme.tabularMono
import com.nlsound.core.root.DolbyHealthIssue
import com.nlsound.core.root.DolbyHealthReport
import com.nlsound.core.root.DolbyHealthSeverity
import com.nlsound.core.root.DolbyIssueCode
import java.util.Locale
import kotlin.math.roundToInt

private enum class DolbySubTab { REMOTE, DSP, PRESETS }
private enum class DspSection { EQ, PEQ, IEQ, OPTIMIZER, BASS, DYNAMICS, REGULATOR, PROPS }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DolbyTuningContent(
    uiState: AppUiState,
    dax: DaxTuneStateHolder,
    onOpenSystemTuning: () -> Unit = {},
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val haptics = rememberAppHaptics()
    var subTab by remember { mutableStateOf(DolbySubTab.REMOTE) }
    val screenKey = "dolby"

    RememberScreenFirstOpenEffect(screenKey)

    val health = remember(dax.env, dax.dolbyProcessingEnabled, uiState.activeConfig, uiState.draftConfig) {
        dax.buildEffectiveHealthReport(uiState.activeConfig, uiState.draftConfig)
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            ExpressiveScreenTopBar(
                title = stringResource(R.string.dolby_title),
                subtitle = dax.env?.daxVersion?.takeIf { it.isNotBlank() } ?: stringResource(R.string.dax_subtab_dsp),
                scrollBehavior = scrollBehavior,
                actions = {
                    if (dax.isDolbyDetected) {
                        ExpressiveSwitch(
                            checked = dax.dolbyProcessingEnabled,
                            enabled = !dax.isTogglingDolby && health.severity != DolbyHealthSeverity.BROKEN,
                            onCheckedChange = { dax.toggleDolbyProcessing(it) },
                            modifier = Modifier.padding(end = 8.dp),
                        )
                    } else {
                        IconButton(
                            onClick = {
                                haptics.click()
                                dax.refreshAll()
                            },
                        ) {
                            Icon(AppIcons.Refresh, contentDescription = stringResource(R.string.action_rescan))
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        AdaptiveContentContainer(modifier = Modifier.padding(innerPadding)) {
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
                        modifier = Modifier.expressiveEntrance(0, screenKey),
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
                        modifier = Modifier
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .expressiveEntrance(0, screenKey),
                    )
                }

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
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .expressiveEntrance(1, screenKey),
                )

                val motion = MaterialTheme.motionScheme
                AnimatedContent(
                    targetState = subTab,
                    transitionSpec = { expressiveSubTabTransition(targetState.ordinal - initialState.ordinal, motion) },
                    modifier = Modifier.weight(1f),
                    label = "dolbySubTabTransition",
                ) { activeSub ->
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

    val (statusLabel, accent, container) = when (health.severity) {
        DolbyHealthSeverity.OK -> Triple(stringResource(R.string.dax_health_ok), palette.ok, palette.okContainer)
        DolbyHealthSeverity.BYPASSED -> Triple(stringResource(R.string.dax_health_bypassed), palette.info, palette.infoContainer)
        DolbyHealthSeverity.DEGRADED -> Triple(stringResource(R.string.dax_health_degraded), palette.warn, palette.warnContainer)
        DolbyHealthSeverity.BROKEN -> Triple(stringResource(R.string.dax_health_broken), palette.error, palette.errorContainer)
        DolbyHealthSeverity.ABSENT -> Triple(stringResource(R.string.dax_health_absent), MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.surfaceContainerHigh)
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

    BentoCard(
        modifier = modifier.fillMaxWidth(),
        containerColor = container.copy(alpha = 0.55f),
        borderColor = accent.copy(alpha = 0.5f),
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
            if (health.issues.isEmpty() && health.severity == DolbyHealthSeverity.ABSENT) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = extraError ?: stringResource(R.string.dax_unavailable_body),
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
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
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
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, issueAccent.copy(alpha = 0.35f)),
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
private fun localizedRouteLabel(kind: AudioRouteKind): String = when (kind) {
    AudioRouteKind.SPEAKER -> stringResource(R.string.dax_route_speaker)
    AudioRouteKind.WIRED_HEADPHONES -> stringResource(R.string.dax_route_wired)
    AudioRouteKind.USB_AUDIO -> stringResource(R.string.dax_route_usb)
    AudioRouteKind.BLUETOOTH_A2DP -> stringResource(R.string.dax_route_bt_a2dp)
    AudioRouteKind.BLUETOOTH_BLE -> stringResource(R.string.dax_route_bt_ble)
}

@Composable
private fun localizedQuickToggleLabel(id: QuickToggleId): String = when (id) {
    QuickToggleId.BASS -> stringResource(R.string.dax_qt_bass)
    QuickToggleId.SURROUND -> stringResource(R.string.dax_qt_surround)
    QuickToggleId.DIALOGUE -> stringResource(R.string.dax_qt_dialogue)
    QuickToggleId.LEVELER -> stringResource(R.string.dax_qt_leveler)
    QuickToggleId.GEQ -> "GEQ"
    QuickToggleId.PEQ -> "PEQ"
    QuickToggleId.IEQ -> "IEQ"
    QuickToggleId.OPTIMIZER -> "Audio Optimizer"
    QuickToggleId.VIRTUAL_BASS -> "Virtual Bass"
    QuickToggleId.SURROUND_DECODER -> "Surround Decoder"
    QuickToggleId.BASS_MBDRC -> "Bass MBDRC"
    QuickToggleId.VOLUME_MODELER -> "Volume Modeler"
}

// =================================================================================================
// SUBTAB 1: REMOTE (Пульт — Hero Atmos switch, 2x2 Profile Tiles, Customizable Quick Toggles, Base)
// =================================================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DolbyRemoteSubScreen(
    dax: DaxTuneStateHolder,
    health: DolbyHealthReport,
) {
    val haptics = rememberAppHaptics()
    val palette = LocalStatusPalette.current
    val doc = dax.workingDocument ?: return
    val env = dax.env
    val diffCount = dax.currentDiff.entries.size
    val routeLabel = localizedRouteLabel(dax.detectedRouteKind)

    var showCustomizeToggles by remember { mutableStateOf(false) }
    val panicMsg = stringResource(R.string.dax_panic_done)
    val commitMsg = stringResource(R.string.dax_committed_banner)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Hero Dolby Atmos Master Card
        BentoCard(
            modifier = Modifier.fillMaxWidth(),
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
            borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(stringResource(R.string.dolby_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        text = "$routeLabel · ${dax.realActiveTuningName.ifBlank { dax.selectedTuningName }}",
                        style = MaterialTheme.typography.labelMedium.tabularMono(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                val (hLabel, hFg, hBg) = when (health.severity) {
                    DolbyHealthSeverity.OK -> Triple(stringResource(R.string.dax_health_ok), palette.ok, palette.okContainer)
                    DolbyHealthSeverity.BYPASSED -> Triple(stringResource(R.string.dax_health_bypassed), palette.info, palette.infoContainer)
                    DolbyHealthSeverity.DEGRADED -> Triple(stringResource(R.string.dax_health_degraded), palette.warn, palette.warnContainer)
                    DolbyHealthSeverity.BROKEN -> Triple(stringResource(R.string.dax_health_broken), palette.error, palette.errorContainer)
                    DolbyHealthSeverity.ABSENT -> Triple(stringResource(R.string.dax_health_absent), MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.surfaceContainerHigh)
                }
                StatusPill(hLabel, hFg, hBg, mono = true)
                if (env != null && env.daxVersion.isNotBlank()) {
                    StatusPill(env.daxVersion, MaterialTheme.colorScheme.onSecondaryContainer, MaterialTheme.colorScheme.secondaryContainer, mono = true)
                }
                if (dax.isAutoSaving) {
                    StatusPill(stringResource(R.string.dax_autosaving), palette.info, palette.infoContainer)
                } else if (diffCount > 0) {
                    StatusPill(stringResource(R.string.dax_pending_edits, diffCount), palette.warn, palette.warnContainer, mono = true)
                }
            }

            if (!dax.autoPersistEnabled && diffCount > 0) {
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { haptics.click(); dax.commitManuallyNow(commitMsg) },
                    shape = RoundedCornerShape(50),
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
                Text(stringResource(R.string.dax_quick_toggles_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                TextButton(onClick = { haptics.click(); showCustomizeToggles = true }) {
                    Text(stringResource(R.string.action_customize))
                }
            }
            if (dax.quickToggleIds.isEmpty()) {
                Text(stringResource(R.string.dax_quick_toggles_empty), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                dax.quickToggleIds.forEachIndexed { idx, id ->
                    if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                    BoolParamRow(
                        label = localizedQuickToggleLabel(id),
                        checked = dax.isQuickToggleChecked(id),
                        onChecked = { dax.setQuickToggleChecked(id, it) },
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
                    height = 38.dp,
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
                    ExpressiveActionItem(
                        label = stringResource(R.string.action_rescan),
                        style = ExpressiveButtonStyle.TONAL,
                        onClick = { dax.refreshAll() },
                    ),
                ),
                height = 42.dp,
            )
        }
        Spacer(Modifier.height(12.dp))
    }

    if (showCustomizeToggles) {
        val sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))
        ModalBottomSheet(
            onDismissRequest = { showCustomizeToggles = false },
            sheetState = sheetState,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.dax_quick_toggles_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    TextButton(onClick = { haptics.reset(); dax.resetQuickTogglesToDefault() }) {
                        Text(stringResource(R.string.action_reset))
                    }
                }
                QuickToggleId.entries.forEach { id ->
                    val included = id in dax.quickToggleIds
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(localizedQuickToggleLabel(id), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        if (included) {
                            IconButton(onClick = { haptics.tick(); dax.moveQuickToggle(id, -1) }) {
                                Icon(AppIcons.ChevronUp, contentDescription = null, modifier = Modifier.size(20.dp))
                            }
                            IconButton(onClick = { haptics.tick(); dax.moveQuickToggle(id, 1) }) {
                                Icon(AppIcons.ChevronDown, contentDescription = null, modifier = Modifier.size(20.dp))
                            }
                        }
                        ExpressiveSwitch(
                            checked = included,
                            onCheckedChange = { on ->
                                if (on) dax.addQuickToggle(id) else dax.removeQuickToggle(id)
                            },
                        )
                    }
                }
            }
        }
    }
}

// =================================================================================================
// SUBTAB 2: DSP TUNER (All 8 DaxTune DSP sections)
// =================================================================================================
@Composable
private fun DolbyDspSubScreen(dax: DaxTuneStateHolder) {
    val workDoc = dax.workingDocument ?: return
    val baseDoc = dax.baseDocument ?: return
    val haptics = rememberAppHaptics()
    val routeLabel = localizedRouteLabel(dax.detectedRouteKind)

    var section by remember { mutableStateOf(DspSection.EQ) }
    var geqLocked by remember { mutableStateOf(false) }
    var ieqLocked by remember { mutableStateOf(false) }
    var optimizerLocked by remember { mutableStateOf(false) }
    var linkOptimizerChannels by remember { mutableStateOf(false) }
    var editRightChannel by remember { mutableStateOf(false) }
    var selectedMbdrcBand by remember { mutableIntStateOf(0) }

    val selectedProfile = workDoc.profiles.firstOrNull { it.id == dax.selectedProfileId } ?: workDoc.profiles.firstOrNull()
    val selectedTuning = workDoc.tunings.firstOrNull { it.name == dax.selectedTuningName } ?: workDoc.tunings.firstOrNull()
    val baseTuning = baseDoc.tunings.firstOrNull { it.name == selectedTuning?.name }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FilterChip(selected = section == DspSection.EQ, onClick = { haptics.click(); section = DspSection.EQ }, shape = RoundedCornerShape(50), label = { Text(stringResource(R.string.dax_cat_eq)) })
            FilterChip(selected = section == DspSection.PEQ, onClick = { haptics.click(); section = DspSection.PEQ }, shape = RoundedCornerShape(50), label = { Text(stringResource(R.string.dax_cat_peq)) })
            FilterChip(selected = section == DspSection.IEQ, onClick = { haptics.click(); section = DspSection.IEQ }, shape = RoundedCornerShape(50), label = { Text(stringResource(R.string.dax_cat_ieq)) })
            FilterChip(selected = section == DspSection.OPTIMIZER, onClick = { haptics.click(); section = DspSection.OPTIMIZER }, shape = RoundedCornerShape(50), label = { Text(stringResource(R.string.dax_cat_optimizer)) })
            FilterChip(selected = section == DspSection.BASS, onClick = { haptics.click(); section = DspSection.BASS }, shape = RoundedCornerShape(50), label = { Text(stringResource(R.string.dax_cat_bass)) })
            FilterChip(selected = section == DspSection.DYNAMICS, onClick = { haptics.click(); section = DspSection.DYNAMICS }, shape = RoundedCornerShape(50), label = { Text(stringResource(R.string.dax_cat_dynamics)) })
            if (dax.expertModeUnlocked) {
                FilterChip(selected = section == DspSection.REGULATOR, onClick = { haptics.click(); section = DspSection.REGULATOR }, shape = RoundedCornerShape(50), label = { Text(stringResource(R.string.dax_cat_regulator)) })
            }
            FilterChip(selected = section == DspSection.PROPS, onClick = { haptics.click(); section = DspSection.PROPS }, shape = RoundedCornerShape(50), label = { Text(stringResource(R.string.dax_cat_props)) })
        }

        if (section != DspSection.PROPS) {
            val matchingTunings = workDoc.tunings.filter { it.endpointType == dax.selectedEndpoint }
            DolbyRouteAndProfileSelector(
                selectedEndpoint = dax.selectedEndpoint,
                detectedRouteLabel = routeLabel,
                selectedProfileId = dax.selectedProfileId,
                selectedTuningName = dax.selectedTuningName,
                profiles = workDoc.profiles,
                matchingTunings = matchingTunings,
                showUnusedProfiles = dax.showUnusedProfiles,
                onSelectEndpoint = { dax.selectEndpointAndTuning(it) },
                onSelectProfile = { profile -> dax.selectProfileAndMatchTuning(profile.id, profile.name) },
                onSelectTuning = { dax.selectedTuningName = it },
            )
        }

        when (section) {
            DspSection.EQ -> {
                val geq = workDoc.geqPresets.firstOrNull { it.id == dax.selectedProfileId }
                val baseGeq = baseDoc.geqPresets.firstOrNull { it.id == dax.selectedProfileId }
                val ep = selectedProfile?.endpoints?.get(dax.selectedEndpoint)
                val spec = ParameterRegistry.findByTag("graphic-equalizer-bands")
                val minR = if (dax.expertModeUnlocked) (spec?.hardMin ?: -384) else (spec?.standardMin ?: -192)
                val maxR = if (dax.expertModeUnlocked) (spec?.hardMax ?: 384) else (spec?.standardMax ?: 192)
                val geqHasChanges = remember(geq, baseGeq) {
                    geq != null && baseGeq != null && geq.bands.indices.any { baseGeq.bands.getOrNull(it)?.gainRaw != geq.bands[it].gainRaw }
                }
                BentoCard(modifier = Modifier.fillMaxWidth()) {
                    EqualizerCardHeader(
                        title = "GEQ",
                        checked = ep?.getBool("graphic-equalizer-enable"),
                        onCheckedChange = if (ep != null) {
                            { dax.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "graphic-equalizer-enable", it.toString()) }
                        } else null,
                        canReset = geqHasChanges,
                        onReset = geq?.let { g -> { dax.resetGeqPreset(g.id) } },
                        isLocked = geqLocked,
                        onLockToggle = { geqLocked = it },
                    )
                    if (geq != null) {
                        Spacer(Modifier.height(10.dp))
                        DspCurveCanvas(
                            workingPoints = geq.bands.map { CurvePoint(it.frequencyHz, it.gainRaw) },
                            basePoints = baseGeq?.bands?.map { CurvePoint(it.frequencyHz, it.gainRaw) }.orEmpty(),
                            minRaw = minR,
                            maxRaw = maxR,
                            showHeader = false,
                            externalLocked = geqLocked,
                            onPointChanged = { idx, newRaw -> dax.updateGeqBand(geq.id, idx, newRaw) },
                        )
                    }
                }
            }

            DspSection.PEQ -> {
                if (selectedTuning != null && selectedTuning.params.containsKey("complex-equalizer-enable")) {
                    DolbyComplexEqSection(dax = dax, selectedTuning = selectedTuning, baseTuning = baseTuning)
                } else {
                    BentoCard(modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.dax_ceq_unavailable), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            DspSection.IEQ -> {
                val ep = selectedProfile?.endpoints?.get(dax.selectedEndpoint)
                val activeIeqId = ep?.selectedIeqPresetId ?: workDoc.ieqPresets.firstOrNull()?.id
                val activeIeq = workDoc.ieqPresets.firstOrNull { it.id == activeIeqId }
                val baseIeq = baseDoc.ieqPresets.firstOrNull { it.id == activeIeqId }
                val ieqHasChanges = remember(activeIeq, baseIeq) {
                    activeIeq != null && baseIeq != null && activeIeq.bands.indices.any { baseIeq.bands.getOrNull(it)?.gainRaw != activeIeq.bands[it].gainRaw }
                }
                BentoCard(modifier = Modifier.fillMaxWidth()) {
                    EqualizerCardHeader(
                        title = "IEQ",
                        checked = ep?.getBool("ieq-enable"),
                        onCheckedChange = if (ep != null) {
                            { dax.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "ieq-enable", it.toString()) }
                        } else null,
                        canReset = ieqHasChanges,
                        onReset = activeIeq?.let { p -> { dax.resetIeqPreset(p.id) } },
                        isLocked = ieqLocked,
                        onLockToggle = { ieqLocked = it },
                    )
                    if (ep != null) {
                        Spacer(Modifier.height(8.dp))
                        SliderParamRow(
                            label = "IEQ Amount",
                            rawValue = ep.getInt("ieq-amount", 5),
                            minRaw = 0, maxRaw = 16, unit = ParamUnit.INTEGER,
                            onChanged = { dax.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "ieq-amount", it.toString()) },
                        )
                        if (workDoc.ieqPresets.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            ExpressiveConnectedToggleGroup(
                                options = workDoc.ieqPresets.map { it.name.ifBlank { "#${it.id}" }.replaceFirstChar { c -> c.uppercase() } },
                                selectedIndex = workDoc.ieqPresets.indexOfFirst { it.id == ep.selectedIeqPresetId }.coerceAtLeast(0),
                                onSelected = { idx ->
                                    workDoc.ieqPresets.getOrNull(idx)?.let { dax.updateProfileEndpointIeqPreset(selectedProfile.id, ep.endpointId, it.id) }
                                },
                                height = 38.dp,
                            )
                        }
                    }
                    if (activeIeq != null) {
                        val ieqSpec = ParameterRegistry.findByTag("ieq-bands")!!
                        Spacer(Modifier.height(10.dp))
                        DspCurveCanvas(
                            workingPoints = activeIeq.bands.map { CurvePoint(it.frequencyHz, it.gainRaw) },
                            basePoints = baseIeq?.bands?.map { CurvePoint(it.frequencyHz, it.gainRaw) }.orEmpty(),
                            minRaw = if (dax.expertModeUnlocked) ieqSpec.hardMin else ieqSpec.standardMin,
                            maxRaw = if (dax.expertModeUnlocked) ieqSpec.hardMax else ieqSpec.standardMax,
                            accentColor = MaterialTheme.colorScheme.secondary,
                            showHeader = false,
                            externalLocked = ieqLocked,
                            onPointChanged = { idx, newRaw -> dax.updateIeqBand(activeIeq.id, idx, newRaw) },
                        )
                    }
                }
            }

            DspSection.OPTIMIZER -> {
                if (selectedTuning != null) {
                    val spec = ParameterRegistry.findByTag("audio-optimizer-bands")
                    val minR = if (dax.expertModeUnlocked) (spec?.hardMin ?: -480) else (spec?.standardMin ?: -192)
                    val maxR = if (dax.expertModeUnlocked) (spec?.hardMax ?: 480) else (spec?.standardMax ?: 192)
                    val optHasChanges = remember(selectedTuning.optimizerBands, baseTuning?.optimizerBands) {
                        baseTuning != null && selectedTuning.optimizerBands.indices.any { i ->
                            val cur = selectedTuning.optimizerBands[i]
                            val base = baseTuning.optimizerBands.getOrNull(i)
                            base == null || base.gainLeftRaw != cur.gainLeftRaw || base.gainRightRaw != cur.gainRightRaw
                        }
                    }
                    BentoCard(modifier = Modifier.fillMaxWidth()) {
                        EqualizerCardHeader(
                            title = "Audio Optimizer",
                            checked = selectedTuning.getBool("audio-optimizer-enable"),
                            onCheckedChange = { dax.updateTuningParam(selectedTuning.name, "audio-optimizer-enable", it.toString()) },
                            canReset = optHasChanges,
                            onReset = { dax.resetOptimizerBands(selectedTuning.name) },
                            isLocked = optimizerLocked,
                            onLockToggle = { optimizerLocked = it },
                        )
                        Spacer(Modifier.height(8.dp))
                        val optModeIdx = when {
                            linkOptimizerChannels -> 0
                            !editRightChannel -> 1
                            else -> 2
                        }
                        ExpressiveConnectedToggleGroup(
                            options = listOf(stringResource(R.string.dax_link_lr_channels), "L", "R"),
                            selectedIndex = optModeIdx,
                            onSelected = { idx ->
                                when (idx) {
                                    0 -> linkOptimizerChannels = true
                                    1 -> { linkOptimizerChannels = false; editRightChannel = false }
                                    else -> { linkOptimizerChannels = false; editRightChannel = true }
                                }
                            },
                            height = 38.dp,
                        )
                        Spacer(Modifier.height(10.dp))
                        DspCurveCanvas(
                            workingPoints = selectedTuning.optimizerBands.map {
                                CurvePoint(it.frequencyHz, if (!linkOptimizerChannels && editRightChannel) it.gainRightRaw else it.gainLeftRaw)
                            },
                            basePoints = baseTuning?.optimizerBands?.map {
                                CurvePoint(it.frequencyHz, if (!linkOptimizerChannels && editRightChannel) it.gainRightRaw else it.gainLeftRaw)
                            }.orEmpty(),
                            minRaw = minR,
                            maxRaw = maxR,
                            showHeader = false,
                            externalLocked = optimizerLocked,
                            onPointChanged = { idx, newRaw ->
                                val cur = selectedTuning.optimizerBands.getOrNull(idx) ?: return@DspCurveCanvas
                                if (linkOptimizerChannels) dax.updateOptimizerBand(selectedTuning.name, idx, newRaw, newRaw)
                                else if (editRightChannel) dax.updateOptimizerBand(selectedTuning.name, idx, cur.gainLeftRaw, newRaw)
                                else dax.updateOptimizerBand(selectedTuning.name, idx, newRaw, cur.gainRightRaw)
                            },
                        )
                    }
                }
            }

            DspSection.BASS -> {
                if (selectedTuning != null) {
                    val ep = selectedProfile?.endpoints?.get(dax.selectedEndpoint)
                    val bebSpec = ParameterRegistry.findByTag("bass-enhancer-boost")!!
                    BentoCard(modifier = Modifier.fillMaxWidth()) {
                        if (ep != null) {
                            BoolParamRow("Bass Enhancer", ep.getBool("bass-enhancer-enable")) {
                                dax.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "bass-enhancer-enable", it.toString())
                            }
                        }
                        SliderParamRow("Bass Enhancer Boost", selectedTuning.getInt("bass-enhancer-boost"), 0, if (dax.expertModeUnlocked) bebSpec.hardMax else bebSpec.standardMax, ParamUnit.SIXTEENTH_DB) {
                            dax.updateTuningParam(selectedTuning.name, "bass-enhancer-boost", it.toString())
                        }
                        SliderParamRow("Bass Enhancer Cutoff", selectedTuning.getInt("bass-enhancer-cutoff-frequency", 105), 20, 500, ParamUnit.HERTZ) {
                            dax.updateTuningParam(selectedTuning.name, "bass-enhancer-cutoff-frequency", it.toString())
                        }
                        SliderParamRow("Bass Enhancer Width", selectedTuning.getInt("bass-enhancer-width", 2), 2, 64, ParamUnit.SIXTEENTH_OCTAVE) {
                            dax.updateTuningParam(selectedTuning.name, "bass-enhancer-width", it.toString())
                        }
                        HorizontalDivider(Modifier.padding(vertical = 6.dp))
                        if (ep != null) {
                            BoolParamRow("Virtual Bass Process", ep.getBool("virtual-bass-process-enable")) {
                                dax.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "virtual-bass-process-enable", it.toString())
                            }
                        }
                        SliderParamRow("Virtual Bass Mode (0–3)", selectedTuning.getInt("virtual-bass-mode"), 0, 3, ParamUnit.ENUM_INDEX) {
                            dax.updateTuningParam(selectedTuning.name, "virtual-bass-mode", it.toString())
                        }
                        SliderParamRow("Virtual Bass Overall Gain", selectedTuning.getInt("virtual-bass-overall-gain"), -480, 0, ParamUnit.SIXTEENTH_DB) {
                            dax.updateTuningParam(selectedTuning.name, "virtual-bass-overall-gain", it.toString())
                        }
                        SliderParamRow("Virtual Bass Slope Gain", selectedTuning.getInt("virtual-bass-slope-gain"), -3, 0, ParamUnit.DB_PER_OCTAVE) {
                            dax.updateTuningParam(selectedTuning.name, "virtual-bass-slope-gain", it.toString())
                        }
                    }

                    val mbdrcBands = selectedTuning.getBassMbdrcBands()
                    if (selectedTuning.params.containsKey("bass-mbdrc-enable") || mbdrcBands.isNotEmpty()) {
                        CollapsibleDspCard(title = stringResource(R.string.dax_section_mbdrc)) {
                            BoolParamRow("Bass MBDRC", selectedTuning.getBool("bass-mbdrc-enable")) {
                                dax.updateTuningParam(selectedTuning.name, "bass-mbdrc-enable", it.toString())
                            }
                            if (mbdrcBands.isNotEmpty()) {
                                val safeIdx = selectedMbdrcBand.coerceIn(0, mbdrcBands.lastIndex)
                                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    mbdrcBands.forEachIndexed { idx, band ->
                                        FilterChip(selected = safeIdx == idx, onClick = { selectedMbdrcBand = idx }, shape = RoundedCornerShape(50), label = { Text("B${idx + 1}${if (band.enabled) " •" else ""}") })
                                    }
                                }
                                val b = mbdrcBands[safeIdx]
                                BoolParamRow("Band ${safeIdx + 1}", b.enabled) { dax.updateBassMbdrcBand(selectedTuning.name, safeIdx, b.copy(enabled = it)) }
                                SliderParamRow("Low Gain", b.gainLowRaw, -480, 480, ParamUnit.SIXTEENTH_DB) { dax.updateBassMbdrcBand(selectedTuning.name, safeIdx, b.copy(gainLowRaw = it)) }
                                SliderParamRow("High Gain", b.gainHighRaw, -480, 480, ParamUnit.SIXTEENTH_DB) { dax.updateBassMbdrcBand(selectedTuning.name, safeIdx, b.copy(gainHighRaw = it)) }
                                SliderParamRow("Post Gain", b.postGainRaw, -480, 480, ParamUnit.SIXTEENTH_DB) { dax.updateBassMbdrcBand(selectedTuning.name, safeIdx, b.copy(postGainRaw = it)) }
                                SliderParamRow("Attack", b.attackMs, 1, 250, ParamUnit.MILLISECONDS) { dax.updateBassMbdrcBand(selectedTuning.name, safeIdx, b.copy(attackMs = it)) }
                                SliderParamRow("Release", b.releaseMs, 1, 500, ParamUnit.MILLISECONDS) { dax.updateBassMbdrcBand(selectedTuning.name, safeIdx, b.copy(releaseMs = it)) }
                            }
                        }
                    }

                    CollapsibleDspCard(title = stringResource(R.string.dax_section_vb_advanced)) {
                        val srcLow = selectedTuning.getAttrInt("virtual-bass-src-freqs", "frequency_low", 40)
                        val srcHigh = selectedTuning.getAttrInt("virtual-bass-src-freqs", "frequency_high", 151)
                        SliderParamRow("Src Freq Low", srcLow, 30, 90, ParamUnit.HERTZ) { v ->
                            dax.updateTuningAttrParam(selectedTuning.name, "virtual-bass-src-freqs", linkedMapOf("frequency_low" to v, "frequency_high" to srcHigh), intArrayOf(v, srcHigh))
                        }
                        SliderParamRow("Src Freq High", srcHigh, 90, 270, ParamUnit.HERTZ) { v ->
                            dax.updateTuningAttrParam(selectedTuning.name, "virtual-bass-src-freqs", linkedMapOf("frequency_low" to srcLow, "frequency_high" to v), intArrayOf(srcLow, v))
                        }
                        val h2 = selectedTuning.getAttrInt("virtual-bass-subgains", "harmonic_2", -6)
                        val h3 = selectedTuning.getAttrInt("virtual-bass-subgains", "harmonic_3", -30)
                        val h4 = selectedTuning.getAttrInt("virtual-bass-subgains", "harmonic_4", -192)
                        SliderParamRow("Subgain H2", h2, -480, 96, ParamUnit.SIXTEENTH_DB) { v ->
                            dax.updateTuningAttrParam(selectedTuning.name, "virtual-bass-subgains", linkedMapOf("harmonic_2" to v, "harmonic_3" to h3, "harmonic_4" to h4), intArrayOf(v, h3, h4))
                        }
                        SliderParamRow("Subgain H3", h3, -480, 96, ParamUnit.SIXTEENTH_DB) { v ->
                            dax.updateTuningAttrParam(selectedTuning.name, "virtual-bass-subgains", linkedMapOf("harmonic_2" to h2, "harmonic_3" to v, "harmonic_4" to h4), intArrayOf(h2, v, h4))
                        }
                        SliderParamRow("Subgain H4", h4, -480, 96, ParamUnit.SIXTEENTH_DB) { v ->
                            dax.updateTuningAttrParam(selectedTuning.name, "virtual-bass-subgains", linkedMapOf("harmonic_2" to h2, "harmonic_3" to h3, "harmonic_4" to v), intArrayOf(h2, h3, v))
                        }
                    }

                    CollapsibleDspCard(title = stringResource(R.string.dax_section_virtualizer)) {
                        val isHp = dax.selectedEndpoint == "headphone"
                        if (ep != null) {
                            BoolParamRow("Surround Decoder", ep.getBool("surround-decoder-enable")) {
                                dax.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "surround-decoder-enable", it.toString())
                            }
                            SliderParamRow("Surround Boost", ep.getInt("surround-boost"), 0, 96, ParamUnit.SIXTEENTH_DB) {
                                dax.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "surround-boost", it.toString())
                            }
                            BoolParamRow("Virtualizer", ep.getBool("virtualizer-enable")) {
                                dax.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "virtualizer-enable", it.toString())
                            }
                            SliderParamRow("Virtualizer Start Band", ep.getInt("virtualizer-start-band"), 0, 18, ParamUnit.INTEGER) {
                                dax.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "virtualizer-start-band", it.toString())
                            }
                        }
                        if (!isHp) {
                            SliderParamRow("Speaker Virtualizer Mode", selectedTuning.getInt("speaker-virtualizer-mode"), 0, 2, ParamUnit.ENUM_INDEX) {
                                dax.updateTuningParam(selectedTuning.name, "speaker-virtualizer-mode", it.toString())
                            }
                            SliderParamRow("Height Filter Mode", selectedTuning.getInt("height-filter-mode"), 0, 3, ParamUnit.ENUM_INDEX) {
                                dax.updateTuningParam(selectedTuning.name, "height-filter-mode", it.toString())
                            }
                        } else if (selectedProfile != null) {
                            SliderParamRow("Headphone Virtualizer Mode", selectedProfile.getInt("headphone-virtualizer-mode"), 0, 2, ParamUnit.ENUM_INDEX) {
                                dax.updateProfileParam(selectedProfile.id, "headphone-virtualizer-mode", it.toString())
                            }
                            SliderParamRow("Headphone L/R Angle", selectedProfile.getInt("advanced-headphone-virtualizer-lr-angle", 45), 0, 90, ParamUnit.DEGREES) {
                                dax.updateProfileParam(selectedProfile.id, "advanced-headphone-virtualizer-lr-angle", it.toString())
                            }
                        }
                    }
                }
            }

            DspSection.DYNAMICS -> {
                val ep = selectedProfile?.endpoints?.get(dax.selectedEndpoint)
                if (ep != null && selectedTuning != null) {
                    val vmbSpec = ParameterRegistry.findByTag("volmax-boost")!!
                    val calSpec = ParameterRegistry.findByTag("calibration-boost")!!
                    BentoCard(modifier = Modifier.fillMaxWidth()) {
                        BoolParamRow("Volume Leveler", ep.getBool("volume-leveler-enable")) {
                            dax.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "volume-leveler-enable", it.toString())
                        }
                        SliderParamRow("Leveler Amount", ep.getInt("volume-leveler-amount"), 0, 10, ParamUnit.INTEGER) {
                            dax.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "volume-leveler-amount", it.toString())
                        }
                        BoolParamRow("Volume Modeler", selectedProfile.getBool("volume-modeler-enable")) {
                            dax.updateProfileParam(selectedProfile.id, "volume-modeler-enable", it.toString())
                        }
                        SliderParamRow("Volmax Boost", ep.getInt("volmax-boost"), 0, if (dax.expertModeUnlocked) vmbSpec.hardMax else vmbSpec.standardMax, ParamUnit.SIXTEENTH_DB) {
                            dax.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "volmax-boost", it.toString())
                        }
                        SliderParamRow("Calibration Boost", ep.getInt("calibration-boost"), 0, if (dax.expertModeUnlocked) calSpec.hardMax else calSpec.standardMax, ParamUnit.SIXTEENTH_DB) {
                            dax.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "calibration-boost", it.toString())
                        }
                        HorizontalDivider(Modifier.padding(vertical = 6.dp))
                        BoolParamRow("Dialog Enhancer", ep.getBool("dialog-enhancer-enable")) {
                            dax.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "dialog-enhancer-enable", it.toString())
                        }
                        SliderParamRow("Dialog Amount", ep.getInt("dialog-enhancer-amount"), 0, 16, ParamUnit.INTEGER) {
                            dax.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "dialog-enhancer-amount", it.toString())
                        }
                        BoolParamRow("Reverb Suppression", selectedProfile.getBool("reverb-suppression-enable")) {
                            dax.updateProfileParam(selectedProfile.id, "reverb-suppression-enable", it.toString())
                        }
                    }

                    CollapsibleDspCard(title = stringResource(R.string.dax_section_sibilance)) {
                        BoolParamRow("Sibilance Suppressor", selectedTuning.getBool("regulator-sibilance-suppress-enable")) {
                            dax.updateTuningParam(selectedTuning.name, "regulator-sibilance-suppress-enable", it.toString())
                        }
                        val sibL = selectedTuning.getIntList("regulator-sibilance-suppress-amounts-left")
                        val sibR = selectedTuning.getIntList("regulator-sibilance-suppress-amounts-right")
                        if (sibL.size == 6 && sibR.size == 6) {
                            sibL.forEachIndexed { idx, v ->
                                SliderParamRow("Band ${idx + 1}", v, -560, 0, ParamUnit.SIXTEENTH_DB) { nv ->
                                    val nl = sibL.toMutableList().apply { this[idx] = nv }
                                    val nr = sibR.toMutableList().apply { this[idx] = nv }
                                    dax.updateSibilanceAmounts(selectedTuning.name, nl, nr)
                                }
                            }
                        }
                    }

                    CollapsibleDspCard(title = stringResource(R.string.dax_section_mi)) {
                        BoolParamRow("MI IEQ Steering", selectedProfile.getBool("mi-ieq-steering-enable")) { dax.updateProfileParam(selectedProfile.id, "mi-ieq-steering-enable", it.toString()) }
                        BoolParamRow("MI DV Leveler Steering", selectedProfile.getBool("mi-dv-leveler-steering-enable")) { dax.updateProfileParam(selectedProfile.id, "mi-dv-leveler-steering-enable", it.toString()) }
                        BoolParamRow("MI Surround Steering", selectedProfile.getBool("mi-surround-compressor-steering-enable")) { dax.updateProfileParam(selectedProfile.id, "mi-surround-compressor-steering-enable", it.toString()) }
                        BoolParamRow("MI Adaptive Virtualizer", selectedProfile.getBool("mi-adaptive-virtualizer-steering-enable")) { dax.updateProfileParam(selectedProfile.id, "mi-adaptive-virtualizer-steering-enable", it.toString()) }
                        BoolParamRow("MI Dialog Steering", ep.getBool("mi-dialog-enhancer-steering-enable")) { dax.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "mi-dialog-enhancer-steering-enable", it.toString()) }
                        BoolParamRow("MI Binaural Steering", ep.getBool("mi-virtualizer-binaural-steering-enable")) { dax.updateProfileEndpointParam(selectedProfile.id, ep.endpointId, "mi-virtualizer-binaural-steering-enable", it.toString()) }
                    }
                }
            }

            DspSection.REGULATOR -> {
                if (dax.expertModeUnlocked && selectedTuning != null) {
                    BentoCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f),
                        borderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.45f),
                    ) {
                        Text(stringResource(R.string.dax_regulator_warning), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(8.dp))
                        BoolParamRow("Regulator Enable", selectedTuning.getBool("regulator-enable")) { dax.updateTuningParam(selectedTuning.name, "regulator-enable", it.toString()) }
                        BoolParamRow("Speaker Distortion Protection", selectedTuning.getBool("regulator-speaker-dist-enable")) { dax.updateTuningParam(selectedTuning.name, "regulator-speaker-dist-enable", it.toString()) }
                        SliderParamRow("Regulator Overdrive", selectedTuning.getInt("regulator-overdrive"), 0, 192, ParamUnit.SIXTEENTH_DB) { dax.updateTuningParam(selectedTuning.name, "regulator-overdrive", it.toString()) }
                        SliderParamRow("Timbre Preservation", selectedTuning.getInt("regulator-timbre-preservation", 12), 0, 16, ParamUnit.INTEGER) { dax.updateTuningParam(selectedTuning.name, "regulator-timbre-preservation", it.toString()) }
                        Spacer(Modifier.height(8.dp))
                        DspCurveCanvas(
                            title = "Regulator Threshold High (dBFS)",
                            workingPoints = selectedTuning.regulatorBands.map { CurvePoint(it.frequencyHz, it.thresholdHighRaw) },
                            basePoints = baseTuning?.regulatorBands?.map { CurvePoint(it.frequencyHz, it.thresholdHighRaw) }.orEmpty(),
                            minRaw = -640,
                            maxRaw = 0,
                            accentColor = MaterialTheme.colorScheme.error,
                            onPointChanged = { idx, newHigh ->
                                val cur = selectedTuning.regulatorBands.getOrNull(idx) ?: return@DspCurveCanvas
                                dax.updateRegulatorBand(selectedTuning.name, idx, (newHigh - 192).coerceAtLeast(-960), newHigh, cur.isolatedBand)
                            },
                            onResetAll = { dax.resetRegulatorBands(selectedTuning.name) },
                        )
                    }
                }
            }

            DspSection.PROPS -> DolbyPropsSection(dax)
        }
        Spacer(Modifier.height(14.dp))
    }
}

// =================================================================================================
// SUBTAB 3: PRESETS & SEMANTIC DIFF (.daxtune.json import / export / compatibility check)
// =================================================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DolbyPresetsSubScreen(dax: DaxTuneStateHolder) {
    val context = LocalContext.current
    val diff = dax.currentDiff
    val currentDevice = dax.currentDeviceLabel
    val currentDax = dax.env?.daxVersion.orEmpty()

    var showSaveDialog by remember { mutableStateOf(false) }
    var presetNameInput by remember { mutableStateOf("") }
    var exportCandidate by remember { mutableStateOf<SemanticPatch?>(null) }
    var importPreview by remember { mutableStateOf<SemanticPatch?>(null) }
    var pendingFileExportPatch by remember { mutableStateOf<SemanticPatch?>(null) }

    val savedMsg = stringResource(R.string.dax_preset_saved)
    val appliedMsg = stringResource(R.string.dax_preset_applied)
    val exportedMsg = stringResource(R.string.dax_preset_exported_file)
    val copiedMsg = stringResource(R.string.dax_preset_copied_json)
    val invalidMsg = stringResource(R.string.dax_preset_invalid_json)
    val incompatMsg = stringResource(R.string.dax_preset_incompatible)

    val createFileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val patch = pendingFileExportPatch
        pendingFileExportPatch = null
        if (uri != null && patch != null) {
            val ok = runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(patch.toJson().toByteArray(Charsets.UTF_8)) }
            }.isSuccess
            if (ok) dax.showStatus(exportedMsg)
        }
    }

    val openFileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val raw = runCatching { context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } }.getOrNull()
            val parsed = raw?.let { dax.parsePresetJson(it) }
            if (parsed != null) importPreview = parsed else dax.showStatus(invalidMsg)
        }
    }

    if (showSaveDialog) {
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            shape = RoundedCornerShape(28.dp),
            title = { Text(stringResource(R.string.dax_preset_save_title), fontWeight = FontWeight.Bold) },
            text = {
                @Suppress("DEPRECATION")
                OutlinedTextField(
                    value = presetNameInput,
                    onValueChange = { presetNameInput = it },
                    label = { Text(stringResource(R.string.dax_preset_name_hint)) },
                    shape = RoundedCornerShape(16.dp),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        dax.saveCurrentAsPreset(presetNameInput, savedMsg)
                        presetNameInput = ""
                        showSaveDialog = false
                    },
                    shape = RoundedCornerShape(50),
                ) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = { TextButton(onClick = { showSaveDialog = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }

    val toExport = exportCandidate
    if (toExport != null) {
        AlertDialog(
            onDismissRequest = { exportCandidate = null },
            shape = RoundedCornerShape(28.dp),
            title = { Text(stringResource(R.string.dax_preset_export_title), fontWeight = FontWeight.Bold) },
            text = { Text("${toExport.name} · ${toExport.entries.size} params", style = MaterialTheme.typography.bodyMedium.tabularMono()) },
            confirmButton = {
                Button(
                    onClick = {
                        val safe = toExport.name.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "daxtune_preset" }
                        pendingFileExportPatch = toExport
                        exportCandidate = null
                        createFileLauncher.launch("$safe.daxtune.json")
                    },
                    shape = RoundedCornerShape(50),
                ) { Text(stringResource(R.string.action_save_file)) }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText(toExport.name, toExport.toJson()))
                        dax.showStatus(copiedMsg)
                        exportCandidate = null
                    },
                ) { Text(stringResource(R.string.action_copy_json)) }
            },
        )
    }

    val toImport = importPreview
    if (toImport != null) {
        val deviceMatch = toImport.deviceModel.isBlank() || toImport.deviceModel.equals(currentDevice, true)
        val daxMatch = toImport.daxVersion.isBlank() || toImport.daxVersion.equals(currentDax, true)
        AlertDialog(
            onDismissRequest = { importPreview = null },
            shape = RoundedCornerShape(28.dp),
            title = { Text(toImport.name, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.dax_preset_params_count, toImport.entries.size), style = MaterialTheme.typography.bodyMedium.tabularMono())
                    if (!deviceMatch || !daxMatch) {
                        Text(
                            text = stringResource(R.string.dax_preset_compat_warn, toImport.deviceModel.ifBlank { "?" }, toImport.daxVersion.ifBlank { "?" }),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        importPreview = null
                        dax.saveAndApplyImportedPreset(toImport, appliedMsg, incompatMsg)
                    },
                    shape = RoundedCornerShape(50),
                ) { Text(stringResource(R.string.action_apply)) }
            },
            dismissButton = { TextButton(onClick = { importPreview = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ExpressiveActionButtonGroup(
            items = listOf(
                ExpressiveActionItem(
                    label = stringResource(R.string.dax_preset_save_title),
                    style = ExpressiveButtonStyle.FILLED,
                    enabled = diff.entries.isNotEmpty(),
                    onClick = { showSaveDialog = true },
                ),
                ExpressiveActionItem(
                    label = stringResource(R.string.action_import),
                    style = ExpressiveButtonStyle.OUTLINED,
                    onClick = { openFileLauncher.launch(arrayOf("application/json", "text/*", "*/*")) },
                ),
            ),
            height = 44.dp,
        )

        BentoCard(modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.dax_diff_section_title, diff.entries.size), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (diff.entries.isNotEmpty()) {
                    FilledTonalButton(onClick = { exportCandidate = diff }, shape = RoundedCornerShape(50)) {
                        Text(stringResource(R.string.action_export))
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            if (diff.entries.isEmpty()) {
                Text(stringResource(R.string.dax_diff_empty), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                diff.entries.take(40).forEach { e ->
                    Text(
                        text = "${e.containerId}${if (e.subKey.isNotEmpty()) "/${e.subKey}" else ""}.${e.field}: ${e.oldValue ?: "?"} → ${e.newValue}",
                        style = MaterialTheme.typography.bodySmall.tabularMono(),
                    )
                }
            }
        }

        BentoCard(modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.dax_saved_presets_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            if (dax.savedPresets.isEmpty()) {
                Text(stringResource(R.string.dax_saved_presets_empty), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                dax.savedPresets.forEachIndexed { idx, p ->
                    if (idx > 0) HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    Text(p.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = listOfNotNull(
                            stringResource(R.string.dax_preset_params_count, p.entries.size),
                            p.deviceModel.takeIf { it.isNotBlank() },
                            p.daxVersion.takeIf { it.isNotBlank() },
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall.tabularMono(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    ExpressiveActionButtonGroup(
                        items = listOf(
                            ExpressiveActionItem(label = stringResource(R.string.action_apply), style = ExpressiveButtonStyle.TONAL, onClick = { dax.applyPreset(p, appliedMsg) }),
                            ExpressiveActionItem(label = stringResource(R.string.action_export), style = ExpressiveButtonStyle.OUTLINED, onClick = { exportCandidate = p }),
                            ExpressiveActionItem(label = stringResource(R.string.action_delete), style = ExpressiveButtonStyle.OUTLINED_ERROR, isDestructive = true, onClick = { dax.deletePreset(p) }),
                        ),
                        height = 38.dp,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CollapsibleDspCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    val haptics = rememberAppHaptics()
    var expanded by remember(title) { mutableStateOf(false) }
    BentoCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            TextButton(onClick = { haptics.click(); expanded = !expanded }) {
                Text(if (expanded) stringResource(R.string.action_collapse) else stringResource(R.string.action_expand))
            }
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeIn(),
            exit = shrinkVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeOut(),
        ) {
            Column(modifier = Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
        }
    }
}

@Composable
private fun BoolParamRow(label: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        ExpressiveSwitch(checked = checked, onCheckedChange = onChecked)
    }
}

@Composable
private fun SliderParamRow(
    label: String,
    rawValue: Int,
    minRaw: Int,
    maxRaw: Int,
    unit: ParamUnit,
    onChanged: (Int) -> Unit,
) {
    val formatted = when (unit) {
        ParamUnit.SIXTEENTH_DB -> DaxScale.formatDb(rawValue)
        ParamUnit.HERTZ -> "$rawValue Hz"
        ParamUnit.SIXTEENTH_OCTAVE -> "${"%.2f".format(Locale.US, rawValue / 16f)} oct"
        ParamUnit.DB_PER_OCTAVE -> "$rawValue dB/oct"
        ParamUnit.MILLISECONDS -> "$rawValue ms"
        ParamUnit.DEGREES -> "$rawValue°"
        else -> rawValue.toString()
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodySmall)
            Text(formatted, style = MaterialTheme.typography.labelMedium.tabularMono())
        }
        val spanInt = maxRaw - minRaw
        ExpressiveSlider(
            value = rawValue.coerceIn(minRaw, maxRaw).toFloat(),
            onValueChange = { onChanged(it.roundToInt()) },
            valueRange = minRaw.toFloat()..maxRaw.toFloat(),
            steps = if (spanInt in 2..16) spanInt - 1 else 0,
        )
    }
}
