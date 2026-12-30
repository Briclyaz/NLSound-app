package com.nlsound.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.BentoCard
import com.nlsound.app.ui.components.ExpressiveConnectedToggleGroup
import com.nlsound.app.ui.components.ExpressiveDropdownOption
import com.nlsound.app.ui.components.ExpressiveDropdownSelector
import com.nlsound.app.ui.components.ExpressiveLoadingIndicator
import com.nlsound.app.ui.components.ExpressiveScreenTopBar
import com.nlsound.app.ui.components.ExpressiveSlider
import com.nlsound.app.ui.components.ExpressiveSwitch
import com.nlsound.app.ui.components.ExpressiveTopBarBackButton
import com.nlsound.app.ui.components.ExpressiveTopBarIconButton
import com.nlsound.app.ui.components.expressive.ExpressiveExpandChevron
import com.nlsound.app.ui.components.expressive.ExpressiveExpandable
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.infographics.AcdbIirResponseChart
import com.nlsound.app.ui.infographics.AcdbLinearPhaseFirChart
import com.nlsound.app.ui.infographics.AcdbSpeakerProtectionChart
import com.nlsound.app.ui.infographics.formatFrequencyValue
import com.nlsound.app.ui.infographics.formatSignedDbValue
import com.nlsound.app.ui.state.AmpTunerUiState
import com.nlsound.app.ui.theme.LocalStatusPalette
import com.nlsound.app.ui.theme.tabularMono
import com.nlsound.core.audio.acdb.codec.RbjFilterSpec
import com.nlsound.core.audio.acdb.codec.RbjFilterType
import com.nlsound.core.audio.acdb.tuner.AcdbEqChartModel
import com.nlsound.core.audio.acdb.tuner.AcdbSpeakerProtChartModel
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import com.nlsound.app.ui.infographics.LocalShowStockCurve
import com.nlsound.core.smartpa.model.AmpMonitorProfile
import com.nlsound.core.smartpa.model.AmpMonitorZone
import com.nlsound.core.smartpa.codec.awinic.AwinicAcfCodec
import com.nlsound.core.smartpa.codec.cirrus.CirrusCsplDspCodec
import com.nlsound.core.smartpa.codec.tfa.TfaSpeakerBoostCodec
import com.nlsound.core.smartpa.model.AmpBiquadBand
import com.nlsound.core.smartpa.model.AmpCapabilityCategory
import com.nlsound.core.smartpa.model.AmpChannelRole
import com.nlsound.core.smartpa.model.AmpDspFirBlock
import com.nlsound.core.smartpa.model.AmpControlValueType
import com.nlsound.core.smartpa.model.AmpDspEqBank
import com.nlsound.core.smartpa.model.AmpDspModuleToggle
import com.nlsound.core.smartpa.model.AmpFilterType
import com.nlsound.core.smartpa.model.AmpPostEffectProfile
import com.nlsound.core.smartpa.model.AmpSpeakerProtFlag
import com.nlsound.core.smartpa.model.AmpSpeakerProtSummary
import com.nlsound.core.smartpa.model.AmpTunableParam
import com.nlsound.core.smartpa.recipe.AmpPatchRecipe
import java.util.Locale
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.roundToInt

private val PEQ_FILTER_TYPES = listOf(
    AmpFilterType.HPF,
    AmpFilterType.LPF,
    AmpFilterType.PEAKING,
    AmpFilterType.LOW_SHELF,
    AmpFilterType.HIGH_SHELF,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun AmpTunerScreen(
    state: AmpTunerUiState,
    currentRecipe: AmpPatchRecipe?,
    hasPendingChanges: Boolean,
    detailedMode: Boolean,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onSelectProfile: (String) -> Unit,
    onSelectChip: (Int?) -> Unit,
    onUpdateFirmwareParam: (AmpTunableParam, String) -> Unit,
    onUpdateLiveParam: (AmpTunableParam, String) -> Unit,
    onUpdateBqfbBand: (
        bank: AmpDspEqBank,
        slotIndex: Int,
        channelBank: Int,
        stockBand: AmpBiquadBand?,
        newType: AmpFilterType,
        newFreqHz: Double,
        newGainDb: Double,
        newQ: Double,
        newBypassed: Boolean,
    ) -> Unit,
    onFlattenBqfbChannel: (AmpDspEqBank, Int?) -> Unit,
    onResetBqfbChannel: (AmpDspEqBank, Int?) -> Unit,
    onUpdateSpeakerProtFlag: (AmpSpeakerProtSummary, AmpSpeakerProtFlag, Boolean) -> Unit,
    onUpdateSpeakerProtWord: (sourcePath: String, poolHex: String, keyPrefix: String, wordIndex: Int, newValue: Int, stockValue: Int) -> Unit,
    onResetSpeakerProtBlock: (AmpSpeakerProtSummary) -> Unit,
    onUpdateFirBlock: (AmpDspFirBlock, Boolean, Boolean, Double, List<Double>) -> Unit = { _, _, _, _, _ -> },
    onResetFirBlock: (AmpDspFirBlock) -> Unit = {},
    onUpdateDspModuleToggle: (AmpDspModuleToggle, Boolean) -> Unit = { _, _ -> },
    onUpdatePostEffectU32: (sourcePath: String, poolHex: String, offsets: List<Int>, newValue: Int, stockValue: Int) -> Unit = { _, _, _, _, _ -> },
    onUpdatePostEffectF32: (sourcePath: String, poolHex: String, offsets: List<Int>, newValue: Double, stockValue: Double) -> Unit = { _, _, _, _, _ -> },
    onUpdatePostEffectBiquad: (sourcePath: String, poolHex: String, entryOff: Int, filterTypeName: String, freqHz: Double, gainDb: Double, q: Double, bypassed: Boolean, isStock: Boolean) -> Unit = { _, _, _, _, _, _, _, _, _ -> },
    onResetPostEffectProfile: (AmpPostEffectProfile) -> Unit = {},
    onOpenAcdbTuner: () -> Unit = {},
    onUpdateMonitorFlag: (AmpMonitorProfile, Int, Boolean, Boolean) -> Unit = { _, _, _, _ -> },
    onUpdateMonitorZoneField: (AmpMonitorProfile, Boolean, Int, String, Int, Int) -> Unit = { _, _, _, _, _, _ -> },
    onApplyLiveNow: () -> Unit,
    onResetAll: () -> Unit,
    onReviewAndApply: () -> Unit,
    onOpenInspector: () -> Unit,
) {
    val haptics = rememberAppHaptics()
    val palette = LocalStatusPalette.current
    val cs = MaterialTheme.colorScheme
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    var serviceCardExpanded by remember { mutableStateOf(false) }
    var profileServiceExpanded by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            ExpressiveScreenTopBar(
                title = stringResource(R.string.amp_tuner_title),
                subtitle = state.workspace?.family?.takeIf { it.name != "UNKNOWN" }?.name,
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    ExpressiveTopBarBackButton(onClick = { haptics.click(); onBack() })
                },
                actions = {
                    if (currentRecipe?.hasActiveOperations == true) {
                        ExpressiveTopBarIconButton(
                            onClick = { haptics.click(); onResetAll() },
                            icon = AppIcons.Restore,
                            contentDescription = stringResource(R.string.amp_tuner_reset_param),
                        )
                    }
                    ExpressiveTopBarIconButton(
                        onClick = { haptics.click(); onOpenInspector() },
                        icon = AppIcons.Tune,
                        contentDescription = stringResource(R.string.amp_tuner_inspector_title),
                    )
                    ExpressiveTopBarIconButton(
                        onClick = { haptics.click(); onRefresh() },
                        icon = AppIcons.Refresh,
                        contentDescription = stringResource(R.string.amp_tuner_title),
                    )
                },
            )
        },
        bottomBar = {
            if (hasPendingChanges) {
                Surface(
                    tonalElevation = 3.dp,
                    shadowElevation = 6.dp,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val fwCount = currentRecipe?.binaryOps?.count { it.enabled } ?: 0
                        val liveCount = (currentRecipe?.liveControls?.size ?: 0) + (currentRecipe?.sysfsOverrides?.size ?: 0)
                        Text(
                            text = stringResource(R.string.amp_tuner_pending_fmt, fwCount, liveCount),
                            style = MaterialTheme.typography.labelLarge.tabularMono(),
                            color = cs.onSurface,
                        )
                        Button(
                            onClick = { haptics.click(); onReviewAndApply() },
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Text(stringResource(R.string.amp_tuner_review_apply))
                        }
                    }
                }
            }
        },
        modifier = Modifier.fillMaxSize(),
    ) { innerPadding ->
        val ws = state.workspace
        when {
            state.isLoading && ws == null -> {
                Column(
                    modifier = Modifier.fillMaxSize().padding(innerPadding),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    ExpressiveLoadingIndicator(size = 48.dp)
                }
            }
            ws == null -> {
                Column(
                    modifier = Modifier.fillMaxSize().padding(innerPadding).padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = state.errorMessage ?: stringResource(R.string.amp_tuner_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        color = cs.onSurfaceVariant,
                    )
                }
            }
            else -> {
                val visibleProfiles = remember(ws.profiles, detailedMode) {
                    if (detailedMode) {
                        ws.profiles
                    } else {
                        ws.profiles
                            .filter { p -> !p.isServiceOrTest && p.params.any { !it.isServiceOrUnknown } }
                            .ifEmpty { ws.profiles.filterNot { it.isServiceOrTest }.ifEmpty { ws.profiles } }
                    }
                }
                val activeProfile = visibleProfiles.firstOrNull { it.name == state.selectedProfileName }
                    ?: visibleProfiles.firstOrNull()
                val overrideMap = currentRecipe?.binaryOps?.associateBy { it.id }.orEmpty()
                val liveOverrideMap = currentRecipe?.liveControls?.associateBy { it.controlName }.orEmpty()

                val primaryLive = ws.liveParams.filterNot { it.isServiceOrUnknown }
                val serviceLive = ws.liveParams.filter { it.isServiceOrUnknown }
                val perChipIndices = activeProfile?.params
                    ?.mapNotNull { it.chipIndex }
                    ?.distinct()
                    ?.sorted()
                    .orEmpty()
                val showChipSelector = perChipIndices.size > 1
                val effectiveChipIndex = if (showChipSelector) {
                    state.selectedChipIndex?.takeIf { it in perChipIndices } ?: perChipIndices.first()
                } else {
                    null
                }
                val profileFiltered = activeProfile?.params?.filter { p ->
                    effectiveChipIndex == null || p.chipIndex == null || p.chipIndex == effectiveChipIndex
                }.orEmpty()
                val primaryProfile = profileFiltered.filterNot { it.isServiceOrUnknown }
                val serviceProfile = profileFiltered.filter { it.isServiceOrUnknown }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .nestedScroll(scrollBehavior.nestedScrollConnection)
                        .padding(innerPadding),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // 1. Hardware & Live Telemetry Bento Hero Card
                    item(key = "telemetry") {
                        BentoCard(modifier = Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                val modelLabel = ws.chips.firstOrNull()?.modelName?.ifBlank { ws.family.name } ?: ws.family.name
                                AmpSectionHeader(
                                    title = stringResource(R.string.amp_tuner_telemetry_title),
                                    subtitle = if (ws.chips.size > 1) "${ws.chips.size}× $modelLabel" else modelLabel,
                                )
                                if (ws.chips.isNotEmpty()) {
                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        ws.chips.forEach { chip ->
                                            val tel = ws.telemetry.firstOrNull { it.chipIndex == chip.chipIndex }
                                            val re0Val = tel?.re0MilliOhm
                                            val reMinVal = tel?.reMinMilliOhm
                                            val reMaxVal = tel?.reMaxMilliOhm
                                            val inRange = re0Val != null &&
                                                (reMinVal == null || re0Val >= reMinVal) &&
                                                (reMaxVal == null || re0Val <= reMaxVal)
                                            Surface(
                                                shape = RoundedCornerShape(14.dp),
                                                color = cs.surfaceContainerHigh,
                                                modifier = Modifier.weight(1f, fill = true),
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                                ) {
                                                    Text(
                                                        text = stringResource(channelRoleLabelRes(chip.channelRole)),
                                                        style = MaterialTheme.typography.labelMedium,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    if (re0Val != null) {
                                                        Text(
                                                            text = String.format(Locale.US, "%.2f Ω", re0Val / 1000f),
                                                            style = MaterialTheme.typography.titleMedium.tabularMono(),
                                                            fontWeight = FontWeight.Bold,
                                                            color = if (inRange) palette.ok else palette.warn,
                                                        )
                                                    } else if (chip.fwState.isNotBlank()) {
                                                        Text(
                                                            text = chip.fwState,
                                                            style = MaterialTheme.typography.labelMedium.tabularMono(),
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = cs.primary,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    }
                                                    if (tel?.tempCelsius != null || tel?.f0Hz != null || tel?.maxExcursionMm != null) {
                                                        val metrics = buildList {
                                                            tel.f0Hz?.let { add(String.format(Locale.US, "F0 %.0f Hz", it)) }
                                                            tel.tempCelsius?.let { add(String.format(Locale.US, "%.0f °C", it)) }
                                                            tel.maxExcursionMm?.let { add(String.format(Locale.US, "%.2f mm", it)) }
                                                        }.joinToString(" · ")
                                                        Text(
                                                            text = metrics,
                                                            style = MaterialTheme.typography.labelSmall.tabularMono(),
                                                            color = cs.onSurfaceVariant,
                                                        )
                                                    }
                                                    if (detailedMode && re0Val != null && chip.fwState.isNotBlank()) {
                                                        Text(
                                                            text = chip.fwState,
                                                            style = MaterialTheme.typography.labelSmall.tabularMono(),
                                                            color = cs.onSurfaceVariant,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    }
                                                    if (detailedMode && reMinVal != null && reMaxVal != null) {
                                                        Text(
                                                            text = String.format(Locale.US, "%.1f–%.1f Ω", reMinVal / 1000f, reMaxVal / 1000f),
                                                            style = MaterialTheme.typography.labelSmall.tabularMono(),
                                                            color = cs.onSurfaceVariant,
                                                        )
                                                    }
                                                    if (detailedMode && chip.busAddress.isNotBlank()) {
                                                        Text(
                                                            text = chip.busAddress,
                                                            style = MaterialTheme.typography.labelSmall.tabularMono(),
                                                            color = cs.onSurfaceVariant,
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                if (detailedMode && ws.firmwareFiles.isNotEmpty()) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        ws.firmwareFiles.forEach { fw ->
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = if (fw.validHeader) palette.ok.copy(alpha = 0.14f) else palette.warn.copy(alpha = 0.14f),
                                            ) {
                                                val badgeStatus = if (fw.validHeader) {
                                                    if (fw.formatTag.isNotBlank() && !fw.formatTag.contains("CRC", ignoreCase = true) &&
                                                        fw.family == com.nlsound.core.smartpa.model.AmpFamily.CIRRUS_CS35L
                                                    ) {
                                                        fw.formatTag
                                                    } else {
                                                        "CRC OK"
                                                    }
                                                } else {
                                                    "CHECK"
                                                }
                                                Text(
                                                    text = "${fw.path.substringAfterLast('/')} · $badgeStatus",
                                                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                                                    color = if (fw.validHeader) palette.ok else palette.warn,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 1b. Hint card when vendor SmartPA DSP lives inside ACDB (split architecture)
                    if (state.hasAcdbSmartPaDsp) {
                        item(key = "acdb_smartpa_redirect") {
                            BentoCard(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = stringResource(R.string.amp_tuner_acdb_redirect_title),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = cs.onSurface,
                                        modifier = Modifier.weight(1f),
                                    )
                                    FilledTonalButton(
                                        onClick = { haptics.click(); onOpenAcdbTuner() },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    ) {
                                        Text(stringResource(R.string.amp_tuner_acdb_redirect_btn), style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }

                    // 2. Canonical Parametric Equalizer Card (BQFB)
                    if (ws.dspEqBanks.isNotEmpty()) {
                        item(key = "speaker_peq") {
                            SpeakerParametricEqCard(
                                banks = ws.dspEqBanks,
                                currentRecipe = currentRecipe,
                                detailedMode = detailedMode,
                                onUpdateBand = onUpdateBqfbBand,
                                onFlattenChannel = onFlattenBqfbChannel,
                                onResetChannel = onResetBqfbChannel,
                            )
                        }
                    }

                    // 3. Speaker Protection Card (SpeakerBoost)
                    if (ws.speakerProtBlocks.isNotEmpty()) {
                        item(key = "speaker_prot") {
                            SpeakerProtCard(
                                blocks = ws.speakerProtBlocks,
                                eqBanks = ws.dspEqBanks,
                                currentRecipe = currentRecipe,
                                detailedMode = detailedMode,
                                onUpdateFlag = onUpdateSpeakerProtFlag,
                                onUpdateWord = onUpdateSpeakerProtWord,
                                onUpdateBqfbBand = onUpdateBqfbBand,
                                onResetBlock = onResetSpeakerProtBlock,
                            )
                        }
                    }

                    // 3b. Linear-Phase FIR Filter Card (when audio-path FIR exists in firmware, e.g. CS35L41B CSPL)
                    if (ws.dspFirBlocks.isNotEmpty()) {
                        item(key = "speaker_fir") {
                            SpeakerLinearPhaseFirCard(
                                blocks = ws.dspFirBlocks,
                                currentRecipe = currentRecipe,
                                detailedMode = detailedMode,
                                onUpdateFir = onUpdateFirBlock,
                                onResetFir = onResetFirBlock,
                            )
                        }
                    }

                    // 3c. Multi-Band DRC & Post-Effect Card (e.g. CS35L56 3-band MBDRC, TFA PostEffect)
                    if (ws.postEffectProfiles.isNotEmpty()) {
                        item(key = "dsp_post_effect") {
                            DspPostEffectCard(
                                profiles = ws.postEffectProfiles,
                                moduleToggles = ws.dspModuleToggles,
                                currentRecipe = currentRecipe,
                                detailedMode = detailedMode,
                                onUpdateModuleToggle = onUpdateDspModuleToggle,
                                onUpdateU32 = onUpdatePostEffectU32,
                                onUpdateF32 = onUpdatePostEffectF32,
                                onUpdateBiquad = onUpdatePostEffectBiquad,
                                onResetProfile = onResetPostEffectProfile,
                            )
                        }
                    }

                    // 3a. Secondary DSP Post-Effect Module Toggles (e.g., afe_aw_rx_module)
                    if (ws.dspModuleToggles.isNotEmpty()) {
                        item(key = "dsp_module_toggles") {
                            BentoCard(modifier = Modifier.fillMaxWidth()) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ws.dspModuleToggles.forEach { toggle ->
                                        val effectiveEnabled = currentRecipe?.binaryOps
                                            ?.firstOrNull { it.id == toggle.id && it.enabled }
                                            ?.let { (it.intValue ?: 0L) != 0L }
                                            ?: toggle.enabled
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = stringResource(R.string.amp_tuner_post_effect_title),
                                                    style = MaterialTheme.typography.titleSmall,
                                                    color = cs.onSurface,
                                                )
                                                if (detailedMode) {
                                                    Text(
                                                        text = "${toggle.moduleHex} · ${toggle.paramHex}",
                                                        style = MaterialTheme.typography.labelSmall.tabularMono(),
                                                        color = cs.onSurfaceVariant,
                                                    )
                                                }
                                            }
                                            ExpressiveSwitch(
                                                checked = effectiveEnabled,
                                                onCheckedChange = { checked ->
                                                    haptics.toggle(checked)
                                                    onUpdateDspModuleToggle(toggle, checked)
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 3b. Power & Thermal Derating Card (Awinic Monitor VBAT / Temp)
                    if (ws.monitorProfiles.isNotEmpty()) {
                        item(key = "monitor_derating") {
                            AmpMonitorDeratingCard(
                                profiles = ws.monitorProfiles,
                                chips = ws.chips,
                                currentRecipe = currentRecipe,
                                onUpdateFlag = onUpdateMonitorFlag,
                                onUpdateZoneField = onUpdateMonitorZoneField,
                            )
                        }
                    }

                    // 4. Primary Live ALSA Driver Controls
                    if (primaryLive.isNotEmpty()) {
                        item(key = "live") {
                            BentoCard(modifier = Modifier.fillMaxWidth()) {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    AmpSectionHeader(
                                        title = stringResource(R.string.amp_tuner_live_title),
                                        subtitle = null,
                                        trailing = {
                                            FilledTonalButton(
                                                onClick = { haptics.click(); onApplyLiveNow() },
                                                enabled = !state.isApplyingLive && (currentRecipe?.hasLiveOperations == true),
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            ) {
                                                Text(stringResource(R.string.amp_tuner_apply_live), style = MaterialTheme.typography.labelSmall)
                                            }
                                        },
                                    )
                                    state.liveStatusMessage?.let { msg ->
                                        Text(
                                            text = if (msg == "OK") stringResource(R.string.amp_tuner_live_ok) else msg,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (msg == "OK") palette.ok else palette.warn,
                                        )
                                    }
                                    val liveChipIndices = remember(primaryLive) {
                                        primaryLive.mapNotNull { it.chipIndex }.distinct().sorted()
                                    }
                                    var selectedLiveChipPos by remember(liveChipIndices) { mutableStateOf(0) }
                                    val showLiveChipSelector = liveChipIndices.size > 1
                                    val effectiveLiveChipIdx = if (showLiveChipSelector) {
                                        liveChipIndices.getOrNull(selectedLiveChipPos.coerceIn(0, liveChipIndices.lastIndex))
                                    } else {
                                        null
                                    }
                                    if (showLiveChipSelector) {
                                        val liveChipLabels = liveChipIndices.map { chipIdx ->
                                            val role = ws.chips.firstOrNull { it.chipIndex == chipIdx }?.channelRole
                                                ?: AmpChannelRole.ALL
                                            stringResource(channelRoleLabelRes(role))
                                        }
                                        ExpressiveConnectedToggleGroup(
                                            options = liveChipLabels,
                                            selectedIndex = selectedLiveChipPos.coerceIn(0, liveChipIndices.lastIndex),
                                            onSelected = { selectedLiveChipPos = it },
                                        )
                                    }
                                    val visibleLiveParams = primaryLive.filter { p ->
                                        effectiveLiveChipIdx == null || p.chipIndex == null || p.chipIndex == effectiveLiveChipIdx
                                    }
                                    visibleLiveParams.forEach { param ->
                                        val effectiveValue = param.alsaControlName
                                            ?.let { liveOverrideMap[it]?.value }
                                            ?: param.currentValue
                                        AmpParamControlRow(
                                            param = param,
                                            effectiveValue = effectiveValue,
                                            detailedMode = detailedMode,
                                            onChange = { newVal -> onUpdateLiveParam(param, newVal) },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 5. Firmware Hardware Profiles (.cnt)
                    if (visibleProfiles.isNotEmpty() && (primaryProfile.isNotEmpty() || serviceProfile.isNotEmpty())) {
                        item(key = "fw_profiles") {
                            BentoCard(modifier = Modifier.fillMaxWidth()) {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    AmpSectionHeader(
                                        title = stringResource(R.string.amp_tuner_profiles_title),
                                        subtitle = null,
                                    )
                                    if (visibleProfiles.size > 1) {
                                        val selectedIdx = visibleProfiles.indexOfFirst { it.name == activeProfile?.name }.coerceAtLeast(0)
                                        val profileOptions = visibleProfiles.mapIndexed { idx, p ->
                                            ExpressiveDropdownOption(
                                                value = idx,
                                                label = p.displayLabel,
                                            )
                                        }
                                        ExpressiveDropdownSelector(
                                            options = profileOptions,
                                            selectedValue = selectedIdx,
                                            onSelected = { idx -> onSelectProfile(visibleProfiles[idx].name) },
                                            leadingIcon = AppIcons.Tune,
                                        )
                                    }
                                    if (showChipSelector) {
                                        val chipLabels = perChipIndices.map { chipIdx ->
                                            val role = ws.chips.firstOrNull { it.chipIndex == chipIdx }?.channelRole
                                                ?: AmpChannelRole.ALL
                                            stringResource(channelRoleLabelRes(role))
                                        }
                                        val selectedChipPos = perChipIndices.indexOf(effectiveChipIndex).coerceAtLeast(0)
                                        ExpressiveConnectedToggleGroup(
                                            options = chipLabels,
                                            selectedIndex = selectedChipPos,
                                            onSelected = { idx -> onSelectChip(perChipIndices[idx]) },
                                        )
                                    }
                                    val grouped = primaryProfile.groupBy { it.category }
                                    grouped.forEach { (category, params) ->
                                        Text(
                                            text = stringResource(categoryTitleRes(category)),
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = cs.primary,
                                        )
                                        params.forEach { param ->
                                            val op = overrideMap[param.id]
                                            val effectiveValue = when {
                                                op == null -> param.currentValue
                                                param.valueType == AmpControlValueType.BOOL -> if ((op.intValue ?: 0L) != 0L) "1" else "0"
                                                param.valueType == AmpControlValueType.ENUM ->
                                                    param.enumOptions.getOrNull((op.intValue ?: 0L).toInt()) ?: op.intValue?.toString().orEmpty()
                                                else -> op.intValue?.toString() ?: param.currentValue
                                            }
                                            AmpParamControlRow(
                                                param = param,
                                                effectiveValue = effectiveValue,
                                                detailedMode = detailedMode,
                                                onChange = { newVal -> onUpdateFirmwareParam(param, newVal) },
                                            )
                                        }
                                    }
                                    if (serviceProfile.isNotEmpty()) {
                                        Column {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .clickable {
                                                        haptics.click()
                                                        profileServiceExpanded = !profileServiceExpanded
                                                    }
                                                    .padding(vertical = 4.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.amp_tuner_profile_service_fmt, serviceProfile.size),
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = cs.onSurfaceVariant,
                                                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                                                )
                                                ExpressiveExpandChevron(
                                                    expanded = profileServiceExpanded,
                                                    tint = cs.onSurfaceVariant,
                                                )
                                            }
                                            ExpressiveExpandable(visible = profileServiceExpanded) {
                                                Column(
                                                    modifier = Modifier.padding(top = 10.dp),
                                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                                ) {
                                                    serviceProfile.forEach { param ->
                                                        val op = overrideMap[param.id]
                                                        val effectiveValue = when {
                                                            op == null -> param.currentValue
                                                            param.valueType == AmpControlValueType.BOOL -> if ((op.intValue ?: 0L) != 0L) "1" else "0"
                                                            param.valueType == AmpControlValueType.ENUM ->
                                                                param.enumOptions.getOrNull((op.intValue ?: 0L).toInt()) ?: op.intValue?.toString().orEmpty()
                                                            else -> op.intValue?.toString() ?: param.currentValue
                                                        }
                                                        AmpParamControlRow(
                                                            param = param,
                                                            effectiveValue = effectiveValue,
                                                            detailedMode = detailedMode,
                                                            onChange = { newVal -> onUpdateFirmwareParam(param, newVal) },
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 6. Collapsible Service & Unknown Controls Card (live ALSA controls only)
                    if (serviceLive.isNotEmpty()) {
                        item(key = "service_controls") {
                            BentoCard(modifier = Modifier.fillMaxWidth()) {
                                Column {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable {
                                                haptics.click()
                                                serviceCardExpanded = !serviceCardExpanded
                                            }
                                            .padding(vertical = 2.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = stringResource(R.string.amp_tuner_service_card_fmt, serviceLive.size),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                                        )
                                        ExpressiveExpandChevron(
                                            expanded = serviceCardExpanded,
                                            tint = cs.onSurfaceVariant,
                                        )
                                    }
                                    ExpressiveExpandable(visible = serviceCardExpanded) {
                                        Column(
                                            modifier = Modifier.padding(top = 12.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            serviceLive.forEach { param ->
                                                val effectiveValue = param.alsaControlName
                                                    ?.let { liveOverrideMap[it]?.value }
                                                    ?: param.currentValue
                                                AmpParamControlRow(
                                                    param = param,
                                                    effectiveValue = effectiveValue,
                                                    detailedMode = detailedMode,
                                                    onChange = { newVal -> onUpdateLiveParam(param, newVal) },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item(key = "spacer") { Spacer(Modifier.height(20.dp)) }
                }
            }
        }
    }
}

private data class EffectivePeqBand(
    val slotIndex: Int,
    val stockBand: AmpBiquadBand?,
    val band: AmpBiquadBand,
    val isModified: Boolean,
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SpeakerParametricEqCard(
    banks: List<AmpDspEqBank>,
    currentRecipe: AmpPatchRecipe?,
    detailedMode: Boolean,
    onUpdateBand: (
        bank: AmpDspEqBank,
        slotIndex: Int,
        channelBank: Int,
        stockBand: AmpBiquadBand?,
        newType: AmpFilterType,
        newFreqHz: Double,
        newGainDb: Double,
        newQ: Double,
        newBypassed: Boolean,
    ) -> Unit,
    onFlattenChannel: (AmpDspEqBank, Int?) -> Unit,
    onResetChannel: (AmpDspEqBank, Int?) -> Unit,
) {
    val haptics = rememberAppHaptics()
    val cs = MaterialTheme.colorScheme
    val unitDb = stringResource(R.string.acdb_unit_db)

    var selectedBankIdx by remember { mutableIntStateOf(0) }
    var selectedCh by remember { mutableIntStateOf(0) }
    var selectedSlotIndex by remember { mutableStateOf<Int?>(null) }

    val visibleBanks = remember(banks, detailedMode) {
        (if (detailedMode) banks else banks.filterNot { it.isServiceOrTest }).ifEmpty { banks }
    }
    val bank = visibleBanks.getOrElse(selectedBankIdx) { visibleBanks.first() }
    val poolHex = bank.sourceId.substringAfterLast(':')
    val chStart = selectedCh * bank.channelSplitIndex
    val chEnd = chStart + bank.totalSlotsPerChannel
    val prefix = "bqfb:${bank.sourcePath}:$poolHex:slot:"

    val stockChBands = remember(bank, selectedCh) {
        bank.bands.filter { it.channelBank == selectedCh }.sortedBy { it.slotIndex }
    }
    val chOps = remember(currentRecipe, prefix, chStart, chEnd) {
        currentRecipe?.binaryOps?.filter { op ->
            op.enabled &&
                op.id.startsWith(prefix) &&
                op.id.substringAfter(prefix).toIntOrNull()?.let { it in chStart until chEnd } == true
        }.orEmpty()
    }

    val effectiveList = remember(stockChBands, chOps, bank.sampleRateHz, selectedCh) {
        val stockBySlot = stockChBands.associateBy { it.slotIndex }
        val opsBySlot = chOps.mapNotNull { op ->
            op.id.substringAfter(prefix).toIntOrNull()?.let { it to op }
        }.toMap()
        val allSlots = (stockBySlot.keys + opsBySlot.keys).toSortedSet()
        allSlots.mapNotNull { slot ->
            val stock = stockBySlot[slot]
            val op = opsBySlot[slot]
            if (op?.bytesHex == null && stock != null) {
                EffectivePeqBand(slot, stock, stock, false)
            } else if (op?.bytesHex != null) {
                val kv = op.bytesHex!!.split(';').mapNotNull { seg ->
                    val eq = seg.indexOf('=')
                    if (eq > 0) seg.substring(0, eq) to seg.substring(eq + 1) else null
                }.toMap()
                val fType = kv["type"]?.let { runCatching { AmpFilterType.valueOf(it) }.getOrNull() }
                    ?: stock?.filterType ?: AmpFilterType.PEAKING
                val freq = kv["freq"]?.toDoubleOrNull() ?: stock?.frequencyHz ?: 1000.0
                val q = kv["q"]?.toDoubleOrNull() ?: stock?.q ?: 1.0
                val gain = kv["gain"]?.toDoubleOrNull() ?: stock?.gainDb ?: 0.0
                val pb = kv["pb"]?.toDoubleOrNull() ?: stock?.passbandGainDb ?: 0.0
                val bypass = kv["bypass"] == "1"
                val encoded = TfaSpeakerBoostCodec.encodeBiquadSlot(
                    filterType = if (bypass) AmpFilterType.BYPASS else fType,
                    frequencyHz = freq,
                    q = q,
                    gainDb = gain,
                    passbandGainDb = pb,
                    sampleRateHz = bank.sampleRateHz,
                )
                val band = if (encoded != null && encoded[0] >= 0) {
                    val scale = (1 shl (23 - encoded[0])).toDouble()
                    AmpBiquadBand(
                        slotIndex = slot,
                        channelBank = selectedCh,
                        filterType = fType,
                        bypassed = bypass,
                        frequencyHz = freq,
                        q = q,
                        gainDb = gain,
                        passbandGainDb = pb,
                        a2 = -encoded[1] / scale,
                        a1 = -encoded[2] / scale,
                        b2 = encoded[3] / scale,
                        b1 = encoded[4] / scale,
                        b0 = encoded[5] / scale,
                    )
                } else {
                    AmpBiquadBand(
                        slotIndex = slot,
                        channelBank = selectedCh,
                        filterType = fType,
                        bypassed = bypass,
                        frequencyHz = freq,
                        q = q,
                        gainDb = gain,
                        passbandGainDb = pb,
                        b0 = 1.0, b1 = 0.0, b2 = 0.0, a1 = 0.0, a2 = 0.0,
                    )
                }
                EffectivePeqBand(slot, stock, band, true)
            } else {
                null
            }
        }
    }

    val safeSelectedIdx = effectiveList.indexOfFirst { it.slotIndex == selectedSlotIndex }
        .takeIf { it >= 0 } ?: if (effectiveList.isNotEmpty()) 0 else -1
    val selectedEntry = effectiveList.getOrNull(safeSelectedIdx)
    val activeCount = effectiveList.count { !it.band.bypassed }
    val bankOps = remember(currentRecipe, prefix) {
        currentRecipe?.binaryOps?.filter { op -> op.enabled && op.id.startsWith(prefix) }.orEmpty()
    }
    val hasBankChanges = bankOps.isNotEmpty()
    val bankActiveCount = remember(bank.bands, bankOps, prefix) {
        val stockBySlot = bank.bands.associateBy { it.slotIndex }
        val opsBySlot = bankOps.mapNotNull { op ->
            op.id.substringAfter(prefix).toIntOrNull()?.let { it to op }
        }.toMap()
        val allSlots = stockBySlot.keys + opsBySlot.keys
        allSlots.count { slot ->
            val op = opsBySlot[slot]
            if (op?.bytesHex != null) {
                !op.bytesHex!!.split(';').any { it == "bypass=1" }
            } else {
                stockBySlot[slot]?.bypassed == false
            }
        }
    }
    var eqForceExpanded by remember(bank.sourceId) { mutableStateOf(false) }
    val eqMasterOn = bankActiveCount > 0 || eqForceExpanded

    val basePassbandDb = remember(stockChBands) {
        stockChBands.sumOf { it.passbandGainDb }
    }
    val chartModel = remember(stockChBands, effectiveList, bank.sampleRateHz, basePassbandDb) {
        val count = 96
        val minLog = ln(20.0)
        val maxLog = ln(20_000.0)
        val freqs = DoubleArray(count) { i -> exp(minLog + (maxLog - minLog) * i / (count - 1)) }
        val stockDb = TfaSpeakerBoostCodec.evaluateBankResponseDb(stockChBands, freqs, bank.sampleRateHz)
        val activeDb = TfaSpeakerBoostCodec.evaluateBankResponseDb(effectiveList.map { it.band }, freqs, bank.sampleRateHz)
        val normStock = List(count) { i -> (stockDb[i] - basePassbandDb).coerceIn(-48.0, 24.0) }
        val normActive = List(count) { i -> (activeDb[i] - basePassbandDb).coerceIn(-48.0, 24.0) }
        AcdbEqChartModel(
            frequenciesHz = freqs.toList(),
            stockDb = normStock,
            userDeltaDb = List(count) { i -> normActive[i] - normStock[i] },
            activeTotalDb = normActive,
            selectedBandDb = emptyList(),
            sampleRateHz = bank.sampleRateHz,
        )
    }

    val chartSpecs = remember(effectiveList) {
        effectiveList.map { entry ->
            val b = entry.band
            val isGainBand = b.filterType in setOf(AmpFilterType.PEAKING, AmpFilterType.LOW_SHELF, AmpFilterType.HIGH_SHELF)
            RbjFilterSpec(
                type = if (b.bypassed) RbjFilterType.BYPASS else ampToRbjType(b.filterType),
                frequencyHz = b.frequencyHz,
                gainDb = if (isGainBand) b.gainDb else 0.0,
                q = b.q,
            )
        }
    }

    val usedSlots = remember(effectiveList) { effectiveList.mapTo(HashSet()) { it.slotIndex } }
    val nextFreeSlot = remember(chStart, chEnd, usedSlots) {
        (chStart until chEnd).firstOrNull { it !in usedSlots }
    }

    BentoCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AmpSectionHeader(
                title = stringResource(R.string.amp_tuner_peq_title),
                subtitle = null,
                trailing = {
                    ExpressiveSwitch(
                        checked = eqMasterOn,
                        onCheckedChange = { on ->
                            haptics.click()
                            if (on) {
                                eqForceExpanded = true
                                if (bankActiveCount == 0) onResetChannel(bank, null)
                            } else {
                                eqForceExpanded = false
                                selectedSlotIndex = null
                                onFlattenChannel(bank, null)
                            }
                        },
                    )
                },
            )

            AnimatedVisibility(
                visible = eqMasterOn,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // Split-mono stereo pair (e.g. dual Cirrus CS35L41B .bin files): show clean channel toggle instead of "Mono · Left/Right" dropdown
                    val isSplitChannelBanks = visibleBanks.size in 2..4 &&
                        visibleBanks.all { it.isMono && it.channelCount <= 1 && isChannelScenarioTag(it.scenarioTag) }
                    if (isSplitChannelBanks) {
                        val chLabels = visibleBanks.map { formatChannelTagLabel(it.scenarioTag) }
                        ExpressiveConnectedToggleGroup(
                            options = chLabels,
                            selectedIndex = selectedBankIdx.coerceIn(visibleBanks.indices),
                            onSelected = { idx ->
                                selectedBankIdx = idx
                                selectedCh = 0
                                selectedSlotIndex = null
                            },
                        )
                    } else if (visibleBanks.size > 1) {
                        val options = visibleBanks.mapIndexed { idx, b ->
                            ExpressiveDropdownOption(
                                value = idx,
                                label = formatProfileOptionLabel(b.isMono, b.scenarioTag),
                            )
                        }
                        ExpressiveDropdownSelector(
                            options = options,
                            selectedValue = selectedBankIdx.coerceIn(visibleBanks.indices),
                            onSelected = { idx ->
                                selectedBankIdx = idx
                                selectedCh = 0
                                selectedSlotIndex = null
                            },
                            leadingIcon = AppIcons.Tune,
                        )
                    }

                    // Clean stereo channel switcher (Left / Right)
                    if (bank.channelCount > 1) {
                        val chLabels = (0 until bank.channelCount).map { ch ->
                            when (ch) {
                                0 -> stringResource(R.string.amp_tuner_role_left)
                                1 -> stringResource(R.string.amp_tuner_role_right)
                                else -> stringResource(R.string.amp_tuner_eq_channel_fmt, ch + 1)
                            }
                        }
                        ExpressiveConnectedToggleGroup(
                            options = chLabels,
                            selectedIndex = selectedCh.coerceIn(0, bank.channelCount - 1),
                            onSelected = { idx ->
                                selectedCh = idx
                                selectedSlotIndex = null
                            },
                        )
                    }

                    // Interactive PEQ Chart with draggable dots
                    AcdbIirResponseChart(
                        model = chartModel,
                        userBands = chartSpecs,
                        selectedBandIndex = safeSelectedIdx.takeIf { it >= 0 },
                        isEditable = effectiveList.isNotEmpty(),
                        onSelectBand = { idx ->
                            effectiveList.getOrNull(idx)?.let { selectedSlotIndex = it.slotIndex }
                        },
                        onDragBand = { idx, freqHz, gainDb ->
                            val entry = effectiveList.getOrNull(idx) ?: return@AcdbIirResponseChart
                            val b = entry.band
                            val isGainBand = b.filterType in setOf(AmpFilterType.PEAKING, AmpFilterType.LOW_SHELF, AmpFilterType.HIGH_SHELF)
                            onUpdateBand(
                                bank,
                                entry.slotIndex,
                                selectedCh,
                                entry.stockBand,
                                b.filterType,
                                freqHz,
                                if (isGainBand) gainDb else 0.0,
                                b.q,
                                b.bypassed,
                            )
                        },
                    )

                    // Quick Flatten button (bypass all active cuts while preserving factory headroom)
                    if (activeCount > 0) {
                        FilledTonalButton(
                            onClick = {
                                haptics.click()
                                eqForceExpanded = true
                                selectedSlotIndex = null
                                onFlattenChannel(bank, selectedCh)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(AppIcons.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.amp_tuner_peq_flatten))
                        }
                    }

            // Band selector strip + Add band (+)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LazyRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    itemsIndexed(effectiveList, key = { _, e -> e.slotIndex }) { idx, entry ->
                        val b = entry.band
                        val shortType = when (b.filterType) {
                            AmpFilterType.HPF -> "HPF"
                            AmpFilterType.LPF -> "LPF"
                            AmpFilterType.LOW_SHELF -> "LS"
                            AmpFilterType.HIGH_SHELF -> "HS"
                            else -> "PEQ"
                        }
                        val freqShort = formatFrequencyValue(b.frequencyHz.toFloat(), 0, compact = true, trimWholeKhz = true, hzSuffix = false)
                        FilterChip(
                            selected = idx == safeSelectedIdx,
                            onClick = { haptics.tick(); selectedSlotIndex = entry.slotIndex },
                            label = {
                                Text(
                                    text = if (b.bypassed) "#${idx + 1} $shortType · OFF" else "#${idx + 1} $shortType $freqShort",
                                    maxLines = 1,
                                )
                            },
                        )
                    }
                }
                if (nextFreeSlot != null) {
                    IconButton(
                        onClick = {
                            haptics.click()
                            onUpdateBand(
                                bank,
                                nextFreeSlot,
                                selectedCh,
                                null,
                                AmpFilterType.PEAKING,
                                1000.0,
                                0.0,
                                1.0,
                                false,
                            )
                            selectedSlotIndex = nextFreeSlot
                        },
                    ) {
                        Icon(AppIcons.Add, contentDescription = stringResource(R.string.amp_tuner_peq_add_band))
                    }
                }
            }

            // Selected Band Full Editor Card
            if (selectedEntry != null) {
                val b = selectedEntry.band
                val isGainBand = b.filterType in setOf(AmpFilterType.PEAKING, AmpFilterType.LOW_SHELF, AmpFilterType.HIGH_SHELF)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = cs.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = stringResource(R.string.amp_tuner_peq_band_header_fmt, safeSelectedIdx + 1),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                ExpressiveSwitch(
                                    checked = !b.bypassed,
                                    onCheckedChange = { enabled ->
                                        haptics.click()
                                        onUpdateBand(
                                            bank,
                                            selectedEntry.slotIndex,
                                            selectedCh,
                                            selectedEntry.stockBand,
                                            b.filterType,
                                            b.frequencyHz,
                                            b.gainDb,
                                            b.q,
                                            !enabled,
                                        )
                                    },
                                )
                                if (selectedEntry.isModified || selectedEntry.stockBand == null) {
                                    IconButton(
                                        onClick = {
                                            haptics.click()
                                            val st = selectedEntry.stockBand
                                            if (st != null) {
                                                onUpdateBand(
                                                    bank,
                                                    selectedEntry.slotIndex,
                                                    selectedCh,
                                                    st,
                                                    st.filterType,
                                                    st.frequencyHz,
                                                    st.gainDb,
                                                    st.q,
                                                    st.bypassed,
                                                )
                                            } else {
                                                onUpdateBand(
                                                    bank,
                                                    selectedEntry.slotIndex,
                                                    selectedCh,
                                                    null,
                                                    b.filterType,
                                                    b.frequencyHz,
                                                    b.gainDb,
                                                    b.q,
                                                    true,
                                                )
                                                selectedSlotIndex = null
                                            }
                                        },
                                    ) {
                                        Icon(
                                            imageVector = if (selectedEntry.stockBand == null) AppIcons.Delete else AppIcons.Restore,
                                            contentDescription = stringResource(
                                                if (selectedEntry.stockBand == null) R.string.amp_tuner_peq_remove_band
                                                else R.string.amp_tuner_reset_param,
                                            ),
                                        )
                                    }
                                }
                            }
                        }

                        val typeOptions = PEQ_FILTER_TYPES.map { ft ->
                            ExpressiveDropdownOption(
                                value = ft,
                                label = stringResource(ampFilterTypeLabelRes(ft)),
                            )
                        }
                        ExpressiveDropdownSelector(
                            options = typeOptions,
                            selectedValue = b.filterType,
                            onSelected = { ft ->
                                onUpdateBand(
                                    bank,
                                    selectedEntry.slotIndex,
                                    selectedCh,
                                    selectedEntry.stockBand,
                                    ft,
                                    b.frequencyHz,
                                    b.gainDb,
                                    b.q,
                                    b.bypassed,
                                )
                            },
                            leadingIcon = AppIcons.Tune,
                        )

                        val logMin = ln(20.0)
                        val logMax = ln(20_000.0)
                        val freqNorm = ((ln(b.frequencyHz.coerceIn(20.0, 20_000.0)) - logMin) / (logMax - logMin))
                            .toFloat().coerceIn(0f, 1f)
                        AmpLabeledSliderRow(
                            label = stringResource(R.string.amp_tuner_peq_freq),
                            valueText = formatFrequencyValue(b.frequencyHz.toFloat(), 1, trimWholeKhz = true),
                            value = freqNorm,
                            range = 0f..1f,
                            onValueChange = { t ->
                                val hz = exp(logMin + (logMax - logMin) * t.toDouble()).coerceIn(20.0, 20_000.0)
                                onUpdateBand(
                                    bank,
                                    selectedEntry.slotIndex,
                                    selectedCh,
                                    selectedEntry.stockBand,
                                    b.filterType,
                                    hz,
                                    b.gainDb,
                                    b.q,
                                    b.bypassed,
                                )
                            },
                        )

                        if (isGainBand) {
                            AmpLabeledSliderRow(
                                label = stringResource(R.string.amp_tuner_peq_gain),
                                valueText = "${formatSignedDbValue(b.gainDb.toFloat())}\u00A0$unitDb",
                                value = b.gainDb.toFloat().coerceIn(-18f, 12f),
                                range = -18f..12f,
                                onValueChange = { g ->
                                    val snapped = (g * 2f).roundToInt() / 2.0
                                    onUpdateBand(
                                        bank,
                                        selectedEntry.slotIndex,
                                        selectedCh,
                                        selectedEntry.stockBand,
                                        b.filterType,
                                        b.frequencyHz,
                                        snapped,
                                        b.q,
                                        b.bypassed,
                                    )
                                },
                            )
                        }

                        val qLogMin = ln(0.3)
                        val qLogMax = ln(10.0)
                        val qNorm = ((ln(b.q.coerceIn(0.3, 10.0)) - qLogMin) / (qLogMax - qLogMin))
                            .toFloat().coerceIn(0f, 1f)
                        AmpLabeledSliderRow(
                            label = stringResource(R.string.amp_tuner_peq_q),
                            valueText = String.format(Locale.US, "%.2f", b.q),
                            value = qNorm,
                            range = 0f..1f,
                            onValueChange = { t ->
                                val nextQ = exp(qLogMin + (qLogMax - qLogMin) * t.toDouble()).coerceIn(0.3, 10.0)
                                onUpdateBand(
                                    bank,
                                    selectedEntry.slotIndex,
                                    selectedCh,
                                    selectedEntry.stockBand,
                                    b.filterType,
                                    b.frequencyHz,
                                    b.gainDb,
                                    nextQ,
                                    b.bypassed,
                                )
                            },
                        )
                    }
                }
            }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SpeakerProtCard(
    blocks: List<AmpSpeakerProtSummary>,
    eqBanks: List<AmpDspEqBank>,
    currentRecipe: AmpPatchRecipe?,
    detailedMode: Boolean,
    onUpdateFlag: (AmpSpeakerProtSummary, AmpSpeakerProtFlag, Boolean) -> Unit,
    onUpdateWord: (sourcePath: String, poolHex: String, keyPrefix: String, wordIndex: Int, newValue: Int, stockValue: Int) -> Unit,
    onUpdateBqfbBand: (
        bank: AmpDspEqBank,
        slotIndex: Int,
        channelBank: Int,
        stockBand: AmpBiquadBand?,
        newType: AmpFilterType,
        newFreqHz: Double,
        newGainDb: Double,
        newQ: Double,
        newBypassed: Boolean,
    ) -> Unit,
    onResetBlock: (AmpSpeakerProtSummary) -> Unit,
) {
    val haptics = rememberAppHaptics()
    val cs = MaterialTheme.colorScheme
    val unitDb = stringResource(R.string.acdb_unit_db)
    val unitMm = stringResource(R.string.acdb_tuner_sp_unit_mm)
    val unitC = stringResource(R.string.acdb_tuner_sp_unit_c)

    var selectedBlockIdx by remember { mutableIntStateOf(0) }
    var selectedCh by remember { mutableIntStateOf(0) }

    val visibleBlocks = remember(blocks, detailedMode) {
        (if (detailedMode) blocks else blocks.filterNot { it.isServiceOrTest }).ifEmpty { blocks }
    }
    val block = visibleBlocks.getOrElse(selectedBlockIdx) { visibleBlocks.first() }
    val sbPoolHex = block.sourceId.substringAfterLast(':')
    val lsPoolHex = block.lsModelSourceId?.substringAfterLast(':')
    val lsPath = block.lsModelSourcePath ?: block.sourcePath
    val sbPrefix = "sb:${block.sourcePath}:$sbPoolHex:word:"
    val lsPrefix = lsPoolHex?.let { "ls:$lsPath:$it:word:" }

    val hasBlockChanges = remember(currentRecipe, sbPrefix, lsPrefix) {
        currentRecipe?.binaryOps?.any { op ->
            op.enabled && (op.id.startsWith(sbPrefix) || (lsPrefix != null && op.id.startsWith(lsPrefix)))
        } == true
    }

    fun effectiveFlag(flag: AmpSpeakerProtFlag): Boolean {
        val op = currentRecipe?.binaryOps?.firstOrNull { it.id == flag.id && it.enabled }
        return if (op != null) (op.intValue ?: 0L) != 0L else flag.enabled
    }

    val protFlag = block.flags.firstOrNull { it.labelKey == "speaker_protection" }
    val exFlag = block.flags.firstOrNull { it.labelKey == "excursion_limiter" }
    val subFlags = block.flags.filterNot { it.labelKey == "speaker_protection" }
    val masterOn = protFlag?.let { effectiveFlag(it) } ?: subFlags.any { effectiveFlag(it) }
    val exActiveInChain = masterOn && (exFlag?.let { effectiveFlag(it) } ?: true)

    val chCount = block.channels.size.coerceAtLeast(1)
    val safeCh = selectedCh.coerceIn(0, chCount - 1)
    val chData = block.channels.getOrNull(safeCh)

    val stockXmaxMm = chData?.xmaxMm
    val effectiveXmaxMm = remember(currentRecipe, lsPrefix, chData?.xmaxWordIndex, stockXmaxMm) {
        val wIdx = chData?.xmaxWordIndex
        val op = if (lsPrefix != null && wIdx != null) {
            currentRecipe?.binaryOps?.firstOrNull { it.id == "$lsPrefix$wIdx" && it.enabled }
        } else {
            null
        }
        op?.intValue?.let { it / 1_048_576.0 } ?: stockXmaxMm
    }

    val stockTmaxC = chData?.tmaxC
    val effectiveTmaxC = remember(currentRecipe, sbPrefix, chData?.tmaxWordIndex, stockTmaxC) {
        val wIdx = chData?.tmaxWordIndex
        val op = if (wIdx != null) {
            currentRecipe?.binaryOps?.firstOrNull { it.id == "$sbPrefix$wIdx" && it.enabled }
        } else {
            null
        }
        op?.intValue?.toInt() ?: stockTmaxC
    }

    val stockExLimitDb = chData?.exGainLimitDb
    val effectiveExLimitDb = remember(currentRecipe, sbPrefix, chData?.exGainLimitWordIndex, stockExLimitDb) {
        val wIdx = chData?.exGainLimitWordIndex
        val op = if (wIdx != null) {
            currentRecipe?.binaryOps?.firstOrNull { it.id == "$sbPrefix$wIdx" && it.enabled }
        } else {
            null
        }
        op?.intValue?.let { it / 32_768.0 } ?: stockExLimitDb
    }

    // Link matching BQFB HPF for this profile & channel
    val linkedBank = remember(eqBanks, block.profileGroupKey, block.isMono) {
        eqBanks.firstOrNull { it.profileGroupKey == block.profileGroupKey }
            ?: eqBanks.firstOrNull { it.isMono == block.isMono }
    }
    val stockHpfBands = remember(linkedBank, safeCh) {
        linkedBank?.bands?.filter { it.channelBank == safeCh && it.filterType == AmpFilterType.HPF }.orEmpty()
    }
    val stockHpfBand = stockHpfBands.firstOrNull()
    val bqfbOpMap = remember(currentRecipe, linkedBank, stockHpfBands) {
        if (linkedBank != null && stockHpfBands.isNotEmpty()) {
            val pHex = linkedBank.sourceId.substringAfterLast(':')
            stockHpfBands.mapNotNull { b ->
                val opId = "bqfb:${linkedBank.sourcePath}:$pHex:slot:${b.slotIndex}"
                currentRecipe?.binaryOps?.firstOrNull { it.id == opId && it.enabled }?.let { b.slotIndex to it }
            }.toMap()
        } else {
            emptyMap()
        }
    }
    val bqfbOp = stockHpfBand?.let { bqfbOpMap[it.slotIndex] }
    val hpfKv = remember(bqfbOp) {
        bqfbOp?.bytesHex?.split(';')?.mapNotNull { seg ->
            val eq = seg.indexOf('=')
            if (eq > 0) seg.substring(0, eq) to seg.substring(eq + 1) else null
        }?.toMap().orEmpty()
    }
    val effHpfFreqHz = hpfKv["freq"]?.toDoubleOrNull() ?: stockHpfBand?.frequencyHz
    val effHpfQ = hpfKv["q"]?.toDoubleOrNull() ?: stockHpfBand?.q ?: 0.707
    val effHpfBypass = hpfKv["bypass"] == "1" || (stockHpfBands.isNotEmpty() && stockHpfBands.all { it.bypassed })
    val hpfActiveInChain = masterOn && stockHpfBands.isNotEmpty() && !effHpfBypass && effHpfFreqHz != null

    val chartModel = remember(
        stockHpfBands,
        bqfbOpMap,
        effHpfFreqHz,
        effHpfQ,
        hpfActiveInChain,
        chData?.f0Hz,
        chData?.qResonance,
        stockXmaxMm,
        effectiveXmaxMm,
        exActiveInChain,
        linkedBank?.sampleRateHz,
    ) {
        val count = 96
        val sr = linkedBank?.sampleRateHz ?: TfaSpeakerBoostCodec.DEFAULT_SAMPLE_RATE_HZ
        val minLog = ln(20.0)
        val maxLog = ln(4_000.0)
        val freqs = DoubleArray(count) { i -> exp(minLog + (maxLog - minLog) * i / (count - 1)) }
        val stockHpfDb = if (stockHpfBands.isNotEmpty()) {
            val pb = stockHpfBands.sumOf { it.passbandGainDb }
            TfaSpeakerBoostCodec.evaluateBankResponseDb(stockHpfBands, freqs, sr)
                .map { (it - pb).coerceIn(-48.0, 6.0) }
        } else {
            List(count) { 0.0 }
        }
        val activeHpfBands = if (hpfActiveInChain) {
            stockHpfBands.mapNotNull { band ->
                val op = bqfbOpMap[band.slotIndex]
                val kv = op?.bytesHex?.split(';')?.mapNotNull { seg ->
                    val eq = seg.indexOf('=')
                    if (eq > 0) seg.substring(0, eq) to seg.substring(eq + 1) else null
                }?.toMap().orEmpty()
                if (kv["bypass"] == "1") return@mapNotNull null
                val fHz = kv["freq"]?.toDoubleOrNull() ?: band.frequencyHz
                val qVal = kv["q"]?.toDoubleOrNull() ?: band.q
                val encoded = TfaSpeakerBoostCodec.encodeBiquadSlot(
                    filterType = AmpFilterType.HPF,
                    frequencyHz = fHz,
                    q = qVal,
                    gainDb = 0.0,
                    passbandGainDb = 0.0,
                    sampleRateHz = sr,
                )
                if (encoded != null && encoded[0] >= 0) {
                    val scale = (1 shl (23 - encoded[0])).toDouble()
                    AmpBiquadBand(
                        slotIndex = band.slotIndex,
                        channelBank = safeCh,
                        filterType = AmpFilterType.HPF,
                        bypassed = false,
                        frequencyHz = fHz,
                        q = qVal,
                        gainDb = 0.0,
                        passbandGainDb = 0.0,
                        a2 = -encoded[1] / scale,
                        a1 = -encoded[2] / scale,
                        b2 = encoded[3] / scale,
                        b1 = encoded[4] / scale,
                        b0 = encoded[5] / scale,
                    )
                } else {
                    band
                }
            }
        } else {
            emptyList()
        }
        val activeHpfDb = if (activeHpfBands.isNotEmpty()) {
            TfaSpeakerBoostCodec.evaluateBankResponseDb(activeHpfBands, freqs, sr)
                .map { it.coerceIn(-48.0, 6.0) }
        } else {
            List(count) { 0.0 }
        }
        val f0 = chData?.f0Hz?.toDouble()
        val qRes = chData?.qResonance ?: 2.5
        val stockExDb = if (f0 != null) {
            TfaSpeakerBoostCodec.evaluateExcursionModelDb(f0, qRes, 0.0, freqs).toList()
        } else {
            emptyList()
        }
        val xmaxShiftDb = if (
            stockXmaxMm != null && stockXmaxMm > 0.0 &&
            effectiveXmaxMm != null && effectiveXmaxMm > 0.0
        ) {
            20.0 * log10(stockXmaxMm / effectiveXmaxMm)
        } else {
            0.0
        }
        val activeExDb = stockExDb.map { (it + xmaxShiftDb).coerceIn(-48.0, 12.0) }

        AcdbSpeakerProtChartModel(
            freqsHz = freqs.toList(),
            stockHpfDb = stockHpfDb,
            activeHpfDb = activeHpfDb,
            stockExcursionDb = stockExDb,
            activeExcursionDb = activeExDb,
            stockCutoffHz = stockHpfBand?.frequencyHz,
            activeCutoffHz = if (hpfActiveInChain) effHpfFreqHz else null,
            activeOrder = if (activeHpfBands.isNotEmpty()) activeHpfBands.size * 2 else 0,
            resonancePeakHz = f0,
            hpfActiveInChain = hpfActiveInChain,
            excursionActiveInChain = exActiveInChain,
        )
    }

    BentoCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AmpSectionHeader(
                title = stringResource(R.string.amp_tuner_sp_title),
                subtitle = null,
                trailing = {
                    if (protFlag != null || subFlags.isNotEmpty()) {
                        ExpressiveSwitch(
                            checked = masterOn,
                            onCheckedChange = { on ->
                                haptics.click()
                                if (protFlag != null) {
                                    onUpdateFlag(block, protFlag, on)
                                } else {
                                    val restoreStock = on && subFlags.any { it.stockEnabled }
                                    subFlags.forEach { flag ->
                                        onUpdateFlag(block, flag, if (restoreStock) flag.stockEnabled else on)
                                    }
                                }
                            },
                        )
                    }
                },
            )

            AnimatedVisibility(
                visible = masterOn,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val isSplitChannelBlocks = visibleBlocks.size in 2..4 &&
                        visibleBlocks.all { it.isMono && it.channels.size <= 1 && isChannelScenarioTag(it.scenarioTag) }
                    if (isSplitChannelBlocks) {
                        val chLabels = visibleBlocks.map { formatChannelTagLabel(it.scenarioTag) }
                        ExpressiveConnectedToggleGroup(
                            options = chLabels,
                            selectedIndex = selectedBlockIdx.coerceIn(visibleBlocks.indices),
                            onSelected = { idx ->
                                selectedBlockIdx = idx
                                selectedCh = 0
                            },
                        )
                    } else if (visibleBlocks.size > 1) {
                        val options = visibleBlocks.mapIndexed { idx, b ->
                            ExpressiveDropdownOption(
                                value = idx,
                                label = formatProfileOptionLabel(b.isMono, b.scenarioTag),
                            )
                        }
                        ExpressiveDropdownSelector(
                            options = options,
                            selectedValue = selectedBlockIdx.coerceIn(visibleBlocks.indices),
                            onSelected = { idx ->
                                selectedBlockIdx = idx
                                selectedCh = 0
                            },
                            leadingIcon = AppIcons.Tune,
                        )
                    }

                    if (block.channels.size > 1) {
                        val chLabels = block.channels.indices.map { ch ->
                            when (ch) {
                                0 -> stringResource(R.string.amp_tuner_role_left)
                                1 -> stringResource(R.string.amp_tuner_role_right)
                                else -> stringResource(R.string.amp_tuner_eq_channel_fmt, ch + 1)
                            }
                        }
                        ExpressiveConnectedToggleGroup(
                            options = chLabels,
                            selectedIndex = safeCh,
                            onSelected = { idx -> selectedCh = idx },
                        )
                    }

                    AcdbSpeakerProtectionChart(
                        model = chartModel,
                        isEditable = hpfActiveInChain && linkedBank != null,
                        onCutoffFreqChange = { snappedHz ->
                            if (linkedBank != null && stockHpfBands.isNotEmpty()) {
                                stockHpfBands.forEach { hpfBand ->
                                    onUpdateBqfbBand(
                                        linkedBank,
                                        hpfBand.slotIndex,
                                        safeCh,
                                        hpfBand,
                                        AmpFilterType.HPF,
                                        snappedHz,
                                        0.0,
                                        hpfBand.q,
                                        false,
                                    )
                                }
                            }
                        },
                    )

                    val xmaxWordIdx = chData?.xmaxWordIndex
                    if (lsPoolHex != null && xmaxWordIdx != null && stockXmaxMm != null && effectiveXmaxMm != null) {
                        AmpLabeledSliderRow(
                            label = stringResource(R.string.amp_tuner_sp_xmax_label),
                            valueText = String.format(Locale.US, "%.2f\u00A0%s", effectiveXmaxMm, unitMm),
                            value = effectiveXmaxMm.toFloat().coerceIn(0.20f, 2.00f),
                            range = 0.20f..2.00f,
                            onValueChange = { v ->
                                val snapped = ((v * 50f).roundToInt() / 50.0).coerceIn(0.20, 2.00)
                                onUpdateWord(
                                    lsPath,
                                    lsPoolHex,
                                    "ls",
                                    xmaxWordIdx,
                                    (snapped * 1_048_576.0).roundToInt(),
                                    (stockXmaxMm * 1_048_576.0).roundToInt(),
                                )
                            },
                        )
                    }

                    val exLimWordIdx = chData?.exGainLimitWordIndex
                    if (exLimWordIdx != null && stockExLimitDb != null && effectiveExLimitDb != null) {
                        AmpLabeledSliderRow(
                            label = stringResource(R.string.amp_tuner_sp_ex_limit_label),
                            valueText = "${formatSignedDbValue(effectiveExLimitDb.toFloat())}\u00A0$unitDb",
                            value = effectiveExLimitDb.toFloat().coerceIn(-30f, 0f),
                            range = -30f..0f,
                            onValueChange = { v ->
                                val snapped = (v * 2f).roundToInt() / 2.0
                                onUpdateWord(
                                    block.sourcePath,
                                    sbPoolHex,
                                    "sb",
                                    exLimWordIdx,
                                    (snapped * 32_768.0).roundToInt(),
                                    (stockExLimitDb * 32_768.0).roundToInt(),
                                )
                            },
                        )
                    }

                    val tmaxWordIdx = chData?.tmaxWordIndex
                    if (tmaxWordIdx != null && stockTmaxC != null && effectiveTmaxC != null) {
                        AmpLabeledSliderRow(
                            label = stringResource(R.string.amp_tuner_sp_tmax_label),
                            valueText = "$effectiveTmaxC\u00A0$unitC",
                            value = effectiveTmaxC.toFloat().coerceIn(60f, 160f),
                            range = 60f..160f,
                            onValueChange = { v ->
                                val snapped = ((v / 5f).roundToInt() * 5).coerceIn(60, 160)
                                onUpdateWord(
                                    block.sourcePath,
                                    sbPoolHex,
                                    "sb",
                                    tmaxWordIdx,
                                    snapped,
                                    stockTmaxC,
                                )
                            },
                        )
                    }

                    if (subFlags.isNotEmpty()) {
                        subFlags.forEach { flag ->
                            val titleRes = when (flag.labelKey) {
                                "excursion_limiter" -> R.string.amp_tuner_sp_flag_excur
                                "output_limiter" -> R.string.amp_tuner_sp_flag_limiter
                                else -> R.string.amp_tuner_sp_flag_thermal
                            }
                            AmpSwitchRow(
                                title = stringResource(titleRes),
                                subtitle = "",
                                checked = effectiveFlag(flag),
                                onCheckedChange = { on ->
                                    haptics.click()
                                    onUpdateFlag(block, flag, on)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun isChannelScenarioTag(tag: String): Boolean =
    tag == "channel_bottom" || tag == "channel_top" || tag == "channel_left" || tag == "channel_right"

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpeakerLinearPhaseFirCard(
    blocks: List<AmpDspFirBlock>,
    currentRecipe: AmpPatchRecipe?,
    detailedMode: Boolean,
    onUpdateFir: (AmpDspFirBlock, Boolean, Boolean, Double, List<Double>) -> Unit,
    onResetFir: (AmpDspFirBlock) -> Unit,
) {
    val haptics = rememberAppHaptics()
    val cs = MaterialTheme.colorScheme
    val bandFreqs = CirrusCsplDspCodec.FIR_BAND_FREQS_HZ
    val zeroGains = remember(bandFreqs.size) { List(bandFreqs.size) { 0.0 } }

    var selectedIdx by remember(blocks.size) { mutableIntStateOf(0) }
    var selectedBandIdx by remember { mutableIntStateOf(0) }

    val block = blocks.getOrElse(selectedIdx) { blocks.first() }
    val poolHex = block.sourceId.substringAfterLast(':')
    val opId = "fir:${block.sourcePath}:$poolHex:taps"
    val op = remember(currentRecipe, opId) {
        currentRecipe?.binaryOps?.firstOrNull { it.id == opId && it.enabled }
    }
    val kv = remember(op) {
        op?.bytesHex?.split(';')?.mapNotNull { seg ->
            val eq = seg.indexOf('=')
            if (eq > 0) seg.substring(0, eq).trim() to seg.substring(eq + 1).trim() else null
        }?.toMap().orEmpty()
    }
    val isBypass = when (kv["bypass"]) {
        "1" -> true
        "0" -> false
        else -> block.stockBypassed
    }
    val isCustom = kv["mode"] == "custom" && !isBypass
    val flatBase = isCustom && kv["base"] == "flat"
    val effHpfHz = if (isCustom) (kv["hpf"]?.toDoubleOrNull() ?: 0.0) else 0.0
    val effBandDeltas = remember(kv, isCustom, zeroGains) {
        if (!isCustom) {
            zeroGains
        } else {
            val parsed = kv["g"]?.split(',')?.mapNotNull { it.trim().toDoubleOrNull() }
            if (parsed != null && parsed.size == bandFreqs.size) {
                parsed.map { it.coerceIn(-12.0, 12.0) }
            } else {
                zeroGains
            }
        }
    }

    val chartFreqs = remember {
        List(96) { i ->
            val t = i / 95.0
            20.0 * Math.pow(1000.0, t) // 20 Hz .. 20 kHz logarithmic
        }
    }
    val stockCurveDb = remember(block.stockTaps, block.sampleRateHz) {
        if (block.stockTaps.isNotEmpty()) {
            CirrusCsplDspCodec.evaluateFirCurveDb(block.stockTaps, block.sampleRateHz, chartFreqs)
        } else {
            List(chartFreqs.size) { 0.0 }
        }
    }
    val baseTaps = remember(block.stockTaps, block.tapCount, flatBase) {
        if (flatBase || block.stockTaps.size != block.tapCount) {
            CirrusCsplDspCodec.synthesizeBypassFirTaps(block.tapCount)
        } else {
            block.stockTaps
        }
    }
    val baseBandDb = remember(baseTaps, block.sampleRateHz) {
        bandFreqs.map { f -> CirrusCsplDspCodec.evaluateFirMagnitudeDb(baseTaps, block.sampleRateHz, f) }
    }
    val activeTaps = remember(block.tapCount, block.sampleRateHz, block.stockTaps, isBypass, isCustom, flatBase, effHpfHz, effBandDeltas) {
        when {
            isBypass -> CirrusCsplDspCodec.synthesizeBypassFirTaps(block.tapCount)
            isCustom -> CirrusCsplDspCodec.synthesizeLinearPhaseFirTaps(
                tapCount = block.tapCount,
                sampleRateHz = block.sampleRateHz,
                hpfHz = effHpfHz,
                bandGainsDb = effBandDeltas,
                stockTaps = block.stockTaps,
                flatBase = flatBase,
            )
            else -> block.stockTaps
        }
    }
    val activeCurveDb = remember(activeTaps, block.sampleRateHz) {
        if (activeTaps.isNotEmpty()) {
            CirrusCsplDspCodec.evaluateFirCurveDb(activeTaps, block.sampleRateHz, chartFreqs)
        } else {
            List(chartFreqs.size) { 0.0 }
        }
    }
    val activeBandDb = remember(activeTaps, block.sampleRateHz) {
        bandFreqs.map { f -> CirrusCsplDspCodec.evaluateFirMagnitudeDb(activeTaps, block.sampleRateHz, f) }
    }

    val unitDb = stringResource(R.string.acdb_unit_db)
    val safeBandIdx = selectedBandIdx.coerceIn(0, bandFreqs.lastIndex)

    fun commit(nextFlat: Boolean, nextHpf: Double, nextDeltas: List<Double>) {
        onUpdateFir(block, false, nextFlat, nextHpf, nextDeltas)
    }

    BentoCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AmpSectionHeader(
                title = stringResource(R.string.amp_tuner_fir_title),
                subtitle = null,
                trailing = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (op != null && !isBypass) {
                            TextButton(
                                onClick = { haptics.click(); onResetFir(block) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.acdb_tuner_reset_all),
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                        }
                        ExpressiveSwitch(
                            checked = !isBypass,
                            onCheckedChange = { enabled ->
                                haptics.click()
                                if (enabled) {
                                    onResetFir(block)
                                } else {
                                    onUpdateFir(block, true, false, 0.0, zeroGains)
                                }
                            },
                        )
                    }
                },
            )

            AnimatedVisibility(
                visible = !isBypass,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val isSplitChannel = blocks.size in 2..4 &&
                        blocks.all { it.isMono && isChannelScenarioTag(it.scenarioTag) }
                    if (isSplitChannel) {
                        val chLabels = blocks.map { formatChannelTagLabel(it.scenarioTag) }
                        ExpressiveConnectedToggleGroup(
                            options = chLabels,
                            selectedIndex = selectedIdx.coerceIn(blocks.indices),
                            onSelected = { idx -> selectedIdx = idx },
                        )
                    } else if (blocks.size > 1) {
                        val options = blocks.mapIndexed { idx, b ->
                            ExpressiveDropdownOption(
                                value = idx,
                                label = formatProfileOptionLabel(b.isMono, b.scenarioTag),
                            )
                        }
                        ExpressiveDropdownSelector(
                            options = options,
                            selectedValue = selectedIdx.coerceIn(blocks.indices),
                            onSelected = { idx -> selectedIdx = idx },
                            leadingIcon = AppIcons.Tune,
                        )
                    }

                    // Native DaxChartSurface interactive 6-band Linear-Phase FIR chart with HUD pill
                    AcdbLinearPhaseFirChart(
                        freqsHz = chartFreqs,
                        stockDb = stockCurveDb,
                        activeDb = activeCurveDb,
                        bandFreqsHz = bandFreqs,
                        baseBandDb = baseBandDb,
                        activeBandDb = activeBandDb,
                        bandDeltasDb = effBandDeltas,
                        selectedBandIndex = safeBandIdx,
                        tapCount = block.tapCount,
                        groupDelayMs = block.groupDelayMs,
                        hpfHz = effHpfHz,
                        flatBase = flatBase,
                        isEditable = true,
                        onSelectBand = { selectedBandIdx = it },
                        onDragBandDelta = { idx, newDelta ->
                            val updated = effBandDeltas.toMutableList()
                            updated[idx] = newDelta
                            commit(flatBase, effHpfHz, updated)
                        },
                    )

                    // Quick Flatten button (exact same style as SpeakerParametricEqCard)
                    val canFlatten = !flatBase || effHpfHz >= 35.0 || effBandDeltas.any { kotlin.math.abs(it) >= 0.05 }
                    if (canFlatten) {
                        FilledTonalButton(
                            onClick = { haptics.click(); commit(true, 0.0, zeroGains) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(AppIcons.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.amp_tuner_peq_flatten))
                        }
                    }

                    // Single-row scrollable 6-band selector strip (matches SpeakerParametricEqCard)
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        itemsIndexed(bandFreqs, key = { idx, _ -> idx }) { idx, hz ->
                            val delta = effBandDeltas[idx]
                            val freqStr = formatFrequencyValue(hz.toFloat(), decimals = 1, compact = true, trimWholeKhz = true, hzSuffix = false)
                            val label = if (kotlin.math.abs(delta) >= 0.05) {
                                "#${idx + 1} $freqStr (${formatSignedDbValue(delta.toFloat())})"
                            } else {
                                "#${idx + 1} $freqStr"
                            }
                            FilterChip(
                                selected = idx == safeBandIdx,
                                onClick = { haptics.tick(); selectedBandIdx = idx },
                                label = {
                                    Text(
                                        text = label,
                                        maxLines = 1,
                                    )
                                },
                            )
                        }
                    }

                    // Fine-tune slider for the selected band (-12..+12 dB, 0.5 dB step)
                    val selFreqStr = formatFrequencyValue(bandFreqs[safeBandIdx].toFloat(), decimals = 1, trimWholeKhz = true)
                    val selDelta = effBandDeltas[safeBandIdx]
                    AmpLabeledSliderRow(
                        label = "#${safeBandIdx + 1} · $selFreqStr",
                        valueText = "${formatSignedDbValue(selDelta.toFloat())}\u00A0$unitDb",
                        value = selDelta.toFloat().coerceIn(-12f, 12f),
                        range = -12f..12f,
                        onValueChange = { v ->
                            val snapped = (v * 2f).roundToInt() / 2.0
                            val updated = effBandDeltas.toMutableList()
                            updated[safeBandIdx] = snapped
                            commit(flatBase, effHpfHz, updated)
                        },
                    )

                    // Linear-phase HPF cutoff slider (0 = Off, 40..300 Hz)
                    val hpfSliderVal = if (effHpfHz < 35.0) 30f else effHpfHz.toFloat().coerceIn(40f, 300f)
                    val hpfValueText = if (effHpfHz < 35.0) {
                        stringResource(R.string.amp_tuner_fir_hpf_off)
                    } else {
                        formatFrequencyValue(effHpfHz.toFloat())
                    }
                    AmpLabeledSliderRow(
                        label = stringResource(R.string.amp_tuner_fir_hpf_label),
                        valueText = hpfValueText,
                        value = hpfSliderVal,
                        range = 30f..300f,
                        onValueChange = { v ->
                            val snapped = if (v < 35f) 0.0 else ((v / 10f).roundToInt() * 10).coerceIn(40, 300).toDouble()
                            commit(flatBase, snapped, effBandDeltas)
                        },
                    )

                    if (detailedMode) {
                        val cur100 = CirrusCsplDspCodec.evaluateFirMagnitudeDb(activeTaps, block.sampleRateHz, 100.0)
                        val cur1k = CirrusCsplDspCodec.evaluateFirMagnitudeDb(activeTaps, block.sampleRateHz, 1000.0)
                        val cur10k = CirrusCsplDspCodec.evaluateFirMagnitudeDb(activeTaps, block.sampleRateHz, 10000.0)
                        Text(
                            text = "100 Hz: ${formatSignedDbValue(cur100.toFloat())} · 1 kHz: ${formatSignedDbValue(cur1k.toFloat())} · 10 kHz: ${formatSignedDbValue(cur10k.toFloat())} $unitDb",
                            style = MaterialTheme.typography.labelSmall.tabularMono(),
                            color = cs.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun formatChannelTagLabel(tag: String): String = when (tag) {
    "channel_bottom" -> stringResource(channelRoleLabelRes(AmpChannelRole.MAIN_BOTTOM))
    "channel_top" -> stringResource(channelRoleLabelRes(AmpChannelRole.EARPIECE_TOP))
    "channel_left" -> stringResource(channelRoleLabelRes(AmpChannelRole.LEFT))
    "channel_right" -> stringResource(channelRoleLabelRes(AmpChannelRole.RIGHT))
    else -> tag
}

@Composable
internal fun formatProfileOptionLabel(
    isMono: Boolean,
    scenarioTag: String,
): String {
    val mode = stringResource(if (isMono) R.string.amp_tuner_mode_mono else R.string.amp_tuner_mode_stereo)
    val scenario = when {
        scenarioTag == "media" -> stringResource(R.string.amp_tuner_scenario_media)
        scenarioTag == "speaker_protected" -> stringResource(R.string.amp_tuner_scenario_speaker_protected)
        scenarioTag == "speaker_reverse" -> stringResource(R.string.amp_tuner_scenario_speaker_reverse)
        scenarioTag == "speaker_safe" -> stringResource(R.string.amp_tuner_scenario_speaker_safe)
        scenarioTag == "receiver" -> stringResource(R.string.amp_tuner_scenario_receiver)
        scenarioTag == "voice" -> stringResource(R.string.amp_tuner_scenario_voice)
        scenarioTag == "movie" -> stringResource(R.string.amp_tuner_scenario_movie)
        scenarioTag == "game" -> stringResource(R.string.amp_tuner_scenario_game)
        scenarioTag == "ringtone" -> stringResource(R.string.amp_tuner_scenario_ringtone)
        scenarioTag == "voip" -> stringResource(R.string.amp_tuner_scenario_voip)
        scenarioTag == "mmi_receiver" -> stringResource(R.string.amp_tuner_scenario_mmi_rx)
        scenarioTag == "mmi_playback" -> stringResource(R.string.amp_tuner_scenario_mmi_spk)
        scenarioTag == "channel_bottom" -> stringResource(channelRoleLabelRes(AmpChannelRole.MAIN_BOTTOM))
        scenarioTag == "channel_top" -> stringResource(channelRoleLabelRes(AmpChannelRole.EARPIECE_TOP))
        scenarioTag == "channel_left" -> stringResource(channelRoleLabelRes(AmpChannelRole.LEFT))
        scenarioTag == "channel_right" -> stringResource(channelRoleLabelRes(AmpChannelRole.RIGHT))
        scenarioTag.endsWith("_eq1") -> {
            val baseRole = when (scenarioTag.removeSuffix("_eq1")) {
                "channel_bottom" -> stringResource(channelRoleLabelRes(AmpChannelRole.MAIN_BOTTOM))
                "channel_top" -> stringResource(channelRoleLabelRes(AmpChannelRole.EARPIECE_TOP))
                "channel_left" -> stringResource(channelRoleLabelRes(AmpChannelRole.LEFT))
                "channel_right" -> stringResource(channelRoleLabelRes(AmpChannelRole.RIGHT))
                else -> stringResource(R.string.amp_tuner_scenario_default)
            }
            "$baseRole (EQ2)"
        }
        scenarioTag.isBlank() || scenarioTag == "default" -> stringResource(R.string.amp_tuner_scenario_default)
        scenarioTag.startsWith("scenario_") -> {
            val num = scenarioTag.removePrefix("scenario_").toIntOrNull()
            if (num != null) stringResource(R.string.amp_tuner_scenario_fmt, num) else scenarioTag
        }
        else -> scenarioTag
    }
    return "$mode · $scenario"
}

@Composable
private fun AmpSectionHeader(
    title: String,
    subtitle: String?,
    trailing: @Composable () -> Unit = {},
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        trailing()
    }
}

@Composable
private fun AmpSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        ExpressiveSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun AmpLabeledSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium.tabularMono(),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
            )
        }
        ExpressiveSlider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
        )
    }
}

@Composable
private fun localizedAmpParamTitle(param: AmpTunableParam): String = when (param.semanticKey) {
    "TDMSPKG" -> stringResource(R.string.amp_bf_tdmspkg)
    "TDMDCG" -> stringResource(R.string.amp_bf_tdmdcg)
    "AMPGAIN" -> stringResource(R.string.amp_bf_ampgain)
    "VOL" -> stringResource(R.string.amp_bf_vol)
    "HPFBYP" -> stringResource(R.string.amp_bf_hpfbyp)
    "DCVOS" -> stringResource(R.string.amp_bf_dcvos)
    "DCVOF" -> stringResource(R.string.amp_bf_dcvof)
    "DCMCC" -> stringResource(R.string.amp_bf_dcmcc)
    "DCA" -> stringResource(R.string.amp_bf_dca)
    "DCIE" -> stringResource(R.string.amp_bf_dcie)
    "LNMODE" -> stringResource(R.string.amp_bf_lnmode)
    "LNM" -> stringResource(R.string.amp_bf_lnm)
    "LPM1MODE" -> stringResource(R.string.amp_bf_lpm1mode)
    "IPM" -> stringResource(R.string.amp_bf_ipm)
    "INPLEV" -> stringResource(R.string.amp_bf_inplev)
    "DCTRIP" -> stringResource(R.string.amp_bf_dctrip)
    "DCTRIP2" -> stringResource(R.string.amp_bf_dctrip2)
    "DCTRIPT" -> stringResource(R.string.amp_bf_dctript)
    "AUDFS" -> stringResource(R.string.amp_bf_audfs)
    "FRACTDEL" -> stringResource(R.string.amp_bf_fractdel)
    "PWMFREQ" -> stringResource(R.string.amp_bf_pwmfreq)
    "TROS" -> stringResource(R.string.amp_bf_tros)
    "TDMDCE" -> stringResource(R.string.amp_bf_tdmdce)
    "AW_VOL" -> stringResource(R.string.amp_bf_aw_vol)
    "AW_IPEAK" -> stringResource(R.string.amp_bf_aw_ipeak)
    "AW_BST_VOUT" -> stringResource(R.string.amp_bf_aw_bst_vout)
    "AW_BST_MODE" -> stringResource(R.string.amp_bf_aw_bst_mode)
    "AW_RCV_MODE" -> stringResource(R.string.amp_bf_aw_rcv_mode)
    "AW_HMUTE" -> stringResource(R.string.amp_bf_aw_hmute)
    "AW_I2SSR" -> stringResource(R.string.amp_bf_aw_i2ssr)
    "AW_I2SFS" -> stringResource(R.string.amp_bf_aw_i2sfs)
    "AW_CHSEL" -> stringResource(R.string.amp_bf_aw_chsel)
    "CIRRUS_AMP_GAIN" -> stringResource(R.string.amp_bf_cirrus_amp_gain)
    "CIRRUS_DIG_VOL" -> stringResource(R.string.amp_bf_cirrus_dig_vol)
    "CIRRUS_SPK_SWITCH" -> stringResource(R.string.amp_bf_cirrus_spk_switch)
    "CIRRUS_POSTURE" -> stringResource(R.string.amp_bf_cirrus_posture)
    "CIRRUS_BST_VOUT" -> stringResource(R.string.amp_bf_cirrus_bst_vout)
    "CIRRUS_BST_IPEAK" -> stringResource(R.string.amp_bf_cirrus_bst_ipeak)
    "CIRRUS_CLASS_H" -> stringResource(R.string.amp_bf_cirrus_class_h)
    "CIRRUS_DRE" -> stringResource(R.string.amp_bf_cirrus_dre)
    "CIRRUS_PASSPORT" -> stringResource(R.string.amp_bf_cirrus_passport)
    "CIRRUS_SOFT_RAMP" -> stringResource(R.string.amp_bf_cirrus_soft_ramp)
    "CIRRUS_GAIN_ZC" -> stringResource(R.string.amp_bf_cirrus_gain_zc)
    "CIRRUS_INVERT_CLASS_D" -> stringResource(R.string.amp_bf_cirrus_invert_class_d)
    "CIRRUS_FAST_USECASE_EN" -> stringResource(R.string.amp_bf_cirrus_fast_usecase_en)
    "CIRRUS_FAST_USECASE_FILE" -> stringResource(R.string.amp_bf_cirrus_fast_usecase_file)
    "CIRRUS_DSP_FW" -> stringResource(R.string.amp_bf_cirrus_dsp_fw)
    "CIRRUS_CSPL_ENABLE" -> stringResource(R.string.amp_bf_cirrus_cspl_enable)
    "CIRRUS_REDUCE_POWER" -> stringResource(R.string.amp_bf_cirrus_reduce_power)
    "CIRRUS_CH_BAL" -> stringResource(R.string.amp_bf_cirrus_ch_bal)
    "CIRRUS_ATTENUATION" -> stringResource(R.string.amp_bf_cirrus_attenuation)
    else -> param.title
}

@Composable
private fun localizedAmpEnumOption(param: AmpTunableParam, option: String): String {
    val key = param.semanticKey
    if (key != "DCA" && key != "LNMODE" && key != "LPM1MODE" && key != "IPM" && key != "INPLEV" &&
        key != "AW_RCV_MODE" && key != "AW_BST_MODE" && key != "AW_CHSEL"
    ) {
        return option
    }
    return when (option) {
        "Off (Follower)" -> stringResource(R.string.amp_bf_opt_dca_follower)
        "Active Boost" -> stringResource(R.string.amp_bf_opt_dca_active)
        "Standard" -> stringResource(R.string.amp_bf_opt_ln_standard)
        "Low-Noise" -> stringResource(R.string.amp_bf_opt_ln_low)
        "Ultra Low-Noise" -> stringResource(R.string.amp_bf_opt_ln_ultra)
        "Reserved" -> stringResource(R.string.amp_bf_opt_reserved)
        "Auto" -> stringResource(R.string.amp_bf_opt_auto)
        "Forced Off" -> stringResource(R.string.amp_bf_opt_forced_off)
        "Forced On" -> stringResource(R.string.amp_bf_opt_forced_on)
        "Mode 3" -> stringResource(R.string.amp_bf_opt_mode3)
        "Normal" -> stringResource(R.string.amp_bf_opt_ipm_normal)
        "Idle Saver" -> stringResource(R.string.amp_bf_opt_ipm_saver)
        "Deep Idle" -> stringResource(R.string.amp_bf_opt_ipm_deep)
        "Speaker (0 dB)" -> stringResource(R.string.amp_bf_opt_inplev_speaker)
        "Receiver (-6 dB)" -> stringResource(R.string.amp_bf_opt_inplev_receiver)
        "Speaker" -> stringResource(R.string.amp_bf_opt_aw_speaker)
        "Receiver" -> stringResource(R.string.amp_bf_opt_aw_receiver)
        "Transparent" -> stringResource(R.string.amp_bf_opt_aw_bst_transparent)
        "Force Boost" -> stringResource(R.string.amp_bf_opt_aw_bst_force)
        "Smart Boost 1" -> stringResource(R.string.amp_bf_opt_aw_bst_smart1)
        "Smart Boost 2" -> stringResource(R.string.amp_bf_opt_aw_bst_smart2)
        "Left" -> stringResource(R.string.amp_bf_opt_aw_ch_left)
        "Right" -> stringResource(R.string.amp_bf_opt_aw_ch_right)
        "Mono" -> stringResource(R.string.amp_bf_opt_aw_ch_mono)
        else -> option
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AmpMonitorDeratingCard(
    profiles: List<AmpMonitorProfile>,
    chips: List<com.nlsound.core.smartpa.model.AmpChipNode>,
    currentRecipe: AmpPatchRecipe?,
    onUpdateFlag: (AmpMonitorProfile, Int, Boolean, Boolean) -> Unit,
    onUpdateZoneField: (AmpMonitorProfile, Boolean, Int, String, Int, Int) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val showStock = LocalShowStockCurve.current
    val opMap = remember(currentRecipe) {
        currentRecipe?.binaryOps?.associateBy { it.id }.orEmpty()
    }
    var selectedChipPos by remember(profiles) { mutableStateOf(0) }
    val profile = profiles.getOrElse(selectedChipPos.coerceIn(0, profiles.lastIndex)) { profiles.first() }
    val hasVol = profile.volZones.isNotEmpty()
    val hasTemp = profile.tempZones.isNotEmpty()
    var showTemp by remember(profile.id, hasVol, hasTemp) { mutableStateOf(!hasVol && hasTemp) }
    var selectedZoneIdx by remember(profile.id, showTemp) { mutableStateOf(0) }

    fun effFlag(bit: Int, stock: Boolean): Boolean =
        opMap["${profile.id}:flag:$bit"]?.intValue?.let { it != 0L } ?: stock

    val masterEnabled = effFlag(0, profile.monitorEnabled)
    val ipeakEnabled = effFlag(2, profile.ipeakEnabled)
    val gainEnabled = effFlag(3, profile.gainEnabled)
    val vmaxEnabled = effFlag(4, profile.vmaxEnabled)
    val tempEnabled = effFlag(5, profile.tempEnabled)
    val volEnabled = effFlag(6, profile.volEnabled)

    val stockZones = if (showTemp) profile.tempZones else profile.volZones
    val tableTag = if (showTemp) "temp" else "vol"
    val effectiveZones = stockZones.map { z ->
        val gRaw = opMap["${profile.id}:zone:$tableTag:${z.index}:gain"]?.intValue?.toInt() ?: z.gainRaw
        val vRaw = opMap["${profile.id}:zone:$tableTag:${z.index}:vmax"]?.intValue?.toInt() ?: z.vmaxRaw
        val iRaw = opMap["${profile.id}:zone:$tableTag:${z.index}:ipeak"]?.intValue?.toInt() ?: z.ipeakRaw
        z.copy(
            gainRaw = gRaw,
            vmaxRaw = vRaw,
            ipeakRaw = iRaw,
            gainDb = -(gRaw * profile.gainStepDb),
            vmaxDb = vRaw / AwinicAcfCodec.VMAX_Q20_SCALE,
        )
    }

    BentoCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AmpSectionHeader(
                title = stringResource(R.string.amp_monitor_title),
                subtitle = null,
                trailing = {
                    ExpressiveSwitch(
                        checked = masterEnabled,
                        onCheckedChange = { onUpdateFlag(profile, 0, it, profile.monitorEnabled) },
                    )
                },
            )
            AnimatedVisibility(
                visible = masterEnabled,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (profiles.size > 1) {
                        val chipLabels = profiles.map { p ->
                            val role = chips.firstOrNull { it.chipIndex == p.chipIndex }?.channelRole ?: AmpChannelRole.ALL
                            stringResource(channelRoleLabelRes(role))
                        }
                        ExpressiveConnectedToggleGroup(
                            options = chipLabels,
                            selectedIndex = selectedChipPos.coerceIn(0, profiles.lastIndex),
                            onSelected = { selectedChipPos = it },
                        )
                    }
                    if (hasVol && hasTemp) {
                        ExpressiveConnectedToggleGroup(
                            options = listOf(
                                stringResource(R.string.amp_monitor_tab_vbat),
                                stringResource(R.string.amp_monitor_tab_temp),
                            ),
                            selectedIndex = if (showTemp) 1 else 0,
                            onSelected = { showTemp = it == 1 },
                        )
                    }
                    if (effectiveZones.isNotEmpty()) {
                        val primaryColor = cs.primary
                        val tertiaryColor = cs.tertiary
                        val stockColor = cs.onSurfaceVariant.copy(alpha = 0.55f)
                        val gridColor = cs.outlineVariant.copy(alpha = 0.45f)
                        val highlightColor = cs.primary.copy(alpha = 0.14f)
                        val safeZoneIdx = selectedZoneIdx.coerceIn(0, effectiveZones.lastIndex)

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = cs.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth().height(150.dp),
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 12.dp)) {
                                val w = size.width
                                val h = size.height
                                val minDb = -12.0
                                val maxDb = 0.0
                                fun dbToY(db: Double): Float {
                                    val t = ((maxDb - db.coerceIn(minDb, maxDb)) / (maxDb - minDb)).toFloat()
                                    return t * h
                                }
                                for (g in listOf(0.0, -3.0, -6.0, -9.0, -12.0)) {
                                    val y = dbToY(g)
                                    drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
                                }
                                val stepW = w / effectiveZones.size.toFloat()
                                drawRect(
                                    color = highlightColor,
                                    topLeft = Offset(safeZoneIdx * stepW, 0f),
                                    size = androidx.compose.ui.geometry.Size(stepW, h),
                                )
                                fun buildStepPath(zones: List<AmpMonitorZone>, valueOf: (AmpMonitorZone) -> Double): Path {
                                    val p = Path()
                                    zones.forEachIndexed { idx, z ->
                                        val x0 = idx * stepW
                                        val x1 = (idx + 1) * stepW
                                        val y = dbToY(valueOf(z))
                                        if (idx == 0) p.moveTo(x0, y) else p.lineTo(x0, y)
                                        p.lineTo(x1, y)
                                    }
                                    return p
                                }
                                if (showStock) {
                                    drawPath(
                                        path = buildStepPath(stockZones) { it.gainDb },
                                        color = stockColor,
                                        style = Stroke(
                                            width = 2.5f,
                                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
                                        ),
                                    )
                                }
                                drawPath(
                                    path = buildStepPath(effectiveZones) { it.vmaxDb },
                                    color = tertiaryColor,
                                    style = Stroke(width = 3f),
                                )
                                drawPath(
                                    path = buildStepPath(effectiveZones) { it.gainDb },
                                    color = primaryColor,
                                    style = Stroke(width = 4f),
                                )
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            effectiveZones.forEachIndexed { idx, z ->
                                val label = if (showTemp) {
                                    "${z.minVal}..${z.maxVal}°C"
                                } else {
                                    String.format(Locale.US, "%.1f–%.1fV", z.minVal / 1000f, z.maxVal / 1000f)
                                }
                                FilterChip(
                                    selected = idx == safeZoneIdx,
                                    onClick = { selectedZoneIdx = idx },
                                    label = { Text(label, style = MaterialTheme.typography.labelSmall.tabularMono()) },
                                )
                            }
                        }

                        val curZone = effectiveZones[safeZoneIdx]
                        val stockZone = stockZones[safeZoneIdx]
                        val curGainDb = curZone.gainDb.toFloat().coerceIn(-12f, 0f)
                        val curVmaxDb = curZone.vmaxDb.toFloat().coerceIn(-6f, 0f)
                        val curIpeakLvl = (curZone.ipeakRaw ushr profile.ipeakShift).coerceIn(0, 15)

                        AmpLabeledSliderRow(
                            label = stringResource(R.string.amp_monitor_gain_label),
                            valueText = String.format(Locale.US, "%.2f dB", curGainDb),
                            value = curGainDb,
                            range = -12f..0f,
                            onValueChange = { newDb ->
                                val raw = ((-newDb) / profile.gainStepDb).roundToInt().coerceIn(0, 96)
                                onUpdateZoneField(profile, showTemp, curZone.index, "gain", raw, stockZone.gainRaw)
                            },
                        )
                        AmpLabeledSliderRow(
                            label = stringResource(R.string.amp_monitor_vmax_label),
                            valueText = String.format(Locale.US, "%.2f dB", curVmaxDb),
                            value = curVmaxDb,
                            range = -6f..0f,
                            onValueChange = { newDb ->
                                val raw = (newDb.toDouble() * AwinicAcfCodec.VMAX_Q20_SCALE).roundToInt()
                                onUpdateZoneField(profile, showTemp, curZone.index, "vmax", raw, stockZone.vmaxRaw)
                            },
                        )
                        AmpLabeledSliderRow(
                            label = stringResource(R.string.amp_monitor_ipeak_label),
                            valueText = curIpeakLvl.toString(),
                            value = curIpeakLvl.toFloat(),
                            range = 0f..15f,
                            onValueChange = { newLvl ->
                                val raw = (newLvl.roundToInt().coerceIn(0, 15)) shl profile.ipeakShift
                                onUpdateZoneField(profile, showTemp, curZone.index, "ipeak", raw, stockZone.ipeakRaw)
                            },
                        )
                    }

                    Text(
                        text = stringResource(R.string.amp_monitor_subsystems_label),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = cs.primary,
                    )
                    AmpSwitchRow(
                        title = stringResource(R.string.amp_monitor_flag_vbat),
                        subtitle = "",
                        checked = volEnabled,
                        onCheckedChange = { onUpdateFlag(profile, 6, it, profile.volEnabled) },
                    )
                    AmpSwitchRow(
                        title = stringResource(R.string.amp_monitor_flag_temp),
                        subtitle = "",
                        checked = tempEnabled,
                        onCheckedChange = { onUpdateFlag(profile, 5, it, profile.tempEnabled) },
                    )
                    AmpSwitchRow(
                        title = stringResource(R.string.amp_monitor_flag_gain),
                        subtitle = "",
                        checked = gainEnabled,
                        onCheckedChange = { onUpdateFlag(profile, 3, it, profile.gainEnabled) },
                    )
                    AmpSwitchRow(
                        title = stringResource(R.string.amp_monitor_flag_vmax),
                        subtitle = "",
                        checked = vmaxEnabled,
                        onCheckedChange = { onUpdateFlag(profile, 4, it, profile.vmaxEnabled) },
                    )
                    AmpSwitchRow(
                        title = stringResource(R.string.amp_monitor_flag_ipeak),
                        subtitle = "",
                        checked = ipeakEnabled,
                        onCheckedChange = { onUpdateFlag(profile, 2, it, profile.ipeakEnabled) },
                    )
                }
            }
        }
    }
}

@Composable
private fun AmpParamControlRow(
    param: AmpTunableParam,
    effectiveValue: String,
    detailedMode: Boolean,
    onChange: (String) -> Unit,
) {
    val isModified = effectiveValue != param.stockValue
    val displayTitle = localizedAmpParamTitle(param)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        when (param.valueType) {
            AmpControlValueType.BOOL -> {
                val isBe32BytesBool = param.tlvHint == com.nlsound.core.smartpa.codec.cirrus.CirrusControlCatalog.TLV_BE32_BYTES_BOOL
                val checked = if (isBe32BytesBool) {
                    (com.nlsound.core.smartpa.codec.cirrus.CirrusControlCatalog.parseBe32Value(effectiveValue) ?: 0) != 0
                } else {
                    effectiveValue == "1" || effectiveValue.equals("true", ignoreCase = true) ||
                        effectiveValue.equals("on", ignoreCase = true)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = displayTitle,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (isModified) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (detailedMode) {
                            Text(
                                text = param.rawName,
                                style = MaterialTheme.typography.labelSmall.tabularMono(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    ExpressiveSwitch(
                        checked = checked,
                        onCheckedChange = { enabled ->
                            if (isBe32BytesBool) {
                                onChange(if (enabled) "00 00 00 01" else "00 00 00 00")
                            } else {
                                onChange(if (enabled) "1" else "0")
                            }
                        },
                    )
                }
            }
            AmpControlValueType.ENUM -> {
                val offTokens = setOf("disable", "disabled", "off", "false", "0")
                val onTokens = setOf("enable", "enabled", "on", "true", "1")
                val binaryEnumPair: Pair<String, String>? = if (param.enumOptions.size == 2) {
                    val a = param.enumOptions[0].trim().lowercase()
                    val b = param.enumOptions[1].trim().lowercase()
                    when {
                        a in offTokens && b in onTokens -> param.enumOptions[0] to param.enumOptions[1]
                        b in offTokens && a in onTokens -> param.enumOptions[1] to param.enumOptions[0]
                        else -> null
                    }
                } else {
                    null
                }
                if (binaryEnumPair != null) {
                    val (offOpt, onOpt) = binaryEnumPair
                    val checked = effectiveValue.equals(onOpt, ignoreCase = true)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = displayTitle,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isModified) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (detailedMode) {
                                Text(
                                    text = param.rawName,
                                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        ExpressiveSwitch(
                            checked = checked,
                            onCheckedChange = { onChange(if (it) onOpt else offOpt) },
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = displayTitle,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isModified) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (detailedMode) {
                                Text(
                                    text = param.rawName,
                                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    if (param.enumOptions.size in 2..4) {
                        val selectedIdx = param.enumOptions.indexOf(effectiveValue).coerceAtLeast(0)
                        ExpressiveConnectedToggleGroup(
                            options = param.enumOptions.map { localizedAmpEnumOption(param, it) },
                            selectedIndex = selectedIdx,
                            onSelected = { idx -> onChange(param.enumOptions[idx]) },
                        )
                    } else if (param.enumOptions.isNotEmpty()) {
                        val selectedIdx = param.enumOptions.indexOf(effectiveValue).coerceAtLeast(0)
                        val dropdownOptions = param.enumOptions.mapIndexed { idx, opt ->
                            ExpressiveDropdownOption(
                                value = idx,
                                label = localizedAmpEnumOption(param, opt),
                            )
                        }
                        ExpressiveDropdownSelector(
                            options = dropdownOptions,
                            selectedValue = selectedIdx,
                            onSelected = { idx -> onChange(param.enumOptions[idx]) },
                            monoValue = param.semanticKey == "AUDFS",
                        )
                    }
                }
            }
            else -> {
                val minV = (param.minValue ?: 0.0).toFloat()
                val maxV = (param.maxValue ?: 100.0).toFloat().coerceAtLeast(minV + 1f)
                val curV = effectiveValue.toFloatOrNull()?.coerceIn(minV, maxV) ?: minV
                val valueText = if (param.unit.isNotBlank()) {
                    "${curV.roundToInt()} ${param.unit}"
                } else {
                    formatAlsaTlvDb(curV.roundToInt(), minV.roundToInt(), maxV.roundToInt(), param.tlvHint)
                        ?: curV.roundToInt().toString()
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = displayTitle,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isModified) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (detailedMode) {
                                Text(
                                    text = param.rawName,
                                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Text(
                            text = valueText,
                            style = MaterialTheme.typography.labelMedium.tabularMono(),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    ExpressiveSlider(
                        value = curV,
                        onValueChange = { onChange(it.roundToInt().toString()) },
                        valueRange = minV..maxV,
                    )
                }
            }
        }
    }
}

private fun formatAlsaTlvDb(raw: Int, minRaw: Int, maxRaw: Int, tlvHint: String): String? {
    if (tlvHint.isBlank()) return null
    val parts = tlvHint.split(':')
    if (parts.size < 4) return null
    val muteFlag = parts[3].toIntOrNull() == 1
    if (muteFlag && raw <= minRaw) return "Mute"
    return when (parts[0]) {
        "SCALE" -> {
            val minCb = parts[1].toIntOrNull() ?: return null
            val stepCb = parts[2].toIntOrNull() ?: return null
            val db = (minCb + (raw - minRaw) * stepCb) / 100.0
            formatSignedDbValue(db.toFloat())
        }
        "MINMAX" -> {
            val minCb = parts[1].toIntOrNull() ?: return null
            val maxCb = parts[2].toIntOrNull() ?: return null
            val span = (maxRaw - minRaw).coerceAtLeast(1)
            val db = (minCb + (raw - minRaw).toDouble() * (maxCb - minCb) / span) / 100.0
            formatSignedDbValue(db.toFloat())
        }
        else -> null
    }
}

private fun ampToRbjType(type: AmpFilterType): RbjFilterType = when (type) {
    AmpFilterType.HPF -> RbjFilterType.HIGH_PASS
    AmpFilterType.LPF -> RbjFilterType.LOW_PASS
    AmpFilterType.PEAKING -> RbjFilterType.PEAKING
    AmpFilterType.LOW_SHELF -> RbjFilterType.LOW_SHELF
    AmpFilterType.HIGH_SHELF -> RbjFilterType.HIGH_SHELF
    AmpFilterType.BYPASS -> RbjFilterType.BYPASS
}

private fun ampFilterTypeLabelRes(type: AmpFilterType): Int = when (type) {
    AmpFilterType.HPF -> R.string.amp_tuner_ft_hpf
    AmpFilterType.LPF -> R.string.amp_tuner_ft_lpf
    AmpFilterType.PEAKING -> R.string.amp_tuner_ft_peaking
    AmpFilterType.LOW_SHELF -> R.string.amp_tuner_ft_low_shelf
    AmpFilterType.HIGH_SHELF -> R.string.amp_tuner_ft_high_shelf
    AmpFilterType.BYPASS -> R.string.amp_tuner_hpf_bypass
}

private fun channelRoleLabelRes(role: AmpChannelRole): Int = when (role) {
    AmpChannelRole.MAIN_BOTTOM -> R.string.amp_tuner_role_main
    AmpChannelRole.EARPIECE_TOP -> R.string.amp_tuner_role_top
    AmpChannelRole.AUX_THIRD -> R.string.amp_tuner_role_aux
    AmpChannelRole.LEFT -> R.string.amp_tuner_role_left
    AmpChannelRole.RIGHT -> R.string.amp_tuner_role_right
    else -> R.string.amp_tuner_role_all
}

private fun categoryTitleRes(category: AmpCapabilityCategory): Int = when (category) {
    AmpCapabilityCategory.GAIN_AND_POWER -> R.string.amp_tuner_cat_gain
    AmpCapabilityCategory.EQ_AND_FILTERS -> R.string.amp_tuner_cat_eq
    AmpCapabilityCategory.DYNAMICS_AND_PROTECTION -> R.string.amp_tuner_cat_dynamics
    AmpCapabilityCategory.DRIVER_LIVE -> R.string.amp_tuner_cat_driver
    AmpCapabilityCategory.CALIBRATION_AND_TELEMETRY -> R.string.amp_tuner_cat_calibration
    AmpCapabilityCategory.RAW_REGISTER -> R.string.amp_tuner_cat_raw
}
