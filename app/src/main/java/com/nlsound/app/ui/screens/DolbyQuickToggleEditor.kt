package com.nlsound.app.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.nlsound.app.ui.components.DaxPredictiveModalSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.components.DaxAddIconBadge
import com.nlsound.app.ui.components.AppAdaptiveBottomSheet
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.DaxIconActionButton
import com.nlsound.app.ui.components.DolbyQuickToggleIcons
import com.nlsound.app.ui.components.expressive.ExpressivePressScale
import com.nlsound.app.ui.components.expressive.expressivePressScale
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.state.DaxTuneStateHolder
import com.nlsound.app.ui.state.QuickToggleId
import com.nlsound.app.ui.theme.extendedColors
import androidx.compose.foundation.layout.navigationBarsPadding

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DolbyQuickToggleSheet(dax: DaxTuneStateHolder, onDismiss: () -> Unit) {
    AppAdaptiveBottomSheet(
        onDismissRequest = onDismiss,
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
    val animationsEnabled = com.nlsound.app.ui.components.rememberSystemAnimationsEnabled()
    val colors = MaterialTheme.colorScheme
    val placementSpec = if (animationsEnabled) MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>() else androidx.compose.animation.core.snap()
    val fadeSpec = if (animationsEnabled) MaterialTheme.motionScheme.fastEffectsSpec<Float>() else androidx.compose.animation.core.snap()

    Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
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
            val resetInteraction = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
            TextButton(
                onClick = { haptics.reset(); onResetDefaults() },
                interactionSource = resetInteraction,
                modifier = Modifier.expressivePressScale(resetInteraction, pressedScale = ExpressivePressScale.COMPACT),
            ) {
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
                        shape = MaterialTheme.shapes.large,
                        color = colors.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.extendedColors.cardBorder),
                    ) {
                        QuickToggleRow(id, active = true) { label ->
                            DaxIconActionButton(
                                icon = AppIcons.ChevronUp,
                                description = stringResource(R.string.dax_quick_editor_move_up, label),
                                enabled = index > 0,
                                onClick = { haptics.click(); onMove(id, -1) },
                            )
                            DaxIconActionButton(
                                icon = AppIcons.ChevronDown,
                                description = stringResource(R.string.dax_quick_editor_move_down, label),
                                enabled = index < activeIds.lastIndex,
                                onClick = { haptics.click(); onMove(id, 1) },
                            )
                            DaxIconActionButton(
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
                    val addInteraction = androidx.compose.runtime.remember(id) { androidx.compose.foundation.interaction.MutableInteractionSource() }
                    Surface(
                        onClick = { haptics.click(); onAdd(id) },
                        interactionSource = addInteraction,
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem(fadeSpec, placementSpec, fadeSpec)
                            .expressivePressScale(addInteraction, pressedScale = ExpressivePressScale.CARD),
                        shape = MaterialTheme.shapes.large,
                        color = colors.surfaceContainerLowest,
                        border = BorderStroke(1.dp, MaterialTheme.extendedColors.cardBorder),
                    ) {
                        QuickToggleRow(id, active = false) {
                            DaxAddIconBadge(
                                modifier = Modifier.padding(9.dp).size(30.dp),
                                contentDescription = stringResource(R.string.dax_quick_editor_add),
                                icon = AppIcons.Add,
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
