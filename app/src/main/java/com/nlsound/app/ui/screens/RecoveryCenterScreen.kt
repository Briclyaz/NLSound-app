package com.nlsound.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.AppUiState
import com.nlsound.app.ui.components.AdaptiveContentContainer
import com.nlsound.app.ui.components.AdaptiveKeyValueRow
import com.nlsound.app.ui.components.AppAdaptiveDialog
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.BentoCard
import com.nlsound.app.ui.components.DaxStatTile
import com.nlsound.app.ui.components.ExpressiveActionButtonGroup
import com.nlsound.app.ui.components.ExpressiveActionItem
import com.nlsound.app.ui.components.ExpressiveButtonStyle
import com.nlsound.app.ui.components.ReadableDiffView
import com.nlsound.app.ui.components.SectionHeader
import com.nlsound.app.ui.components.StatusPill
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.components.rememberSystemAnimationsEnabled
import com.nlsound.app.ui.infographics.SafetyShieldIllustration
import com.nlsound.app.ui.state.DaxTuneStateHolder
import com.nlsound.app.ui.theme.LocalStatusPalette
import com.nlsound.app.ui.theme.tabularMono
import com.nlsound.core.audio.AuditTransactionDetail
import com.nlsound.core.audio.TransactionTrigger
import com.nlsound.core.root.IntegrityStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RecoveryCenterScreen(
    uiState: AppUiState,
    dax: DaxTuneStateHolder,
    onUndoTransaction: (AuditTransactionDetail) -> Unit,
    onRestoreToTransaction: (AuditTransactionDetail) -> Unit,
    onReapplyAllTweaks: () -> Unit,
    onClearDolbyOnly: () -> Unit,
    onFullStockRestore: () -> Unit,
    onRebootDevice: () -> Unit,
    onRunIntegrityCheck: () -> Unit,
    onOpenIntegritySheet: () -> Unit,
    onClearIgnoredIntegrity: () -> Unit,
    onSetForcePriorityOnBoot: (Boolean) -> Unit,
    onExportSystemProfile: () -> Unit,
    onImportSystemProfile: () -> Unit,
) {
    val palette = LocalStatusPalette.current
    val haptics = rememberAppHaptics()
    val animationsEnabled = rememberSystemAnimationsEnabled()
    val expert = uiState.expertMode

    var showAllHistory by rememberSaveable { mutableStateOf(false) }
    var expandedTxId by remember { mutableStateOf<Long?>(null) }
    var showTxTechDetailsId by remember { mutableStateOf<Long?>(null) }
    var showReapplyAllDialog by remember { mutableStateOf(false) }
    var showFullStockDialog by remember { mutableStateOf(false) }
    var showClearDolbyDialog by remember { mutableStateOf(false) }
    var showRebootDialog by remember { mutableStateOf(false) }
    var confirmUndoTx by remember { mutableStateOf<AuditTransactionDetail?>(null) }
    var confirmRestoreTx by remember { mutableStateOf<AuditTransactionDetail?>(null) }

    val dateFormatter = remember { SimpleDateFormat("dd.MM.yyyy · HH:mm", Locale.getDefault()) }

    if (showReapplyAllDialog) {
        AppAdaptiveDialog(
            title = stringResource(R.string.recovery_reapply_all_title),
            text = stringResource(R.string.recovery_reapply_all_confirm, uiState.activeConfig.activeCount),
            confirmLabel = stringResource(R.string.recovery_reapply_all_action),
            onConfirm = {
                haptics.click()
                showReapplyAllDialog = false
                onReapplyAllTweaks()
            },
            dismissLabel = stringResource(R.string.action_cancel),
            onDismiss = { showReapplyAllDialog = false },
            icon = AppIcons.Refresh,
        )
    }

    if (showFullStockDialog) {
        AppAdaptiveDialog(
            title = stringResource(R.string.recovery_full_stock_title),
            text = stringResource(R.string.recovery_full_stock_confirm),
            confirmLabel = stringResource(R.string.recovery_full_stock_action),
            onConfirm = {
                haptics.reset()
                showFullStockDialog = false
                onFullStockRestore()
            },
            dismissLabel = stringResource(R.string.action_cancel),
            onDismiss = { showFullStockDialog = false },
            icon = AppIcons.Warning,
            isDestructive = true,
        )
    }

    if (showClearDolbyDialog) {
        AppAdaptiveDialog(
            title = stringResource(R.string.recovery_clear_dolby_title),
            text = stringResource(R.string.recovery_clear_dolby_confirm),
            confirmLabel = stringResource(R.string.recovery_clear_dolby_action),
            onConfirm = {
                haptics.reset()
                showClearDolbyDialog = false
                onClearDolbyOnly()
            },
            dismissLabel = stringResource(R.string.action_cancel),
            onDismiss = { showClearDolbyDialog = false },
            icon = AppIcons.Restore,
            isDestructive = true,
        )
    }

    if (showRebootDialog) {
        AppAdaptiveDialog(
            title = stringResource(R.string.recovery_reboot_title),
            text = stringResource(R.string.recovery_reboot_confirm),
            confirmLabel = stringResource(R.string.recovery_reboot_action),
            onConfirm = {
                haptics.reset()
                showRebootDialog = false
                onRebootDevice()
            },
            dismissLabel = stringResource(R.string.action_cancel),
            onDismiss = { showRebootDialog = false },
            isDestructive = true,
        )
    }

    confirmUndoTx?.let { tx ->
        AppAdaptiveDialog(
            title = stringResource(R.string.recovery_undo_tx_title),
            text = stringResource(R.string.recovery_undo_tx_confirm, tx.summary),
            confirmLabel = stringResource(R.string.recovery_undo_tx_action),
            onConfirm = {
                haptics.reset()
                confirmUndoTx = null
                onUndoTransaction(tx)
            },
            dismissLabel = stringResource(R.string.action_cancel),
            onDismiss = { confirmUndoTx = null },
        )
    }

    confirmRestoreTx?.let { tx ->
        AppAdaptiveDialog(
            title = stringResource(R.string.recovery_restore_tx_title),
            text = stringResource(R.string.recovery_restore_tx_confirm, tx.summary),
            confirmLabel = stringResource(R.string.recovery_restore_tx_action),
            onConfirm = {
                haptics.click()
                confirmRestoreTx = null
                onRestoreToTransaction(tx)
            },
            dismissLabel = stringResource(R.string.action_cancel),
            onDismiss = { confirmRestoreTx = null },
        )
    }

    val backup = uiState.publicBackupStatus
    val integrity = uiState.integrityReport
    val goldenReady = dax.env?.goldenBackupExists == true || backup.dolbyGoldenExists
    val isProtected = backup.stockFileCount > 0 && !integrity.hasAlert
    val isWarningState = integrity.status == IntegrityStatus.OTA_DETECTED ||
        integrity.status == IntegrityStatus.AML_MERGED ||
        integrity.status == IntegrityStatus.LEGACY_CONFLICT
    val isErrorState = integrity.hasAlert && !isWarningState

    val heroContainerColor = when {
        isErrorState -> palette.errorContainer
        isWarningState -> palette.warnContainer
        isProtected -> palette.okContainer
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }

    val visibleHistory = remember(uiState.history, showAllHistory) {
        if (showAllHistory) uiState.history else uiState.history.take(5)
    }

    AdaptiveContentContainer {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 1. Visual Safety Center Hero Card
            item(key = "safety_hero") {
                BentoCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = heroContainerColor,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SafetyShieldIllustration(
                            isProtected = isProtected,
                            hasAlert = isErrorState,
                            isWarning = isWarningState,
                            modifier = Modifier.size(80.dp),
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = when {
                                    isErrorState -> stringResource(R.string.recovery_hero_title_alert)
                                    isWarningState -> stringResource(R.string.recovery_hero_title_warn)
                                    isProtected -> stringResource(R.string.recovery_hero_title_protected)
                                    else -> stringResource(R.string.recovery_hero_title_ready)
                                },
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.ExtraBold,
                            )
                            Text(
                                text = when {
                                    integrity.hasAlert -> stringResource(R.string.recovery_hero_desc_alert)
                                    isProtected -> stringResource(R.string.recovery_hero_desc_protected)
                                    else -> stringResource(R.string.recovery_hero_desc_ready)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    // Visual state tiles: Stock Originals, Dolby Backup (only when present), Restore Points
                    val showDolbyRecovery = dax.isDolbyPresentOnDevice ||
                        uiState.diagnostics.audioFlinger.hasDolbyEffect ||
                        goldenReady ||
                        dax.env?.dolbyOverlayInstalled == true
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DaxStatTile(
                            value = if (backup.stockFileCount > 0) backup.stockFileCount.toString() else "—",
                            label = stringResource(R.string.recovery_stat_originals),
                            valueColor = if (backup.stockFileCount > 0) palette.ok else MaterialTheme.colorScheme.onSurfaceVariant,
                            valueStyle = MaterialTheme.typography.titleMedium,
                            valueWeight = FontWeight.ExtraBold,
                            shape = MaterialTheme.shapes.large,
                            verticalPadding = 10.dp,
                            modifier = Modifier.weight(1f),
                        )
                        if (showDolbyRecovery) {
                            DaxStatTile(
                                value = stringResource(if (goldenReady) R.string.recovery_stat_saved else R.string.recovery_stat_none),
                                label = "Dolby",
                                valueColor = if (goldenReady) palette.ok else MaterialTheme.colorScheme.onSurfaceVariant,
                                valueStyle = MaterialTheme.typography.titleMedium,
                                valueWeight = FontWeight.ExtraBold,
                                shape = MaterialTheme.shapes.large,
                                verticalPadding = 10.dp,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        DaxStatTile(
                            value = uiState.history.size.toString(),
                            label = stringResource(R.string.recovery_stat_points),
                            valueColor = MaterialTheme.colorScheme.primary,
                            valueStyle = MaterialTheme.typography.titleMedium,
                            valueWeight = FontWeight.ExtraBold,
                            shape = MaterialTheme.shapes.large,
                            verticalPadding = 10.dp,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    Spacer(Modifier.height(14.dp))

                    ExpressiveActionButtonGroup(
                        items = buildList {
                            add(
                                ExpressiveActionItem(
                                    label = stringResource(R.string.integrity_action_check_now),
                                    style = ExpressiveButtonStyle.TONAL,
                                    enabled = !uiState.isCheckingIntegrity,
                                    onClick = onRunIntegrityCheck,
                                ),
                            )
                            if (integrity.hasAlert) {
                                add(
                                    ExpressiveActionItem(
                                        label = stringResource(R.string.integrity_action_repair_short),
                                        style = ExpressiveButtonStyle.FILLED,
                                        enabled = !uiState.isRepairingIntegrity,
                                        onClick = onOpenIntegritySheet,
                                    ),
                                )
                            }
                        },
                        height = 44.dp,
                    )
                }
            }

            // Expert Mode only: technical backup path & integrity guard details
            if (expert) {
                item(key = "expert_backup_meta") {
                    BentoCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.recovery_expert_details_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            StatusPill(
                                text = "SHA-256",
                                color = palette.ok,
                                containerColor = palette.okContainer,
                                mono = true,
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            AdaptiveKeyValueRow(
                                label = stringResource(R.string.recovery_backup_path),
                                value = backup.displayRootPath,
                                monoValue = true,
                            )
                            AdaptiveKeyValueRow(
                                label = stringResource(R.string.recovery_snapshots_count),
                                value = backup.snapshotCount.toString(),
                                monoValue = true,
                            )
                            AdaptiveKeyValueRow(
                                label = stringResource(R.string.integrity_active_issues_label),
                                value = integrity.totalActiveIssueCount.toString(),
                                monoValue = true,
                                valueColor = if (integrity.hasAlert) palette.error else palette.ok,
                            )
                            AdaptiveKeyValueRow(
                                label = stringResource(R.string.integrity_ignored_count_label),
                                value = integrity.ignoredEntries.size.toString(),
                                monoValue = true,
                            )
                        }
                        if (integrity.ignoredEntries.isNotEmpty() || integrity.forcePriorityOnBoot) {
                            Spacer(Modifier.height(10.dp))
                            ExpressiveActionButtonGroup(
                                items = buildList {
                                    if (integrity.ignoredEntries.isNotEmpty()) {
                                        add(
                                            ExpressiveActionItem(
                                                label = stringResource(R.string.integrity_action_clear_ignores),
                                                style = ExpressiveButtonStyle.OUTLINED,
                                                onClick = onClearIgnoredIntegrity,
                                            ),
                                        )
                                    }
                                    if (integrity.forcePriorityOnBoot) {
                                        add(
                                            ExpressiveActionItem(
                                                label = stringResource(R.string.integrity_action_disable_force_priority),
                                                style = ExpressiveButtonStyle.OUTLINED,
                                                onClick = { onSetForcePriorityOnBoot(false) },
                                            ),
                                        )
                                    }
                                },
                                height = 40.dp,
                            )
                        }
                    }
                }
            }

            // System Profile JSON Backup / Portability
            item(key = "profile_io") {
                BentoCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.settings_profiles_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.settings_profiles_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    ExpressiveActionButtonGroup(
                        items = listOf(
                            ExpressiveActionItem(
                                label = stringResource(R.string.action_export),
                                style = ExpressiveButtonStyle.TONAL,
                                onClick = onExportSystemProfile,
                            ),
                            ExpressiveActionItem(
                                label = stringResource(R.string.action_import),
                                style = ExpressiveButtonStyle.OUTLINED,
                                onClick = onImportSystemProfile,
                            ),
                        ),
                        height = 42.dp,
                    )
                }
            }

            // 2. Visual Restore Points Timeline
            item(key = "timeline_header") {
                SectionHeader(
                    title = stringResource(R.string.recovery_timeline_title),
                    subtitle = stringResource(R.string.recovery_timeline_subtitle),
                )
            }

            if (uiState.history.isEmpty()) {
                item(key = "timeline_empty") {
                    BentoCard(
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(R.string.recovery_history_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                itemsIndexed(
                    items = visibleHistory,
                    key = { _, tx -> "tx_${tx.id}" },
                ) { idx, tx ->
                    val isFirst = idx == 0
                    val isLast = idx == visibleHistory.lastIndex
                    val expanded = expandedTxId == tx.id
                    val showTech = expert || showTxTechDetailsId == tx.id
                    val triggerLabel = when (tx.trigger) {
                        TransactionTrigger.MANUAL -> stringResource(R.string.tx_trigger_manual)
                        TransactionTrigger.PRESET -> stringResource(R.string.tx_trigger_preset)
                        TransactionTrigger.PROFILE_IMPORT -> stringResource(R.string.tx_trigger_import)
                        TransactionTrigger.ROLLBACK -> stringResource(R.string.tx_trigger_rollback)
                        TransactionTrigger.FULL_STOCK_RESTORE -> stringResource(R.string.tx_trigger_stock)
                        TransactionTrigger.USB_MIC_TILE -> stringResource(R.string.tx_trigger_usb_tile)
                        TransactionTrigger.DOLBY_COMMIT -> stringResource(R.string.tx_trigger_dolby)
                        TransactionTrigger.INTEGRITY_REPAIR -> stringResource(R.string.tx_trigger_integrity_repair)
                        TransactionTrigger.OTA_REBASE -> stringResource(R.string.tx_trigger_ota_rebase)
                        TransactionTrigger.CLEAN_REAPPLY -> stringResource(R.string.tx_trigger_clean_reapply)
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                            .animateItem(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        // Visual timeline rail (dot + vertical connector)
                        Column(
                            modifier = Modifier
                                .width(20.dp)
                                .fillMaxHeight(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(2.dp)
                                    .height(16.dp)
                                    .background(
                                        if (isFirst) Color.Transparent
                                        else MaterialTheme.colorScheme.outlineVariant,
                                    ),
                            )
                            Box(
                                modifier = Modifier
                                    .size(if (isFirst) 14.dp else 10.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isFirst) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.secondary,
                                    ),
                            )
                            Box(
                                modifier = Modifier
                                    .width(2.dp)
                                    .weight(1f)
                                    .background(
                                        if (isLast) Color.Transparent
                                        else MaterialTheme.colorScheme.outlineVariant,
                                    ),
                            )
                        }

                        // Timeline milestone card
                        BentoCard(
                            modifier = Modifier
                                .weight(1f)
                                .padding(bottom = 2.dp),
                            containerColor = if (isFirst) {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            },
                            onClick = {
                                haptics.click()
                                expandedTxId = if (expanded) null else tx.id
                            },
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                StatusPill(
                                    text = triggerLabel,
                                    color = if (isFirst) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                                    containerColor = if (isFirst) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer,
                                )
                                Text(
                                    text = dateFormatter.format(Date(tx.timestampMillis)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            Spacer(Modifier.height(8.dp))

                            val txChevronRotation by animateFloatAsState(
                                targetValue = if (expanded) 180f else 0f,
                                animationSpec = if (animationsEnabled) MaterialTheme.motionScheme.fastSpatialSpec<Float>() else snap<Float>(),
                                label = "txChevron",
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = tx.summary.ifBlank { "#${tx.id}" },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(
                                    imageVector = AppIcons.ChevronDown,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .rotate(txChevronRotation),
                                )
                            }

                            AnimatedVisibility(
                                visible = expanded,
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
                                Column {
                                    Spacer(Modifier.height(10.dp))
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                    Spacer(Modifier.height(10.dp))

                                    if (!expert) {
                                        TextButton(
                                            onClick = {
                                                haptics.click()
                                                showTxTechDetailsId = if (showTxTechDetailsId == tx.id) null else tx.id
                                            },
                                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                                        ) {
                                            Text(
                                                text = stringResource(
                                                    if (showTech) R.string.recovery_hide_tech_details else R.string.recovery_show_tech_details,
                                                ),
                                                style = MaterialTheme.typography.labelMedium,
                                            )
                                        }
                                    }

                                    if (showTech) {
                                        Spacer(Modifier.height(4.dp))
                                        tx.fileChanges.forEach { fc ->
                                            Text(
                                                text = "${fc.action}: ${fc.originalPath}",
                                                style = MaterialTheme.typography.labelSmall.tabularMono(),
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            if (fc.unifiedDiff.isNotBlank()) {
                                                Spacer(Modifier.height(4.dp))
                                                ReadableDiffView(unifiedDiff = fc.unifiedDiff, maxLines = 32)
                                            }
                                            Spacer(Modifier.height(6.dp))
                                        }
                                        if (tx.propChanges.isNotEmpty()) {
                                            tx.propChanges.forEach { p ->
                                                Text(
                                                    text = "prop ${p.key}: ${p.beforeValue ?: "∅"} → ${p.afterValue ?: "∅"}",
                                                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            Spacer(Modifier.height(6.dp))
                                        }
                                        if (tx.alsaChanges.isNotEmpty()) {
                                            tx.alsaChanges.forEach { a ->
                                                Text(
                                                    text = "alsa ${a.control}: ${a.beforeValue ?: "∅"} → ${a.afterValue ?: "∅"}",
                                                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            Spacer(Modifier.height(6.dp))
                                        }
                                    }

                                    Spacer(Modifier.height(6.dp))
                                    ExpressiveActionButtonGroup(
                                        items = listOf(
                                            ExpressiveActionItem(
                                                label = stringResource(R.string.recovery_undo_tx_action),
                                                style = ExpressiveButtonStyle.OUTLINED,
                                                enabled = !uiState.isApplying,
                                                onClick = { confirmUndoTx = tx },
                                            ),
                                            ExpressiveActionItem(
                                                label = stringResource(R.string.recovery_restore_tx_action),
                                                style = ExpressiveButtonStyle.TONAL,
                                                enabled = !uiState.isApplying,
                                                onClick = { confirmRestoreTx = tx },
                                            ),
                                        ),
                                        height = 40.dp,
                                    )
                                }
                            }
                        }
                    }
                }

                if (uiState.history.size > 5) {
                    item(key = "timeline_show_all") {
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            TextButton(
                                onClick = {
                                    haptics.click()
                                    showAllHistory = !showAllHistory
                                },
                            ) {
                                Text(
                                    text = if (showAllHistory) {
                                        stringResource(R.string.recovery_timeline_show_less)
                                    } else {
                                        stringResource(R.string.recovery_timeline_show_all, uiState.history.size)
                                    },
                                )
                            }
                        }
                    }
                }
            }

            // 3. Calm Reset & Maintenance Controls
            item(key = "reset_controls") {
                BentoCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Text(
                        text = stringResource(R.string.recovery_reset_section_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.recovery_reset_section_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(14.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ExpressiveActionButtonGroup(
                            items = listOf(
                                ExpressiveActionItem(
                                    label = stringResource(R.string.recovery_reapply_all_action),
                                    style = ExpressiveButtonStyle.TONAL,
                                    enabled = !uiState.isApplying && !uiState.activeConfig.isAllStock,
                                    onClick = { showReapplyAllDialog = true },
                                ),
                            ),
                            height = 44.dp,
                        )
                        val showClearDolbyBtn = dax.isDolbyPresentOnDevice ||
                            uiState.diagnostics.audioFlinger.hasDolbyEffect ||
                            dax.env?.dolbyOverlayInstalled == true
                        ExpressiveActionButtonGroup(
                            items = buildList {
                                if (showClearDolbyBtn) {
                                    add(
                                        ExpressiveActionItem(
                                            label = stringResource(R.string.recovery_clear_dolby_action),
                                            style = ExpressiveButtonStyle.OUTLINED,
                                            enabled = !uiState.isApplying && dax.isDolbyDetected,
                                            onClick = { showClearDolbyDialog = true },
                                        ),
                                    )
                                }
                                add(
                                    ExpressiveActionItem(
                                        label = stringResource(R.string.recovery_reboot_action),
                                        style = ExpressiveButtonStyle.OUTLINED,
                                        onClick = { showRebootDialog = true },
                                    ),
                                )
                            },
                            height = 42.dp,
                        )
                        ExpressiveActionButtonGroup(
                            items = listOf(
                                ExpressiveActionItem(
                                    label = stringResource(R.string.recovery_full_stock_action),
                                    style = ExpressiveButtonStyle.OUTLINED_ERROR,
                                    isDestructive = true,
                                    enabled = !uiState.isApplying,
                                    onClick = { showFullStockDialog = true },
                                ),
                            ),
                            height = 44.dp,
                        )
                    }
                }
            }
        }
    }
}
