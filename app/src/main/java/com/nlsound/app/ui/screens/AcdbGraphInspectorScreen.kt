package com.nlsound.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.components.AdaptiveContentContainer
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.BentoCard
import com.nlsound.app.ui.components.ExpressiveConnectedToggleGroup
import com.nlsound.app.ui.components.ExpressiveLoadingIndicator
import com.nlsound.app.ui.components.ExpressiveScreenTopBar
import com.nlsound.app.ui.components.ExpressiveSwitch
import com.nlsound.app.ui.components.StatusPill
import com.nlsound.app.ui.components.expressive.ExpressiveExpandChevron
import com.nlsound.app.ui.components.expressive.ExpressiveExpandable
import com.nlsound.app.ui.components.expressive.ExpressivePressScale
import com.nlsound.app.ui.components.expressive.expressivePressScale
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.components.rememberSystemAnimationsEnabled
import com.nlsound.app.ui.state.AcdbGraphInspectorUiState
import com.nlsound.app.ui.state.AcdbInspectorBrowseMode
import com.nlsound.app.ui.state.AcdbLiveVerifyStatus
import com.nlsound.app.ui.state.AcdbLiveVerifySummary
import com.nlsound.app.ui.theme.LocalStatusPalette
import com.nlsound.app.ui.theme.tabularMono
import com.nlsound.core.audio.acdb.AcdbGeneration
import com.nlsound.core.audio.acdb.AcdbTractCategory
import com.nlsound.core.audio.acdb.AudioReachCalDomain
import com.nlsound.core.audio.acdb.LegacyCalTable
import com.nlsound.core.audio.acdb.inspector.AcdbGraphInspector
import com.nlsound.core.audio.acdb.inspector.AcdbInspectorGraphNode
import com.nlsound.core.audio.acdb.inspector.AcdbInspectorLegacyDeviceNode
import com.nlsound.core.audio.acdb.inspector.AcdbInspectorModuleNode
import com.nlsound.core.audio.acdb.inspector.AcdbInspectorParamNode
import com.nlsound.core.audio.acdb.inspector.AcdbInspectorSubgraphNode
import com.nlsound.core.audio.acdb.inspector.AcdbInspectorWorkspace
import com.nlsound.core.audio.acdb.inspector.AudioReachCloneCandidate
import com.nlsound.core.audio.acdb.inspector.LegacyCloneCandidate
import com.nlsound.core.audio.acdb.recipe.AcdbPatchRecipe
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeOperation

private val ALL_INSPECTOR_TRACTS: List<AcdbTractCategory> = listOf(
    AcdbTractCategory.SPEAKER,
    AcdbTractCategory.HEADPHONES,
    AcdbTractCategory.BLUETOOTH,
    AcdbTractCategory.USB,
    AcdbTractCategory.HDMI,
    AcdbTractCategory.HANDSET_VOICE,
    AcdbTractCategory.CAPTURE_MIC,
    AcdbTractCategory.SPEAKER_FEEDBACK_VI,
    AcdbTractCategory.ULTRASOUND,
    AcdbTractCategory.HAPTICS,
    AcdbTractCategory.GLOBAL_SYSTEM,
    AcdbTractCategory.OTHER,
)

private val AUDIO_REACH_DOMAINS: List<Pair<AudioReachCalDomain, String>> = listOf(
    AudioReachCalDomain.SUBGRAPH_NON_PERSIST to "CDLU",
    AudioReachCalDomain.MODULE_TAG_TKV to "MTLU",
    AudioReachCalDomain.SUBGRAPH_CONNECTION to "SCLU",
    AudioReachCalDomain.VOICE_VCPM to "VCLU",
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun AcdbGraphInspectorScreen(
    state: AcdbGraphInspectorUiState,
    currentRecipe: AcdbPatchRecipe?,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onRunLiveVerify: () -> Unit,
    onSetBrowseMode: (AcdbInspectorBrowseMode) -> Unit,
    onSetSearchQuery: (String) -> Unit,
    onSetTractFilter: (AcdbTractCategory?) -> Unit,
    onSetDomainFilter: (AudioReachCalDomain?) -> Unit,
    onSetLegacyTableFilter: (LegacyCalTable?) -> Unit,
    onSetVendorOnly: (Boolean) -> Unit,
    onToggleModuleEnable: (AcdbInspectorParamNode, Boolean) -> Unit,
    onApplyTypedBlobPatch: (AcdbInspectorParamNode, AcdbRecipeOperation.TypedBlobPatch, Boolean) -> Unit,
    onRemoveTypedBlobPatch: (AcdbInspectorParamNode) -> Unit,
    onApplyAudioReachClone: (
        AcdbInspectorSubgraphNode,
        AudioReachCloneCandidate,
        Set<UInt>,
        AudioReachCalDomain,
        Boolean,
    ) -> Unit,
    onApplyLegacyClone: (
        AcdbInspectorLegacyDeviceNode,
        LegacyCloneCandidate,
        Set<UInt>,
        LegacyCalTable?,
    ) -> Unit,
    onToggleRecipeOperation: (String, Boolean) -> Unit,
    onRemoveRecipeOperation: (String) -> Unit,
    onClearAllRecipeOperations: () -> Unit,
    onSaveNamedRecipe: (String) -> Unit,
    onLoadSavedRecipe: (String) -> Unit,
    onDeleteSavedRecipe: (String) -> Unit,
    onExportPublicRecipe: (String) -> Unit,
    onImportPublicPath: (String) -> Unit,
    onImportRecipeFromUri: (Uri) -> Unit,
    hasPendingChanges: Boolean = false,
    onReviewAndApply: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val haptics = rememberAppHaptics()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    val workspace = state.workspace
    val browseMode = state.effectiveBrowseMode
    val activeOpsCount = currentRecipe?.enabledOperations?.size ?: 0
    val totalOpsCount = currentRecipe?.operations?.size ?: 0

    var editingParam by remember { mutableStateOf<AcdbInspectorParamNode?>(null) }
    var cloningSubgraph by remember { mutableStateOf<AcdbInspectorSubgraphNode?>(null) }
    var cloningLegacyDevice by remember { mutableStateOf<AcdbInspectorLegacyDeviceNode?>(null) }
    var showRecipeManager by remember { mutableStateOf(false) }

    val expandedKeys = remember { mutableStateMapOf<String, Boolean>() }
    var visibleItemCap by remember(
        browseMode,
        state.searchQuery,
        state.selectedTract,
        state.selectedCalDomain,
        state.selectedLegacyTable,
        state.vendorCustomOnly,
    ) { mutableIntStateOf(80) }

    val importJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        if (uri != null) {
            onImportRecipeFromUri(uri)
        }
    }

    val subtitleText = workspace?.let { ws ->
        if (ws.generation == AcdbGeneration.AUDIO_REACH) {
            stringResource(
                R.string.acdb_insp_subtitle_ar,
                "AudioReach",
                ws.graphs.size,
                ws.subgraphs.size,
                ws.totalParameterRecords,
            )
        } else {
            stringResource(
                R.string.acdb_insp_subtitle_legacy,
                "Legacy AudioDB",
                ws.legacyDevices.size,
                ws.totalParameterRecords,
            )
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = cs.background,
        topBar = {
            ExpressiveScreenTopBar(
                title = stringResource(R.string.acdb_insp_title),
                subtitle = subtitleText,
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    com.nlsound.app.ui.components.ExpressiveTopBarBackButton(onClick = onBack)
                },
                actions = {
                    com.nlsound.app.ui.components.ExpressiveTopBarTextButton(
                        onClick = { showRecipeManager = true },
                        text = if (totalOpsCount > 0) {
                            stringResource(R.string.acdb_insp_recipes_btn, totalOpsCount)
                        } else {
                            stringResource(R.string.acdb_insp_recipes_btn_empty)
                        },
                        leadingIcon = AppIcons.Archive,
                    )
                    com.nlsound.app.ui.components.ExpressiveTopBarIconButton(
                        onClick = onRefresh,
                        icon = AppIcons.Refresh,
                        contentDescription = stringResource(R.string.action_rescan),
                    )
                },
            )
        },
        bottomBar = {
            AnimatedVisibility(
                visible = hasPendingChanges,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
            ) {
                Surface(
                    tonalElevation = 3.dp,
                    shadowElevation = 6.dp,
                    color = cs.surfaceContainerHigh,
                    border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.25f)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                text = if (activeOpsCount > 0) {
                                    stringResource(R.string.acdb_tuner_pending_ops, activeOpsCount)
                                } else {
                                    stringResource(R.string.acdb_tuner_pending_reset_stock)
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = stringResource(R.string.acdb_tuner_pending_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        val applyInteraction = remember { MutableInteractionSource() }
                        Button(
                            onClick = { haptics.click(); onReviewAndApply() },
                            interactionSource = applyInteraction,
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier.expressivePressScale(
                                applyInteraction,
                                pressedScale = ExpressivePressScale.COMPACT,
                            ),
                        ) {
                            Text(stringResource(R.string.acdb_tuner_review_apply))
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        AdaptiveContentContainer(modifier = Modifier.padding(innerPadding)) {
            when {
                state.isLoading && workspace == null -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            ExpressiveLoadingIndicator(size = 48.dp)
                            Text(
                                text = stringResource(R.string.acdb_tuner_loading),
                                style = MaterialTheme.typography.bodyMedium,
                                color = cs.onSurfaceVariant,
                            )
                        }
                    }
                }

                workspace == null || workspace.isEmpty -> {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        BentoCard(modifier = Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = stringResource(R.string.acdb_tuner_empty_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = state.errorMessage ?: stringResource(R.string.acdb_tuner_empty_desc),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = cs.onSurfaceVariant,
                                )
                                OutlinedButton(onClick = { haptics.click(); onRefresh() }) {
                                    Text(stringResource(R.string.action_rescan))
                                }
                            }
                        }
                    }
                }

                else -> {
                    val filteredGraphs = remember(
                        workspace,
                        browseMode,
                        state.selectedTract,
                        state.selectedCalDomain,
                        state.vendorCustomOnly,
                        state.searchQuery,
                    ) {
                        if (browseMode == AcdbInspectorBrowseMode.GRAPHS) {
                            AcdbGraphInspector.filterAudioReachGraphs(
                                workspace = workspace,
                                tractFilter = state.selectedTract,
                                domainFilter = state.selectedCalDomain,
                                vendorOnly = state.vendorCustomOnly,
                                query = state.searchQuery,
                            )
                        } else {
                            emptyList()
                        }
                    }

                    val filteredSubgraphs = remember(
                        workspace,
                        browseMode,
                        state.selectedTract,
                        state.selectedCalDomain,
                        state.vendorCustomOnly,
                        state.searchQuery,
                    ) {
                        if (browseMode == AcdbInspectorBrowseMode.SUBGRAPHS) {
                            AcdbGraphInspector.filterAudioReachSubgraphs(
                                workspace = workspace,
                                tractFilter = state.selectedTract,
                                domainFilter = state.selectedCalDomain,
                                vendorOnly = state.vendorCustomOnly,
                                query = state.searchQuery,
                            )
                        } else {
                            emptyList()
                        }
                    }

                    val filteredDevices = remember(
                        workspace,
                        browseMode,
                        state.selectedTract,
                        state.selectedLegacyTable,
                        state.searchQuery,
                    ) {
                        if (browseMode == AcdbInspectorBrowseMode.DEVICES) {
                            AcdbGraphInspector.filterLegacyDevices(
                                workspace = workspace,
                                tractFilter = state.selectedTract,
                                tableFilter = state.selectedLegacyTable,
                                query = state.searchQuery,
                            )
                        } else {
                            emptyList()
                        }
                    }

                    val totalMatched = when (browseMode) {
                        AcdbInspectorBrowseMode.GRAPHS -> filteredGraphs.size
                        AcdbInspectorBrowseMode.SUBGRAPHS -> filteredSubgraphs.size
                        AcdbInspectorBrowseMode.DEVICES -> filteredDevices.size
                    }

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 8.dp,
                            bottom = 24.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        // 1. Live libar-acdb.so verification & stats card
                        item(key = "verify_banner") {
                            LiveVerifyAndStatsCard(
                                workspace = workspace,
                                verify = state.liveVerify,
                                onRunVerify = onRunLiveVerify,
                                onOpenRecipeManager = { showRecipeManager = true },
                                totalOpsCount = totalOpsCount,
                            )
                        }

                        // 2. Browse mode + search + tract & domain filters
                        item(key = "filters_panel") {
                            InspectorFiltersPanel(
                                workspace = workspace,
                                browseMode = browseMode,
                                searchQuery = state.searchQuery,
                                selectedTract = state.selectedTract,
                                selectedCalDomain = state.selectedCalDomain,
                                selectedLegacyTable = state.selectedLegacyTable,
                                vendorOnly = state.vendorCustomOnly,
                                totalMatched = totalMatched,
                                onSetBrowseMode = onSetBrowseMode,
                                onSetSearchQuery = onSetSearchQuery,
                                onSetTractFilter = onSetTractFilter,
                                onSetDomainFilter = onSetDomainFilter,
                                onSetLegacyTableFilter = onSetLegacyTableFilter,
                                onSetVendorOnly = onSetVendorOnly,
                            )
                        }

                        if (totalMatched == 0) {
                            item(key = "no_matches") {
                                BentoCard(modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = stringResource(R.string.acdb_insp_no_matches),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = cs.onSurfaceVariant,
                                    )
                                }
                            }
                        } else {
                            when (browseMode) {
                                AcdbInspectorBrowseMode.GRAPHS -> {
                                    val shown = filteredGraphs.take(visibleItemCap)
                                    items(shown, key = { it.key }) { graph ->
                                        val isExpanded = expandedKeys[graph.key] == true
                                        AudioReachGraphCard(
                                            graph = graph,
                                            workspace = workspace,
                                            expanded = isExpanded,
                                            domainFilter = state.selectedCalDomain,
                                            vendorOnly = state.vendorCustomOnly,
                                            currentRecipe = currentRecipe,
                                            modifier = Modifier.animateItem(),
                                            onToggleExpand = {
                                                haptics.tick()
                                                expandedKeys[graph.key] = !isExpanded
                                            },
                                            onCloneSubgraph = { sg ->
                                                haptics.click()
                                                cloningSubgraph = sg
                                            },
                                            onToggleModuleEnable = onToggleModuleEnable,
                                            onOpenParamEditor = { p ->
                                                haptics.click()
                                                editingParam = p
                                            },
                                        )
                                    }
                                }

                                AcdbInspectorBrowseMode.SUBGRAPHS -> {
                                    val shown = filteredSubgraphs.take(visibleItemCap)
                                    items(shown, key = { it.key }) { sg ->
                                        val isExpanded = expandedKeys[sg.key] == true
                                        AudioReachSubgraphCard(
                                            subgraph = sg,
                                            expanded = isExpanded,
                                            domainFilter = state.selectedCalDomain,
                                            vendorOnly = state.vendorCustomOnly,
                                            currentRecipe = currentRecipe,
                                            modifier = Modifier.animateItem(),
                                            onToggleExpand = {
                                                haptics.tick()
                                                expandedKeys[sg.key] = !isExpanded
                                            },
                                            onCloneSubgraph = {
                                                haptics.click()
                                                cloningSubgraph = sg
                                            },
                                            onToggleModuleEnable = onToggleModuleEnable,
                                            onOpenParamEditor = { p ->
                                                haptics.click()
                                                editingParam = p
                                            },
                                        )
                                    }
                                }

                                AcdbInspectorBrowseMode.DEVICES -> {
                                    val shown = filteredDevices.take(visibleItemCap)
                                    items(shown, key = { it.key }) { dev ->
                                        val isExpanded = expandedKeys[dev.key] == true
                                        LegacyDeviceCard(
                                            device = dev,
                                            expanded = isExpanded,
                                            tableFilter = state.selectedLegacyTable,
                                            currentRecipe = currentRecipe,
                                            modifier = Modifier.animateItem(),
                                            onToggleExpand = {
                                                haptics.tick()
                                                expandedKeys[dev.key] = !isExpanded
                                            },
                                            onCloneDevice = {
                                                haptics.click()
                                                cloningLegacyDevice = dev
                                            },
                                            onToggleModuleEnable = onToggleModuleEnable,
                                            onOpenParamEditor = { p ->
                                                haptics.click()
                                                editingParam = p
                                            },
                                        )
                                    }
                                }
                            }

                            if (totalMatched > visibleItemCap) {
                                item(key = "show_more") {
                                    OutlinedButton(
                                        onClick = {
                                            haptics.click()
                                            visibleItemCap += 100
                                        },
                                        modifier = Modifier.fillMaxWidth().animateItem(),
                                    ) {
                                        Text(stringResource(R.string.acdb_insp_show_more, totalMatched - visibleItemCap))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Modal Sheet 1: Typed / Raw Blob Editor
    editingParam?.let { param ->
        AcdbTypedBlobEditorSheet(
            param = param,
            currentRecipe = currentRecipe,
            onDismiss = { editingParam = null },
            onSavePatch = { patch, exactScope ->
                onApplyTypedBlobPatch(param, patch, exactScope)
            },
            onRemovePatch = {
                onRemoveTypedBlobPatch(param)
            },
        )
    }

    // Modal Sheet 2: Cross-Graph / Cross-Device Cloner
    if (workspace != null && (cloningSubgraph != null || cloningLegacyDevice != null)) {
        AcdbCrossGraphCloneSheet(
            workspace = workspace,
            sourceSubgraph = cloningSubgraph,
            sourceDevice = cloningLegacyDevice,
            onDismiss = {
                cloningSubgraph = null
                cloningLegacyDevice = null
            },
            onApplyAudioReachClone = onApplyAudioReachClone,
            onApplyLegacyClone = onApplyLegacyClone,
        )
    }

    // Modal Sheet 3: Recipe Store Manager
    if (showRecipeManager) {
        AcdbRecipeManagerSheet(
            currentRecipe = currentRecipe,
            savedRecipes = state.savedRecipes,
            publicRecipeFiles = state.publicRecipeFiles,
            isBusy = state.isRecipeStoreBusy,
            onDismiss = { showRecipeManager = false },
            onToggleOperation = onToggleRecipeOperation,
            onRemoveOperation = onRemoveRecipeOperation,
            onClearAllOperations = onClearAllRecipeOperations,
            onSaveNamedRecipe = onSaveNamedRecipe,
            onLoadSavedRecipe = onLoadSavedRecipe,
            onDeleteSavedRecipe = onDeleteSavedRecipe,
            onExportPublicRecipe = onExportPublicRecipe,
            onImportPublicPath = onImportPublicPath,
            onPickExternalJsonFile = { importJsonLauncher.launch("*/*") },
        )
    }
}

// ============================================================================
// Header & Filter Cards
// ============================================================================

@Composable
private fun LiveVerifyAndStatsCard(
    workspace: AcdbInspectorWorkspace,
    verify: AcdbLiveVerifySummary,
    onRunVerify: () -> Unit,
    onOpenRecipeManager: () -> Unit,
    totalOpsCount: Int,
) {
    val cs = MaterialTheme.colorScheme
    val palette = LocalStatusPalette.current
    val haptics = rememberAppHaptics()

    BentoCard(
        contentPadding = PaddingValues(14.dp),
        onClick = {
            haptics.click()
            onRunVerify()
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when (verify.status) {
                    AcdbLiveVerifyStatus.VERIFIED_VENDOR_LIB -> StatusPill(
                        text = stringResource(R.string.acdb_insp_verify_vendor_ok),
                        color = palette.ok,
                        containerColor = palette.ok.copy(alpha = 0.16f),
                        leadingIcon = AppIcons.Check,
                        mono = true,
                    )

                    AcdbLiveVerifyStatus.VERIFIED_STRUCTURAL -> StatusPill(
                        text = stringResource(R.string.acdb_insp_verify_structural_ok),
                        color = palette.ok,
                        containerColor = palette.ok.copy(alpha = 0.16f),
                        leadingIcon = AppIcons.Shield,
                        mono = true,
                    )

                    AcdbLiveVerifyStatus.VERIFYING -> Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ExpressiveLoadingIndicator(size = 18.dp)
                        Text(
                            text = stringResource(R.string.acdb_insp_verify_running),
                            style = MaterialTheme.typography.labelMedium.tabularMono(),
                            color = cs.primary,
                        )
                    }

                    AcdbLiveVerifyStatus.FAILED -> StatusPill(
                        text = stringResource(R.string.acdb_insp_verify_failed),
                        color = cs.error,
                        containerColor = cs.errorContainer,
                        leadingIcon = AppIcons.Warning,
                        mono = true,
                    )

                    AcdbLiveVerifyStatus.IDLE -> StatusPill(
                        text = stringResource(R.string.acdb_insp_verify_idle),
                        color = cs.onSurfaceVariant,
                        containerColor = cs.surfaceContainerHighest,
                        mono = true,
                    )
                }

                Text(
                    text = stringResource(
                        R.string.acdb_insp_stats_summary,
                        workspace.files.size,
                        workspace.totalVendorCustomModules,
                    ),
                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                    color = cs.onSurfaceVariant,
                )
            }

            val metaLine = when (verify.status) {
                AcdbLiveVerifyStatus.VERIFIED_VENDOR_LIB -> stringResource(
                    R.string.acdb_insp_verify_meta_vendor,
                    verify.ioctlGraphsSucceeded,
                    verify.ioctlGraphsQueried,
                    verify.ioctlCalSucceeded,
                    verify.ioctlCalQueried,
                    verify.checkedPoolRefs,
                )
                AcdbLiveVerifyStatus.VERIFIED_STRUCTURAL -> stringResource(
                    R.string.acdb_insp_verify_meta_struct,
                    verify.checkedFileCount,
                    verify.modifiedFileCount,
                    verify.checkedPoolRefs,
                )
                AcdbLiveVerifyStatus.FAILED -> verify.detailMessage
                else -> ""
            }
            if (metaLine.isNotEmpty()) {
                Text(
                    text = metaLine,
                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                    color = if (verify.status == AcdbLiveVerifyStatus.FAILED) cs.error else cs.onSurfaceVariant,
                )
            }

            if (totalOpsCount > 0) {
                FilledTonalButton(
                    onClick = { haptics.click(); onOpenRecipeManager() },
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Icon(AppIcons.Archive, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.acdb_insp_mgr_active_ops, totalOpsCount))
                }
            }
        }
    }
}

@Composable
private fun InspectorFiltersPanel(
    workspace: AcdbInspectorWorkspace,
    browseMode: AcdbInspectorBrowseMode,
    searchQuery: String,
    selectedTract: AcdbTractCategory?,
    selectedCalDomain: AudioReachCalDomain?,
    selectedLegacyTable: LegacyCalTable?,
    vendorOnly: Boolean,
    totalMatched: Int,
    onSetBrowseMode: (AcdbInspectorBrowseMode) -> Unit,
    onSetSearchQuery: (String) -> Unit,
    onSetTractFilter: (AcdbTractCategory?) -> Unit,
    onSetDomainFilter: (AudioReachCalDomain?) -> Unit,
    onSetLegacyTableFilter: (LegacyCalTable?) -> Unit,
    onSetVendorOnly: (Boolean) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val haptics = rememberAppHaptics()

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (workspace.generation == AcdbGeneration.AUDIO_REACH) {
            ExpressiveConnectedToggleGroup(
                options = listOf(
                    stringResource(R.string.acdb_insp_mode_graphs, workspace.graphs.size),
                    stringResource(R.string.acdb_insp_mode_subgraphs, workspace.subgraphs.size),
                ),
                selectedIndex = if (browseMode == AcdbInspectorBrowseMode.SUBGRAPHS) 1 else 0,
                onSelected = { idx ->
                    onSetBrowseMode(
                        if (idx == 1) AcdbInspectorBrowseMode.SUBGRAPHS else AcdbInspectorBrowseMode.GRAPHS,
                    )
                },
            )
        }

        StateBackedOutlinedTextField(
            value = searchQuery,
            onValueChange = onSetSearchQuery,
            singleLine = true,
            placeholder = { Text(stringResource(R.string.acdb_insp_search_hint)) },
            leadingIcon = { Icon(AppIcons.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
            trailingIcon = if (searchQuery.isNotEmpty()) {
                {
                    IconButton(onClick = { haptics.tick(); onSetSearchQuery("") }) {
                        Icon(AppIcons.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                }
            } else {
                null
            },
            modifier = Modifier.fillMaxWidth(),
        )

        // Tract category chips
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            item(key = "tract_all") {
                FilterChip(
                    selected = selectedTract == null,
                    onClick = { haptics.tick(); onSetTractFilter(null) },
                    label = {
                        Text(stringResource(R.string.acdb_insp_filter_all_tracts, workspace.totalGraphsOrDevices))
                    },
                )
            }
            val presentTracts = ALL_INSPECTOR_TRACTS.filter { (workspace.tractCounts[it] ?: 0) > 0 }
            items(presentTracts, key = { it.name }) { cat ->
                val cnt = workspace.tractCounts[cat] ?: 0
                FilterChip(
                    selected = selectedTract == cat,
                    onClick = {
                        haptics.tick()
                        onSetTractFilter(if (selectedTract == cat) null else cat)
                    },
                    label = { Text("${inspectorTractLabel(cat)} ($cnt)") },
                )
            }
        }

        // Domain / Table & OEM filter chips
        if (workspace.generation == AcdbGeneration.AUDIO_REACH) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item(key = "dom_all") {
                    FilterChip(
                        selected = selectedCalDomain == null,
                        onClick = { haptics.tick(); onSetDomainFilter(null) },
                        label = { Text(stringResource(R.string.acdb_insp_filter_all_domains)) },
                    )
                }
                items(AUDIO_REACH_DOMAINS, key = { it.first.name }) { (dom, shortName) ->
                    FilterChip(
                        selected = selectedCalDomain == dom,
                        onClick = {
                            haptics.tick()
                            onSetDomainFilter(if (selectedCalDomain == dom) null else dom)
                        },
                        label = { Text(shortName, style = MaterialTheme.typography.labelSmall.tabularMono()) },
                    )
                }
                if (workspace.totalVendorCustomModules > 0) {
                    item(key = "oem_only") {
                        FilterChip(
                            selected = vendorOnly,
                            onClick = { haptics.tick(); onSetVendorOnly(!vendorOnly) },
                            label = { Text(stringResource(R.string.acdb_insp_filter_oem_only)) },
                        )
                    }
                }
            }
        } else {
            val presentTables = remember(workspace) {
                workspace.legacyDevices.flatMap { it.tables }.distinct()
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item(key = "tbl_all") {
                    FilterChip(
                        selected = selectedLegacyTable == null,
                        onClick = { haptics.tick(); onSetLegacyTableFilter(null) },
                        label = { Text(stringResource(R.string.acdb_insp_filter_all_tables)) },
                    )
                }
                items(presentTables, key = { it.name }) { tbl ->
                    FilterChip(
                        selected = selectedLegacyTable == tbl,
                        onClick = {
                            haptics.tick()
                            onSetLegacyTableFilter(if (selectedLegacyTable == tbl) null else tbl)
                        },
                        label = {
                            Text(
                                tbl.name.substringBefore('_'),
                                style = MaterialTheme.typography.labelSmall.tabularMono(),
                            )
                        },
                    )
                }
            }
        }

        Text(
            text = stringResource(R.string.acdb_insp_showing_count, totalMatched),
            style = MaterialTheme.typography.labelSmall.tabularMono(),
            color = cs.onSurfaceVariant,
        )
    }
}

// ============================================================================
// Tree Node Cards (Graph -> Subgraph -> Module -> Parameter)
// ============================================================================

@Composable
private fun AudioReachGraphCard(
    graph: AcdbInspectorGraphNode,
    workspace: AcdbInspectorWorkspace,
    expanded: Boolean,
    domainFilter: AudioReachCalDomain?,
    vendorOnly: Boolean,
    currentRecipe: AcdbPatchRecipe?,
    onToggleExpand: () -> Unit,
    onCloneSubgraph: (AcdbInspectorSubgraphNode) -> Unit,
    onToggleModuleEnable: (AcdbInspectorParamNode, Boolean) -> Unit,
    onOpenParamEditor: (AcdbInspectorParamNode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    BentoCard(
        modifier = modifier,
        contentPadding = PaddingValues(14.dp),
        onClick = onToggleExpand,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StatusPill(
                            text = inspectorTractLabel(graph.tractCategory),
                            color = cs.onSecondaryContainer,
                            containerColor = cs.secondaryContainer,
                        )
                        if (graph.vendorCustomModuleCount > 0) {
                            StatusPill(
                                text = stringResource(R.string.acdb_insp_badge_oem),
                                color = cs.onTertiaryContainer,
                                containerColor = cs.tertiaryContainer,
                                mono = true,
                            )
                        }
                        Text(
                            text = "#${graph.graphIndex}",
                            style = MaterialTheme.typography.labelSmall.tabularMono(),
                            color = cs.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = graph.displayAlias,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    if (graph.gkvFormatted.isNotEmpty()) {
                        Text(
                            text = graph.gkvFormatted,
                            style = MaterialTheme.typography.labelSmall.tabularMono(),
                            color = cs.onSurfaceVariant,
                            maxLines = if (expanded) 4 else 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = stringResource(
                            R.string.acdb_insp_graph_meta,
                            graph.subgraphIds.size,
                            graph.totalModuleCount,
                            graph.totalParamCount,
                        ),
                        style = MaterialTheme.typography.labelSmall.tabularMono(),
                        color = cs.primary,
                    )
                }
                ExpressiveExpandChevron(expanded = expanded)
            }

            ExpressiveExpandable(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HorizontalDivider()
                    if (graph.connectionsSummary.isNotEmpty()) {
                        Text(
                            text = graph.connectionsSummary,
                            style = MaterialTheme.typography.labelSmall.tabularMono(),
                            color = cs.onSurfaceVariant,
                        )
                    }
                    for (sgKey in graph.subgraphKeys) {
                        val sg = workspace.subgraphsByKey[sgKey] ?: continue
                        if (vendorOnly && sg.vendorCustomModuleCount == 0) continue
                        SubgraphInlineBlock(
                            subgraph = sg,
                            domainFilter = domainFilter,
                            vendorOnly = vendorOnly,
                            currentRecipe = currentRecipe,
                            onCloneSubgraph = { onCloneSubgraph(sg) },
                            onToggleModuleEnable = onToggleModuleEnable,
                            onOpenParamEditor = onOpenParamEditor,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioReachSubgraphCard(
    subgraph: AcdbInspectorSubgraphNode,
    expanded: Boolean,
    domainFilter: AudioReachCalDomain?,
    vendorOnly: Boolean,
    currentRecipe: AcdbPatchRecipe?,
    onToggleExpand: () -> Unit,
    onCloneSubgraph: () -> Unit,
    onToggleModuleEnable: (AcdbInspectorParamNode, Boolean) -> Unit,
    onOpenParamEditor: (AcdbInspectorParamNode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    BentoCard(
        modifier = modifier,
        contentPadding = PaddingValues(14.dp),
        onClick = onToggleExpand,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "SG ${subgraph.subgraphHexId}",
                            style = MaterialTheme.typography.titleSmall.tabularMono(),
                            fontWeight = FontWeight.Bold,
                        )
                        if (subgraph.vendorCustomModuleCount > 0) {
                            StatusPill(
                                text = stringResource(R.string.acdb_insp_badge_oem),
                                color = cs.onTertiaryContainer,
                                containerColor = cs.tertiaryContainer,
                                mono = true,
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.acdb_insp_sg_used_by, subgraph.referencingGraphCount) +
                            if (subgraph.sampleGraphAliases.isNotEmpty()) {
                                " · ${subgraph.sampleGraphAliases.joinToString(", ")}"
                            } else {
                                ""
                            },
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${subgraph.modules.size} mod · ${subgraph.totalParamCount} params · ${subgraph.sourceFileName}",
                        style = MaterialTheme.typography.labelSmall.tabularMono(),
                        color = cs.primary,
                    )
                }
                TextButton(onClick = onCloneSubgraph) {
                    Text(stringResource(R.string.acdb_insp_clone_btn))
                }
                ExpressiveExpandChevron(expanded = expanded)
            }

            ExpressiveExpandable(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HorizontalDivider()
                    SubgraphModulesList(
                        subgraph = subgraph,
                        domainFilter = domainFilter,
                        vendorOnly = vendorOnly,
                        currentRecipe = currentRecipe,
                        onToggleModuleEnable = onToggleModuleEnable,
                        onOpenParamEditor = onOpenParamEditor,
                    )
                }
            }
        }
    }
}

@Composable
private fun SubgraphInlineBlock(
    subgraph: AcdbInspectorSubgraphNode,
    domainFilter: AudioReachCalDomain?,
    vendorOnly: Boolean,
    currentRecipe: AcdbPatchRecipe?,
    onCloneSubgraph: () -> Unit,
    onToggleModuleEnable: (AcdbInspectorParamNode, Boolean) -> Unit,
    onOpenParamEditor: (AcdbInspectorParamNode) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = cs.surfaceContainer,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.25f)),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "SG ${subgraph.subgraphHexId} (${subgraph.modules.size} mod)",
                    style = MaterialTheme.typography.labelLarge.tabularMono(),
                    fontWeight = FontWeight.Bold,
                )
                TextButton(
                    onClick = onCloneSubgraph,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Icon(AppIcons.Copy, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.acdb_insp_clone_btn), style = MaterialTheme.typography.labelSmall)
                }
            }
            SubgraphModulesList(
                subgraph = subgraph,
                domainFilter = domainFilter,
                vendorOnly = vendorOnly,
                currentRecipe = currentRecipe,
                onToggleModuleEnable = onToggleModuleEnable,
                onOpenParamEditor = onOpenParamEditor,
            )
        }
    }
}

@Composable
private fun SubgraphModulesList(
    subgraph: AcdbInspectorSubgraphNode,
    domainFilter: AudioReachCalDomain?,
    vendorOnly: Boolean,
    currentRecipe: AcdbPatchRecipe?,
    onToggleModuleEnable: (AcdbInspectorParamNode, Boolean) -> Unit,
    onOpenParamEditor: (AcdbInspectorParamNode) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val mods = subgraph.modules.filter { !vendorOnly || it.isVendorCustom }
    for (mod in mods) {
        val visibleParams = mod.parameters.filter { domainFilter == null || it.calDomain == domainFilter }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = mod.moduleName,
                            style = MaterialTheme.typography.bodySmall.tabularMono(),
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (mod.isVendorCustom) {
                            StatusPill(
                                text = stringResource(R.string.acdb_insp_badge_oem),
                                color = cs.onTertiaryContainer,
                                containerColor = cs.tertiaryContainer,
                                mono = true,
                            )
                        }
                    }
                    Text(
                        text = "MID ${mod.moduleHexId} · IID ${mod.instanceHexId}",
                        style = MaterialTheme.typography.labelSmall.tabularMono(),
                        color = cs.onSurfaceVariant,
                    )
                }
            }
            if (visibleParams.isEmpty()) {
                Text(
                    text = stringResource(R.string.acdb_insp_no_params_in_domain),
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant,
                )
            } else {
                for (param in visibleParams) {
                    ParamRecordRow(
                        param = param,
                        currentRecipe = currentRecipe,
                        onToggleModuleEnable = onToggleModuleEnable,
                        onOpenEditor = { onOpenParamEditor(param) },
                    )
                }
            }
        }
    }
}

@Composable
private fun LegacyDeviceCard(
    device: AcdbInspectorLegacyDeviceNode,
    expanded: Boolean,
    tableFilter: LegacyCalTable?,
    currentRecipe: AcdbPatchRecipe?,
    onToggleExpand: () -> Unit,
    onCloneDevice: () -> Unit,
    onToggleModuleEnable: (AcdbInspectorParamNode, Boolean) -> Unit,
    onOpenParamEditor: (AcdbInspectorParamNode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    BentoCard(
        modifier = modifier,
        contentPadding = PaddingValues(14.dp),
        onClick = onToggleExpand,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StatusPill(
                            text = inspectorTractLabel(device.tractCategory),
                            color = cs.onSecondaryContainer,
                            containerColor = cs.secondaryContainer,
                        )
                        Text(
                            text = "acdb_id=${device.deviceId}",
                            style = MaterialTheme.typography.labelSmall.tabularMono(),
                            color = cs.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = device.deviceName,
                        style = MaterialTheme.typography.titleSmall.tabularMono(),
                        fontWeight = FontWeight.Bold,
                    )
                    val tablesTxt = device.tables.joinToString("/") { it.name.substringBefore('_') }
                    Text(
                        text = "${device.sourceFileName} · $tablesTxt · ${device.modules.size} mod · ${device.totalParamCount} params",
                        style = MaterialTheme.typography.labelSmall.tabularMono(),
                        color = cs.primary,
                    )
                }
                TextButton(onClick = onCloneDevice) {
                    Text(stringResource(R.string.acdb_insp_clone_btn))
                }
                ExpressiveExpandChevron(expanded = expanded)
            }

            ExpressiveExpandable(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HorizontalDivider()
                    for (mod in device.modules) {
                        val visibleParams = mod.parameters.filter { tableFilter == null || it.legacyTable == tableFilter }
                        if (visibleParams.isEmpty()) continue
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "${mod.moduleName} (${mod.moduleHexId})",
                                style = MaterialTheme.typography.bodySmall.tabularMono(),
                                fontWeight = FontWeight.SemiBold,
                            )
                            for (param in visibleParams) {
                                ParamRecordRow(
                                    param = param,
                                    currentRecipe = currentRecipe,
                                    onToggleModuleEnable = onToggleModuleEnable,
                                    onOpenEditor = { onOpenParamEditor(param) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ParamRecordRow(
    param: AcdbInspectorParamNode,
    currentRecipe: AcdbPatchRecipe?,
    onToggleModuleEnable: (AcdbInspectorParamNode, Boolean) -> Unit,
    onOpenEditor: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val palette = LocalStatusPalette.current
    val overlay = remember(param, currentRecipe) {
        AcdbGraphInspector.inspectParamLiveOverlay(param, currentRecipe)
    }
    val isPatched = overlay.isPatchedByTypedBlob || overlay.isModuleEnableOverridden

    Surface(
        onClick = onOpenEditor,
        shape = RoundedCornerShape(10.dp),
        color = if (isPatched) cs.primaryContainer.copy(alpha = 0.32f) else cs.surfaceContainerHigh,
        border = BorderStroke(
            width = 1.dp,
            color = if (isPatched) cs.primary.copy(alpha = 0.5f) else cs.outlineVariant.copy(alpha = 0.2f),
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f).padding(end = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    StatusPill(
                        text = param.domainShortBadge,
                        color = cs.onSurfaceVariant,
                        containerColor = cs.surfaceContainerHighest,
                        mono = true,
                    )
                    Text(
                        text = "${param.paramName} (${param.paramHexId})",
                        style = MaterialTheme.typography.labelMedium.tabularMono(),
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (isPatched) {
                        StatusPill(
                            text = stringResource(R.string.acdb_insp_badge_patched),
                            color = palette.ok,
                            containerColor = palette.ok.copy(alpha = 0.16f),
                            mono = true,
                        )
                    }
                }
                if (param.keyVectorFormatted.isNotEmpty()) {
                    Text(
                        text = param.keyVectorFormatted,
                        style = MaterialTheme.typography.labelSmall.tabularMono(),
                        color = cs.onSurfaceVariant,
                    )
                }
                Text(
                    text = stringResource(
                        R.string.acdb_insp_badge_shared_pool,
                        param.poolOffset.toString(16),
                        param.poolRefCount,
                    ) + " · ${param.payloadSize} B",
                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                    color = if (param.isSharedPoolBlob) palette.warn else cs.onSurfaceVariant,
                )
                Text(
                    text = overlay.effectiveSummary,
                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                    color = cs.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (param.isModuleEnableToggleable) {
                ExpressiveSwitch(
                    checked = overlay.effectiveModuleEnabled == true,
                    onCheckedChange = { on -> onToggleModuleEnable(param, on) },
                )
            } else {
                Icon(
                    imageVector = AppIcons.ChevronRight,
                    contentDescription = null,
                    tint = cs.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun inspectorTractLabel(cat: AcdbTractCategory): String = when (cat) {
    AcdbTractCategory.SPEAKER -> stringResource(R.string.acdb_tuner_tract_speaker)
    AcdbTractCategory.HEADPHONES -> stringResource(R.string.acdb_tuner_tract_headphones)
    AcdbTractCategory.BLUETOOTH -> stringResource(R.string.acdb_tuner_tract_bluetooth)
    AcdbTractCategory.USB -> stringResource(R.string.acdb_tuner_tract_usb)
    AcdbTractCategory.HDMI -> stringResource(R.string.acdb_insp_tract_hdmi)
    AcdbTractCategory.HANDSET_VOICE -> stringResource(R.string.acdb_insp_tract_voice)
    AcdbTractCategory.CAPTURE_MIC -> stringResource(R.string.acdb_insp_tract_mic)
    AcdbTractCategory.SPEAKER_FEEDBACK_VI -> stringResource(R.string.acdb_insp_tract_vi)
    AcdbTractCategory.ULTRASOUND -> stringResource(R.string.acdb_insp_tract_ultrasound)
    AcdbTractCategory.HAPTICS -> stringResource(R.string.acdb_insp_tract_haptics)
    AcdbTractCategory.GLOBAL_SYSTEM -> stringResource(R.string.acdb_insp_tract_global)
    AcdbTractCategory.OTHER -> stringResource(R.string.acdb_insp_tract_other)
}
