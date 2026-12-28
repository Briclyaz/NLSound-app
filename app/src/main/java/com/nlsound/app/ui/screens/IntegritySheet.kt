package com.nlsound.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import androidx.compose.foundation.interaction.MutableInteractionSource
import com.nlsound.app.ui.components.AppAdaptiveBottomSheet
import com.nlsound.app.ui.components.expressive.ExpressiveExpandable
import com.nlsound.app.ui.components.expressive.ExpressivePressScale
import com.nlsound.app.ui.components.expressive.expressivePressScale
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.ExpressiveActionButtonGroup
import com.nlsound.app.ui.components.ExpressiveActionItem
import com.nlsound.app.ui.components.ExpressiveButtonStyle
import com.nlsound.app.ui.components.ExpressiveConnectedToggleGroup
import com.nlsound.app.ui.components.ExpressiveLoadingIndicator
import com.nlsound.app.ui.components.ReadableDiffView
import com.nlsound.app.ui.components.StatusPill
import com.nlsound.app.ui.theme.LocalStatusPalette
import com.nlsound.app.ui.theme.tabularMono
import com.nlsound.core.root.IntegrityIssue
import com.nlsound.core.root.IntegrityIssueKind
import com.nlsound.core.root.IntegrityReport
import com.nlsound.core.root.IntegrityStatus
import com.nlsound.core.root.RepairCulpritStrategy

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun IntegrityRepairSheet(
    report: IntegrityReport,
    isRepairing: Boolean,
    onDismiss: () -> Unit,
    onRepair: (RepairCulpritStrategy) -> Unit,
    onRebaseOta: () -> Unit,
    onIgnoreCurrent: () -> Unit,
) {
    val palette = LocalStatusPalette.current
    var selectedStrategy by remember(report) {
        mutableStateOf(
            if (report.forcePriorityOnBoot) RepairCulpritStrategy.KEEP_AND_FORCE_PRIORITY
            else RepairCulpritStrategy.DISABLE_CULPRITS,
        )
    }
    var expandedIssueFp by remember { mutableStateOf<String?>(null) }

    val isOta = report.status == IntegrityStatus.OTA_DETECTED
    val isAml = report.status == IntegrityStatus.AML_MERGED
    val hasCulprits = report.culpritModules.isNotEmpty() || isAml

    val (badgeText, badgeFg, badgeBg) = when (report.status) {
        IntegrityStatus.OTA_DETECTED -> Triple(stringResource(R.string.integrity_badge_ota), palette.info, palette.infoContainer)
        IntegrityStatus.AML_MERGED -> Triple("AML", palette.warn, palette.warnContainer)
        IntegrityStatus.LEGACY_CONFLICT -> Triple(stringResource(R.string.integrity_badge_legacy), palette.warn, palette.warnContainer)
        else -> Triple(stringResource(R.string.integrity_badge_tampered), palette.error, palette.errorContainer)
    }

    AppAdaptiveBottomSheet(
        onDismissRequest = { if (!isRepairing) onDismiss() },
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
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            isOta -> stringResource(R.string.integrity_sheet_title_ota)
                            isAml -> stringResource(R.string.integrity_sheet_title_aml)
                            else -> stringResource(R.string.integrity_sheet_title)
                        },
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = stringResource(
                            R.string.integrity_sheet_counts,
                            report.affectedFileCount,
                            report.affectedPropCount,
                            report.totalActiveIssueCount,
                        ),
                        style = MaterialTheme.typography.bodySmall.tabularMono(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                StatusPill(text = badgeText, color = badgeFg, containerColor = badgeBg, mono = true)
            }

            // Contextual explanation banner (AML or OTA)
            if (isAml || isOta) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = if (isOta) palette.infoContainer else palette.warnContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = if (isOta) AppIcons.Info else AppIcons.Warning,
                            contentDescription = null,
                            tint = if (isOta) palette.info else palette.warn,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(
                                if (isOta) R.string.integrity_ota_explain else R.string.integrity_aml_explain,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            // Identified culprit modules summary
            if (report.culpritModules.isNotEmpty()) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = stringResource(R.string.integrity_culprits_header),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        report.culpritModules.forEach { mod ->
                            Text(
                                text = "• ${mod.name} (${mod.moduleId})",
                                style = MaterialTheme.typography.bodySmall.tabularMono(),
                                color = palette.warn,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }

            // Detailed list of issues (expandable diff for text configs)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                report.activeIssues.forEach { issue ->
                    val expanded = expandedIssueFp == issue.fingerprint
                    IntegrityIssueRow(
                        issue = issue,
                        expanded = expanded,
                        onToggleExpand = {
                            expandedIssueFp = if (expanded) null else issue.fingerprint
                        },
                    )
                }
            }

            // Hybrid strategy picker when a culprit module is identified (non-OTA)
            if (!isOta && hasCulprits) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.integrity_strategy_title),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        ExpressiveConnectedToggleGroup(
                            options = listOf(
                                stringResource(R.string.integrity_strategy_disable),
                                stringResource(R.string.integrity_strategy_force),
                            ),
                            selectedIndex = if (selectedStrategy == RepairCulpritStrategy.DISABLE_CULPRITS) 0 else 1,
                            onSelected = { idx ->
                                selectedStrategy = if (idx == 0) {
                                    RepairCulpritStrategy.DISABLE_CULPRITS
                                } else {
                                    RepairCulpritStrategy.KEEP_AND_FORCE_PRIORITY
                                }
                            },
                            height = 40.dp,
                        )
                        Text(
                            text = stringResource(
                                if (selectedStrategy == RepairCulpritStrategy.DISABLE_CULPRITS) {
                                    R.string.integrity_strategy_disable_desc
                                } else {
                                    R.string.integrity_strategy_force_desc
                                },
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (isRepairing) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    ExpressiveLoadingIndicator(size = 36.dp)
                }
            }

            // Primary & Secondary actions
            ExpressiveActionButtonGroup(
                items = listOf(
                    ExpressiveActionItem(
                        label = stringResource(R.string.integrity_action_ignore),
                        style = ExpressiveButtonStyle.OUTLINED,
                        enabled = !isRepairing && report.activeIssues.isNotEmpty(),
                        onClick = onIgnoreCurrent,
                    ),
                    ExpressiveActionItem(
                        label = stringResource(
                            if (isOta) R.string.integrity_action_rebase_ota else R.string.integrity_action_repair_now,
                        ),
                        style = ExpressiveButtonStyle.FILLED,
                        enabled = !isRepairing,
                        onClick = {
                            if (isOta) onRebaseOta() else onRepair(selectedStrategy)
                        },
                    ),
                ),
                height = 46.dp,
            )
        }
    }
}

@Composable
private fun IntegrityIssueRow(
    issue: IntegrityIssue,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
) {
    val palette = LocalStatusPalette.current
    val kindLabel = when (issue.kind) {
        IntegrityIssueKind.MODULE_DISABLED_EXTERNALLY -> stringResource(R.string.integrity_kind_disabled)
        IntegrityIssueKind.MODULE_REMOVED -> stringResource(R.string.integrity_kind_removed)
        IntegrityIssueKind.MODULE_SKIP_MOUNT -> "skip_mount"
        IntegrityIssueKind.MODULE_FILE_MODIFIED -> stringResource(R.string.integrity_kind_mod_edited)
        IntegrityIssueKind.MODULE_FILE_MISSING -> stringResource(R.string.integrity_kind_mod_missing)
        IntegrityIssueKind.TARGET_FILE_SHADOWED -> stringResource(R.string.integrity_kind_shadowed)
        IntegrityIssueKind.PROP_OVERRIDDEN -> stringResource(R.string.integrity_kind_prop)
        IntegrityIssueKind.EXTERNAL_CONFLICTING_PROP -> stringResource(R.string.integrity_kind_external_conflict)
        IntegrityIssueKind.AML_ACTIVE -> "AML"
        IntegrityIssueKind.OTA_ROM_CHANGED -> "OTA"
        IntegrityIssueKind.LEGACY_MODULE_ACTIVE -> stringResource(R.string.integrity_kind_legacy)
    }
    val hasDiff = issue.unifiedDiff.isNotBlank()
    val haptics = rememberAppHaptics()
    val interactionSource = remember { MutableInteractionSource() }

    Surface(
        onClick = {
            if (hasDiff) {
                haptics.click()
                onToggleExpand()
            }
        },
        interactionSource = interactionSource,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .expressivePressScale(interactionSource, enabled = hasDiff, pressedScale = ExpressivePressScale.CARD),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = issue.pathOrKey,
                    style = MaterialTheme.typography.bodySmall.tabularMono(),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = if (expanded) 3 else 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                StatusPill(
                    text = kindLabel,
                    color = if (issue.kind == IntegrityIssueKind.OTA_ROM_CHANGED) palette.info else palette.error,
                    containerColor = if (issue.kind == IntegrityIssueKind.OTA_ROM_CHANGED) palette.infoContainer else palette.errorContainer,
                    mono = true,
                )
            }
            if (issue.expectedValue.isNotBlank() || issue.actualValue.isNotBlank()) {
                Text(
                    text = "${issue.expectedValue.ifBlank { "—" }} → ${issue.actualValue.ifBlank { "—" }}",
                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (issue.sourceType.startsWith("METAMODULE_UNMOUNTED:")) {
                val metaName = issue.sourceType.removePrefix("METAMODULE_UNMOUNTED:").ifBlank { "metamodule" }
                Text(
                    text = stringResource(R.string.integrity_metamodule_unmounted, metaName),
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.warn,
                    fontWeight = FontWeight.Medium,
                )
            } else if (issue.culpritModuleId.isNotBlank()) {
                val modText = if (issue.culpritModuleName.isNotBlank() && issue.culpritModuleName != issue.culpritModuleId) {
                    "${issue.culpritModuleName} (${issue.culpritModuleId})"
                } else {
                    issue.culpritModuleId
                }
                Text(
                    text = stringResource(R.string.integrity_source_module, modText),
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.warn,
                    fontWeight = FontWeight.Medium,
                )
            }
            if (hasDiff) {
                Text(
                    text = stringResource(
                        if (expanded) R.string.integrity_hide_diff else R.string.integrity_show_diff,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
                ExpressiveExpandable(visible = expanded) {
                    Column {
                        Spacer(Modifier.height(4.dp))
                        ReadableDiffView(unifiedDiff = issue.unifiedDiff, maxLines = 45)
                    }
                }
            }
        }
    }
}
