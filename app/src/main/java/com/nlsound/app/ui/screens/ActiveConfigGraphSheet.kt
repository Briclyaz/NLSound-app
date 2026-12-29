package com.nlsound.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.components.AppAdaptiveBottomSheet
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.StatusPill
import com.nlsound.app.ui.components.TonalIconContainer
import com.nlsound.app.ui.theme.LocalStatusPalette
import com.nlsound.app.ui.theme.tabularMono
import com.nlsound.core.audio.ActiveConfigDomainReport
import com.nlsound.core.audio.ActiveConfigGraph
import com.nlsound.core.audio.ConfigDomain
import com.nlsound.core.audio.ConfigProofSource

@Composable
internal fun ActiveConfigGraphSheet(
    graph: ActiveConfigGraph,
    onDismiss: () -> Unit,
) {
    val palette = LocalStatusPalette.current
    val cs = MaterialTheme.colorScheme

    AppAdaptiveBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TonalIconContainer(
                    icon = AppIcons.Layers,
                    containerColor = cs.primaryContainer,
                    contentColor = cs.onPrimaryContainer,
                    size = 44.dp,
                    iconSize = 22.dp,
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.cfg_graph_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(R.string.cfg_graph_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                }
            }

            // Kernel ALSA Control Truth Summary Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = cs.surfaceContainerHigh.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.25f)),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.cfg_graph_alsa_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        StatusPill(
                            text = stringResource(
                                if (graph.kernelControlProbed) R.string.cfg_graph_alsa_kernel
                                else R.string.cfg_graph_alsa_tinymix,
                            ),
                            color = if (graph.kernelControlProbed) palette.ok else cs.onSurfaceVariant,
                            containerColor = if (graph.kernelControlProbed) palette.okContainer else cs.surfaceContainerHighest,
                        )
                    }
                    Text(
                        text = stringResource(
                            R.string.cfg_graph_alsa_stats,
                            graph.totalAlsaControls,
                            graph.writableAlsaControls,
                            graph.readOnlyOrLockedSkipped,
                        ),
                        style = MaterialTheme.typography.bodySmall.tabularMono(),
                        color = cs.onSurfaceVariant,
                    )
                    if (graph.soundCardName.isNotBlank()) {
                        Text(
                            text = graph.soundCardName,
                            style = MaterialTheme.typography.labelSmall.tabularMono(),
                            color = cs.onSurfaceVariant.copy(alpha = 0.85f),
                        )
                    }
                }
            }

            // Per-domain active config cards
            graph.domains.forEach { domain ->
                if (domain.activePaths.isNotEmpty() || domain.skippedPaths.isNotEmpty()) {
                    ConfigDomainCard(domain = domain)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ConfigDomainCard(domain: ActiveConfigDomainReport) {
    val palette = LocalStatusPalette.current
    val cs = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    var showSkipped by remember(domain.domain) { mutableStateOf(false) }

    val title = when (domain.domain) {
        ConfigDomain.AUDIO_POLICY -> stringResource(R.string.cfg_graph_domain_policy)
        ConfigDomain.VOLUME_TABLES -> stringResource(R.string.cfg_graph_domain_volumes)
        ConfigDomain.RESOURCE_MANAGER -> stringResource(R.string.cfg_graph_domain_rm)
        ConfigDomain.MIXER_PATHS -> stringResource(R.string.cfg_graph_domain_mixer)
        ConfigDomain.AUDIO_EFFECTS -> stringResource(R.string.cfg_graph_domain_effects)
        ConfigDomain.ACDB_CALIBRATION -> stringResource(R.string.cfg_graph_domain_acdb)
    }

    val (proofLabel, proofFg, proofBg) = when (domain.proofSource) {
        ConfigProofSource.DUMPSYS_AUDIO_POLICY -> Triple(
            stringResource(R.string.cfg_graph_proof_dumpsys),
            palette.ok,
            palette.okContainer,
        )
        ConfigProofSource.XI_INCLUDE_GRAPH -> Triple(
            stringResource(R.string.cfg_graph_proof_xi_include),
            palette.ok,
            palette.okContainer,
        )
        ConfigProofSource.LIVE_HAL_OPEN_FD -> Triple(
            stringResource(R.string.cfg_graph_proof_live_hal_fd),
            palette.ok,
            palette.okContainer,
        )
        ConfigProofSource.CALFILE_SYSTEM_PROP -> Triple(
            stringResource(R.string.cfg_graph_proof_calfile_prop),
            palette.ok,
            palette.okContainer,
        )
        ConfigProofSource.PAL_ODM_OVERRIDE -> Triple(
            stringResource(R.string.cfg_graph_proof_odm),
            palette.ok,
            palette.okContainer,
        )
        ConfigProofSource.PAL_CARD_VARIANT -> Triple(
            stringResource(R.string.cfg_graph_proof_card),
            cs.primary,
            cs.primaryContainer,
        )
        ConfigProofSource.LIVE_KERNEL_MATCH -> Triple(
            stringResource(R.string.cfg_graph_proof_live_match),
            palette.ok,
            palette.okContainer,
        )
        ConfigProofSource.AOSP_SEARCH_ORDER -> Triple(
            stringResource(R.string.cfg_graph_proof_aosp),
            cs.onSurfaceVariant,
            cs.surfaceContainerHighest,
        )
        ConfigProofSource.FALLBACK_ALL -> Triple(
            stringResource(R.string.cfg_graph_proof_fallback),
            palette.warn,
            palette.warnContainer,
        )
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = motion.defaultSpatialSpec()),
        shape = RoundedCornerShape(16.dp),
        color = cs.surfaceContainer,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.25f)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                StatusPill(
                    text = proofLabel,
                    color = proofFg,
                    containerColor = proofBg,
                )
            }

            domain.activePaths.forEach { path ->
                Text(
                    text = path,
                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                    color = cs.onSurface,
                )
            }

            if (domain.skippedPaths.isNotEmpty()) {
                val haptics = com.nlsound.app.ui.components.rememberAppHaptics()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            haptics.tick()
                            showSkipped = !showSkipped
                        }
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.cfg_graph_skipped_count, domain.skippedPaths.size),
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant,
                        fontWeight = FontWeight.Medium,
                    )
                    com.nlsound.app.ui.components.expressive.ExpressiveExpandChevron(
                        expanded = showSkipped,
                        tint = cs.onSurfaceVariant,
                        size = 18.dp,
                    )
                }
                com.nlsound.app.ui.components.expressive.ExpressiveExpandable(
                    visible = showSkipped,
                ) {
                    Column(
                        modifier = Modifier.padding(top = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        domain.skippedPaths.forEach { path ->
                            Text(
                                text = path,
                                style = MaterialTheme.typography.labelSmall.tabularMono(),
                                color = cs.onSurfaceVariant.copy(alpha = 0.72f),
                            )
                        }
                    }
                }
            }
        }
    }
}
