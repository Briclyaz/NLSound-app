package com.nlsound.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.BentoCard
import com.nlsound.app.ui.components.ExpressiveConnectedToggleGroup
import com.nlsound.app.ui.components.ExpressiveDropdownOption
import com.nlsound.app.ui.components.ExpressiveDropdownSelector
import com.nlsound.app.ui.components.ExpressiveSlider
import com.nlsound.app.ui.components.ExpressiveSwitch
import com.nlsound.app.ui.components.expressive.ExpressiveExpandChevron
import com.nlsound.app.ui.components.expressive.ExpressiveExpandable
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.infographics.AcdbDynamicsTransferChart
import com.nlsound.app.ui.infographics.AcdbIirResponseChart
import com.nlsound.app.ui.infographics.AcdbMbdrcBandsChart
import com.nlsound.app.ui.infographics.BassEnhancerCanvas
import com.nlsound.app.ui.theme.tabularMono
import com.nlsound.core.audio.acdb.codec.DynamicsTransferPoint
import com.nlsound.core.audio.acdb.codec.RbjFilterSpec
import com.nlsound.core.audio.acdb.codec.RbjFilterType
import com.nlsound.core.audio.acdb.tuner.AcdbDynamicsChartModel
import com.nlsound.core.audio.acdb.tuner.AcdbEqChartModel
import com.nlsound.core.audio.acdb.tuner.AcdbMbdrcBandVisual
import com.nlsound.core.audio.acdb.tuner.AcdbMbdrcBandsChartModel
import com.nlsound.core.smartpa.codec.tfa.TfaSpeakerBoostCodec
import com.nlsound.core.smartpa.model.AmpBiquadBand
import com.nlsound.core.smartpa.model.AmpDspModuleToggle
import com.nlsound.core.smartpa.model.AmpFilterType
import com.nlsound.core.smartpa.model.AmpPostEffectProfile
import com.nlsound.core.smartpa.recipe.AmpPatchRecipe
import java.util.Locale
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

private enum class PostEffectTab { DYNAMICS, BASS, EQ_PHASE }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DspPostEffectCard(
    profiles: List<AmpPostEffectProfile>,
    moduleToggles: List<AmpDspModuleToggle>,
    currentRecipe: AmpPatchRecipe?,
    detailedMode: Boolean,
    onUpdateModuleToggle: (AmpDspModuleToggle, Boolean) -> Unit,
    onUpdateU32: (sourcePath: String, poolHex: String, offsets: List<Int>, newValue: Int, stockValue: Int) -> Unit,
    onUpdateF32: (sourcePath: String, poolHex: String, offsets: List<Int>, newValue: Double, stockValue: Double) -> Unit,
    onUpdateBiquad: (sourcePath: String, poolHex: String, entryOff: Int, filterTypeName: String, freqHz: Double, gainDb: Double, q: Double, bypassed: Boolean, isStock: Boolean) -> Unit,
    onResetProfile: (AmpPostEffectProfile) -> Unit,
) {
    if (profiles.isEmpty()) return
    val haptics = rememberAppHaptics()
    val cs = MaterialTheme.colorScheme
    val unitDb = stringResource(R.string.acdb_unit_db)

    var selectedProfileIdx by remember { mutableIntStateOf(0) }
    var selectedTabIdx by remember { mutableIntStateOf(0) }
    var selectedMbdrcBandIdx by remember { mutableIntStateOf(0) }
    var selectedEqIdx by remember { mutableIntStateOf(0) }
    var selectedEqBandIdx by remember { mutableStateOf<Int?>(null) }
    var selectedPhaseBandIdx by remember { mutableIntStateOf(0) }
    var extraExpanded by remember { mutableStateOf(false) }

    val visibleProfiles = remember(profiles, detailedMode) {
        (if (detailedMode) profiles else profiles.filterNot { it.isServiceOrTest }).ifEmpty { profiles }
    }
    val profile = visibleProfiles.getOrElse(selectedProfileIdx) { visibleProfiles.first() }
    val linkedToggle = moduleToggles.firstOrNull { it.id == profile.moduleToggleId }

    fun effU32(offsets: List<Int>, stock: Int): Int {
        val id = "pe_u32:${profile.sourcePath}:${profile.poolKey}:${offsets.joinToString(",")}"
        val op = currentRecipe?.binaryOps?.firstOrNull { it.id == id && it.enabled }
        return op?.intValue?.toInt() ?: stock
    }

    fun effF32(offsets: List<Int>, stock: Double): Double {
        val id = "pe_f32:${profile.sourcePath}:${profile.poolKey}:${offsets.joinToString(",")}"
        val op = currentRecipe?.binaryOps?.firstOrNull { it.id == id && it.enabled }
        return op?.floatValue ?: stock
    }

    fun effBq(entryOff: Int): Map<String, String>? {
        val id = "pe_bq:${profile.sourcePath}:${profile.poolKey}:$entryOff"
        val op = currentRecipe?.binaryOps?.firstOrNull { it.id == id && it.enabled } ?: return null
        return op.bytesHex?.split(';')?.mapNotNull { seg ->
            val eq = seg.indexOf('=')
            if (eq > 0) seg.substring(0, eq) to seg.substring(eq + 1) else null
        }?.toMap()
    }

    val masterOn = linkedToggle?.let { toggle ->
        val op = currentRecipe?.binaryOps?.firstOrNull { it.id == toggle.id && it.enabled }
        if (op != null) (op.intValue ?: 0L) != 0L else toggle.enabled
    } ?: true

    val hasProfileChanges = remember(currentRecipe, profile) {
        currentRecipe?.binaryOps?.any { op ->
            op.enabled && (
                op.id.startsWith("pe_u32:${profile.sourcePath}:${profile.poolKey}:") ||
                    op.id.startsWith("pe_f32:${profile.sourcePath}:${profile.poolKey}:") ||
                    op.id.startsWith("pe_bq:${profile.sourcePath}:${profile.poolKey}:") ||
                    (profile.moduleToggleId != null && op.id == profile.moduleToggleId)
                )
        } == true
    }

    val availableTabs = remember(profile) {
        buildList {
            if (profile.mbdrc != null || profile.limiter != null || profile.drc != null) add(PostEffectTab.DYNAMICS)
            if (profile.bass != null) add(PostEffectTab.BASS)
            if (profile.eqBlocks.isNotEmpty() || profile.phase != null) add(PostEffectTab.EQ_PHASE)
        }
    }
    val activeTab = availableTabs.getOrElse(selectedTabIdx) { availableTabs.firstOrNull() }

    BentoCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Header with master switch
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
                    if (detailedMode && linkedToggle != null) {
                        Text(
                            text = "${linkedToggle.moduleHex} · ${linkedToggle.paramHex}",
                            style = MaterialTheme.typography.labelSmall.tabularMono(),
                            color = cs.onSurfaceVariant,
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (hasProfileChanges) {
                        TextButton(
                            onClick = { haptics.click(); onResetProfile(profile) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Text(stringResource(R.string.acdb_tuner_reset_all), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    if (linkedToggle != null) {
                        ExpressiveSwitch(
                            checked = masterOn,
                            onCheckedChange = { checked ->
                                haptics.toggle(checked)
                                onUpdateModuleToggle(linkedToggle, checked)
                            },
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = masterOn,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val allChannelTags = visibleProfiles.size in 2..4 && visibleProfiles.all {
                        it.scenarioTag == "channel_left" ||
                            it.scenarioTag == "channel_right" ||
                            it.scenarioTag == "channel_bottom" ||
                            it.scenarioTag == "channel_top"
                    }
                    if (allChannelTags) {
                        val labels = visibleProfiles.mapIndexed { idx, p ->
                            formatScenarioLabel(p.scenarioTag, idx)
                        }
                        ExpressiveConnectedToggleGroup(
                            options = labels,
                            selectedIndex = selectedProfileIdx.coerceIn(0, labels.lastIndex),
                            onSelected = { idx ->
                                haptics.click()
                                selectedProfileIdx = idx
                                selectedEqBandIdx = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else if (visibleProfiles.size > 1) {
                        val opts = visibleProfiles.mapIndexed { idx, p ->
                            ExpressiveDropdownOption(
                                value = idx,
                                label = formatScenarioLabel(p.scenarioTag, idx),
                            )
                        }
                        ExpressiveDropdownSelector(
                            options = opts,
                            selectedValue = selectedProfileIdx.coerceIn(0, opts.lastIndex),
                            onSelected = { idx ->
                                haptics.click()
                                selectedProfileIdx = idx
                                selectedEqBandIdx = null
                            },
                            leadingIcon = AppIcons.Tune,
                        )
                    }

                    if (availableTabs.size > 1) {
                        val tabLabels = availableTabs.map { tab ->
                            when (tab) {
                                PostEffectTab.DYNAMICS -> stringResource(R.string.amp_pe_tab_dynamics)
                                PostEffectTab.BASS -> stringResource(R.string.amp_pe_tab_bass)
                                PostEffectTab.EQ_PHASE -> stringResource(R.string.amp_pe_tab_eq_phase)
                            }
                        }
                        ExpressiveConnectedToggleGroup(
                            options = tabLabels,
                            selectedIndex = selectedTabIdx.coerceIn(0, tabLabels.lastIndex),
                            onSelected = { idx -> haptics.click(); selectedTabIdx = idx },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    when (activeTab) {
                        PostEffectTab.DYNAMICS -> {
                            val mbdrc = profile.mbdrc
                            val lim = profile.limiter
                            val drc = profile.drc

                            val limEnabled = lim?.let { effU32(listOf(it.enableOff), if (it.enabled) 1 else 0) != 0 } ?: false
                            val limThrDb = lim?.let { effF32(listOf(it.thrOffL, it.thrOffR), it.thresholdDb) } ?: -0.3

                            if (mbdrc != null) {
                                val mbdrcOn = effU32(listOf(mbdrc.enableOff), if (mbdrc.enabled) 1 else 0) != 0
                                val activeCount = mbdrc.bandCount.coerceIn(1, 5)
                                val safeBandIdx = selectedMbdrcBandIdx.coerceIn(0, activeCount - 1)
                                val effXovers = mbdrc.xoverFreqsHz.mapIndexed { i, stock ->
                                    effF32(listOf(mbdrc.xoverOffsetsL[i], mbdrc.xoverOffsetsR[i]), stock)
                                }
                                val bandVisuals = (0 until activeCount).map { i ->
                                    val b = mbdrc.bands[i]
                                    val low = if (i == 0) 20.0 else effXovers.getOrElse(i - 1) { 1000.0 }
                                    val high = if (i == activeCount - 1) 20_000.0 else effXovers.getOrElse(i) { 8000.0 }
                                    val bEn = mbdrcOn && effU32(listOf(b.bandEnOff, b.bandEnOffR), if (b.enabled) 1 else 0) != 0
                                    val stockTopOut = b.outDb.firstOrNull() ?: 0.0
                                    val activeTopOut = effF32(listOf(b.outDbOffsetsL[0], b.outDbOffsetsR[0]), stockTopOut)
                                    val stockThr = b.inDb.getOrNull(1) ?: -20.0
                                    val activeThr = effF32(listOf(b.inDbOffsetsL[1], b.inDbOffsetsR[1]), stockThr)
                                    AcdbMbdrcBandVisual(
                                        index = i,
                                        lowFreqHz = low,
                                        highFreqHz = high,
                                        stockMakeupDb = stockTopOut,
                                        activeMakeupDb = activeTopOut,
                                        stockThresholdDbfs = stockThr,
                                        activeThresholdDbfs = activeThr,
                                        activeRatio = 2.0,
                                        activeDrcEnabled = bEn,
                                        activeMuted = false,
                                    )
                                }
                                val mbdrcChartModel = AcdbMbdrcBandsChartModel(
                                    bands = bandVisuals,
                                    crossoverFreqsHz = effXovers.take((activeCount - 1).coerceAtLeast(0)).map { it.roundToInt() },
                                    hasEditableCrossovers = activeCount > 1,
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(stringResource(R.string.amp_pe_mbdrc), style = MaterialTheme.typography.labelLarge)
                                    ExpressiveSwitch(
                                        checked = mbdrcOn,
                                        onCheckedChange = { on ->
                                            haptics.toggle(on)
                                            onUpdateU32(profile.sourcePath, profile.poolKey, listOf(mbdrc.enableOff), if (on) 1 else 0, if (mbdrc.enabled) 1 else 0)
                                        },
                                    )
                                }

                                if (mbdrcOn) {
                                    AcdbMbdrcBandsChart(
                                        model = mbdrcChartModel,
                                        selectedBandIndex = safeBandIdx,
                                        onSelectBand = { selectedMbdrcBandIdx = it },
                                        onBandMakeupChange = { bandIdx, newDb ->
                                            val b = mbdrc.bands.getOrNull(bandIdx) ?: return@AcdbMbdrcBandsChart
                                            onUpdateF32(
                                                profile.sourcePath,
                                                profile.poolKey,
                                                listOf(b.outDbOffsetsL[0], b.outDbOffsetsR[0]),
                                                newDb.coerceIn(-12.0, 12.0),
                                                b.outDb[0],
                                            )
                                        },
                                        onCrossoverFreqChange = { xIdx, freqHz ->
                                            val offL = mbdrc.xoverOffsetsL.getOrNull(xIdx) ?: return@AcdbMbdrcBandsChart
                                            val offR = mbdrc.xoverOffsetsR.getOrNull(xIdx) ?: return@AcdbMbdrcBandsChart
                                            val stock = mbdrc.xoverFreqsHz.getOrNull(xIdx) ?: return@AcdbMbdrcBandsChart
                                            onUpdateF32(profile.sourcePath, profile.poolKey, listOf(offL, offR), freqHz.toDouble(), stock)
                                        },
                                    )

                                    val curBand = mbdrc.bands[safeBandIdx]
                                    val stockPts = curBand.inDb.indices.map { k ->
                                        val iDb = curBand.inDb[k]
                                        val oDb = curBand.outDb[k]
                                        DynamicsTransferPoint(iDb, oDb, oDb - iDb)
                                    }.sortedBy { it.inputDbfs }
                                    val activePts = curBand.inDb.indices.map { k ->
                                        val inV = effF32(listOf(curBand.inDbOffsetsL[k], curBand.inDbOffsetsR[k]), curBand.inDb[k])
                                        val outV = effF32(listOf(curBand.outDbOffsetsL[k], curBand.outDbOffsetsR[k]), curBand.outDb[k])
                                        val capped = if (limEnabled) outV.coerceAtMost(limThrDb) else outV
                                        DynamicsTransferPoint(inV, capped, capped - inV)
                                    }.sortedBy { it.inputDbfs }
                                    val dynModel = AcdbDynamicsChartModel(
                                        stockCurve = stockPts,
                                        activeCurve = activePts,
                                        stockLimiterDbfs = lim?.thresholdDb ?: 0.0,
                                        activeLimiterDbfs = limThrDb,
                                        activeLimiterEnabled = limEnabled,
                                        activeBandIndex = safeBandIdx,
                                        activeBandThresholdDbfs = effF32(listOf(curBand.inDbOffsetsL[1], curBand.inDbOffsetsR[1]), curBand.inDb[1]),
                                        activeBandRatio = 2.0,
                                        activeBandMakeupDb = effF32(listOf(curBand.outDbOffsetsL[0], curBand.outDbOffsetsR[0]), curBand.outDb[0]),
                                        activeBandDrcEnabled = effU32(listOf(curBand.bandEnOff, curBand.bandEnOffR), if (curBand.enabled) 1 else 0) != 0,
                                    )
                                    AcdbDynamicsTransferChart(
                                        model = dynModel,
                                        isLimiterBypassed = !limEnabled,
                                        hasBandControls = true,
                                        onLimiterThresholdChange = { newDb ->
                                            lim?.let {
                                                onUpdateF32(profile.sourcePath, profile.poolKey, listOf(it.thrOffL, it.thrOffR), newDb.coerceIn(-30.0, 0.0), it.thresholdDb)
                                            }
                                        },
                                        onBandThresholdAndMakeupChange = { thr, mk ->
                                            onUpdateF32(profile.sourcePath, profile.poolKey, listOf(curBand.inDbOffsetsL[1], curBand.inDbOffsetsR[1]), thr.coerceIn(-60.0, 0.0), curBand.inDb[1])
                                            onUpdateF32(profile.sourcePath, profile.poolKey, listOf(curBand.outDbOffsetsL[0], curBand.outDbOffsetsR[0]), mk.coerceIn(-12.0, 12.0), curBand.outDb[0])
                                        },
                                    )

                                    val curBandOn = effU32(listOf(curBand.bandEnOff, curBand.bandEnOffR), if (curBand.enabled) 1 else 0) != 0
                                    val curAttackMs = effF32(listOf(curBand.attackOff, curBand.attackOffR), curBand.attackMs).coerceIn(0.1, 50.0)
                                    val curReleaseMs = effF32(listOf(curBand.releaseOff, curBand.releaseOffR), curBand.releaseMs).coerceIn(1.0, 500.0)

                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = cs.surfaceContainerHigh,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.amp_pe_band_active_fmt, safeBandIdx + 1),
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = cs.onSurface,
                                                )
                                                ExpressiveSwitch(
                                                    checked = curBandOn,
                                                    onCheckedChange = { on ->
                                                        haptics.toggle(on)
                                                        onUpdateU32(
                                                            profile.sourcePath,
                                                            profile.poolKey,
                                                            listOf(curBand.bandEnOff, curBand.bandEnOffR),
                                                            if (on) 1 else 0,
                                                            if (curBand.enabled) 1 else 0,
                                                        )
                                                    },
                                                )
                                            }
                                            if (curBandOn && curBand.attackOff >= 0 && curBand.releaseOff >= 0) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                ) {
                                                    Text(
                                                        text = stringResource(R.string.amp_pe_attack),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = cs.onSurfaceVariant,
                                                    )
                                                    Text(
                                                        text = "${"%.2f".format(Locale.US, curAttackMs)} ms",
                                                        style = MaterialTheme.typography.labelSmall.tabularMono(),
                                                        color = cs.onSurface,
                                                    )
                                                }
                                                ExpressiveSlider(
                                                    value = curAttackMs.toFloat(),
                                                    onValueChange = { v ->
                                                        onUpdateF32(
                                                            profile.sourcePath,
                                                            profile.poolKey,
                                                            listOf(curBand.attackOff, curBand.attackOffR),
                                                            v.toDouble(),
                                                            curBand.attackMs,
                                                        )
                                                    },
                                                    valueRange = 0.1f..50f,
                                                )
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                ) {
                                                    Text(
                                                        text = stringResource(R.string.amp_pe_release),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = cs.onSurfaceVariant,
                                                    )
                                                    Text(
                                                        text = "${"%.1f".format(Locale.US, curReleaseMs)} ms",
                                                        style = MaterialTheme.typography.labelSmall.tabularMono(),
                                                        color = cs.onSurface,
                                                    )
                                                }
                                                ExpressiveSlider(
                                                    value = curReleaseMs.toFloat(),
                                                    onValueChange = { v ->
                                                        onUpdateF32(
                                                            profile.sourcePath,
                                                            profile.poolKey,
                                                            listOf(curBand.releaseOff, curBand.releaseOffR),
                                                            v.toDouble(),
                                                            curBand.releaseMs,
                                                        )
                                                    },
                                                    valueRange = 1f..500f,
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (lim != null) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(stringResource(R.string.amp_pe_limiter), style = MaterialTheme.typography.labelLarge)
                                    ExpressiveSwitch(
                                        checked = limEnabled,
                                        onCheckedChange = { on ->
                                            haptics.toggle(on)
                                            onUpdateU32(profile.sourcePath, profile.poolKey, listOf(lim.enableOff), if (on) 1 else 0, if (lim.enabled) 1 else 0)
                                        },
                                    )
                                }
                                if (limEnabled) {
                                    Text(
                                        text = "${stringResource(R.string.acdb_tuner_limiter_threshold)}: ${"%.1f".format(Locale.US, limThrDb)} $unitDb",
                                        style = MaterialTheme.typography.labelSmall.tabularMono(),
                                        color = cs.onSurfaceVariant,
                                    )
                                    ExpressiveSlider(
                                        value = limThrDb.toFloat(),
                                        onValueChange = { v ->
                                            onUpdateF32(profile.sourcePath, profile.poolKey, listOf(lim.thrOffL, lim.thrOffR), v.toDouble(), lim.thresholdDb)
                                        },
                                        valueRange = -24f..0f,
                                    )
                                }
                            }

                            if (drc != null) {
                                val drcOn = effU32(listOf(drc.enableOff), if (drc.enabled) 1 else 0) != 0
                                val drcThr = effF32(drc.thrOffsetsL + drc.thrOffsetsR, drc.thresholdDb)
                                val drcRatio = effF32(drc.ratioOffsetsL + drc.ratioOffsetsR, drc.ratio)
                                val drcMakeup = effF32(listOf(drc.makeupOffL, drc.makeupOffR), drc.makeupDb)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(stringResource(R.string.amp_pe_drc), style = MaterialTheme.typography.labelLarge)
                                    ExpressiveSwitch(
                                        checked = drcOn,
                                        onCheckedChange = { on ->
                                            haptics.toggle(on)
                                            onUpdateU32(profile.sourcePath, profile.poolKey, listOf(drc.enableOff), if (on) 1 else 0, if (drc.enabled) 1 else 0)
                                        },
                                    )
                                }
                                if (drcOn) {
                                    Text(
                                        text = "${stringResource(R.string.acdb_tuner_band_threshold)}: ${"%.1f".format(Locale.US, drcThr)} $unitDb · Ratio ${"%.1f".format(Locale.US, drcRatio)}:1 · ${"%.1f".format(Locale.US, drcMakeup)} $unitDb",
                                        style = MaterialTheme.typography.labelSmall.tabularMono(),
                                        color = cs.onSurfaceVariant,
                                    )
                                    ExpressiveSlider(
                                        value = drcThr.toFloat(),
                                        onValueChange = { v -> onUpdateF32(profile.sourcePath, profile.poolKey, drc.thrOffsetsL + drc.thrOffsetsR, v.toDouble(), drc.thresholdDb) },
                                        valueRange = -48f..0f,
                                    )
                                    ExpressiveSlider(
                                        value = drcRatio.toFloat(),
                                        onValueChange = { v -> onUpdateF32(profile.sourcePath, profile.poolKey, drc.ratioOffsetsL + drc.ratioOffsetsR, v.toDouble(), drc.ratio) },
                                        valueRange = 1f..12f,
                                    )
                                }
                            }
                        }

                        PostEffectTab.BASS -> {
                            val bass = profile.bass ?: return@Column
                            val vbOn = bass.vbEnableOff?.let { effU32(listOf(it), if (bass.vbEnabled) 1 else 0) != 0 } ?: false
                            val vbFreq = bass.vbBoost1FreqOff?.let { effF32(listOf(it), bass.vbBoost1FreqHz) } ?: bass.vbBoost1FreqHz
                            val vbGain = bass.vbBoost1GainOff?.let { effF32(listOf(it), bass.vbBoost1GainDb) } ?: bass.vbBoost1GainDb
                            val subCut = if (bass.vbSubCutoffOffsets.isNotEmpty()) {
                                effF32(bass.vbSubCutoffOffsets, bass.vbSubCutoffHz)
                            } else {
                                bass.vbSubCutoffHz
                            }

                            if (bass.vbEnableOff != null) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(stringResource(R.string.amp_pe_virtual_bass), style = MaterialTheme.typography.labelLarge)
                                    ExpressiveSwitch(
                                        checked = vbOn,
                                        onCheckedChange = { on ->
                                            haptics.toggle(on)
                                            onUpdateU32(profile.sourcePath, profile.poolKey, listOf(bass.vbEnableOff!!), if (on) 1 else 0, if (bass.vbEnabled) 1 else 0)
                                        },
                                    )
                                }
                                BassEnhancerCanvas(
                                    boostRaw = (vbGain.coerceAtLeast(0.0) * 16.0).roundToInt(),
                                    cutoffHz = vbFreq.roundToInt().coerceIn(40, 800),
                                    widthRaw = 16,
                                    maxBoostRaw = 12 * 16,
                                    extractionEnabled = true,
                                    extractionCutoffHz = subCut.roundToInt().coerceIn(30, 250),
                                    enabled = vbOn,
                                    isLocked = !vbOn,
                                    onBoostChanged = { raw ->
                                        bass.vbBoost1GainOff?.let {
                                            onUpdateF32(profile.sourcePath, profile.poolKey, listOf(it), raw / 16.0, bass.vbBoost1GainDb)
                                        }
                                    },
                                    onCutoffChanged = { hz ->
                                        bass.vbBoost1FreqOff?.let {
                                            onUpdateF32(profile.sourcePath, profile.poolKey, listOf(it), hz.toDouble(), bass.vbBoost1FreqHz)
                                        }
                                    },
                                    onExtractionCutoffChanged = { hz ->
                                        if (bass.vbSubCutoffOffsets.isNotEmpty()) {
                                            onUpdateF32(profile.sourcePath, profile.poolKey, bass.vbSubCutoffOffsets, hz.toDouble(), bass.vbSubCutoffHz)
                                        }
                                    },
                                )
                            }

                            if (bass.subEnableOff != null) {
                                val subOn = effU32(listOf(bass.subEnableOff!!), if (bass.subEnabled) 1 else 0) != 0
                                val subGainOffsets = listOfNotNull(bass.subGainOffL, bass.subGainOffR)
                                val subGain = if (subGainOffsets.isNotEmpty()) effF32(subGainOffsets, bass.subGainDb) else bass.subGainDb
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(stringResource(R.string.amp_pe_sub_bass), style = MaterialTheme.typography.labelLarge)
                                    ExpressiveSwitch(
                                        checked = subOn,
                                        onCheckedChange = { on ->
                                            haptics.toggle(on)
                                            onUpdateU32(profile.sourcePath, profile.poolKey, listOf(bass.subEnableOff!!), if (on) 1 else 0, if (bass.subEnabled) 1 else 0)
                                        },
                                    )
                                }
                                if (subOn && subGainOffsets.isNotEmpty()) {
                                    Text(
                                        text = "${"%.1f".format(Locale.US, subGain)} $unitDb",
                                        style = MaterialTheme.typography.labelSmall.tabularMono(),
                                        color = cs.onSurfaceVariant,
                                    )
                                    ExpressiveSlider(
                                        value = subGain.toFloat(),
                                        onValueChange = { v ->
                                            onUpdateF32(profile.sourcePath, profile.poolKey, subGainOffsets, v.toDouble(), bass.subGainDb)
                                        },
                                        valueRange = -6f..12f,
                                    )
                                }
                            }
                        }

                        PostEffectTab.EQ_PHASE -> {
                            if (profile.eqBlocks.isNotEmpty()) {
                                val eqBlock = profile.eqBlocks.getOrElse(selectedEqIdx) { profile.eqBlocks.first() }
                                val eqOn = effU32(listOf(eqBlock.enableOff), if (eqBlock.enabled) 1 else 0) != 0
                                if (profile.eqBlocks.size > 1) {
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        profile.eqBlocks.forEachIndexed { idx, _ ->
                                            FilterChip(
                                                selected = selectedEqIdx == idx,
                                                onClick = { haptics.click(); selectedEqIdx = idx; selectedEqBandIdx = null },
                                                label = { Text("EQ ${idx + 1}") },
                                            )
                                        }
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(stringResource(R.string.amp_tuner_peq_title), style = MaterialTheme.typography.labelLarge)
                                    ExpressiveSwitch(
                                        checked = eqOn,
                                        onCheckedChange = { on ->
                                            haptics.toggle(on)
                                            onUpdateU32(profile.sourcePath, profile.poolKey, listOf(eqBlock.enableOff), if (on) 1 else 0, if (eqBlock.enabled) 1 else 0)
                                        },
                                    )
                                }
                                if (eqOn) {
                                    val chSlots = eqBlock.slots.filter { it.channelBank == 0 }
                                    val effBands = chSlots.map { s ->
                                        val kv = effBq(s.entryOff)
                                        val fHz = kv?.get("freq")?.toDoubleOrNull() ?: s.frequencyHz
                                        val gDb = kv?.get("gain")?.toDoubleOrNull() ?: s.gainDb
                                        val qVal = kv?.get("q")?.toDoubleOrNull() ?: s.q
                                        val byp = kv?.get("bypass")?.let { it == "1" } ?: !s.enabled
                                        RbjFilterSpec(
                                            type = if (byp) RbjFilterType.BYPASS else toRbjType(s.filterType),
                                            frequencyHz = fHz,
                                            q = qVal,
                                            gainDb = gDb,
                                        )
                                    }
                                    val freqs = remember {
                                        val minLog = ln(20.0)
                                        val maxLog = ln(20_000.0)
                                        DoubleArray(96) { i -> exp(minLog + (maxLog - minLog) * i / 95.0) }
                                    }
                                    val stockDb = remember(chSlots, profile.sampleRateHz) {
                                        val active = chSlots.filter { it.enabled }.map { s ->
                                            encodeAmpBand(s.slotIndex, s.filterType, s.frequencyHz, s.gainDb, s.q, profile.sampleRateHz)
                                        }
                                        TfaSpeakerBoostCodec.evaluateBankResponseDb(active, freqs, profile.sampleRateHz).toList()
                                    }
                                    val totalDb = remember(chSlots, effBands, profile.sampleRateHz) {
                                        val active = chSlots.mapIndexedNotNull { idx, s ->
                                            val eb = effBands[idx]
                                            if (eb.type == RbjFilterType.BYPASS) null
                                            else encodeAmpBand(s.slotIndex, s.filterType, eb.frequencyHz, eb.gainDb, eb.q, profile.sampleRateHz)
                                        }
                                        TfaSpeakerBoostCodec.evaluateBankResponseDb(active, freqs, profile.sampleRateHz).toList()
                                    }
                                    AcdbIirResponseChart(
                                        model = AcdbEqChartModel(
                                            frequenciesHz = freqs.toList(),
                                            stockDb = stockDb,
                                            userDeltaDb = List(freqs.size) { 0.0 },
                                            activeTotalDb = totalDb,
                                            selectedBandDb = List(freqs.size) { 0.0 },
                                            sampleRateHz = profile.sampleRateHz,
                                        ),
                                        userBands = effBands,
                                        selectedBandIndex = selectedEqBandIdx,
                                        isEditable = true,
                                        onSelectBand = { selectedEqBandIdx = it },
                                        onDragBand = { idx, freqHz, gainDb ->
                                            val slot = chSlots.getOrNull(idx) ?: return@AcdbIirResponseChart
                                            val curBand = effBands.getOrNull(idx)
                                            onUpdateBiquad(
                                                profile.sourcePath,
                                                profile.poolKey,
                                                slot.entryOff,
                                                slot.filterType.name,
                                                freqHz,
                                                gainDb,
                                                curBand?.q ?: slot.q,
                                                curBand?.type == RbjFilterType.BYPASS,
                                                false,
                                            )
                                        },
                                    )
                                }
                            }

                            profile.phase?.let { phase ->
                                val phaseOn = effU32(listOf(phase.enableOff), if (phase.enabled) 1 else 0) != 0
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(stringResource(R.string.amp_pe_phase), style = MaterialTheme.typography.labelLarge)
                                    ExpressiveSwitch(
                                        checked = phaseOn,
                                        onCheckedChange = { on ->
                                            haptics.toggle(on)
                                            onUpdateU32(profile.sourcePath, profile.poolKey, listOf(phase.enableOff), if (on) 1 else 0, if (phase.enabled) 1 else 0)
                                        },
                                    )
                                }
                                if (phaseOn) {
                                    val ch0 = phase.slots.filter { it.channelBank == 0 }
                                    val safeIdx = selectedPhaseBandIdx.coerceIn(0, (ch0.size - 1).coerceAtLeast(0))
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        ch0.forEachIndexed { i, s ->
                                            val f = effBq(s.entryOff)?.get("freq")?.toDoubleOrNull() ?: s.frequencyHz
                                            FilterChip(
                                                selected = safeIdx == i,
                                                onClick = { haptics.click(); selectedPhaseBandIdx = i },
                                                label = { Text(stringResource(R.string.amp_tuner_hpf_hz_fmt, f.roundToInt())) },
                                            )
                                        }
                                    }
                                    ch0.getOrNull(safeIdx)?.let { s ->
                                        val kv = effBq(s.entryOff)
                                        val fHz = kv?.get("freq")?.toDoubleOrNull() ?: s.frequencyHz
                                        val qVal = kv?.get("q")?.toDoubleOrNull() ?: s.q
                                        Text(
                                            text = "${stringResource(R.string.amp_tuner_hpf_hz_fmt, fHz.roundToInt())} · Q ${"%.2f".format(Locale.US, qVal)}",
                                            style = MaterialTheme.typography.labelSmall.tabularMono(),
                                            color = cs.onSurfaceVariant,
                                        )
                                        ExpressiveSlider(
                                            value = fHz.toFloat(),
                                            onValueChange = { v ->
                                                onUpdateBiquad(profile.sourcePath, profile.poolKey, s.entryOff, "ALL_PASS", v.toDouble(), 0.0, qVal, false, false)
                                            },
                                            valueRange = 40f..4000f,
                                        )
                                        ExpressiveSlider(
                                            value = qVal.toFloat(),
                                            onValueChange = { v ->
                                                onUpdateBiquad(profile.sourcePath, profile.poolKey, s.entryOff, "ALL_PASS", fHz, 0.0, v.toDouble(), false, false)
                                            },
                                            valueRange = 0.2f..12f,
                                        )
                                    }
                                }
                            }
                        }

                        null -> Unit
                    }

                    // Collapsible extra TLV sub-module toggles
                    if (profile.extraSubToggles.isNotEmpty()) {
                        Surface(
                            onClick = { haptics.click(); extraExpanded = !extraExpanded },
                            shape = RoundedCornerShape(12.dp),
                            color = cs.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = stringResource(R.string.amp_pe_extra_modules_fmt, profile.extraSubToggles.size),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    ExpressiveExpandChevron(expanded = extraExpanded)
                                }
                                ExpressiveExpandable(visible = extraExpanded) {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(top = 8.dp),
                                    ) {
                                        profile.extraSubToggles.forEach { st ->
                                            val stOn = effU32(listOf(st.enableOff), if (st.enabled) 1 else 0) != 0
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    text = formatExtraModuleLabel(st.labelKey),
                                                    style = MaterialTheme.typography.bodySmall,
                                                )
                                                ExpressiveSwitch(
                                                    checked = stOn,
                                                    onCheckedChange = { on ->
                                                        haptics.toggle(on)
                                                        onUpdateU32(profile.sourcePath, profile.poolKey, listOf(st.enableOff), if (on) 1 else 0, if (st.enabled) 1 else 0)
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
            }
        }
    }
}

@Composable
private fun formatScenarioLabel(tag: String, index: Int): String = when {
    tag.equals("channel_left", ignoreCase = true) ->
        stringResource(R.string.amp_tuner_role_left)
    tag.equals("channel_right", ignoreCase = true) ->
        stringResource(R.string.amp_tuner_role_right)
    tag.equals("channel_bottom", ignoreCase = true) ->
        stringResource(R.string.amp_tuner_role_main)
    tag.equals("channel_top", ignoreCase = true) ->
        stringResource(R.string.amp_tuner_role_top)
    tag.equals("media", ignoreCase = true) || tag.equals("default", ignoreCase = true) ->
        stringResource(R.string.amp_tuner_scenario_media)
    tag.equals("voice", ignoreCase = true) -> stringResource(R.string.amp_tuner_scenario_voice)
    tag.equals("ringtone", ignoreCase = true) -> stringResource(R.string.amp_tuner_scenario_ringtone)
    tag.equals("voip", ignoreCase = true) -> stringResource(R.string.amp_tuner_scenario_voip)
    tag.equals("movie", ignoreCase = true) -> stringResource(R.string.amp_tuner_scenario_movie)
    tag.equals("game", ignoreCase = true) -> stringResource(R.string.amp_tuner_scenario_game)
    tag.equals("receiver", ignoreCase = true) -> stringResource(R.string.amp_tuner_scenario_receiver)
    tag.equals("mmi_receiver", ignoreCase = true) -> stringResource(R.string.amp_tuner_scenario_mmi_rx)
    tag.equals("mmi_playback", ignoreCase = true) -> stringResource(R.string.amp_tuner_scenario_mmi_spk)
    tag.startsWith("scenario_") -> {
        val num = tag.removePrefix("scenario_").toIntOrNull()
        if (num != null) stringResource(R.string.amp_tuner_scenario_fmt, num) else "#${index + 1}"
    }
    tag.isNotBlank() -> tag
    else -> "#${index + 1}"
}

private fun formatExtraModuleLabel(key: String): String = when (key) {
    "pre_gain" -> "Pre-Gain"
    "stereo_widener" -> "Stereo Widener"
    "sidechain_drc" -> "Sidechain DRC"
    "dynamic_eq" -> "Dynamic EQ"
    else -> key.replace('_', ' ').replaceFirstChar { it.uppercase() }
}

private fun toRbjType(type: AmpFilterType): RbjFilterType = when (type) {
    AmpFilterType.HPF -> RbjFilterType.HIGH_PASS
    AmpFilterType.LPF -> RbjFilterType.LOW_PASS
    AmpFilterType.LOW_SHELF -> RbjFilterType.LOW_SHELF
    AmpFilterType.HIGH_SHELF -> RbjFilterType.HIGH_SHELF
    AmpFilterType.PEAKING, AmpFilterType.BYPASS -> RbjFilterType.PEAKING
}

private fun encodeAmpBand(
    slotIndex: Int,
    type: AmpFilterType,
    freqHz: Double,
    gainDb: Double,
    q: Double,
    sr: Int,
): AmpBiquadBand {
    val enc = TfaSpeakerBoostCodec.encodeBiquadSlot(type, freqHz, q, gainDb, 0.0, sr)
    val scale = if (enc != null && enc[0] >= 0) (1 shl (23 - enc[0])).toDouble() else 1.0
    return AmpBiquadBand(
        slotIndex = slotIndex,
        channelBank = 0,
        filterType = type,
        bypassed = false,
        frequencyHz = freqHz,
        q = q,
        gainDb = gainDb,
        passbandGainDb = 0.0,
        a2 = if (enc != null) -enc[1] / scale else 0.0,
        a1 = if (enc != null) -enc[2] / scale else 0.0,
        b2 = if (enc != null) enc[3] / scale else 0.0,
        b1 = if (enc != null) enc[4] / scale else 0.0,
        b0 = if (enc != null) enc[5] / scale else 1.0,
    )
}
