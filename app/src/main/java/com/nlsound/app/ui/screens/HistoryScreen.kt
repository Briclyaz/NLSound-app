package com.nlsound.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.core.rollback.AuditTransactionDetail
import com.nlsound.app.core.rollback.TransactionTrigger
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.DiffBlockView
import com.nlsound.app.ui.components.FlatSectionCard
import com.nlsound.app.ui.components.StatusPill
import com.nlsound.app.ui.components.StatusTone
import com.nlsound.app.ui.theme.MonoTextStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HistoryScreen(
    transactions: List<AuditTransactionDetail>,
    isApplying: Boolean,
    isDemoMode: Boolean,
    onBack: () -> Unit,
    onUndoTransaction: (AuditTransactionDetail) -> Unit,
    onRestoreToTransaction: (AuditTransactionDetail) -> Unit,
    onFullStockRestore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedTx by remember { mutableStateOf<AuditTransactionDetail?>(null) }
    var showFullStockDialog by remember { mutableStateOf(false) }
    val dateFormat = remember { SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(top = 12.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalIconButton(
                    onClick = onBack,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ),
                ) {
                    Icon(
                        imageVector = AppIcons.ArrowBack,
                        contentDescription = stringResource(R.string.close),
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.nav_history),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
        }

        item {
            OutlinedButton(
                onClick = { showFullStockDialog = true },
                enabled = !isApplying && !isDemoMode,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.error,
                ),
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) {
                Icon(AppIcons.History, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.history_full_restore))
            }
        }

        if (transactions.isEmpty()) {
            item {
                FlatSectionCard {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Text(
                            text = stringResource(R.string.history_empty_title),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.history_empty_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            items(transactions, key = { it.id }) { tx ->
                FlatSectionCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedTx = tx }
                            .padding(16.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "#${tx.id} · ${dateFormat.format(Date(tx.timestampMillis))}",
                                style = MonoTextStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            val tone = when (tx.trigger) {
                                TransactionTrigger.ROLLBACK,
                                TransactionTrigger.FULL_STOCK_RESTORE,
                                -> StatusTone.WARN
                                else -> StatusTone.NEUTRAL
                            }
                            StatusPill(tx.trigger.name, tone)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = tx.summary,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StatusPill(stringResource(R.string.plan_summary_files, tx.fileChanges.size))
                            StatusPill(stringResource(R.string.plan_summary_props, tx.propChanges.size))
                            StatusPill(
                                stringResource(
                                    R.string.plan_summary_alsa,
                                    tx.alsaChanges.size + tx.sysfsChanges.size,
                                )
                            )
                            if (tx.requiresReboot) {
                                StatusPill(stringResource(R.string.tag_reboot), StatusTone.WARN)
                            }
                        }
                    }
                }
            }
        }
    }

    selectedTx?.let { tx ->
        TransactionDetailSheet(
            tx = tx,
            isApplying = isApplying,
            isDemoMode = isDemoMode,
            onDismiss = { selectedTx = null },
            onUndo = {
                selectedTx = null
                onUndoTransaction(tx)
            },
            onRestore = {
                selectedTx = null
                onRestoreToTransaction(tx)
            },
        )
    }

    if (showFullStockDialog) {
        AlertDialog(
            onDismissRequest = { showFullStockDialog = false },
            title = { Text(stringResource(R.string.history_full_restore_confirm_title)) },
            text = { Text(stringResource(R.string.history_full_restore_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showFullStockDialog = false
                        onFullStockRestore()
                    },
                ) {
                    Text(
                        text = stringResource(R.string.confirm),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showFullStockDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TransactionDetailSheet(
    tx: AuditTransactionDetail,
    isApplying: Boolean,
    isDemoMode: Boolean,
    onDismiss: () -> Unit,
    onUndo: () -> Unit,
    onRestore: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf(
        stringResource(R.string.history_tab_files),
        stringResource(R.string.history_tab_props),
        stringResource(R.string.history_tab_alsa),
        stringResource(R.string.history_tab_packages),
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = "#${tx.id} · ${tx.summary}",
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(10.dp))

            PrimaryTabRow(selectedTabIndex = selectedTab) {
                tabs.forEachIndexed { idx, title ->
                    Tab(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        text = { Text(title, maxLines = 1) },
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when (selectedTab) {
                    0 -> {
                        if (tx.fileChanges.isEmpty()) {
                            item { Text("-", style = MonoTextStyle) }
                        } else {
                            items(tx.fileChanges) { fc ->
                                FlatSectionCard(cornerRadius = 16.dp) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text(fc.originalPath, style = MonoTextStyle)
                                        Text(
                                            text = "${fc.action} · SHA256 ${fc.stockSha256.take(8)} -> ${fc.newSha256.take(8)}",
                                            style = MonoTextStyle,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        if (fc.unifiedDiff.isNotBlank()) {
                                            Spacer(Modifier.height(6.dp))
                                            DiffBlockView(fc.unifiedDiff)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    1 -> {
                        if (tx.propChanges.isEmpty()) {
                            item { Text("-", style = MonoTextStyle) }
                        } else {
                            items(tx.propChanges) { pc ->
                                val unset = stringResource(R.string.history_unset)
                                Text(
                                    text = "${pc.key}: ${pc.beforeValue ?: unset} -> ${pc.afterValue ?: unset}",
                                    style = MonoTextStyle,
                                )
                            }
                        }
                    }

                    2 -> {
                        if (tx.alsaChanges.isEmpty() && tx.sysfsChanges.isEmpty()) {
                            item { Text("-", style = MonoTextStyle) }
                        } else {
                            items(tx.alsaChanges) { ac ->
                                Text(
                                    text = "[ALSA] ${ac.control}: ${ac.beforeValue ?: "-"} -> ${ac.afterValue ?: "(stock)"}",
                                    style = MonoTextStyle,
                                )
                            }
                            items(tx.sysfsChanges) { sc ->
                                Text(
                                    text = "[sysfs] ${sc.path}: ${sc.beforeValue ?: "-"} -> ${sc.afterValue ?: "(stock)"}",
                                    style = MonoTextStyle,
                                )
                            }
                        }
                    }

                    3 -> {
                        if (tx.packageChanges.isEmpty()) {
                            item { Text("-", style = MonoTextStyle) }
                        } else {
                            items(tx.packageChanges) { pk ->
                                val verb = if (pk.disabledAfter) "pm disable" else "pm enable"
                                Text("$verb ${pk.packageName}", style = MonoTextStyle)
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onUndo,
                    enabled = !isApplying && !isDemoMode,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.history_revert_tx))
                }
                OutlinedButton(
                    onClick = onRestore,
                    enabled = !isApplying && !isDemoMode,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.history_restore_point))
                }
            }
        }
    }
}
