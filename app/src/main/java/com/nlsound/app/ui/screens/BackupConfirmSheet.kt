package com.nlsound.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.core.rollback.PublicBackupStatus
import com.nlsound.app.ui.PendingBackupPrompt
import com.nlsound.app.ui.components.AlertStrip
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.GroupDivider
import com.nlsound.app.ui.components.GroupedSection
import com.nlsound.app.ui.components.MotionSpecs
import com.nlsound.app.ui.components.SectionLabel
import com.nlsound.app.ui.components.StatusBadge
import com.nlsound.app.ui.components.StatusTone
import com.nlsound.app.ui.components.splitFilePath
import com.nlsound.app.ui.theme.MonoTextStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupConfirmSheet(
    prompt: PendingBackupPrompt,
    backupStatus: PublicBackupStatus,
    onConfirmWithBackup: () -> Unit,
    onConfirmWithoutBackup: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = { if (!prompt.isRunningBackup) onDismiss() },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        imageVector = AppIcons.Shield,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(9.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.backup_sheet_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            Text(
                text = stringResource(R.string.backup_sheet_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(14.dp))

            // Destination path card
            GroupedSection(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)) {
                    Text(
                        text = stringResource(R.string.backup_dest_label),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = backupStatus.displayRootPath,
                        style = MonoTextStyle.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            AnimatedContent(
                targetState = prompt.isRunningBackup,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "backupProgressSwitch",
            ) { running ->
                if (running) {
                    val progressFraction = if (prompt.totalFiles > 0) {
                        prompt.completedFiles.toFloat() / prompt.totalFiles.toFloat()
                    } else {
                        0f
                    }
                    val animatedProgress by animateFloatAsState(
                        targetValue = progressFraction.coerceIn(0f, 1f),
                        animationSpec = MotionSpecs.standardSpring(),
                        label = "backupProgressBar",
                    )

                    GroupedSection {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.backup_progress_title),
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = stringResource(
                                        R.string.backup_progress_count,
                                        prompt.completedFiles,
                                        prompt.totalFiles,
                                    ),
                                    style = MonoTextStyle,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                            LinearProgressIndicator(
                                progress = { animatedProgress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(CircleShape),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                strokeCap = StrokeCap.Round,
                            )
                            if (prompt.currentFilePath.isNotBlank()) {
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = prompt.currentFilePath,
                                    style = MonoTextStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                } else {
                    Column {
                        if (prompt.errorMessage != null) {
                            AlertStrip(
                                title = stringResource(R.string.backup_error_title),
                                body = prompt.errorMessage,
                                tone = StatusTone.ERROR,
                            )
                            Spacer(Modifier.height(10.dp))
                        }

                        SectionLabel(
                            title = stringResource(R.string.backup_files_to_save, prompt.filePaths.size),
                        )
                        GroupedSection {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 210.dp),
                            ) {
                                itemsIndexed(prompt.filePaths) { idx, path ->
                                    val (fileName, dirPath) = splitFilePath(path)
                                    val alreadyInStock = path in backupStatus.backedUpStockPaths
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                            Text(
                                                text = fileName,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            if (dirPath.isNotBlank()) {
                                                Text(
                                                    text = dirPath,
                                                    style = MonoTextStyle,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                        StatusBadge(
                                            text = stringResource(
                                                if (alreadyInStock) {
                                                    R.string.backup_tag_stock_saved
                                                } else {
                                                    R.string.backup_tag_new_stock
                                                },
                                            ),
                                            tone = if (alreadyInStock) StatusTone.OK else StatusTone.ACCENT,
                                        )
                                    }
                                    if (idx < prompt.filePaths.lastIndex) {
                                        GroupDivider(insetStart = 14.dp, insetEnd = 14.dp)
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(18.dp))

                        Button(
                            onClick = onConfirmWithBackup,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp),
                        ) {
                            Icon(
                                imageVector = AppIcons.Shield,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(
                                    if (prompt.errorMessage != null) {
                                        R.string.backup_action_retry
                                    } else {
                                        R.string.backup_action_backup_and_apply
                                    },
                                ),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }

                        Spacer(Modifier.height(8.dp))

                        OutlinedButton(
                            onClick = onConfirmWithoutBackup,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.backup_action_skip_and_apply),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }

                        Spacer(Modifier.height(4.dp))

                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = stringResource(R.string.cancel),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
