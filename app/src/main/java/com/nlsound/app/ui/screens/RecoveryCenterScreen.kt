package com.nlsound.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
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
import com.nlsound.app.ui.components.ExpressiveActionButtonGroup
import com.nlsound.app.ui.components.ExpressiveActionItem
import com.nlsound.app.ui.components.ExpressiveButtonStyle
import com.nlsound.app.ui.components.ExpressiveSegmentedColumn
import com.nlsound.app.ui.components.ExpressiveSegmentedItem
import com.nlsound.app.ui.components.ExpressiveShapeBadge
import com.nlsound.app.ui.components.ExpressiveShapeKind
import com.nlsound.app.ui.components.ReadableDiffView
import com.nlsound.app.ui.components.RememberScreenFirstOpenEffect
import com.nlsound.app.ui.components.SectionHeader
import com.nlsound.app.ui.components.SegmentedPosition
import com.nlsound.app.ui.components.StatusPill
import com.nlsound.app.ui.components.expressiveEntrance
import com.nlsound.app.ui.components.rememberAppHaptics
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
) {
    val palette = LocalStatusPalette.current
    val haptics = rememberAppHaptics()
    val screenKey = "recovery"

    RememberScreenFirstOpenEffect(screenKey)

    var historyExpanded by rememberSaveable { mutableStateOf(false) }
    var expandedTxId by remember { mutableStateOf<Long?>(null) }
    var showReapplyAllDialog by remember { mutableStateOf(false) }
    var showFullStockDialog by remember { mutableStateOf(false) }
    var showClearDolbyDialog by remember { mutableStateOf(false) }
    var showRebootDialog by remember { mutableStateOf(false) }
    var confirmUndoTx by remember { mutableStateOf<AuditTransactionDetail?>(null) }
    var confirmRestoreTx by remember { mutableStateOf<AuditTransactionDetail?>(null) }

    val dateFormatter = remember { SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()) }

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

    AdaptiveContentContainer {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // SHA-256 Backups & Dolby Golden Stock Segmented Group
            item(key = "backups") {
                val backup = uiState.publicBackupStatus
                val goldenReady = dax.env?.goldenBackupExists == true || backup.dolbyGoldenExists
                BentoCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .expressiveEntrance(0, screenKey),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            ExpressiveShapeBadge(
                                icon = AppIcons.Archive,
                                kind = ExpressiveShapeKind.FLOWER,
                                containerColor = palette.okContainer,
                                contentColor = palette.ok,
                                size = 42.dp,
                                iconSize = 20.dp,
                            )
                            Text(
                                text = stringResource(R.string.recovery_backups_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        StatusPill(
                            text = "SHA-256",
                            color = palette.ok,
                            containerColor = palette.okContainer,
                            mono = true,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        AdaptiveKeyValueRow(
                            label = stringResource(R.string.recovery_backup_path),
                            value = backup.displayRootPath,
                            monoValue = true,
                        )
                        AdaptiveKeyValueRow(
                            label = stringResource(R.string.recovery_stock_files),
                            value = backup.stockFileCount.toString(),
                            monoValue = true,
                        )
                        AdaptiveKeyValueRow(
                            label = stringResource(R.string.recovery_snapshots_count),
                            value = backup.snapshotCount.toString(),
                            monoValue = true,
                        )
                        AdaptiveKeyValueRow(
                            label = stringResource(R.string.recovery_dolby_golden),
                            value = stringResource(if (goldenReady) R.string.state_on else R.string.state_off),
                            valueColor = if (goldenReady) palette.ok else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Integrity Guard Status & Ignored Exceptions Card
            item(key = "integrity") {
                val integrity = uiState.integrityReport
                val (intLabel, intFg, intBg) = when (integrity.status) {
                    IntegrityStatus.HEALTHY -> Triple(stringResource(R.string.integrity_status_ok), palette.ok, palette.okContainer)
                    IntegrityStatus.IDLE -> Triple(stringResource(R.string.integrity_status_idle), MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.surfaceContainerHighest)
                    IntegrityStatus.PENDING_REBOOT -> Triple(stringResource(R.string.integrity_status_pending_reboot), palette.info, palette.infoContainer)
                    IntegrityStatus.OTA_DETECTED -> Triple(stringResource(R.string.integrity_badge_ota), palette.info, palette.infoContainer)
                    IntegrityStatus.AML_MERGED -> Triple("AML", palette.warn, palette.warnContainer)
                    IntegrityStatus.LEGACY_CONFLICT -> Triple(stringResource(R.string.integrity_badge_legacy), palette.warn, palette.warnContainer)
                    IntegrityStatus.WATCHDOG_DISABLED -> Triple("Watchdog", palette.error, palette.errorContainer)
                    IntegrityStatus.TAMPERED -> Triple(stringResource(R.string.integrity_badge_tampered), palette.error, palette.errorContainer)
                }
                BentoCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .expressiveEntrance(1, screenKey),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            ExpressiveShapeBadge(
                                icon = AppIcons.Shield,
                                kind = ExpressiveShapeKind.COOKIE_7,
                                containerColor = intBg,
                                contentColor = intFg,
                                size = 38.dp,
                                iconSize = 18.dp,
                            )
                            Text(
                                text = stringResource(R.string.integrity_card_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        StatusPill(text = intLabel, color = intFg, containerColor = intBg, mono = true)
                    }
                    Spacer(Modifier.height(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                        AdaptiveKeyValueRow(
                            label = stringResource(R.string.integrity_force_priority_label),
                            value = stringResource(if (integrity.forcePriorityOnBoot) R.string.state_on else R.string.state_off),
                            valueColor = if (integrity.forcePriorityOnBoot) palette.warn else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    ExpressiveActionButtonGroup(
                        items = buildList {
                            add(
                                ExpressiveActionItem(
                                    label = stringResource(R.string.integrity_action_check_now),
                                    style = ExpressiveButtonStyle.TONAL,
                                    enabled = !uiState.isCheckingIntegrity && !uiState.rootStatus.isDemoMode,
                                    onClick = onRunIntegrityCheck,
                                ),
                            )
                            if (integrity.hasAlert) {
                                add(
                                    ExpressiveActionItem(
                                        label = stringResource(R.string.integrity_action_repair_short),
                                        style = ExpressiveButtonStyle.FILLED,
                                        enabled = !uiState.isRepairingIntegrity && !uiState.rootStatus.isDemoMode,
                                        onClick = onOpenIntegritySheet,
                                    ),
                                )
                            } else if (integrity.ignoredEntries.isNotEmpty()) {
                                add(
                                    ExpressiveActionItem(
                                        label = stringResource(R.string.integrity_action_clear_ignores),
                                        style = ExpressiveButtonStyle.OUTLINED,
                                        enabled = !uiState.rootStatus.isDemoMode,
                                        onClick = onClearIgnoredIntegrity,
                                    ),
                                )
                            }
                        },
                        height = 42.dp,
                    )
                    if (integrity.forcePriorityOnBoot) {
                        Spacer(Modifier.height(8.dp))
                        ExpressiveActionButtonGroup(
                            items = listOf(
                                ExpressiveActionItem(
                                    label = stringResource(R.string.integrity_action_disable_force_priority),
                                    style = ExpressiveButtonStyle.OUTLINED,
                                    enabled = !uiState.rootStatus.isDemoMode,
                                    onClick = { onSetForcePriorityOnBoot(false) },
                                ),
                            ),
                            height = 38.dp,
                        )
                    }
                }
            }

            // Unified Reset & Reboot Controls
            item(key = "reset_controls") {
                BentoCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .expressiveEntrance(1, screenKey),
                    containerColor = palette.errorContainer.copy(alpha = 0.34f),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ExpressiveShapeBadge(
                            icon = AppIcons.Restore,
                            kind = ExpressiveShapeKind.SOFT_BURST,
                            containerColor = palette.error.copy(alpha = 0.2f),
                            contentColor = palette.error,
                            size = 40.dp,
                            iconSize = 20.dp,
                        )
                        Text(
                            text = stringResource(R.string.recovery_reset_section_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = palette.error,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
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
                                    style = ExpressiveButtonStyle.FILLED,
                                    enabled = !uiState.isApplying &&
                                        !uiState.rootStatus.isDemoMode &&
                                        !uiState.activeConfig.isAllStock,
                                    onClick = { showReapplyAllDialog = true },
                                ),
                            ),
                            height = 44.dp,
                        )
                        ExpressiveActionButtonGroup(
                            items = listOf(
                                ExpressiveActionItem(
                                    label = stringResource(R.string.recovery_clear_dolby_action),
                                    style = ExpressiveButtonStyle.TONAL,
                                    enabled = !uiState.isApplying && !uiState.rootStatus.isDemoMode && dax.isDolbyDetected,
                                    onClick = { showClearDolbyDialog = true },
                                ),
                                ExpressiveActionItem(
                                    label = stringResource(R.string.recovery_reboot_action),
                                    style = ExpressiveButtonStyle.OUTLINED,
                                    enabled = !uiState.rootStatus.isDemoMode,
                                    onClick = { showRebootDialog = true },
                                ),
                            ),
                            height = 42.dp,
                        )
                        ExpressiveActionButtonGroup(
                            items = listOf(
                                ExpressiveActionItem(
                                    label = stringResource(R.string.recovery_full_stock_action),
                                    style = ExpressiveButtonStyle.OUTLINED_ERROR,
                                    isDestructive = true,
                                    enabled = !uiState.isApplying && !uiState.rootStatus.isDemoMode,
                                    onClick = { showFullStockDialog = true },
                                ),
                            ),
                            height = 44.dp,
                        )
                    }
                }
            }

            // Collapsible Transaction Audit History Header
            item(key = "history_header") {
                val chevronRotation by animateFloatAsState(
                    targetValue = if (historyExpanded) 180f else 0f,
                    animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                    label = "historyChevron",
                )
                BentoCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .expressiveEntrance(2, screenKey),
                    onClick = { historyExpanded = !historyExpanded },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            ExpressiveShapeBadge(
                                icon = AppIcons.History,
                                kind = ExpressiveShapeKind.COOKIE_7,
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                size = 40.dp,
                                iconSize = 20.dp,
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = stringResource(R.string.recovery_history_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = stringResource(R.string.recovery_history_subtitle, uiState.history.size),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            StatusPill(
                                text = uiState.history.size.toString(),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                mono = true,
                            )
                            Icon(
                                imageVector = AppIcons.ChevronDown,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .size(22.dp)
                                    .graphicsLayer { rotationZ = chevronRotation },
                            )
                        }
                    }
                }
            }

            if (historyExpanded) {
                if (uiState.history.isEmpty()) {
                    item(key = "history_empty") {
                        BentoCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem(),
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
                        items = uiState.history,
                        key = { _, tx -> "tx_${tx.id}" },
                    ) { idx, tx ->
                        val pos = when {
                            uiState.history.size == 1 -> SegmentedPosition.SINGLE
                            idx == 0 -> SegmentedPosition.FIRST
                            idx == uiState.history.lastIndex -> SegmentedPosition.LAST
                            else -> SegmentedPosition.MIDDLE
                        }
                        val expanded = expandedTxId == tx.id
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

                        ExpressiveSegmentedItem(
                            position = pos,
                            modifier = Modifier.animateItem(),
                            onClick = { expandedTxId = if (expanded) null else tx.id },
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                StatusPill(
                                    text = triggerLabel,
                                    color = MaterialTheme.colorScheme.primary,
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                )
                                Text(
                                    text = dateFormatter.format(Date(tx.timestampMillis)),
                                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = tx.summary.ifBlank { "#${tx.id}" },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = stringResource(
                                    R.string.recovery_tx_counts,
                                    tx.fileChanges.size,
                                    tx.propChanges.size,
                                    tx.alsaChanges.size + tx.sysfsChanges.size,
                                ),
                                style = MaterialTheme.typography.labelSmall.tabularMono(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )

                            AnimatedVisibility(
                                visible = expanded,
                                enter = expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()),
                                exit = shrinkVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
                            ) {
                                Column {
                                    Spacer(Modifier.height(10.dp))
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                                    Spacer(Modifier.height(10.dp))

                                    tx.fileChanges.forEach { fc ->
                                        Text(
                                            text = "${fc.action}: ${fc.originalPath}",
                                            style = MaterialTheme.typography.labelSmall.tabularMono(),
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (fc.unifiedDiff.isNotBlank()) {
                                            Spacer(Modifier.height(4.dp))
                                            ReadableDiffView(unifiedDiff = fc.unifiedDiff, maxLines = 40)
                                        }
                                        Spacer(Modifier.height(8.dp))
                                    }

                                    if (tx.propChanges.isNotEmpty()) {
                                        tx.propChanges.forEach { p ->
                                            Text(
                                                text = "prop ${p.key}: ${p.beforeValue ?: "∅"} → ${p.afterValue ?: "∅"}",
                                                style = MaterialTheme.typography.labelSmall.tabularMono(),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Spacer(Modifier.height(8.dp))
                                    }

                                    if (tx.alsaChanges.isNotEmpty()) {
                                        tx.alsaChanges.forEach { a ->
                                            Text(
                                                text = "alsa ${a.control}: ${a.beforeValue ?: "∅"} → ${a.afterValue ?: "∅"}",
                                                style = MaterialTheme.typography.labelSmall.tabularMono(),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Spacer(Modifier.height(8.dp))
                                    }

                                    ExpressiveActionButtonGroup(
                                        items = listOf(
                                            ExpressiveActionItem(
                                                label = stringResource(R.string.recovery_undo_tx_action),
                                                style = ExpressiveButtonStyle.OUTLINED,
                                                enabled = !uiState.isApplying && !uiState.rootStatus.isDemoMode,
                                                onClick = { confirmUndoTx = tx },
                                            ),
                                            ExpressiveActionItem(
                                                label = stringResource(R.string.recovery_restore_tx_action),
                                                style = ExpressiveButtonStyle.TONAL,
                                                enabled = !uiState.isApplying && !uiState.rootStatus.isDemoMode,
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
            }
        }
    }
}
