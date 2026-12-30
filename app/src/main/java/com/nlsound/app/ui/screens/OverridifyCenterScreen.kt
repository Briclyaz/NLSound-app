package com.nlsound.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nlsound.app.R
import com.nlsound.app.ui.PropTruthScanUiState
import com.nlsound.app.ui.components.AdaptiveContentContainer
import com.nlsound.app.ui.components.AppAdaptiveBottomSheet
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.BentoCard
import com.nlsound.app.ui.components.ExpressiveActionButtonGroup
import com.nlsound.app.ui.components.ExpressiveActionItem
import com.nlsound.app.ui.components.ExpressiveButtonStyle
import com.nlsound.app.ui.components.ExpressiveLazyColumnScrollbar
import com.nlsound.app.ui.components.ExpressiveScreenTopBar
import com.nlsound.app.ui.components.ExpressiveTopBarBackButton
import com.nlsound.app.ui.components.ExpressiveTopBarIconButton
import com.nlsound.app.ui.components.ExpressiveWavyLinearProgress
import com.nlsound.app.ui.components.StatusPill
import com.nlsound.app.ui.components.TonalIconContainer
import com.nlsound.app.ui.components.expressive.BadgeTone
import com.nlsound.app.ui.components.expressive.ExpressiveExpandChevron
import com.nlsound.app.ui.components.expressive.ExpressiveExpandable
import com.nlsound.app.ui.components.expressive.SegmentedPillBar
import com.nlsound.app.ui.components.expressive.StatusBadge
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.state.OverridifyCenterUiState
import com.nlsound.app.ui.theme.LocalStatusPalette
import com.nlsound.app.ui.theme.tabularMono
import com.nlsound.core.audio.AudioPropSubcategory
import com.nlsound.core.audio.OverridifyAudioClassifier
import com.nlsound.core.audio.PropHookSource
import com.nlsound.core.audio.PropScanStage
import com.nlsound.core.audio.PropTruthEntry
import com.nlsound.core.audio.PropTruthReport
import com.nlsound.core.audio.PropValueOrigin
import com.nlsound.core.audio.PropVerdictKind
import kotlinx.coroutines.flow.StateFlow

private enum class OverridifyMode {
    AUDIO,
    ALL,
    VERIFY,
}

private enum class AudioFilterChip {
    ALL,
    MANAGED,
    HAL_DSP,
    VENDOR_OEM,
    BLUETOOTH,
    VOICE_MIC,
    MODIFIED,
}

private enum class AllFilterChip {
    ALL,
    ELF,
    DEX,
    RC,
    CUSTOM,
    MODIFIED,
}

private data class OverridifyPropertyItem(
    val key: String,
    val truth: PropTruthEntry?,
    val liveValue: String?,
    val activeOverride: String?,
    val draftOverride: String?,
    val subcategory: AudioPropSubcategory,
    val isAudio: Boolean,
) {
    val isAlive: Boolean get() = truth?.isAlive == true
    val hasDraftOverride: Boolean get() = draftOverride != null
    val isCustomDirty: Boolean get() = activeOverride != draftOverride
    val isModified: Boolean
        get() = hasDraftOverride ||
            truth?.valueOrigin == PropValueOrigin.NLSOUND_MODULE ||
            truth?.valueOrigin == PropValueOrigin.EXTERNAL_MODULE ||
            truth?.valueOrigin == PropValueOrigin.PERSIST_DATA

    val sourceKind: PropHookSource?
        get() = truth?.hits?.firstOrNull()?.hookSource

    val compiledDefault: String?
        get() {
            val t = truth ?: return null
            return when (t.primaryVerdict) {
                PropVerdictKind.DEFAULT_STR -> {
                    val s = t.compiledDefault?.trim().orEmpty()
                    if (s.isNotEmpty()) s else "\"\""
                }
                else -> t.compiledDefault?.trim()?.takeIf { it.isNotEmpty() }
            }
        }

    val effectiveCurrent: String?
        get() = liveValue?.takeIf { it.isNotBlank() } ?: truth?.effectiveCurrentValue()
}

private data class EditorTarget(
    val key: String?,
    val initialValue: String?,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun OverridifyCenterScreen(
    propTruth: PropTruthReport?,
    propTruthScanState: StateFlow<PropTruthScanUiState>,
    centerState: OverridifyCenterUiState,
    activeCustomProps: Map<String, String>,
    draftCustomProps: Map<String, String>,
    onBack: () -> Unit,
    onRescan: () -> Unit,
    onSetCustomProp: (String, String) -> Unit,
    onSetCustomPropsBatch: (Map<String, String>) -> Unit,
    onRemoveCustomProp: (String) -> Unit,
    onClearCustomProps: () -> Unit,
    onOpenApplyPlan: () -> Unit,
    onExportReport: (String) -> Unit,
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val palette = LocalStatusPalette.current
    val haptics = rememberAppHaptics()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val listState = rememberLazyListState()
    val scanState by propTruthScanState.collectAsStateWithLifecycle()

    var mode by rememberSaveable { mutableStateOf(OverridifyMode.AUDIO) }
    var audioFilter by rememberSaveable { mutableStateOf(AudioFilterChip.ALL) }
    var allFilter by rememberSaveable { mutableStateOf(AllFilterChip.ALL) }
    var visibleCap by rememberSaveable { mutableIntStateOf(80) }

    val searchState = rememberTextFieldState()
    val batchInputState = rememberTextFieldState()
    val expandedKeys = remember { mutableStateMapOf<String, Boolean>() }
    var editorTarget by remember { mutableStateOf<EditorTarget?>(null) }

    val allItems = remember(propTruth, centerState.liveProps, activeCustomProps, draftCustomProps) {
        val keys = LinkedHashSet<String>()
        propTruth?.entries?.keys?.let { keys.addAll(it) }
        keys.addAll(centerState.liveProps.keys)
        keys.addAll(activeCustomProps.keys)
        keys.addAll(draftCustomProps.keys)

        keys.asSequence()
            .filter { !OverridifyAudioClassifier.isNoiseProperty(it) }
            .map { key ->
                val truth = propTruth?.lookup(key)
                val live = centerState.liveProps[key] ?: truth?.liveValue
                val draftVal = draftCustomProps[key]
                val activeVal = activeCustomProps[key]
                val isAudio = OverridifyAudioClassifier.isAudioProperty(key, truth)
                val sub = OverridifyAudioClassifier.classifyAudioSubcategory(
                    key = key,
                    entry = truth,
                    isCustomOverride = draftVal != null || activeVal != null,
                )
                OverridifyPropertyItem(
                    key = key,
                    truth = truth,
                    liveValue = live,
                    activeOverride = activeVal,
                    draftOverride = draftVal,
                    subcategory = sub,
                    isAudio = isAudio,
                )
            }
            .sortedWith(
                compareByDescending<OverridifyPropertyItem> { it.hasDraftOverride }
                    .thenByDescending { it.isAlive }
                    .thenBy { it.key },
            )
            .toList()
    }

    val audioItems = remember(allItems) { allItems.filter { it.isAudio } }
    val query = searchState.text.toString().trim().lowercase()

    val filteredItems = remember(mode, audioItems, allItems, audioFilter, allFilter, query) {
        when (mode) {
            OverridifyMode.AUDIO -> audioItems.filter { item ->
                val matchFilter = when (audioFilter) {
                    AudioFilterChip.ALL -> true
                    AudioFilterChip.MANAGED -> item.subcategory == AudioPropSubcategory.MANAGED
                    AudioFilterChip.HAL_DSP -> item.subcategory == AudioPropSubcategory.HAL_DSP
                    AudioFilterChip.VENDOR_OEM -> item.subcategory == AudioPropSubcategory.VENDOR_OEM
                    AudioFilterChip.BLUETOOTH -> item.subcategory == AudioPropSubcategory.BLUETOOTH
                    AudioFilterChip.VOICE_MIC -> item.subcategory == AudioPropSubcategory.VOICE_MIC
                    AudioFilterChip.MODIFIED -> item.isModified
                }
                matchFilter && (query.isEmpty() || item.key.lowercase().contains(query) ||
                    item.truth?.hits?.any { it.binaryName.lowercase().contains(query) } == true)
            }
            OverridifyMode.ALL -> allItems.filter { item ->
                val matchFilter = when (allFilter) {
                    AllFilterChip.ALL -> true
                    AllFilterChip.ELF -> item.truth?.hits?.any { it.hookSource == PropHookSource.ELF_NATIVE } == true
                    AllFilterChip.DEX -> item.truth?.hits?.any { it.hookSource == PropHookSource.DEX_BYTECODE } == true
                    AllFilterChip.RC -> item.truth?.hits?.any { it.hookSource == PropHookSource.INIT_RC } == true
                    AllFilterChip.CUSTOM -> item.hasDraftOverride
                    AllFilterChip.MODIFIED -> item.isModified
                }
                matchFilter && (query.isEmpty() || item.key.lowercase().contains(query) ||
                    item.truth?.hits?.any { it.binaryName.lowercase().contains(query) } == true)
            }
            OverridifyMode.VERIFY -> emptyList()
        }
    }

    val batchLines = remember(batchInputState.text.toString()) {
        OverridifyAudioClassifier.parseBatchPropInput(batchInputState.text.toString())
    }
    val verifiedBatchToApply = remember(batchLines, propTruth) {
        val map = LinkedHashMap<String, String>()
        for (line in batchLines) {
            val proposed = line.proposedValue ?: continue
            if (propTruth?.lookup(line.key)?.isAlive == true) {
                map[line.key] = proposed
            }
        }
        map
    }

    val hasCustomDraftChanges = draftCustomProps != activeCustomProps
    val customDiffCount = remember(activeCustomProps, draftCustomProps) {
        val keys = activeCustomProps.keys + draftCustomProps.keys
        keys.count { activeCustomProps[it] != draftCustomProps[it] }
    }

    val activeEditor = editorTarget
    if (activeEditor != null) {
        OverridifyPropEditorSheet(
            initialKey = activeEditor.key,
            initialValue = activeEditor.initialValue,
            propTruth = propTruth,
            liveProps = centerState.liveProps,
            draftCustomProps = draftCustomProps,
            onSave = { k, v ->
                haptics.click()
                onSetCustomProp(k, v)
                editorTarget = null
            },
            onReset = { k ->
                haptics.click()
                onRemoveCustomProp(k)
                editorTarget = null
            },
            onDismiss = { editorTarget = null },
        )
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = cs.background,
        topBar = {
            ExpressiveScreenTopBar(
                title = stringResource(R.string.overridify_center_title),
                subtitle = propTruth?.scannerVersion?.takeIf { it.isNotBlank() },
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    ExpressiveTopBarBackButton(onClick = { haptics.click(); onBack() })
                },
                actions = {
                    ExpressiveTopBarIconButton(
                        onClick = {
                            haptics.click()
                            val report = buildOverridifyReportText(
                                propTruth = propTruth,
                                audioItems = audioItems,
                                customProps = draftCustomProps,
                            )
                            onExportReport(report)
                        },
                        icon = AppIcons.Upload,
                        contentDescription = stringResource(R.string.overridify_export_action),
                    )
                    ExpressiveTopBarIconButton(
                        onClick = {
                            haptics.click()
                            onRescan()
                        },
                        icon = AppIcons.Refresh,
                        contentDescription = stringResource(R.string.overridify_rescan_action),
                    )
                },
            )
        },
        bottomBar = {
            AnimatedVisibility(
                visible = hasCustomDraftChanges,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
            ) {
                Surface(
                    color = cs.surfaceContainerHigh,
                    shadowElevation = 6.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.overridify_pending_count, customDiffCount),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = stringResource(R.string.overridify_pending_hint),
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurfaceVariant,
                            )
                        }
                        if (draftCustomProps.isNotEmpty()) {
                            OutlinedButton(
                                onClick = {
                                    haptics.click()
                                    onClearCustomProps()
                                },
                                shapes = ButtonDefaults.shapes(),
                            ) {
                                Text(stringResource(R.string.overridify_clear_action))
                            }
                        }
                        Button(
                            onClick = {
                                haptics.click()
                                onOpenApplyPlan()
                            },
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Text(stringResource(R.string.action_review_apply))
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        AdaptiveContentContainer(modifier = Modifier.padding(innerPadding)) {
            Box(modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 8.dp,
                        bottom = if (hasCustomDraftChanges) 104.dp else 28.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Live scan progress banner
                    item(key = "scan_progress") {
                        ExpressiveExpandable(visible = scanState.isScanning) {
                            val prog = scanState.progress
                            val stageLabel = when (prog?.stage) {
                                PropScanStage.COLLECT -> stringResource(R.string.overridify_stage_collect)
                                PropScanStage.INDEXING -> stringResource(R.string.overridify_stage_index)
                                PropScanStage.SCANNING_ELF -> stringResource(R.string.overridify_stage_elf)
                                PropScanStage.SCANNING_DEX -> stringResource(R.string.overridify_stage_dex)
                                PropScanStage.FINALIZING, null -> stringResource(R.string.overridify_stage_finalize)
                            }
                            BentoCard(
                                modifier = Modifier.fillMaxWidth(),
                                containerColor = cs.primaryContainer.copy(alpha = 0.45f),
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = stageLabel,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        if (prog != null && prog.total > 0) {
                                            Text(
                                                text = "${prog.done} / ${prog.total}",
                                                style = MaterialTheme.typography.labelSmall.tabularMono(),
                                                color = cs.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    ExpressiveWavyLinearProgress(
                                        progress = { prog?.fraction ?: 0f },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }
                    }

                    // Summary Bento card
                    item(key = "summary") {
                        BentoCard(modifier = Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    SummaryStatPill(
                                        label = stringResource(R.string.overridify_stat_audio),
                                        value = audioItems.size.toString(),
                                        modifier = Modifier.weight(1f),
                                    )
                                    SummaryStatPill(
                                        label = stringResource(R.string.overridify_stat_verified),
                                        value = (propTruth?.allAlivePropKeysCount ?: 0).toString(),
                                        modifier = Modifier.weight(1f),
                                    )
                                    SummaryStatPill(
                                        label = stringResource(R.string.overridify_stat_custom),
                                        value = draftCustomProps.size.toString(),
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                val meta = if (propTruth != null && propTruth.isComplete) {
                                    "ELF ${propTruth.scannedElfCount} · DEX ${propTruth.scannedDexCount} · RC ${propTruth.scannedRcCount} · ${propTruth.scanDurationMs} ms"
                                } else {
                                    propTruth?.errorMessage ?: stringResource(R.string.overridify_not_scanned)
                                }
                                Text(
                                    text = meta,
                                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                                    color = cs.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    // Mode switcher
                    item(key = "mode_switcher") {
                        SegmentedPillBar(
                            options = listOf(
                                stringResource(R.string.overridify_tab_audio),
                                stringResource(R.string.overridify_tab_all),
                                stringResource(R.string.overridify_tab_verify),
                            ),
                            selectedIndex = mode.ordinal,
                            onSelected = { idx ->
                                haptics.click()
                                mode = OverridifyMode.entries[idx]
                                visibleCap = 80
                            },
                            height = 42.dp,
                        )
                    }

                    if (mode == OverridifyMode.AUDIO || mode == OverridifyMode.ALL) {
                        item(key = "search_and_add") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                OutlinedTextField(
                                    state = searchState,
                                    placeholder = { Text(stringResource(R.string.overridify_search_hint)) },
                                    lineLimits = TextFieldLineLimits.SingleLine,
                                    leadingIcon = {
                                        Icon(
                                            imageVector = AppIcons.Search,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    },
                                    trailingIcon = if (searchState.text.isNotEmpty()) {
                                        {
                                            IconButton(onClick = { searchState.clearText() }) {
                                                Icon(
                                                    imageVector = AppIcons.Close,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        }
                                    } else {
                                        null
                                    },
                                    shape = MaterialTheme.shapes.large,
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedButton(
                                    onClick = {
                                        haptics.click()
                                        editorTarget = EditorTarget(key = null, initialValue = "")
                                    },
                                    shapes = ButtonDefaults.shapes(),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                                ) {
                                    Icon(
                                        imageVector = AppIcons.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }

                        item(key = "filter_chips") {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (mode == OverridifyMode.AUDIO) {
                                    items(AudioFilterChip.entries, key = { it.name }) { chip ->
                                        val label = when (chip) {
                                            AudioFilterChip.ALL -> stringResource(R.string.overridify_filter_all)
                                            AudioFilterChip.MANAGED -> stringResource(R.string.overridify_filter_managed)
                                            AudioFilterChip.HAL_DSP -> stringResource(R.string.overridify_filter_hal_dsp)
                                            AudioFilterChip.VENDOR_OEM -> stringResource(R.string.overridify_filter_vendor)
                                            AudioFilterChip.BLUETOOTH -> stringResource(R.string.overridify_filter_bt)
                                            AudioFilterChip.VOICE_MIC -> stringResource(R.string.overridify_filter_voice_mic)
                                            AudioFilterChip.MODIFIED -> stringResource(R.string.overridify_filter_modified)
                                        }
                                        FilterChip(
                                            selected = audioFilter == chip,
                                            onClick = {
                                                haptics.tick()
                                                audioFilter = chip
                                                visibleCap = 80
                                            },
                                            label = { Text(label) },
                                        )
                                    }
                                } else {
                                    items(AllFilterChip.entries, key = { it.name }) { chip ->
                                        val label = when (chip) {
                                            AllFilterChip.ALL -> stringResource(R.string.overridify_filter_all)
                                            AllFilterChip.ELF -> "ELF"
                                            AllFilterChip.DEX -> "DEX"
                                            AllFilterChip.RC -> "RC"
                                            AllFilterChip.CUSTOM -> stringResource(R.string.overridify_filter_custom)
                                            AllFilterChip.MODIFIED -> stringResource(R.string.overridify_filter_modified)
                                        }
                                        FilterChip(
                                            selected = allFilter == chip,
                                            onClick = {
                                                haptics.tick()
                                                allFilter = chip
                                                visibleCap = 80
                                            },
                                            label = { Text(label) },
                                        )
                                    }
                                }
                            }
                        }

                        if (filteredItems.isEmpty()) {
                            item(key = "empty_list") {
                                BentoCard(modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = stringResource(R.string.overridify_empty_results),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = cs.onSurfaceVariant,
                                    )
                                }
                            }
                        } else {
                            val shown = filteredItems.take(visibleCap)
                            items(shown, key = { it.key }) { item ->
                                val expanded = expandedKeys[item.key] == true
                                OverridifyPropertyCard(
                                    item = item,
                                    expanded = expanded,
                                    modifier = Modifier.animateItem(),
                                    onToggleExpand = {
                                        haptics.tick()
                                        expandedKeys[item.key] = !expanded
                                    },
                                    onEdit = {
                                        haptics.click()
                                        editorTarget = EditorTarget(
                                            key = item.key,
                                            initialValue = item.draftOverride ?: item.effectiveCurrent.orEmpty(),
                                        )
                                    },
                                    onResetOverride = {
                                        haptics.click()
                                        onRemoveCustomProp(item.key)
                                    },
                                    onCopy = { text ->
                                        haptics.click()
                                        copyToClipboard(context, "overridify", text)
                                    },
                                )
                            }

                            if (filteredItems.size > visibleCap) {
                                item(key = "show_more") {
                                    OutlinedButton(
                                        onClick = {
                                            haptics.click()
                                            visibleCap += 80
                                        },
                                        shapes = ButtonDefaults.shapes(),
                                        modifier = Modifier.fillMaxWidth().animateItem(),
                                    ) {
                                        Text(
                                            stringResource(
                                                R.string.overridify_show_more,
                                                filteredItems.size - visibleCap,
                                            ),
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        // VERIFY tab: Batch verifier + External module audit
                        item(key = "batch_verifier") {
                            BentoCard(modifier = Modifier.fillMaxWidth()) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(
                                        text = stringResource(R.string.overridify_batch_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = stringResource(R.string.overridify_batch_desc),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = cs.onSurfaceVariant,
                                    )
                                    OutlinedTextField(
                                        state = batchInputState,
                                        placeholder = {
                                            Text("ro.config.media_vol_steps=30\npersist.audio.foo=1")
                                        },
                                        lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 3, maxHeightInLines = 7),
                                        shape = MaterialTheme.shapes.large,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = {
                                                haptics.click()
                                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                val pasted = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                                                if (pasted.isNotBlank()) {
                                                    batchInputState.setTextAndPlaceCursorAtEnd(pasted)
                                                }
                                            },
                                            shapes = ButtonDefaults.shapes(),
                                        ) {
                                            Text(stringResource(R.string.overridify_paste_action))
                                        }
                                        if (batchInputState.text.isNotEmpty()) {
                                            OutlinedButton(
                                                onClick = {
                                                    haptics.click()
                                                    batchInputState.clearText()
                                                },
                                                shapes = ButtonDefaults.shapes(),
                                            ) {
                                                Text(stringResource(R.string.overridify_clear_action))
                                            }
                                        }
                                    }

                                    if (batchLines.isNotEmpty()) {
                                        val aliveCount = batchLines.count { propTruth?.lookup(it.key)?.isAlive == true }
                                        val missingCount = batchLines.size - aliveCount
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            StatusBadge(
                                                text = stringResource(R.string.overridify_batch_alive_fmt, aliveCount),
                                                tone = BadgeTone.SUCCESS,
                                            )
                                            StatusBadge(
                                                text = stringResource(R.string.overridify_batch_missing_fmt, missingCount),
                                                tone = if (missingCount > 0) BadgeTone.WARNING else BadgeTone.NEUTRAL,
                                            )
                                        }
                                        if (verifiedBatchToApply.isNotEmpty()) {
                                            Button(
                                                onClick = {
                                                    haptics.click()
                                                    onSetCustomPropsBatch(verifiedBatchToApply)
                                                },
                                                shapes = ButtonDefaults.shapes(),
                                                modifier = Modifier.fillMaxWidth(),
                                            ) {
                                                Text(
                                                    stringResource(
                                                        R.string.overridify_batch_apply_verified,
                                                        verifiedBatchToApply.size,
                                                    ),
                                                )
                                            }
                                        }
                                        HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.35f))
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            batchLines.forEach { line ->
                                                val truth = propTruth?.lookup(line.key)
                                                val isAlive = truth?.isAlive == true
                                                Surface(
                                                    shape = RoundedCornerShape(12.dp),
                                                    color = cs.surfaceContainerHigh,
                                                    modifier = Modifier.fillMaxWidth(),
                                                ) {
                                                    Column(
                                                        modifier = Modifier.padding(10.dp),
                                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.fillMaxWidth(),
                                                            horizontalArrangement = Arrangement.SpaceBetween,
                                                            verticalAlignment = Alignment.CenterVertically,
                                                        ) {
                                                            Text(
                                                                text = line.key,
                                                                style = MaterialTheme.typography.labelMedium.tabularMono(),
                                                                fontWeight = FontWeight.SemiBold,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                                modifier = Modifier.weight(1f).padding(end = 8.dp),
                                                            )
                                                            StatusBadge(
                                                                text = if (truth != null && truth.isAlive) {
                                                                    truth.hits.firstOrNull()?.hookSource?.shortLabel() ?: "OK"
                                                                } else {
                                                                    stringResource(R.string.overridify_status_not_found)
                                                                },
                                                                tone = if (isAlive) BadgeTone.SUCCESS else BadgeTone.WARNING,
                                                            )
                                                        }
                                                        val detail = buildString {
                                                            line.proposedValue?.let { append("→ $it") }
                                                            truth?.compiledDefault?.takeIf { it.isNotBlank() }?.let {
                                                                if (isNotEmpty()) append(" · ")
                                                                append("def: $it")
                                                            }
                                                            truth?.hits?.firstOrNull()?.binaryName?.let {
                                                                if (isNotEmpty()) append(" · ")
                                                                append(it)
                                                            }
                                                        }
                                                        if (detail.isNotEmpty()) {
                                                            Text(
                                                                text = detail,
                                                                style = MaterialTheme.typography.labelSmall.tabularMono(),
                                                                color = cs.onSurfaceVariant,
                                                                maxLines = 2,
                                                                overflow = TextOverflow.Ellipsis,
                                                            )
                                                        }
                                                        val proposedVal = line.proposedValue
                                                        if (proposedVal != null) {
                                                            OutlinedButton(
                                                                onClick = {
                                                                    haptics.click()
                                                                    onSetCustomProp(line.key, proposedVal)
                                                                },
                                                                shapes = ButtonDefaults.shapes(),
                                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                                modifier = Modifier.height(32.dp),
                                                            ) {
                                                                Text(
                                                                    text = stringResource(R.string.overridify_add_to_plan),
                                                                    style = MaterialTheme.typography.labelSmall,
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

                ExpressiveLazyColumnScrollbar(
                    listState = listState,
                    totalCount = if (mode == OverridifyMode.VERIFY) {
                        batchLines.size + 2
                    } else {
                        filteredItems.size.coerceAtMost(visibleCap) + 4
                    },
                    modifier = Modifier.align(Alignment.CenterEnd),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OverridifyPropertyCard(
    item: OverridifyPropertyItem,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onEdit: () -> Unit,
    onResetOverride: () -> Unit,
    onCopy: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val palette = LocalStatusPalette.current
    BentoCard(
        onClick = onToggleExpand,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = item.key,
                        style = MaterialTheme.typography.bodyMedium.tabularMono(),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = if (expanded) 3 else 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        val srcBadge = when {
                            item.isAlive -> item.sourceKind?.shortLabel() ?: "OK"
                            else -> stringResource(R.string.overridify_status_not_found)
                        }
                        StatusBadge(
                            text = srcBadge,
                            tone = if (item.isAlive) BadgeTone.SUCCESS else BadgeTone.NEUTRAL,
                            mono = item.isAlive,
                        )
                        if (item.hasDraftOverride) {
                            StatusBadge(
                                text = stringResource(
                                    if (item.isCustomDirty) R.string.overridify_badge_plan else R.string.overridify_badge_override,
                                ),
                                tone = if (item.isCustomDirty) BadgeTone.WARNING else BadgeTone.PRIMARY,
                            )
                        }
                    }
                    val summaryVal = buildString {
                        val def = item.compiledDefault
                        val cur = item.effectiveCurrent
                        val ovr = item.draftOverride
                        if (def != null) append(def)
                        if (cur != null && cur != def) {
                            if (isNotEmpty()) append(" → ")
                            append(cur)
                        }
                        if (ovr != null) {
                            if (isNotEmpty()) append("  ⟹  ")
                            append(ovr)
                        }
                    }
                    if (summaryVal.isNotEmpty()) {
                        Text(
                            text = summaryVal,
                            style = MaterialTheme.typography.labelSmall.tabularMono(),
                            color = if (item.hasDraftOverride) palette.ok else cs.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                ExpressiveExpandChevron(expanded = expanded)
            }

            ExpressiveExpandable(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.3f))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SummaryStatPill(
                            label = stringResource(R.string.overridify_col_default),
                            value = item.compiledDefault ?: "—",
                            modifier = Modifier.weight(1f),
                        )
                        SummaryStatPill(
                            label = stringResource(R.string.overridify_col_current),
                            value = item.effectiveCurrent ?: "[unset]",
                            modifier = Modifier.weight(1f),
                        )
                        SummaryStatPill(
                            label = stringResource(R.string.overridify_col_origin),
                            value = originShortLabel(item.truth?.valueOrigin),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    item.truth?.let { truth ->
                        if (truth.primaryVerdict != PropVerdictKind.NOT_FOUND_IN_BINARY) {
                            Text(
                                text = truth.primaryVerdict.name,
                                style = MaterialTheme.typography.labelSmall.tabularMono(),
                                color = cs.primary,
                            )
                        }
                        if (truth.hits.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                truth.hits.take(6).forEach { hit ->
                                    Surface(
                                        onClick = { onCopy(hit.binaryPath) },
                                        shape = RoundedCornerShape(8.dp),
                                        color = cs.surfaceContainerHigh,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text(
                                            text = "${hit.hookSource.shortLabel()} · ${hit.binaryPath}",
                                            style = MaterialTheme.typography.labelSmall.tabularMono(),
                                            color = cs.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    val actions = buildList {
                        add(
                            ExpressiveActionItem(
                                label = stringResource(
                                    if (item.hasDraftOverride) R.string.overridify_edit_action else R.string.overridify_override_action,
                                ),
                                style = ExpressiveButtonStyle.TONAL,
                                onClick = onEdit,
                            ),
                        )
                        if (item.hasDraftOverride) {
                            add(
                                ExpressiveActionItem(
                                    label = stringResource(R.string.overridify_reset_action),
                                    style = ExpressiveButtonStyle.OUTLINED,
                                    isDestructive = true,
                                    onClick = onResetOverride,
                                ),
                            )
                        }
                        add(
                            ExpressiveActionItem(
                                label = stringResource(R.string.overridify_copy_action),
                                style = ExpressiveButtonStyle.OUTLINED,
                                onClick = { onCopy("${item.key}=${item.draftOverride ?: item.effectiveCurrent.orEmpty()}") },
                            ),
                        )
                    }
                    ExpressiveActionButtonGroup(items = actions, height = 38.dp)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OverridifyPropEditorSheet(
    initialKey: String?,
    initialValue: String?,
    propTruth: PropTruthReport?,
    liveProps: Map<String, String>,
    draftCustomProps: Map<String, String>,
    onSave: (String, String) -> Unit,
    onReset: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val palette = LocalStatusPalette.current
    val keyState = rememberTextFieldState(initialKey.orEmpty())
    val valueState = rememberTextFieldState(initialValue.orEmpty())

    val key = keyState.text.toString().trim()
    val validKey = OverridifyAudioClassifier.isValidPropertyKey(key)
    val truth = remember(key, propTruth) { if (validKey) propTruth?.lookup(key) else null }
    val isAlive = truth?.isAlive == true
    val liveVal = liveProps[key]
    val needsReboot = key.startsWith("ro.") || key.startsWith("aaudio.") || key.startsWith("audio.") || key.startsWith("af.")
    val hasExistingOverride = key in draftCustomProps

    val boolOptions = remember(truth?.primaryVerdict, truth?.compiledDefault, liveVal) {
        val sample = (truth?.compiledDefault ?: liveVal).orEmpty().lowercase()
        when {
            sample == "true" || sample == "false" -> listOf("false", "true")
            truth?.primaryVerdict == PropVerdictKind.DEFAULT_BOOL && (sample == "0" || sample == "1") -> listOf("0", "1")
            else -> null
        }
    }

    AppAdaptiveBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TonalIconContainer(
                    icon = AppIcons.Shield,
                    containerColor = cs.primaryContainer,
                    contentColor = cs.onPrimaryContainer,
                    size = 44.dp,
                    iconSize = 22.dp,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(
                            if (initialKey == null) R.string.overridify_add_prop_title else R.string.overridify_edit_prop_title,
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    if (initialKey != null) {
                        Text(
                            text = initialKey,
                            style = MaterialTheme.typography.labelSmall.tabularMono(),
                            color = cs.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (initialKey == null) {
                OutlinedTextField(
                    state = keyState,
                    label = { Text(stringResource(R.string.overridify_key_label)) },
                    placeholder = { Text("persist.vendor.audio.example") },
                    lineLimits = TextFieldLineLimits.SingleLine,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (validKey && !isAlive) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = palette.warnContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.overridify_warn_not_found),
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurface,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }

            if (validKey && needsReboot) {
                StatusPill(
                    text = stringResource(R.string.plan_reboot_needed),
                    color = palette.warn,
                    containerColor = palette.warnContainer,
                )
            }

            if (boolOptions != null) {
                val cur = valueState.text.toString().trim().lowercase()
                val idx = boolOptions.indexOf(cur).coerceAtLeast(0)
                SegmentedPillBar(
                    options = boolOptions,
                    selectedIndex = idx,
                    onSelected = { valueState.setTextAndPlaceCursorAtEnd(boolOptions[it]) },
                    height = 38.dp,
                )
            }

            OutlinedTextField(
                state = valueState,
                label = { Text(stringResource(R.string.overridify_value_label)) },
                lineLimits = TextFieldLineLimits.SingleLine,
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth(),
            )

            val quickSuggestions = listOfNotNull(
                truth?.compiledDefault?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.overridify_col_default) to it },
                liveVal?.takeIf { it.isNotBlank() && it != truth?.compiledDefault }?.let { stringResource(R.string.overridify_col_current) to it },
            )
            if (quickSuggestions.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    quickSuggestions.forEach { (label, valText) ->
                        FilterChip(
                            selected = valueState.text.toString().trim() == valText,
                            onClick = { valueState.setTextAndPlaceCursorAtEnd(valText) },
                            label = { Text("$label: $valText", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                }
            }

            ExpressiveActionButtonGroup(
                items = buildList {
                    if (hasExistingOverride) {
                        add(
                            ExpressiveActionItem(
                                label = stringResource(R.string.overridify_reset_action),
                                style = ExpressiveButtonStyle.OUTLINED,
                                isDestructive = true,
                                weight = 0.7f,
                                onClick = { onReset(key) },
                            ),
                        )
                    }
                    add(
                        ExpressiveActionItem(
                            label = stringResource(R.string.overridify_save_to_plan),
                            style = ExpressiveButtonStyle.FILLED,
                            enabled = validKey && valueState.text.isNotBlank(),
                            onClick = { onSave(key, valueState.text.toString().trim()) },
                        ),
                    )
                },
                height = 46.dp,
            )
        }
    }
}

@Composable
private fun SummaryStatPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge.tabularMono(),
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun PropHookSource.shortLabel(): String = when (this) {
    PropHookSource.ELF_NATIVE -> "ELF"
    PropHookSource.DEX_BYTECODE -> "DEX"
    PropHookSource.INIT_RC -> "RC"
}

private fun originShortLabel(origin: PropValueOrigin?): String = when (origin) {
    PropValueOrigin.ROM_BINARY_DEFAULT -> "ROM"
    PropValueOrigin.BUILD_PROP -> "build.prop"
    PropValueOrigin.INIT_RC -> "init.rc"
    PropValueOrigin.PERSIST_DATA -> "persist"
    PropValueOrigin.NLSOUND_MODULE -> "NLSound"
    PropValueOrigin.EXTERNAL_MODULE -> "Module"
    else -> "—"
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

private fun buildOverridifyReportText(
    propTruth: PropTruthReport?,
    audioItems: List<OverridifyPropertyItem>,
    customProps: Map<String, String>,
): String = buildString {
    appendLine("# NLSound Overridify Center Report")
    appendLine("Scanner: ${propTruth?.scannerVersion.orEmpty().ifBlank { "unavailable" }}")
    appendLine("Build: ${propTruth?.buildFingerprint.orEmpty()}")
    if (propTruth != null && propTruth.isComplete) {
        appendLine("Scanned: ELF=${propTruth.scannedElfCount} DEX=${propTruth.scannedDexCount} RC=${propTruth.scannedRcCount} (${propTruth.scanDurationMs} ms)")
        appendLine("Verified keys: ${propTruth.allAlivePropKeysCount}")
    }
    appendLine()
    if (customProps.isNotEmpty()) {
        appendLine("## Custom overrides (${customProps.size})")
        customProps.forEach { (k, v) -> appendLine("$k=$v") }
        appendLine()
    }
    appendLine("## Audio properties (${audioItems.size})")
    audioItems.forEach { item ->
        val src = item.sourceKind?.shortLabel() ?: "MISSING"
        val def = item.compiledDefault ?: "-"
        val cur = item.effectiveCurrent ?: "[unset]"
        appendLine("[$src] ${item.key} | def=$def | cur=$cur")
    }
}
