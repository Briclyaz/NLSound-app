package com.nlsound.app.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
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
import com.nlsound.app.ui.PendingBackupConfirmation
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.ExpressiveActionButtonGroup
import com.nlsound.app.ui.components.ExpressiveActionItem
import com.nlsound.app.ui.components.ExpressiveButtonStyle
import com.nlsound.app.ui.components.ExpressiveShapeBadge
import com.nlsound.app.ui.components.ExpressiveShapeKind
import com.nlsound.app.ui.components.ExpressiveSwitch
import com.nlsound.app.ui.components.ExpressiveWavyLinearProgress
import com.nlsound.app.ui.components.ReadableDiffView
import com.nlsound.app.ui.components.StatusPill
import com.nlsound.app.ui.theme.LocalStatusPalette
import com.nlsound.app.ui.theme.tabularMono
import com.nlsound.core.audio.PatchPlan
import com.nlsound.core.root.PublicBackupManager

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PlanReviewSheet(
    plan: PatchPlan,
    isApplying: Boolean,
    isDemoMode: Boolean,
    onDismiss: () -> Unit,
    onDiscard: () -> Unit,
    onConfirmApply: (hotRestartAudio: Boolean) -> Unit,
) {
    val palette = LocalStatusPalette.current
    val sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))
    var hotRestartAudio by remember(plan) { mutableStateOf(!plan.requiresReboot) }
    var expandedFilePath by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.plan_review_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = stringResource(
                            R.string.plan_review_summary,
                            plan.fileChanges.size,
                            plan.propChanges.size,
                            plan.alsaChanges.size + plan.sysfsChanges.size,
                        ),
                        style = MaterialTheme.typography.bodySmall.tabularMono(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (plan.requiresReboot) {
                    StatusPill(
                        text = stringResource(R.string.plan_reboot_needed),
                        color = palette.warn,
                        containerColor = palette.warnContainer,
                    )
                }
            }

            if (plan.warnings.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = palette.warnContainer.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, palette.warn.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        plan.warnings.forEach { w ->
                            Text(
                                text = "• $w",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.warn,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                plan.fileChanges.forEach { fc ->
                    val expanded = expandedFilePath == fc.originalPath
                    Surface(
                        onClick = { expandedFilePath = if (expanded) null else fc.originalPath },
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                            }
                        }
                    }
                }

                if (plan.propChanges.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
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

                if (plan.alsaChanges.isNotEmpty() || plan.sysfsChanges.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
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

                if (plan.packageChanges.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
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

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.plan_hot_restart_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(R.string.plan_hot_restart_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(10.dp))
                ExpressiveSwitch(
                    checked = hotRestartAudio,
                    onCheckedChange = { hotRestartAudio = it },
                )
            }

            ExpressiveActionButtonGroup(
                items = listOf(
                    ExpressiveActionItem(
                        label = stringResource(R.string.action_discard),
                        style = ExpressiveButtonStyle.OUTLINED,
                        enabled = !isApplying,
                        onClick = onDiscard,
                    ),
                    ExpressiveActionItem(
                        label = if (isDemoMode) stringResource(R.string.badge_demo) else stringResource(R.string.action_apply),
                        style = ExpressiveButtonStyle.FILLED,
                        enabled = !isApplying,
                        onClick = { onConfirmApply(hotRestartAudio) },
                    ),
                ),
                height = 48.dp,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BackupConfirmSheet(
    pending: PendingBackupConfirmation,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val palette = LocalStatusPalette.current
    val sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))
    val files = remember(pending.plan) {
        pending.plan.fileChanges.filter { it.action != "REMOVED_OVERLAY" }.map { it.originalPath }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!pending.isApplying) onDismiss() },
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ExpressiveShapeBadge(
                    icon = AppIcons.Shield,
                    kind = ExpressiveShapeKind.FLOWER,
                    containerColor = palette.okContainer,
                    contentColor = palette.ok,
                    size = 42.dp,
                    iconSize = 20.dp,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.backup_confirm_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = PublicBackupManager.DISPLAY_ROOT_PATH,
                        style = MaterialTheme.typography.labelSmall.tabularMono(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Text(
                text = stringResource(R.string.backup_confirm_body, files.size),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    files.take(6).forEach { path ->
                        Text(
                            text = "• $path",
                            style = MaterialTheme.typography.labelSmall.tabularMono(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (files.size > 6) {
                        Text(
                            text = "+${files.size - 6}",
                            style = MaterialTheme.typography.labelSmall.tabularMono(),
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }

            if (pending.isApplying) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val progress = if (pending.progressTotal > 0) {
                        (pending.progressDone.toFloat() / pending.progressTotal.toFloat()).coerceIn(0f, 1f)
                    } else 0f
                    ExpressiveWavyLinearProgress(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = "${pending.progressDone}/${pending.progressTotal} · ${pending.currentFile}",
                        style = MaterialTheme.typography.labelSmall.tabularMono(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (!pending.errorText.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = palette.errorContainer.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = pending.errorText,
                        style = MaterialTheme.typography.bodySmall.tabularMono(),
                        color = palette.error,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }

            Spacer(Modifier.height(2.dp))
            ExpressiveActionButtonGroup(
                items = listOf(
                    ExpressiveActionItem(
                        label = stringResource(R.string.action_cancel),
                        style = ExpressiveButtonStyle.OUTLINED,
                        enabled = !pending.isApplying,
                        onClick = onDismiss,
                    ),
                    ExpressiveActionItem(
                        label = stringResource(R.string.backup_confirm_action),
                        style = ExpressiveButtonStyle.FILLED,
                        enabled = !pending.isApplying,
                        onClick = onConfirm,
                    ),
                ),
                height = 48.dp,
            )
        }
    }
}
