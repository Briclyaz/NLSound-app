package com.nlsound.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.core.rollback.AuditTransactionDetail
import com.nlsound.app.core.rollback.TransactionTrigger
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.GroupDivider
import com.nlsound.app.ui.components.GroupedSection
import com.nlsound.app.ui.components.MotionSpecs
import com.nlsound.app.ui.components.SettingValueRow
import com.nlsound.app.ui.components.StatusBadge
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
    val dateFormat = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }

    selectedTx?.let { tx ->
        BackHandler { selectedTx = null }
        TransactionDiffInspector(
            tx = tx,
            isApplying = isApplying,
            isDemoMode = isDemoMode,
            onBack = { selectedTx = null },
            onUndo = {
                selectedTx = null
                onUndoTransaction(tx)
            },
            onRestore = {
                selectedTx = null
                onRestoreToTransaction(tx)
            },
        )
        return
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(top = 10.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = AppIcons.ArrowBack,
                            contentDescription = stringResource(R.string.close),
                            tint = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.nav_history),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
            }

            item {
                GroupedSection {
                    SettingValueRow(
                        title = stringResource(R.string.history_full_restore),
                        leadingIcon = AppIcons.Warning,
                        titleColor = MaterialTheme.colorScheme.error,
                        enabled = !isApplying && !isDemoMode,
                        showChevron = false,
                        onClick = { showFullStockDialog = true },
                    )
                }
            }

            if (transactions.isEmpty()) {
                item {
                    GroupedSection {
                        Column(modifier = Modifier.padding(18.dp)) {
                            Text(
                                text = stringResource(R.string.history_empty_title),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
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
                item {
                    GroupedSection {
                        transactions.forEachIndexed { idx, tx ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedTx = tx }
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                                        StatusBadge(tx.trigger.name, tone)
                                    }
                                    Spacer(Modifier.height(5.dp))
                                    Text(
                                        text = tx.summary,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = stringResource(
                                            R.string.tweaks_live_bar_summary,
                                            tx.fileChanges.size,
                                            tx.propChanges.size,
                                            tx.alsaChanges.size + tx.sysfsChanges.size,
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Icon(
                                    imageVector = AppIcons.ChevronRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            if (idx < transactions.lastIndex) GroupDivider()
                        }
                    }
                }
            }
        }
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

@Composable
private fun TransactionDiffInspector(
    tx: AuditTransactionDetail,
    isApplying: Boolean,
    isDemoMode: Boolean,
    onBack: () -> Unit,
    onUndo: () -> Unit,
    onRestore: () -> Unit,
) {
    var softWrap by rememberSaveable { mutableStateOf(true) }
    val initialTab = remember(tx) {
        when {
            tx.fileChanges.isNotEmpty() -> 0
            tx.propChanges.isNotEmpty() -> 1
            tx.alsaChanges.isNotEmpty() || tx.sysfsChanges.isNotEmpty() -> 2
            tx.packageChanges.isNotEmpty() -> 3
            else -> 0
        }
    }
    var selectedTab by remember(tx) { mutableIntStateOf(initialTab) }
    var expandedPaths by remember(tx) {
        mutableStateOf(tx.fileChanges.firstOrNull()?.originalPath?.let { setOf(it) } ?: emptySet())
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = AppIcons.ArrowBack,
                        contentDescription = stringResource(R.string.close),
                        tint = MaterialTheme.colorScheme.onBackground,
                    )
                }
                Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                    Text(
                        text = "#${tx.id} · ${tx.trigger.name}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = tx.summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = { softWrap = !softWrap }) {
                    Icon(
                        imageVector = AppIcons.WrapText,
                        contentDescription = stringResource(
                            if (softWrap) R.string.diff_wrap_lines else R.string.diff_scroll_lines,
                        ),
                        tint = if (softWrap) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }

            DiffCategoryTabs(
                selectedTab = selectedTab,
                filesCount = tx.fileChanges.size,
                propsCount = tx.propChanges.size,
                alsaCount = tx.alsaChanges.size + tx.sysfsChanges.size,
                pkgsCount = tx.packageChanges.size,
                onSelect = { selectedTab = it },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )

            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = { MotionSpecs.directionalTabTransition(forward = targetState > initialState) },
                label = "historyTxTabContent",
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) { tab ->
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    when (tab) {
                        0 -> {
                            if (tx.fileChanges.isEmpty()) {
                                item { EmptyTabMessage() }
                            } else {
                                items(tx.fileChanges, key = { it.originalPath }) { fc ->
                                    val isExpanded = fc.originalPath in expandedPaths
                                    FileDiffCard(
                                        fc = fc,
                                        expanded = isExpanded,
                                        softWrap = softWrap,
                                        showShaFooter = true,
                                        onToggle = {
                                            expandedPaths = if (isExpanded) {
                                                expandedPaths - fc.originalPath
                                            } else {
                                                expandedPaths + fc.originalPath
                                            }
                                        },
                                    )
                                }
                            }
                        }

                        1 -> {
                            if (tx.propChanges.isEmpty()) {
                                item { EmptyTabMessage() }
                            } else {
                                item { PropChangesList(tx.propChanges) }
                            }
                        }

                        2 -> {
                            if (tx.alsaChanges.isEmpty() && tx.sysfsChanges.isEmpty()) {
                                item { EmptyTabMessage() }
                            } else {
                                item { AlsaSysfsChangesList(tx.alsaChanges, tx.sysfsChanges) }
                            }
                        }

                        3 -> {
                            if (tx.packageChanges.isEmpty()) {
                                item { EmptyTabMessage() }
                            } else {
                                item { PackageChangesList(tx.packageChanges) }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(thickness = 0.65.dp, color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onUndo,
                    enabled = !isApplying && !isDemoMode,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).height(46.dp),
                ) {
                    Text(stringResource(R.string.history_revert_tx), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = onRestore,
                    enabled = !isApplying && !isDemoMode,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).height(46.dp),
                ) {
                    Text(stringResource(R.string.history_restore_point), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
