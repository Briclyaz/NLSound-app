package com.nlsound.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.AppUiState
import com.nlsound.app.ui.components.AdaptiveContentContainer
import com.nlsound.app.ui.components.AppAdaptiveDialog
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.ExpressiveScreenTopBar
import com.nlsound.app.ui.components.ReadableDiffView
import com.nlsound.app.ui.components.expressive.BadgeTone
import com.nlsound.app.ui.components.expressive.BentoInfoTile
import androidx.compose.animation.animateContentSize
import com.nlsound.app.ui.components.expressive.ExpressiveCard
import com.nlsound.app.ui.components.expressive.ExpressiveExpandChevron
import com.nlsound.app.ui.components.expressive.ExpressiveExpandable
import com.nlsound.app.ui.components.expressive.ExpressiveMotionSpecs
import com.nlsound.app.ui.components.expressive.ExpressivePressScale
import com.nlsound.app.ui.components.expressive.SettingsActionRow
import com.nlsound.app.ui.components.expressive.SettingsGroupCard
import com.nlsound.app.ui.components.expressive.SettingsGroupDivider
import com.nlsound.app.ui.components.expressive.StatusBadge
import com.nlsound.app.ui.components.expressive.expressivePressScale
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.components.rememberSystemAnimationsEnabled
import com.nlsound.app.ui.state.DaxTuneStateHolder
import com.nlsound.app.ui.theme.AppMonoTypography
import com.nlsound.app.ui.theme.LocalSurfaceStyle
import com.nlsound.app.ui.theme.extendedColors
import com.nlsound.core.audio.AuditTransactionDetail
import com.nlsound.core.audio.TransactionTrigger
import com.nlsound.core.root.IntegrityStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun RecoveryCenterScreen(
    uiState: AppUiState,
    dax: DaxTuneStateHolder,
    onUndoTransaction: (AuditTransactionDetail) -> Unit,
    onRestoreToTransaction: (AuditTransactionDetail) -> Unit,
    onReapplyAllTweaks: () -> Unit,
    onClearDolbyOnly: () -> Unit,
    onFullStockRestore: () -> Unit,
    onFullCleanWipe: () -> Unit,
    onRebootDevice: () -> Unit,
    onRunIntegrityCheck: () -> Unit,
    onOpenIntegritySheet: () -> Unit,
    onClearIgnoredIntegrity: () -> Unit,
    onSetForcePriorityOnBoot: (Boolean) -> Unit,
    onExportSystemProfile: () -> Unit,
    onImportSystemProfile: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val ext = MaterialTheme.extendedColors
    val surfaceStyle = LocalSurfaceStyle.current
    val haptics = rememberAppHaptics()
    val animationsEnabled = rememberSystemAnimationsEnabled()
    val expert = uiState.expertMode

    var showAllHistory by rememberSaveable { mutableStateOf(false) }
    var expandedTxId by remember { mutableStateOf<Long?>(null) }
    var showTxTechDetailsId by remember { mutableStateOf<Long?>(null) }
    var showReapplyAllDialog by remember { mutableStateOf(false) }
    var showFullStockDialog by remember { mutableStateOf(false) }
    var showCleanWipeDialog by remember { mutableStateOf(false) }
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

    if (showCleanWipeDialog) {
        AppAdaptiveDialog(
            title = stringResource(R.string.recovery_clean_wipe_title),
            text = stringResource(R.string.recovery_clean_wipe_confirm),
            confirmLabel = stringResource(R.string.recovery_clean_wipe_action),
            onConfirm = {
                haptics.reset()
                showCleanWipeDialog = false
                onFullCleanWipe()
            },
            dismissLabel = stringResource(R.string.action_cancel),
            onDismiss = { showCleanWipeDialog = false },
            icon = AppIcons.Delete,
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
        isErrorState -> ext.statusErrorContainer
        isWarningState -> ext.statusWarningContainer
        else -> cs.surfaceContainerLow
    }
    val heroBorderColor = when {
        isErrorState -> ext.statusError.copy(alpha = 0.34f)
        isWarningState -> ext.statusWarning.copy(alpha = 0.32f)
        isProtected -> ext.statusSuccess.copy(alpha = 0.28f)
        else -> ext.cardBorder
    }
    val heroAccentColor = when {
        isErrorState -> ext.statusError
        isWarningState -> ext.statusWarning
        isProtected -> ext.statusSuccess
        else -> cs.primary
    }

    val visibleHistory = remember(uiState.history, showAllHistory) {
        if (showAllHistory) uiState.history else uiState.history.take(4)
    }

    @OptIn(ExperimentalMaterial3Api::class)
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    @OptIn(ExperimentalMaterial3Api::class)
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = cs.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            ExpressiveScreenTopBar(
                title = stringResource(R.string.overview_safety_title),
                scrollBehavior = scrollBehavior,
            )
        },
    ) { innerPadding ->
        AdaptiveContentContainer(modifier = Modifier.padding(innerPadding)) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {

            // 1. Integrity Status Hero Card
            item(key = "safety_hero") {
                ExpressiveCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = heroContainerColor,
                    borderColor = heroBorderColor,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(surfaceStyle.iconContainerRadius))
                                .background(heroAccentColor.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (integrity.hasAlert) AppIcons.Warning else AppIcons.Shield,
                                contentDescription = null,
                                tint = heroAccentColor,
                                modifier = Modifier.size(21.dp),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = when {
                                    isErrorState -> stringResource(R.string.recovery_hero_title_alert)
                                    isWarningState -> stringResource(R.string.recovery_hero_title_warn)
                                    isProtected -> stringResource(R.string.recovery_hero_title_protected)
                                    else -> stringResource(R.string.recovery_hero_title_ready)
                                },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isErrorState) ext.statusError else cs.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = when {
                                    integrity.hasAlert -> stringResource(R.string.recovery_hero_desc_alert)
                                    isProtected -> stringResource(R.string.recovery_hero_desc_protected)
                                    else -> stringResource(R.string.recovery_hero_desc_ready)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = ext.secondaryText,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    // 3 compact stat tiles in a row: Оригиналы, Dolby, Точки
                    val showDolbyRecovery = dax.isDolbyPresentOnDevice ||
                        uiState.diagnostics.audioFlinger.hasDolbyEffect ||
                        goldenReady ||
                        dax.env?.dolbyOverlayInstalled == true
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SafetyStatTile(
                            value = if (backup.stockFileCount > 0) backup.stockFileCount.toString() else "—",
                            label = stringResource(R.string.recovery_stat_originals),
                            accentColor = if (backup.stockFileCount > 0) cs.onSurface else ext.secondaryText,
                            modifier = Modifier.weight(1f),
                        )
                        if (showDolbyRecovery) {
                            SafetyStatTile(
                                value = stringResource(if (goldenReady) R.string.recovery_stat_saved else R.string.recovery_stat_none),
                                label = "Dolby",
                                accentColor = if (goldenReady) ext.statusSuccess else ext.secondaryText,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        SafetyStatTile(
                            value = uiState.history.size.toString(),
                            label = stringResource(R.string.recovery_stat_points),
                            accentColor = cs.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    Spacer(Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val checkInteraction = remember { MutableInteractionSource() }
                        OutlinedButton(
                            onClick = {
                                haptics.click()
                                onRunIntegrityCheck()
                            },
                            enabled = !uiState.isCheckingIntegrity,
                            interactionSource = checkInteraction,
                            shapes = ButtonDefaults.shapes(),
                            border = BorderStroke(1.dp, ext.cardBorder),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = cs.surfaceContainer.copy(alpha = 0.6f),
                                contentColor = cs.onSurface,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .expressivePressScale(checkInteraction, enabled = !uiState.isCheckingIntegrity),
                        ) {
                            Text(
                                text = stringResource(R.string.integrity_action_check_now),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (integrity.hasAlert) {
                            val fixInteraction = remember { MutableInteractionSource() }
                            Button(
                                onClick = {
                                    haptics.click()
                                    onOpenIntegritySheet()
                                },
                                enabled = !uiState.isRepairingIntegrity,
                                interactionSource = fixInteraction,
                                shapes = ButtonDefaults.shapes(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = cs.primary,
                                    contentColor = cs.onPrimary,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(42.dp)
                                    .expressivePressScale(fixInteraction, enabled = !uiState.isRepairingIntegrity),
                            ) {
                                Text(
                                    text = stringResource(R.string.dax_health_open_system_tweaks),
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            // 2. JSON System Profile Backup Card (Экспорт / Импорт)
            item(key = "profile_json_backup") {
                ExpressiveCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.settings_profiles_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = cs.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = stringResource(R.string.settings_profiles_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.secondaryText,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val exportInteraction = remember { MutableInteractionSource() }
                        OutlinedButton(
                            onClick = {
                                haptics.click()
                                onExportSystemProfile()
                            },
                            interactionSource = exportInteraction,
                            shapes = ButtonDefaults.shapes(),
                            border = BorderStroke(1.dp, ext.cardBorder),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = cs.surfaceContainer,
                                contentColor = cs.onSurface,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .expressivePressScale(exportInteraction),
                        ) {
                            Icon(
                                imageVector = AppIcons.Upload,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.action_export),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        val importInteraction = remember { MutableInteractionSource() }
                        OutlinedButton(
                            onClick = {
                                haptics.click()
                                onImportSystemProfile()
                            },
                            interactionSource = importInteraction,
                            shapes = ButtonDefaults.shapes(),
                            border = BorderStroke(1.dp, ext.cardBorder),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = cs.surfaceContainer,
                                contentColor = cs.onSurface,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .expressivePressScale(importInteraction),
                        ) {
                            Icon(
                                imageVector = AppIcons.Download,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.action_import),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            // Expert Mode only: technical backup path & integrity guard metadata
            if (expert) {
                item(key = "expert_backup_meta") {
                    ExpressiveCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.recovery_expert_details_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = cs.onSurface,
                            )
                            StatusBadge(text = "SHA-256", tone = BadgeTone.SUCCESS, mono = true)
                        }
                        Spacer(Modifier.height(10.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                color = cs.surfaceContainerHigh.copy(alpha = 0.55f),
                                border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.25f)),
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.recovery_backup_path),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cs.onSurfaceVariant,
                                    )
                                    Text(
                                        text = backup.displayRootPath,
                                        style = AppMonoTypography.small.copy(fontWeight = FontWeight.Medium),
                                        color = cs.onSurface,
                                        softWrap = true,
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Max),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                BentoInfoTile(
                                    label = stringResource(R.string.integrity_active_issues_label),
                                    primary = integrity.totalActiveIssueCount.toString(),
                                    primaryMono = true,
                                    primaryColor = if (integrity.hasAlert) ext.statusError else ext.statusSuccess,
                                    modifier = Modifier.weight(1f),
                                )
                                BentoInfoTile(
                                    label = stringResource(R.string.integrity_ignored_count_label),
                                    primary = integrity.ignoredEntries.size.toString(),
                                    primaryMono = true,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                color = cs.surfaceContainerHigh.copy(alpha = 0.55f),
                                border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.25f)),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = stringResource(R.string.recovery_snapshots_count),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cs.onSurfaceVariant,
                                    )
                                    Text(
                                        text = backup.snapshotCount.toString(),
                                        style = AppMonoTypography.small.copy(fontWeight = FontWeight.SemiBold),
                                        color = cs.onSurface,
                                    )
                                }
                            }
                        }
                        if (integrity.ignoredEntries.isNotEmpty() || integrity.forcePriorityOnBoot) {
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (integrity.ignoredEntries.isNotEmpty()) {
                                    val clearIgnoresInteraction = remember { MutableInteractionSource() }
                                    OutlinedButton(
                                        onClick = {
                                            haptics.click()
                                            onClearIgnoredIntegrity()
                                        },
                                        interactionSource = clearIgnoresInteraction,
                                        shapes = ButtonDefaults.shapes(),
                                        border = BorderStroke(1.dp, ext.cardBorder),
                                        modifier = Modifier
                                            .weight(1f)
                                            .expressivePressScale(clearIgnoresInteraction, pressedScale = ExpressivePressScale.COMPACT),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.integrity_action_clear_ignores),
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                if (integrity.forcePriorityOnBoot) {
                                    val disablePriorityInteraction = remember { MutableInteractionSource() }
                                    OutlinedButton(
                                        onClick = {
                                            haptics.click()
                                            onSetForcePriorityOnBoot(false)
                                        },
                                        interactionSource = disablePriorityInteraction,
                                        shapes = ButtonDefaults.shapes(),
                                        border = BorderStroke(1.dp, ext.cardBorder),
                                        modifier = Modifier
                                            .weight(1f)
                                            .expressivePressScale(disablePriorityInteraction, pressedScale = ExpressivePressScale.COMPACT),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.integrity_action_disable_force_priority),
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. Deduplicated Restore Points Timeline Card
            item(key = "timeline_card") {
                ExpressiveCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.recovery_timeline_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = cs.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(10.dp))

                    if (uiState.history.isEmpty()) {
                        Text(
                            text = stringResource(R.string.recovery_history_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.secondaryText,
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateContentSize(
                                    animationSpec = if (animationsEnabled) MaterialTheme.motionScheme.defaultSpatialSpec() else snap(),
                                ),
                        ) {
                            visibleHistory.forEachIndexed { idx, tx ->
                                val isFirst = idx == 0
                                val isLast = idx == visibleHistory.lastIndex
                                val expanded = expandedTxId == tx.id
                                val showTech = expert || showTxTechDetailsId == tx.id
                                val triggerLabel = when (tx.trigger) {
                                    TransactionTrigger.MANUAL -> stringResource(R.string.tx_trigger_manual)
                                    TransactionTrigger.PRESET -> stringResource(R.string.tx_trigger_preset)
                                    TransactionTrigger.PROFILE_IMPORT -> stringResource(R.string.action_import)
                                    TransactionTrigger.ROLLBACK -> stringResource(R.string.tx_trigger_rollback)
                                    TransactionTrigger.FULL_STOCK_RESTORE -> stringResource(R.string.tx_trigger_stock)
                                    TransactionTrigger.USB_MIC_TILE -> stringResource(R.string.tx_trigger_usb_tile)
                                    TransactionTrigger.DOLBY_COMMIT -> stringResource(R.string.dolby_title)
                                    TransactionTrigger.INTEGRITY_REPAIR -> stringResource(R.string.tx_trigger_integrity_repair)
                                    TransactionTrigger.OTA_REBASE -> stringResource(R.string.tx_trigger_ota_rebase)
                                    TransactionTrigger.CLEAN_REAPPLY -> stringResource(R.string.tx_trigger_clean_reapply)
                                }
                                // Deduplicated single clear title (never repeats trigger + identical summary)
                                val displayTitle = tx.summary.trim().ifBlank { triggerLabel }
                                val secondaryTag = triggerLabel.takeUnless {
                                    it.equals(displayTitle, ignoreCase = true)
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(IntrinsicSize.Min)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            haptics.tick()
                                            expandedTxId = if (expanded) null else tx.id
                                        },
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    // Vertical timeline rail with dot
                                    Column(
                                        modifier = Modifier
                                            .width(16.dp)
                                            .fillMaxHeight(),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(1.5.dp)
                                                .height(14.dp)
                                                .background(if (isFirst) Color.Transparent else ext.dividerSubtle),
                                        )
                                        Box(
                                            modifier = Modifier
                                                .size(if (isFirst) 9.dp else 7.dp)
                                                .clip(CircleShape)
                                                .background(if (isFirst) cs.primary else cs.onSurfaceVariant.copy(alpha = 0.45f)),
                                        )
                                        Box(
                                            modifier = Modifier
                                                .width(1.5.dp)
                                                .weight(1f)
                                                .background(if (isLast) Color.Transparent else ext.dividerSubtle),
                                        )
                                    }

                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(top = 6.dp, bottom = if (isLast) 4.dp else 12.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                            ) {
                                                Text(
                                                    text = displayTitle,
                                                    style = MaterialTheme.typography.bodyLarge,
                                                    color = cs.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    text = dateFormatter.format(Date(tx.timestampMillis)),
                                                    style = AppMonoTypography.caption,
                                                    color = ext.secondaryText,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                            ExpressiveExpandChevron(
                                                expanded = expanded,
                                                tint = ext.secondaryText,
                                                size = 18.dp,
                                            )
                                        }

                                        ExpressiveExpandable(visible = expanded) {
                                            Column(modifier = Modifier.padding(top = 8.dp)) {
                                                if (secondaryTag != null) {
                                                    StatusBadge(text = secondaryTag, tone = BadgeTone.NEUTRAL)
                                                    Spacer(Modifier.height(6.dp))
                                                }

                                                if (!expert) {
                                                    val techBtnInteraction = remember { MutableInteractionSource() }
                                                    TextButton(
                                                        onClick = {
                                                            haptics.click()
                                                            showTxTechDetailsId = if (showTxTechDetailsId == tx.id) null else tx.id
                                                        },
                                                        interactionSource = techBtnInteraction,
                                                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                                                        modifier = Modifier.expressivePressScale(
                                                            techBtnInteraction,
                                                            pressedScale = ExpressivePressScale.COMPACT,
                                                        ),
                                                    ) {
                                                        Text(
                                                            text = stringResource(
                                                                if (showTech) R.string.recovery_hide_tech_details else R.string.recovery_show_tech_details,
                                                            ),
                                                            style = MaterialTheme.typography.labelSmall,
                                                        )
                                                    }
                                                }

                                                ExpressiveExpandable(visible = showTech) {
                                                    Column {
                                                    Spacer(Modifier.height(4.dp))
                                                    tx.fileChanges.forEach { fc ->
                                                        Text(
                                                            text = "${fc.action}: ${fc.originalPath}",
                                                            style = AppMonoTypography.caption,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = cs.onSurface,
                                                            maxLines = 2,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                        if (fc.unifiedDiff.isNotBlank()) {
                                                            Spacer(Modifier.height(4.dp))
                                                            ReadableDiffView(unifiedDiff = fc.unifiedDiff, maxLines = 32)
                                                        }
                                                        Spacer(Modifier.height(6.dp))
                                                    }
                                                    tx.propChanges.forEach { p ->
                                                        Text(
                                                            text = "prop ${p.key}: ${p.beforeValue ?: "∅"} → ${p.afterValue ?: "∅"}",
                                                            style = AppMonoTypography.caption,
                                                            color = ext.secondaryText,
                                                        )
                                                    }
                                                    tx.alsaChanges.forEach { a ->
                                                        Text(
                                                            text = "alsa ${a.control}: ${a.beforeValue ?: "∅"} → ${a.afterValue ?: "∅"}",
                                                            style = AppMonoTypography.caption,
                                                            color = ext.secondaryText,
                                                        )
                                                    }
                                                    Spacer(Modifier.height(6.dp))
                                                    }
                                                }

                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                ) {
                                                    val undoInteraction = remember { MutableInteractionSource() }
                                                    OutlinedButton(
                                                        onClick = {
                                                            haptics.click()
                                                            confirmUndoTx = tx
                                                        },
                                                        enabled = !uiState.isApplying,
                                                        interactionSource = undoInteraction,
                                                        shapes = ButtonDefaults.shapes(),
                                                        border = BorderStroke(1.dp, ext.cardBorder),
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .height(38.dp)
                                                            .expressivePressScale(
                                                                undoInteraction,
                                                                enabled = !uiState.isApplying,
                                                                pressedScale = ExpressivePressScale.COMPACT,
                                                            ),
                                                    ) {
                                                        Text(
                                                            text = stringResource(R.string.recovery_undo_tx_action),
                                                            style = MaterialTheme.typography.labelSmall,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    }
                                                    val restoreInteraction = remember { MutableInteractionSource() }
                                                    Button(
                                                        onClick = {
                                                            haptics.click()
                                                            confirmRestoreTx = tx
                                                        },
                                                        enabled = !uiState.isApplying,
                                                        interactionSource = restoreInteraction,
                                                        shapes = ButtonDefaults.shapes(),
                                                        colors = ButtonDefaults.buttonColors(
                                                            containerColor = cs.surfaceContainerHigh,
                                                            contentColor = cs.onSurface,
                                                        ),
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .height(38.dp)
                                                            .expressivePressScale(
                                                                restoreInteraction,
                                                                enabled = !uiState.isApplying,
                                                                pressedScale = ExpressivePressScale.COMPACT,
                                                            ),
                                                    ) {
                                                        Text(
                                                            text = stringResource(R.string.recovery_restore_tx_action),
                                                            style = MaterialTheme.typography.labelSmall,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (uiState.history.size > 4) {
                            Spacer(Modifier.height(10.dp))
                            val showAllInteraction = remember { MutableInteractionSource() }
                            Surface(
                                onClick = {
                                    haptics.click()
                                    showAllHistory = !showAllHistory
                                },
                                interactionSource = showAllInteraction,
                                shape = CircleShape,
                                color = cs.surfaceContainer,
                                border = BorderStroke(1.dp, ext.cardBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(38.dp)
                                    .expressivePressScale(showAllInteraction, pressedScale = 0.97f),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = if (showAllHistory) {
                                            stringResource(R.string.recovery_timeline_show_less)
                                        } else {
                                            stringResource(R.string.recovery_timeline_show_all, uiState.history.size)
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = cs.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 4. Maintenance, Reset & Reboot Grouped Card
            item(key = "reset_controls") {
                val showClearDolbyBtn = dax.isDolbyPresentOnDevice ||
                    uiState.diagnostics.audioFlinger.hasDolbyEffect ||
                    dax.env?.dolbyOverlayInstalled == true

                SettingsGroupCard(
                    header = {
                        Text(
                            text = stringResource(R.string.recovery_reset_section_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = cs.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                ) {
                    SettingsActionRow(
                        title = stringResource(R.string.recovery_reapply_all_action),
                        leadingIcon = AppIcons.Refresh,
                        enabled = !uiState.isApplying && !uiState.activeConfig.isAllStock,
                        showChevron = true,
                        onClick = { showReapplyAllDialog = true },
                    )
                    if (showClearDolbyBtn) {
                        SettingsGroupDivider()
                        SettingsActionRow(
                            title = stringResource(R.string.recovery_clear_dolby_action),
                            leadingIcon = AppIcons.Restore,
                            enabled = !uiState.isApplying && dax.isDolbyDetected,
                            showChevron = true,
                            onClick = { showClearDolbyDialog = true },
                        )
                    }
                    SettingsGroupDivider()
                    SettingsActionRow(
                        title = stringResource(R.string.recovery_reboot_action),
                        leadingIcon = AppIcons.Refresh,
                        showChevron = true,
                        onClick = { showRebootDialog = true },
                    )
                    SettingsGroupDivider()
                    SettingsActionRow(
                        title = stringResource(R.string.recovery_full_stock_action),
                        leadingIcon = AppIcons.Restore,
                        enabled = !uiState.isApplying,
                        isDestructive = true,
                        showChevron = true,
                        onClick = { showFullStockDialog = true },
                    )
                    SettingsGroupDivider()
                    SettingsActionRow(
                        title = stringResource(R.string.recovery_clean_wipe_action),
                        subtitle = stringResource(R.string.recovery_clean_wipe_subtitle),
                        leadingIcon = AppIcons.Delete,
                        enabled = !uiState.isApplying,
                        isDestructive = true,
                        showChevron = true,
                        onClick = { showCleanWipeDialog = true },
                    )
                }
            }
        }
    }
    }
}

@Composable
private fun SafetyStatTile(
    value: String,
    label: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = value,
                style = AppMonoTypography.body,
                fontWeight = FontWeight.Bold,
                color = accentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.extendedColors.secondaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
