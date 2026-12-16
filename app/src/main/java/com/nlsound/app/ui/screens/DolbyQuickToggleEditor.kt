package com.nlsound.app.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import com.nlsound.app.ui.components.DaxPredictiveModalSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.components.DolbyQuickToggleIcons
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.state.DaxTuneStateHolder
import com.nlsound.app.ui.state.QuickToggleId

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DolbyQuickToggleSheet(dax: DaxTuneStateHolder, onDismiss: () -> Unit) {
    val sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))
    DaxPredictiveModalSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        DolbyQuickToggleEditor(
            activeIds = dax.quickToggleIds,
            onMove = dax::moveQuickToggle,
            onRemove = dax::removeQuickToggle,
            onAdd = dax::addQuickToggle,
            onResetDefaults = dax::resetQuickTogglesToDefault,
        )
    }
}

/** DaxTune's Quick Controls sheet. Active means pinned, independent of each DSP block's power state. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DolbyQuickToggleEditor(
    activeIds: List<QuickToggleId>,
    onMove: (QuickToggleId, Int) -> Unit,
    onRemove: (QuickToggleId) -> Unit,
    onAdd: (QuickToggleId) -> Unit,
    onResetDefaults: () -> Unit,
) {
    val availableIds = remember(activeIds) {
        QuickToggleId.entries.filterNot { it in activeIds }
    }
    val haptics = rememberAppHaptics()
    val colors = MaterialTheme.colorScheme
    val placementSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
    val fadeSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.dax_quick_editor_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { haptics.reset(); onResetDefaults() }) {
                Text(stringResource(R.string.dax_quick_editor_defaults))
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxWidth().heightIn(max = 560.dp),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (activeIds.isNotEmpty()) {
                item(key = "header_active") {
                    Text(
                        text = stringResource(R.string.dax_quick_editor_active),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.primary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.animateItem(fadeSpec, placementSpec, fadeSpec).padding(bottom = 2.dp),
                    )
                }
                itemsIndexed(activeIds, key = { _, id -> "active_${id.name}" }) { index, id ->
                    Surface(
                        modifier = Modifier.fillMaxWidth().animateItem(fadeSpec, placementSpec, fadeSpec),
                        shape = RoundedCornerShape(18.dp),
                        color = colors.surfaceContainerLow,
                        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.45f)),
                    ) {
                        QuickToggleRow(id, active = true) { label ->
                            QuickToggleAction(
                                icon = DolbyQuickToggleIcons.ChevronUp,
                                description = stringResource(R.string.dax_quick_editor_move_up, label),
                                enabled = index > 0,
                                onClick = { haptics.click(); onMove(id, -1) },
                            )
                            QuickToggleAction(
                                icon = DolbyQuickToggleIcons.ChevronDown,
                                description = stringResource(R.string.dax_quick_editor_move_down, label),
                                enabled = index < activeIds.lastIndex,
                                onClick = { haptics.click(); onMove(id, 1) },
                            )
                            QuickToggleAction(
                                icon = DolbyQuickToggleIcons.Minus,
                                description = stringResource(R.string.dax_quick_editor_remove, label),
                                containerColor = colors.errorContainer,
                                contentColor = colors.onErrorContainer,
                                onClick = { haptics.click(); onRemove(id) },
                            )
                        }
                    }
                }
            }

            if (availableIds.isNotEmpty()) {
                item(key = "header_available") {
                    Text(
                        text = stringResource(R.string.dax_quick_editor_available),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.animateItem(fadeSpec, placementSpec, fadeSpec).padding(top = 8.dp, bottom = 2.dp),
                    )
                }
                items(availableIds, key = { id -> "available_${id.name}" }) { id ->
                    Surface(
                        onClick = { haptics.click(); onAdd(id) },
                        modifier = Modifier.fillMaxWidth().animateItem(fadeSpec, placementSpec, fadeSpec),
                        shape = RoundedCornerShape(18.dp),
                        color = colors.surfaceContainerLowest,
                        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.4f)),
                    ) {
                        QuickToggleRow(id, active = false) {
                            Icon(
                                imageVector = DolbyQuickToggleIcons.Plus,
                                contentDescription = stringResource(R.string.dax_quick_editor_add),
                                tint = colors.onPrimaryContainer,
                                modifier = Modifier.padding(9.dp).size(30.dp)
                                    .background(colors.primaryContainer, CircleShape).padding(8.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickToggleRow(
    id: QuickToggleId,
    active: Boolean,
    actions: @Composable (label: String) -> Unit,
) {
    val label = localizedQuickToggleLabel(id)
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = DolbyQuickToggleIcons.forQuickToggle(id),
            contentDescription = null,
            tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(19.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(start = 10.dp, end = 4.dp),
        )
        actions(label)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun QuickToggleAction(
    icon: ImageVector,
    description: String,
    enabled: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit,
) {
    val tint by animateColorAsState(
        targetValue = if (enabled) contentColor else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "quickToggleActionTint",
    )
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = tint,
            modifier = Modifier.size(30.dp).background(containerColor, CircleShape).padding(8.dp),
        )
    }
}
