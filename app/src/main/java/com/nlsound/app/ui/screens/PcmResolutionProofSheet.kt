package com.nlsound.app.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.nlsound.core.audio.PcmOutputRoute
import com.nlsound.core.audio.PcmProofConfidence
import com.nlsound.core.audio.PcmRouteCapability
import com.nlsound.core.audio.PcmTruthReport

@Composable
internal fun PcmResolutionProofSheet(
    pcmTruth: PcmTruthReport,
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
                    icon = AppIcons.GraphicEq,
                    containerColor = cs.primaryContainer,
                    contentColor = cs.onPrimaryContainer,
                    size = 44.dp,
                    iconSize = 22.dp,
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.pcm_proof_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Text(
                        text = stringResource(R.string.pcm_proof_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                }
            }

            // Route proof cards
            listOf(PcmOutputRoute.WIRED, PcmOutputRoute.SPEAKER, PcmOutputRoute.USB).forEach { route ->
                val cap = pcmTruth.routes[route] ?: return@forEach
                PcmProofRouteCard(cap = cap)
            }

            // Float32 & busy cache summary
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = cs.surfaceContainerHigh.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.25f)),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = stringResource(
                            if (pcmTruth.playbackFloatSupported) R.string.pcm_proof_float_yes
                            else R.string.pcm_proof_float_no,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (pcmTruth.playbackFloatSupported) palette.ok else cs.onSurfaceVariant,
                        fontWeight = FontWeight.Medium,
                    )
                    if (pcmTruth.busyFallbackCount > 0) {
                        Text(
                            text = stringResource(R.string.pcm_proof_busy_note, pcmTruth.busyFallbackCount),
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PcmProofRouteCard(cap: PcmRouteCapability) {
    val palette = LocalStatusPalette.current
    val cs = MaterialTheme.colorScheme
    val routeTitle = when (cap.route) {
        PcmOutputRoute.WIRED -> stringResource(R.string.pcm_route_wired)
        PcmOutputRoute.SPEAKER -> stringResource(R.string.pcm_route_speaker)
        PcmOutputRoute.USB -> stringResource(R.string.pcm_route_usb)
    }
    val routeIcon = when (cap.route) {
        PcmOutputRoute.WIRED -> AppIcons.Headphones
        PcmOutputRoute.SPEAKER -> AppIcons.Speaker
        PcmOutputRoute.USB -> AppIcons.Memory
    }
    val (confLabel, confFg, confBg) = when (cap.confidence) {
        PcmProofConfidence.KERNEL_BE_PROVEN -> Triple(
            stringResource(R.string.pcm_proof_confidence_kernel),
            palette.ok,
            palette.okContainer,
        )
        PcmProofConfidence.USB_DESCRIPTOR_PROVEN -> Triple(
            stringResource(R.string.pcm_proof_confidence_usb),
            palette.ok,
            palette.okContainer,
        )
        PcmProofConfidence.ALSA_ENUM_PROVEN -> Triple(
            stringResource(R.string.pcm_proof_confidence_enum),
            cs.primary,
            cs.primaryContainer,
        )
        PcmProofConfidence.HAL_POLICY_PROVEN -> Triple(
            stringResource(R.string.pcm_proof_confidence_policy),
            cs.onSurfaceVariant,
            cs.surfaceContainerHighest,
        )
        PcmProofConfidence.FE_GENERIC_UNVERIFIED -> Triple(
            stringResource(R.string.pcm_proof_confidence_generic),
            palette.warn,
            palette.warnContainer,
        )
    }

    val xmlLabel = buildString {
        cap.currentXmlBitDepth?.let { append("${it}-bit") }
        cap.currentXmlSampleRate?.let {
            if (isNotEmpty()) append(" / ")
            append(if (it >= 1000 && it % 1000 == 0) "${it / 1000} kHz" else "${it / 1000.0} kHz")
        }
        if (isEmpty()) append("—")
    }
    val hwLabel = "${cap.maxBitDepth.bitWidth ?: "16"}-bit / ${formatProofRate(cap.maxSampleRate.hz)}"

    Surface(
        modifier = Modifier.fillMaxWidth(),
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
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = routeIcon,
                        contentDescription = null,
                        tint = cs.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = routeTitle,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
                StatusPill(
                    text = confLabel,
                    color = confFg,
                    containerColor = confBg,
                )
            }
            Text(
                text = stringResource(R.string.pcm_proof_xml_vs_hw, xmlLabel, hwLabel),
                style = MaterialTheme.typography.bodySmall.tabularMono(),
                color = cs.onSurface,
                fontWeight = FontWeight.Medium,
            )
            if (cap.connectedDeviceName != null) {
                val dacStr = "${cap.connectedMaxBitDepth?.bitWidth ?: "16"}-bit / ${formatProofRate(cap.connectedMaxSampleRate?.hz)}"
                Text(
                    text = stringResource(R.string.pcm_proof_usb_connected_line, cap.connectedDeviceName!!, dacStr),
                    style = MaterialTheme.typography.bodySmall.tabularMono(),
                    color = cs.primary,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            if (cap.evidenceSummary.isNotBlank()) {
                Text(
                    text = cap.evidenceSummary,
                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                    color = cs.onSurfaceVariant,
                )
            }
            if (cap.wireFormats.isNotEmpty()) {
                Text(
                    text = cap.wireFormats.joinToString(", "),
                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                    color = cs.onSurfaceVariant.copy(alpha = 0.8f),
                )
            }
        }
    }
}

private fun formatProofRate(hz: Int?): String = when (hz) {
    null -> "—"
    44100 -> "44.1 kHz"
    else -> if (hz % 1000 == 0) "${hz / 1000} kHz" else "${hz / 1000.0} kHz"
}
