package com.nlsound.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.core.engine.PatchPlan
import com.nlsound.app.ui.components.DiffBlockView
import com.nlsound.app.ui.components.FlatSectionCard
import com.nlsound.app.ui.components.NoticeBannerCard
import com.nlsound.app.ui.components.StatusPill
import com.nlsound.app.ui.components.StatusTone
import com.nlsound.app.ui.theme.MonoTextStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlanReviewSheet(
    plan: PatchPlan,
    isApplying: Boolean,
    isDemoMode: Boolean,
    onDismiss: () -> Unit,
    onConfirmApply: (hotRestartAudio: Boolean) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var hotRestart by remember { mutableStateOf(!plan.requiresReboot && plan.fileChanges.isNotEmpty()) }
    var expandedFilePath by remember { mutableStateOf(plan.fileChanges.firstOrNull()?.originalPath) }

    ModalBottomSheet(
        onDismissRequest = { if (!isApplying) onDismiss() },
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = stringResource(R.string.plan_sheet_title),
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(Modifier.height(8.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StatusPill(stringResource(R.string.plan_summary_files, plan.fileChanges.size))
                StatusPill(stringResource(R.string.plan_summary_props, plan.propChanges.size))
                StatusPill(
                    stringResource(
                        R.string.plan_summary_alsa,
                        plan.alsaChanges.size + plan.sysfsChanges.size,
                    )
                )
                if (plan.packageChanges.isNotEmpty()) {
                    StatusPill(stringResource(R.string.plan_summary_pkgs, plan.packageChanges.size))
                }
            }

            if (plan.requiresReboot) {
                Spacer(Modifier.height(10.dp))
                NoticeBannerCard(
                    title = stringResource(R.string.reboot_required_title),
                    body = stringResource(R.string.reboot_required_body),
                    tone = StatusTone.WARN,
                )
            }

            if (plan.warnings.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                NoticeBannerCard(
                    title = stringResource(R.string.plan_xml_warning),
                    body = plan.warnings.joinToString("\n"),
                    tone = StatusTone.ERROR,
                )
            }

            Spacer(Modifier.height(12.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (plan.isEmpty) {
                    item {
                        Text(
                            text = stringResource(R.string.plan_no_changes),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                items(plan.fileChanges, key = { it.originalPath }) { fc ->
                    val expanded = expandedFilePath == fc.originalPath
                    FlatSectionCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    expandedFilePath = if (expanded) null else fc.originalPath
                                }
                                .padding(12.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = fc.originalPath,
                                    style = MonoTextStyle,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                                )
                                StatusPill(
                                    text = fc.action,
                                    tone = if (fc.action == "REMOVED_OVERLAY") StatusTone.WARN else StatusTone.OK,
                                )
                            }
                            if (expanded && fc.unifiedDiff.isNotBlank()) {
                                Spacer(Modifier.height(8.dp))
                                DiffBlockView(fc.unifiedDiff)
                            }
                        }
                    }
                }

                if (plan.propChanges.isNotEmpty()) {
                    item {
                        FlatSectionCard {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = stringResource(R.string.history_tab_props),
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Spacer(Modifier.height(6.dp))
                                for (pc in plan.propChanges) {
                                    val before = pc.beforeValue ?: stringResource(R.string.history_unset)
                                    val after = pc.afterValue ?: stringResource(R.string.history_unset)
                                    Text(
                                        text = "${pc.key}: $before -> $after",
                                        style = MonoTextStyle,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }
                }

                if (plan.alsaChanges.isNotEmpty() || plan.sysfsChanges.isNotEmpty()) {
                    item {
                        FlatSectionCard {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = stringResource(R.string.history_tab_alsa),
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Spacer(Modifier.height(6.dp))
                                for (ac in plan.alsaChanges) {
                                    val before = ac.beforeValue ?: "-"
                                    val after = ac.afterValue ?: "(stock)"
                                    Text(
                                        text = "${ac.control}: $before -> $after",
                                        style = MonoTextStyle,
                                    )
                                }
                                for (sc in plan.sysfsChanges) {
                                    val before = sc.beforeValue ?: "-"
                                    val after = sc.afterValue ?: "(stock)"
                                    Text(
                                        text = "${sc.path}: $before -> $after",
                                        style = MonoTextStyle,
                                    )
                                }
                            }
                        }
                    }
                }

                if (plan.packageChanges.isNotEmpty()) {
                    item {
                        FlatSectionCard {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = stringResource(R.string.history_tab_packages),
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Spacer(Modifier.height(6.dp))
                                for (pk in plan.packageChanges) {
                                    val verb = if (pk.disabledAfter) "pm disable" else "pm enable"
                                    Text(
                                        text = "$verb ${pk.packageName}",
                                        style = MonoTextStyle,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (plan.fileChanges.isNotEmpty() && !isDemoMode) {
                Spacer(Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { hotRestart = !hotRestart },
                ) {
                    Checkbox(checked = hotRestart, onCheckedChange = { hotRestart = it })
                    Text(
                        text = stringResource(R.string.plan_hot_restart_option),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onDismiss, enabled = !isApplying) {
                    Text(stringResource(R.string.cancel))
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { onConfirmApply(hotRestart) },
                    enabled = !isApplying && !isDemoMode && !plan.isEmpty,
                ) {
                    if (isApplying) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            modifier = Modifier.height(16.dp).width(16.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.plan_applying))
                    } else {
                        Text(stringResource(R.string.plan_apply_now))
                    }
                }
            }
        }
    }
}
