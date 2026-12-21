package com.nlsound.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.ExpressiveActionButtonGroup
import com.nlsound.app.ui.components.ExpressiveActionItem
import com.nlsound.app.ui.components.ExpressiveButtonStyle
import com.nlsound.app.ui.components.OverviewCardHeader
import com.nlsound.app.ui.components.expressive.BadgeTone
import com.nlsound.app.ui.components.expressive.ExpressivePressScale
import com.nlsound.app.ui.components.expressive.expressivePressScale
import com.nlsound.app.ui.components.expressive.ExpressiveCard
import com.nlsound.app.ui.components.expressive.SegmentedPillBar
import com.nlsound.app.ui.components.expressive.StatusBadge
import com.nlsound.app.ui.state.DaxTuneStateHolder
import com.nlsound.app.ui.theme.tabularMono

@Composable
internal fun DolbySubScreenBackBar(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val backInteraction = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
        IconButton(
            onClick = onBack,
            interactionSource = backInteraction,
            colors = IconButtonDefaults.iconButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ),
            modifier = Modifier
                .size(40.dp)
                .expressivePressScale(backInteraction, pressedScale = ExpressivePressScale.COMPACT),
        ) {
            Icon(
                imageVector = AppIcons.ArrowBack,
                contentDescription = stringResource(R.string.action_back),
                modifier = Modifier.size(20.dp),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun DolbyDspEntryCard(
    onOpenDsp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ExpressiveCard(
        modifier = modifier.fillMaxWidth(),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        onClick = onOpenDsp,
    ) {
        OverviewCardHeader(
            icon = AppIcons.GraphicEq,
            title = stringResource(R.string.dax_subtab_dsp),
            subtitle = "EQ · PEQ · MBDRC · ${stringResource(R.string.dsp_cat_stage)} · ${stringResource(R.string.dsp_cat_props)}",
            iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
            iconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            trailing = {
                Icon(
                    imageVector = AppIcons.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            },
        )
    }
}

@Composable
internal fun DolbyPresetsXmlCard(
    dax: DaxTuneStateHolder,
    onOpenPresets: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val diffCount = dax.currentDiff.entries.size
    val presetsCount = dax.savedPresets.size
    val baseLayerLabel = stringResource(
        if (dax.useOemStockAsBase) R.string.dax_base_oem else R.string.dax_base_active,
    )
    val xmlFileName = dax.env?.activeXmlPath?.substringAfterLast('/').orEmpty()
    val panicMsg = stringResource(R.string.dax_panic_done)

    ExpressiveCard(
        modifier = modifier.fillMaxWidth(),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        onClick = onOpenPresets,
    ) {
        OverviewCardHeader(
            icon = AppIcons.Layers,
            title = "${stringResource(R.string.dax_subtab_presets)} · XML",
            subtitle = listOfNotNull(
                if (presetsCount > 0) "$presetsCount" else null,
                xmlFileName.ifBlank { null },
            ).joinToString(" · ").ifBlank { baseLayerLabel },
            subtitleMono = true,
            iconContainerColor = MaterialTheme.colorScheme.secondaryContainer,
            iconContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            trailing = {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (diffCount > 0) {
                        StatusBadge(
                            text = "+$diffCount",
                            tone = BadgeTone.WARNING,
                            mono = true,
                        )
                    }
                    Icon(
                        imageVector = AppIcons.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            },
        )
        if (!dax.oemStockXmlRaw.isNullOrBlank()) {
            Spacer(Modifier.height(10.dp))
            SegmentedPillBar(
                options = listOf(
                    stringResource(R.string.dax_base_active),
                    stringResource(R.string.dax_base_oem),
                ),
                selectedIndex = if (dax.useOemStockAsBase) 1 else 0,
                onSelected = { dax.switchBaseLayer(it == 1) },
                height = 38.dp,
            )
        }
        if (diffCount > 0) {
            Spacer(Modifier.height(10.dp))
            ExpressiveActionButtonGroup(
                items = listOf(
                    ExpressiveActionItem(
                        label = stringResource(R.string.dax_action_panic_restore),
                        style = ExpressiveButtonStyle.OUTLINED_ERROR,
                        isDestructive = true,
                        onClick = { dax.panicRestoreLive(panicMsg) },
                    ),
                ),
                height = 40.dp,
            )
        }
    }
}
