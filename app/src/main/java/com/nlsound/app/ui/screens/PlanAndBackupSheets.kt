package com.nlsound.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.PendingBackupConfirmation
import com.nlsound.app.ui.components.AppAdaptiveBottomSheet
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.ExpressiveActionButtonGroup
import com.nlsound.app.ui.components.ExpressiveActionItem
import com.nlsound.app.ui.components.ExpressiveButtonStyle
import com.nlsound.app.ui.components.ExpressiveSwitch
import com.nlsound.app.ui.components.ExpressiveWavyLinearProgress
import com.nlsound.app.ui.components.ReadableDiffView
import com.nlsound.app.ui.components.StatusPill
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.components.rememberSystemAnimationsEnabled
import com.nlsound.app.ui.infographics.BackupVaultIllustration
import com.nlsound.app.ui.theme.LocalStatusPalette
import com.nlsound.app.ui.theme.tabularMono
import com.nlsound.core.audio.PatchPlan
import com.nlsound.core.root.PublicBackupManager

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PlanReviewSheet(
    plan: PatchPlan,
    isApplying: Boolean,
    onDismiss: () -> Unit,
    onDiscard: () -> Unit,
    onConfirmApply: (hotRestartAudio: Boolean) -> Unit,
    expertMode: Boolean = false,
) {
    val palette = LocalStatusPalette.current
    val haptics = rememberAppHaptics()
    var hotRestartAudio by remember(plan) { mutableStateOf(!plan.requiresReboot) }
    var showTechDetails by remember(expertMode) { mutableStateOf(expertMode) }
    var expandedFilePath by remember { mutableStateOf<String?>(null) }

    val totalTouchPoints = plan.fileChanges.size + plan.propChanges.size + plan.alsaChanges.size + plan.sysfsChanges.size + plan.packageChanges.size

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
            // Friendly expressive header with Vault illustration
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BackupVaultIllustration(
                    isBusy = isApplying,
                    modifier = Modifier.size(62.dp),
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = stringResource(R.string.plan_review_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Text(
                        text = stringResource(R.string.plan_review_friendly_summary, totalTouchPoints),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (plan.requiresReboot) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = palette.warnContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = AppIcons.Info,
                            contentDescription = null,
                            tint = palette.warn,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(R.string.plan_reboot_friendly_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            if (plan.warnings.isNotEmpty()) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = palette.warnContainer,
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

            val animationsEnabled = rememberSystemAnimationsEnabled()
            val techChevronRotation by animateFloatAsState(
                targetValue = if (showTechDetails) 180f else 0f,
                animationSpec = if (animationsEnabled) MaterialTheme.motionScheme.fastSpatialSpec<Float>() else snap<Float>(),
                label = "planTechChevron",
            )
            // Collapsible technical details toggle (expanded automatically in Expert Mode)
            Surface(
                onClick = {
                    haptics.click()
                    showTechDetails = !showTechDetails
                },
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(
                            R.string.plan_review_summary,
                            plan.fileChanges.size,
                            plan.propChanges.size,
                            plan.alsaChanges.size + plan.sysfsChanges.size,
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Icon(
                        imageVector = AppIcons.ChevronDown,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(20.dp)
                            .rotate(techChevronRotation),
                    )
                }
            }

            AnimatedVisibility(
                visible = showTechDetails,
                enter = if (animationsEnabled) {
                    expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeIn(MaterialTheme.motionScheme.fastEffectsSpec())
                } else {
                    fadeIn(snap())
                },
                exit = if (animationsEnabled) {
                    shrinkVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeOut(MaterialTheme.motionScheme.fastEffectsSpec())
                } else {
                    fadeOut(snap())
                },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    plan.fileChanges.forEach { fc ->
                        val expanded = expandedFilePath == fc.originalPath
                        Surface(
                            onClick = { expandedFilePath = if (expanded) null else fc.originalPath },
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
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
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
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
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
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
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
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
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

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
                        label = stringResource(R.string.action_apply),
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BackupConfirmSheet(
    pending: PendingBackupConfirmation,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val palette = LocalStatusPalette.current
    val haptics = rememberAppHaptics()
    var showFileList by remember { mutableStateOf(false) }

    val files = remember(pending.plan, pending.unbackedFilePaths) {
        pending.unbackedFilePaths.ifEmpty {
            pending.plan.fileChanges
                .filter { it.action != "REMOVED_OVERLAY" }
                .map { it.originalPath }
                .distinct()
        }
    }

    AppAdaptiveBottomSheet(
        onDismissRequest = { if (!pending.isApplying) onDismiss() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 22.dp)
                .padding(bottom = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Centered expressive Backup Vault illustration
            BackupVaultIllustration(
                isBusy = pending.isApplying,
                modifier = Modifier.size(92.dp),
            )

            Text(
                text = stringResource(R.string.backup_confirm_friendly_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
            )

            Text(
                text = stringResource(R.string.backup_confirm_friendly_body, files.size),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            val backupAnimationsEnabled = rememberSystemAnimationsEnabled()
            val fileListChevronRotation by animateFloatAsState(
                targetValue = if (showFileList) 180f else 0f,
                animationSpec = if (backupAnimationsEnabled) MaterialTheme.motionScheme.fastSpatialSpec<Float>() else snap<Float>(),
                label = "backupFileListChevron",
            )
            // Expandable file list (hidden by default so ordinary users don't see raw system paths)
            Surface(
                onClick = {
                    haptics.click()
                    showFileList = !showFileList
                },
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.backup_confirm_files_toggle, files.size),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Icon(
                            imageVector = AppIcons.ChevronDown,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(18.dp)
                                .rotate(fileListChevronRotation),
                        )
                    }
                    AnimatedVisibility(
                        visible = showFileList,
                        enter = if (backupAnimationsEnabled) {
                            expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeIn(MaterialTheme.motionScheme.fastEffectsSpec())
                        } else {
                            fadeIn(snap())
                        },
                        exit = if (backupAnimationsEnabled) {
                            shrinkVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeOut(MaterialTheme.motionScheme.fastEffectsSpec())
                        } else {
                            fadeOut(snap())
                        },
                    ) {
                        Column(
                            modifier = Modifier.padding(top = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = PublicBackupManager.DISPLAY_ROOT_PATH,
                                style = MaterialTheme.typography.labelSmall.tabularMono(),
                                color = MaterialTheme.colorScheme.primary,
                            )
                            files.take(6).forEach { path ->
                                Text(
                                    text = "• $path",
                                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                }
            }

            if (pending.isApplying) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val progress = if (pending.progressTotal > 0) {
                        (pending.progressDone.toFloat() / pending.progressTotal.toFloat()).coerceIn(0f, 1f)
                    } else 0f
                    ExpressiveWavyLinearProgress(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = stringResource(R.string.backup_confirm_progress_friendly, pending.progressDone, pending.progressTotal),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            if (!pending.errorText.isNullOrBlank()) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = palette.errorContainer,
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
