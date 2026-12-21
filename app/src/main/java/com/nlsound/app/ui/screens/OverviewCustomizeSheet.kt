package com.nlsound.app.ui.screens

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.nlsound.app.ui.OverviewCardId
import com.nlsound.app.ui.components.AppAdaptiveBottomSheet
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.DaxAddIconBadge
import com.nlsound.app.ui.components.DaxIconActionButton
import com.nlsound.app.ui.components.TonalIconContainer
import androidx.compose.runtime.remember
import androidx.compose.foundation.interaction.MutableInteractionSource
import com.nlsound.app.ui.components.expressive.ExpressivePressScale
import com.nlsound.app.ui.components.expressive.expressivePressScale
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.components.rememberSystemAnimationsEnabled

private data class OverviewCardMeta(
    val titleRes: Int,
    val descRes: Int,
    val icon: ImageVector,
)

private fun overviewCardMeta(id: OverviewCardId): OverviewCardMeta = when (id) {
    OverviewCardId.DOLBY_STUDIO -> OverviewCardMeta(
        titleRes = R.string.dolby_title,
        descRes = R.string.overview_card_dolby_desc,
        icon = AppIcons.SurroundSound,
    )
    OverviewCardId.SAFETY_AND_MIC -> OverviewCardMeta(
        titleRes = R.string.overview_card_safety_mic_title,
        descRes = R.string.overview_card_safety_mic_desc,
        icon = AppIcons.Shield,
    )
    OverviewCardId.AUDIO_PIPELINE -> OverviewCardMeta(
        titleRes = R.string.overview_card_pipeline_title,
        descRes = R.string.overview_card_pipeline_desc,
        icon = AppIcons.GraphicEq,
    )
    OverviewCardId.ACTIVE_TWEAKS -> OverviewCardMeta(
        titleRes = R.string.overview_card_tweaks_title,
        descRes = R.string.overview_card_tweaks_desc,
        icon = AppIcons.Tune,
    )
    OverviewCardId.AUDIOFLINGER_LIVE -> OverviewCardMeta(
        titleRes = R.string.overview_card_af_title,
        descRes = R.string.overview_card_af_desc,
        icon = AppIcons.Diagnostics,
    )
    OverviewCardId.HARDWARE_STACK -> OverviewCardMeta(
        titleRes = R.string.overview_card_hw_title,
        descRes = R.string.overview_card_hw_desc,
        icon = AppIcons.Memory,
    )
    OverviewCardId.TINYMIX_GAUGE -> OverviewCardMeta(
        titleRes = R.string.overview_card_tinymix_title,
        descRes = R.string.overview_card_tinymix_desc,
        icon = AppIcons.Layers,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun OverviewCustomizeSheet(
    activeCards: List<OverviewCardId>,
    dolbyAvailable: Boolean,
    onUpdateCards: (List<OverviewCardId>) -> Unit,
    onResetDefaults: () -> Unit,
    onDismiss: () -> Unit,
) {
    val haptics = rememberAppHaptics()
    val animationsEnabled = rememberSystemAnimationsEnabled()
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val fadeSpec: FiniteAnimationSpec<Float> =
        if (animationsEnabled) motion.fastEffectsSpec() else snap()
    val placementSpec: FiniteAnimationSpec<IntOffset> =
        if (animationsEnabled) motion.defaultSpatialSpec() else snap()

    val supportedAll = OverviewCardId.entries.filter { it != OverviewCardId.DOLBY_STUDIO || dolbyAvailable }
    val active = activeCards.filter { it in supportedAll }
    val available = supportedAll.filter { it !in active }

    AppAdaptiveBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.overview_customize_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = stringResource(R.string.overview_customize_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                val resetInteraction = remember { MutableInteractionSource() }
                TextButton(
                    onClick = {
                        haptics.reset()
                        onResetDefaults()
                    },
                    interactionSource = resetInteraction,
                    modifier = Modifier.expressivePressScale(resetInteraction, pressedScale = ExpressivePressScale.COMPACT),
                ) {
                    Text(stringResource(R.string.overview_customize_reset))
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "header_active") {
                    Text(
                        text = stringResource(R.string.overview_customize_active_header, active.size),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.primary,
                        modifier = Modifier.padding(top = 2.dp, bottom = 2.dp),
                    )
                }

                if (active.isEmpty()) {
                    item(key = "empty_active") {
                        Text(
                            text = stringResource(R.string.overview_customize_empty_active),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 6.dp),
                        )
                    }
                } else {
                    itemsIndexed(active, key = { _, id -> "active_${id.name}" }) { index, id ->
                        val meta = overviewCardMeta(id)
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem(fadeSpec, placementSpec, fadeSpec),
                            shape = MaterialTheme.shapes.large,
                            color = colors.surfaceContainerHigh,
                            border = BorderStroke(1.dp, colors.outlineVariant),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                TonalIconContainer(
                                    icon = meta.icon,
                                    containerColor = colors.secondaryContainer,
                                    contentColor = colors.onSecondaryContainer,
                                    size = 38.dp,
                                    iconSize = 18.dp,
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(1.dp),
                                ) {
                                    Text(
                                        text = stringResource(meta.titleRes),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = stringResource(meta.descRes),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    DaxIconActionButton(
                                        icon = AppIcons.ChevronUp,
                                        description = null,
                                        enabled = index > 0,
                                        animationsEnabled = animationsEnabled,
                                        modifier = Modifier.size(32.dp),
                                        containerColor = Color.Transparent,
                                        contentColor = MaterialTheme.colorScheme.onSurface,
                                        iconSize = 18.dp,
                                        iconPadding = 0.dp,
                                        onClick = {
                                            haptics.click()
                                            val next = active.toMutableList()
                                            val item = next.removeAt(index)
                                            next.add(index - 1, item)
                                            onUpdateCards(next)
                                        },
                                    )
                                    DaxIconActionButton(
                                        icon = AppIcons.ChevronDown,
                                        description = null,
                                        enabled = index < active.lastIndex,
                                        animationsEnabled = animationsEnabled,
                                        modifier = Modifier.size(32.dp),
                                        containerColor = Color.Transparent,
                                        contentColor = MaterialTheme.colorScheme.onSurface,
                                        iconSize = 18.dp,
                                        iconPadding = 0.dp,
                                        onClick = {
                                            haptics.click()
                                            val next = active.toMutableList()
                                            val item = next.removeAt(index)
                                            next.add(index + 1, item)
                                            onUpdateCards(next)
                                        },
                                    )
                                    DaxIconActionButton(
                                        icon = AppIcons.Close,
                                        description = null,
                                        animationsEnabled = animationsEnabled,
                                        modifier = Modifier.size(34.dp),
                                        containerColor = Color.Transparent,
                                        contentColor = MaterialTheme.colorScheme.error,
                                        iconSize = 18.dp,
                                        iconPadding = 0.dp,
                                        onClick = {
                                            haptics.click()
                                            onUpdateCards(active.filterNot { it == id })
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                if (available.isNotEmpty()) {
                    item(key = "header_available") {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.overview_customize_available_header),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 2.dp),
                        )
                    }

                    itemsIndexed(available, key = { _, id -> "avail_${id.name}" }) { _, id ->
                        val meta = overviewCardMeta(id)
                        val addInteraction = remember(id) { MutableInteractionSource() }
                        Surface(
                            onClick = {
                                haptics.click()
                                onUpdateCards(active + id)
                            },
                            interactionSource = addInteraction,
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem(fadeSpec, placementSpec, fadeSpec)
                                .expressivePressScale(addInteraction, pressedScale = ExpressivePressScale.CARD),
                            shape = MaterialTheme.shapes.large,
                            color = colors.surfaceContainerLow,
                            border = BorderStroke(1.dp, colors.outlineVariant),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                TonalIconContainer(
                                    icon = meta.icon,
                                    containerColor = colors.surfaceContainerHighest,
                                    contentColor = colors.onSurfaceVariant,
                                    size = 38.dp,
                                    iconSize = 18.dp,
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(1.dp),
                                ) {
                                    Text(
                                        text = stringResource(meta.titleRes),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = stringResource(meta.descRes),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                DaxAddIconBadge(modifier = Modifier.size(32.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}
