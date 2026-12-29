package com.nlsound.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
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
import androidx.compose.runtime.mutableFloatStateOf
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
import com.nlsound.app.ui.TinymixManagerUiState
import com.nlsound.app.ui.components.AdaptiveContentContainer
import com.nlsound.app.ui.components.AppAdaptiveBottomSheet
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.expressive.BadgeTone
import com.nlsound.app.ui.components.BentoCard
import com.nlsound.app.ui.components.ExpressiveLazyColumnScrollbar
import com.nlsound.app.ui.components.ExpressiveLoadingIndicator
import com.nlsound.app.ui.components.expressive.ExpressiveExpandable
import com.nlsound.app.ui.components.expressive.ExpressivePressScale
import com.nlsound.app.ui.components.ExpressiveScreenTopBar
import com.nlsound.app.ui.components.ExpressiveSlider
import com.nlsound.app.ui.components.ExpressiveSwitch
import com.nlsound.app.ui.components.expressive.StatusBadge
import com.nlsound.app.ui.components.expressive.expressivePressScale
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.infographics.DaxTextStyles
import com.nlsound.app.ui.theme.LocalStatusPalette
import com.nlsound.app.ui.theme.tabularMono
import com.nlsound.core.audio.AlsaControlInfo
import com.nlsound.core.audio.AlsaControlType
import com.nlsound.core.audio.TinymixParser
import com.nlsound.core.audio.TinymixRule
import com.nlsound.core.audio.VolumeTruthAnalyzer
import java.util.Locale
import kotlin.math.roundToInt

private enum class TinymixFilter {
    ALL,
    MODIFIED,
    FAVORITES,
    VOLUME,
    DAC_AMP,
    FILTERS,
    ROUTING,
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun TinymixManagerScreen(
    state: TinymixManagerUiState,
    customRules: List<TinymixRule>,
    activeCustomRules: List<TinymixRule>,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onSelectCard: (Int) -> Unit,
    onWriteControl: (AlsaControlInfo, String) -> Unit,
    onRestoreControl: (AlsaControlInfo) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onTogglePinRule: (Int, String, String) -> Unit,
    onStageAndSave: () -> Unit,
    onClearAll: () -> Unit,
) {
    val haptics = rememberAppHaptics()
    val cs = MaterialTheme.colorScheme
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(TinymixFilter.ALL) }
    var showReadOnly by remember { mutableStateOf(false) }
    var enumPickerControl by remember { mutableStateOf<AlsaControlInfo?>(null) }

    val pinnedMap = remember(customRules, state.selectedCardId) {
        customRules.filter { it.cardId == state.selectedCardId }.associateBy { it.control }
    }

    val filteredControls = remember(state.controls, searchQuery, activeFilter, showReadOnly, state.liveModified, state.deferredModuleEdits, state.favorites, pinnedMap, state.selectedCardId) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        state.controls.filter { ctrl ->
            val isReadableOnly = !ctrl.isMutableByUserspace || ctrl.type == AlsaControlType.BYTE || ctrl.type == AlsaControlType.UNKNOWN
            if (isReadableOnly && !showReadOnly) return@filter false
            if (q.isNotEmpty() && !ctrl.name.lowercase(Locale.ROOT).contains(q) && "#${ctrl.id}" != q && ctrl.id.toString() != q) {
                return@filter false
            }
            val key = state.keyFor(state.selectedCardId, ctrl.name)
            val baseline = state.sessionBaselines[key]
            val isDeviatedFromStock = baseline != null && !ctrl.currentValue.equals(baseline, ignoreCase = true)
            val low = ctrl.name.lowercase(Locale.ROOT)
            when (activeFilter) {
                TinymixFilter.ALL -> true
                TinymixFilter.MODIFIED -> key in state.liveModified || key in state.deferredModuleEdits || ctrl.name in pinnedMap || isDeviatedFromStock
                TinymixFilter.FAVORITES -> ctrl.name in state.favorites
                TinymixFilter.VOLUME -> low.contains("volume") || low.contains("gain") || low.contains("boost")
                TinymixFilter.DAC_AMP -> low.contains("hph") || low.contains("dac") || low.contains("rx_rx") || low.contains("tfa") || low.contains("tas") || low.contains("cs35") || low.contains("aw88") || low.contains("wsa")
                TinymixFilter.FILTERS -> low.contains("hpf") || low.contains("filter") || low.contains("softclip") || low.contains("comp") || low.contains("drc") || low.contains("lpi")
                TinymixFilter.ROUTING -> low.contains("mux") || low.contains("mixer") || low.contains("switch") || low.contains("route")
            }
        }
    }

    val hasPendingModuleSave = state.liveModified.isNotEmpty() || state.deferredModuleEdits.isNotEmpty() || customRules != activeCustomRules
    val pendingBadgeCount = (state.liveModified.keys + state.deferredModuleEdits.keys + customRules.map { state.keyFor(it.cardId, it.control) }).toSet().size

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = cs.background,
        topBar = {
            ExpressiveScreenTopBar(
                title = stringResource(R.string.tinymix_mgr_title),
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    com.nlsound.app.ui.components.ExpressiveTopBarBackButton(onClick = onBack)
                },
                actions = {
                    if (state.liveModified.isNotEmpty() || state.deferredModuleEdits.isNotEmpty() || customRules.isNotEmpty()) {
                        com.nlsound.app.ui.components.ExpressiveTopBarTextButton(
                            onClick = onClearAll,
                            text = stringResource(R.string.tinymix_mgr_reset_all),
                        )
                    }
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
                visible = hasPendingModuleSave,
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
                                text = stringResource(R.string.tinymix_mgr_pending_count, pendingBadgeCount),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = stringResource(R.string.tinymix_mgr_save_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        val saveInteraction = remember { MutableInteractionSource() }
                        Button(
                            onClick = {
                                haptics.click()
                                onStageAndSave()
                            },
                            interactionSource = saveInteraction,
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier.expressivePressScale(saveInteraction, pressedScale = ExpressivePressScale.COMPACT),
                        ) {
                            Text(stringResource(R.string.tinymix_mgr_save_module))
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        AdaptiveContentContainer(modifier = Modifier.padding(innerPadding)) {
            Column(modifier = Modifier.fillMaxSize()) {
                if (state.cards.size > 1) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(state.cards, key = { it.cardId }) { card ->
                            FilterChip(
                                selected = card.cardId == state.selectedCardId,
                                onClick = {
                                    haptics.tick()
                                    onSelectCard(card.cardId)
                                },
                                label = {
                                    val prefix = if (card.isUsb) "USB " else ""
                                    Text("${prefix}card ${card.cardId} · ${card.shortName}")
                                },
                            )
                        }
                    }
                }

                StateBackedOutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.tinymix_mgr_search_hint)) },
                    leadingIcon = { Icon(AppIcons.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            val clearInteraction = remember { MutableInteractionSource() }
                            IconButton(
                                onClick = {
                                    haptics.click()
                                    searchQuery = ""
                                },
                                interactionSource = clearInteraction,
                                modifier = Modifier.expressivePressScale(clearInteraction, pressedScale = ExpressivePressScale.COMPACT),
                            ) {
                                Icon(AppIcons.Close, contentDescription = null)
                            }
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                )

                val filterChips = remember {
                    listOf(
                        TinymixFilter.ALL to R.string.tinymix_mgr_filter_all,
                        TinymixFilter.MODIFIED to R.string.tinymix_mgr_filter_modified,
                        TinymixFilter.FAVORITES to R.string.tinymix_mgr_filter_favorites,
                        TinymixFilter.VOLUME to R.string.tinymix_mgr_filter_volume,
                        TinymixFilter.DAC_AMP to R.string.tinymix_mgr_filter_dac,
                        TinymixFilter.FILTERS to R.string.tinymix_mgr_filter_filters,
                        TinymixFilter.ROUTING to R.string.tinymix_mgr_filter_routing,
                    )
                }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(filterChips, key = { it.first.name }, contentType = { "filter_chip" }) { (filter, labelRes) ->
                        FilterChip(
                            selected = activeFilter == filter,
                            onClick = {
                                haptics.tick()
                                activeFilter = filter
                            },
                            label = { Text(stringResource(labelRes)) },
                        )
                    }
                    item(key = "show_ro") {
                        FilterChip(
                            selected = showReadOnly,
                            onClick = {
                                haptics.tick()
                                showReadOnly = !showReadOnly
                            },
                            label = { Text(stringResource(R.string.tinymix_mgr_filter_ro)) },
                        )
                    }
                }

                when {
                    state.isLoading -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            ExpressiveLoadingIndicator(size = 44.dp)
                        }
                    }
                    filteredControls.isEmpty() -> {
                        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                            Text(
                                text = state.errorMessage ?: stringResource(R.string.tinymix_mgr_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = cs.onSurfaceVariant,
                            )
                        }
                    }
                    else -> {
                        val listState = rememberLazyListState()
                        Box(modifier = Modifier.fillMaxSize()) {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(
                                    start = 16.dp,
                                    end = 20.dp,
                                    top = 8.dp,
                                    bottom = 24.dp,
                                ),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                items(
                                    items = filteredControls,
                                    key = { "${state.selectedCardId}:${it.id}:${it.name}" },
                                    contentType = { "tinymix_control" },
                                ) { ctrl ->
                                    val key = state.keyFor(state.selectedCardId, ctrl.name)
                                    val baseline = state.sessionBaselines[key]
                                    val isLiveModified = key in state.liveModified
                                    val deferredValue = state.deferredModuleEdits[key]
                                    val deferredReason = state.deferredReasons[key]
                                    val pinnedRule = pinnedMap[ctrl.name]
                                    val displayValue = deferredValue
                                        ?: if (!isLiveModified && pinnedRule != null) pinnedRule.value else ctrl.currentValue
                                    val isFavorite = ctrl.name in state.favorites
                                    val isWriting = state.writingControlKey == key

                                    TinymixControlCard(
                                        modifier = Modifier.animateItem(),
                                        control = ctrl,
                                        displayValue = displayValue,
                                        baselineValue = baseline,
                                        isLiveModified = isLiveModified,
                                        deferredValue = deferredValue,
                                        deferredReason = deferredReason,
                                        pinnedRule = pinnedRule,
                                        isFavorite = isFavorite,
                                        isWriting = isWriting,
                                        onWrite = { onWriteControl(ctrl, it) },
                                        onOpenEnumPicker = { enumPickerControl = ctrl },
                                        onRestore = { onRestoreControl(ctrl) },
                                        onToggleFavorite = { onToggleFavorite(ctrl.name) },
                                        onTogglePin = { onTogglePinRule(state.selectedCardId, ctrl.name, displayValue) },
                                    )
                                }
                            }
                            ExpressiveLazyColumnScrollbar(
                                listState = listState,
                                totalCount = filteredControls.size,
                                modifier = Modifier.align(Alignment.CenterEnd),
                            )
                        }
                    }
                }
            }
        }
    }

    enumPickerControl?.let { ctrl ->
        val key = state.keyFor(state.selectedCardId, ctrl.name)
        val baseline = state.sessionBaselines[key]
        val deferredValue = state.deferredModuleEdits[key]
        val pinnedValue = pinnedMap[ctrl.name]?.value
        val currentSelection = deferredValue ?: pinnedValue ?: ctrl.currentValue
        AppAdaptiveBottomSheet(onDismissRequest = { enumPickerControl = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = ctrl.name,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 520.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(ctrl.enumOptions, key = { it }, contentType = { "enum_option" }) { option ->
                        val isSelected = option.equals(currentSelection, ignoreCase = true)
                        val isStock = baseline != null && option.equals(baseline, ignoreCase = true)
                        val optInteraction = remember { MutableInteractionSource() }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSelected) cs.primaryContainer else cs.surfaceContainerHigh,
                            interactionSource = optInteraction,
                            onClick = {
                                haptics.click()
                                enumPickerControl = null
                                if (!isSelected) {
                                    onWriteControl(ctrl, option)
                                } else if (deferredValue != null && isStock) {
                                    onRestoreControl(ctrl)
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .expressivePressScale(optInteraction, pressedScale = ExpressivePressScale.CARD),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = option,
                                    style = DaxTextStyles.monoLabelSmall,
                                    color = if (isSelected) cs.onPrimaryContainer else cs.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                if (isStock) {
                                    Text(
                                        text = stringResource(R.string.tinymix_mgr_stock_badge),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cs.onSurfaceVariant,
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

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TinymixControlCard(
    control: AlsaControlInfo,
    displayValue: String,
    baselineValue: String?,
    isLiveModified: Boolean,
    deferredValue: String?,
    deferredReason: String?,
    pinnedRule: TinymixRule?,
    isFavorite: Boolean,
    isWriting: Boolean,
    onWrite: (String) -> Unit,
    onOpenEnumPicker: () -> Unit,
    onRestore: () -> Unit,
    onToggleFavorite: () -> Unit,
    onTogglePin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val palette = LocalStatusPalette.current
    val haptics = rememberAppHaptics()
    val writable = control.isMutableByUserspace && control.type != AlsaControlType.BYTE && control.type != AlsaControlType.UNKNOWN

    BentoCard(
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = control.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = cs.onSurface,
                    maxLines = 2,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = cs.surfaceContainerHighest.copy(alpha = 0.6f),
                    ) {
                        Text(
                            text = "#${control.id}",
                            style = DaxTextStyles.monoLabelSmall,
                            color = cs.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = cs.surfaceContainerHighest.copy(alpha = 0.6f),
                    ) {
                        Text(
                            text = if (!writable) "RO" else control.type.name,
                            style = DaxTextStyles.monoLabelSmall,
                            color = cs.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    if (deferredValue != null) {
                        StatusBadge(
                            text = stringResource(R.string.tinymix_mgr_pending_hal_badge),
                            tone = BadgeTone.INFO,
                            showDot = true,
                        )
                    } else if (pinnedRule != null) {
                        StatusBadge(
                            text = stringResource(R.string.tinymix_mgr_pinned_badge),
                            tone = BadgeTone.SUCCESS,
                            showDot = true,
                        )
                    } else if (isLiveModified) {
                        StatusBadge(
                            text = "Live",
                            tone = BadgeTone.WARNING,
                            showDot = true,
                        )
                    }
                }
            }
            val favInteraction = remember { MutableInteractionSource() }
            IconButton(
                onClick = {
                    haptics.tick()
                    onToggleFavorite()
                },
                interactionSource = favInteraction,
                modifier = Modifier.expressivePressScale(favInteraction, pressedScale = ExpressivePressScale.COMPACT),
            ) {
                Text(
                    text = if (isFavorite) "★" else "☆",
                    style = MaterialTheme.typography.titleMedium,
                    color = if (isFavorite) palette.warn else cs.onSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        when {
            !writable -> {
                Text(
                    text = control.currentValue.ifBlank { "—" },
                    style = DaxTextStyles.monoLabelSmall,
                    color = cs.onSurfaceVariant,
                )
            }
            control.type == AlsaControlType.BOOL -> {
                val boolVals = displayValue.split(',', ' ').mapNotNull {
                    when (val b = TinymixParser.parseBool(it)) {
                        1 -> true
                        0 -> false
                        else -> null
                    }
                }.ifEmpty { listOf(false) }

                if (boolVals.size <= 1) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (boolVals.first()) "On (1)" else "Off (0)",
                            style = DaxTextStyles.monoLabelSmall,
                            color = if (boolVals.first()) cs.primary else cs.onSurfaceVariant,
                        )
                        ExpressiveSwitch(
                            checked = boolVals.first(),
                            enabled = !isWriting,
                            onCheckedChange = { on -> onWrite(if (on) "1" else "0") },
                        )
                    }
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        boolVals.forEachIndexed { idx, isOn ->
                            FilterChip(
                                selected = isOn,
                                enabled = !isWriting,
                                onClick = {
                                    haptics.tick()
                                    val next = boolVals.toMutableList()
                                    next[idx] = !isOn
                                    onWrite(next.joinToString(" ") { if (it) "1" else "0" })
                                },
                                label = { Text("Ch ${idx + 1}: ${if (isOn) "1" else "0"}") },
                            )
                        }
                    }
                }
            }
            control.type == AlsaControlType.ENUM -> {
                val enumInteraction = remember { MutableInteractionSource() }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = cs.surfaceContainerHigh,
                    border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.25f)),
                    interactionSource = enumInteraction,
                    onClick = {
                        if (control.enumOptions.isNotEmpty()) {
                            haptics.click()
                            onOpenEnumPicker()
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .expressivePressScale(
                            enumInteraction,
                            enabled = control.enumOptions.isNotEmpty(),
                            pressedScale = ExpressivePressScale.CARD,
                        ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = displayValue.ifBlank { "—" },
                            style = DaxTextStyles.monoLabelSmall,
                            color = cs.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            AppIcons.ChevronDown,
                            contentDescription = null,
                            tint = cs.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
            control.type == AlsaControlType.INT -> {
                val rawMin = control.minInt
                val rawMax = control.maxInt
                val hasSliderRange = rawMin != null && rawMax != null && rawMax > rawMin &&
                    (rawMax.toLong() - rawMin.toLong()) <= 100_000L
                val values = displayValue.trim().split(Regex("\\s+")).mapNotNull { it.toLongOrNull() }

                if (hasSliderRange) {
                    val min = rawMin
                    val max = rawMax
                    val firstVal = (values.firstOrNull()?.toInt() ?: min).coerceIn(min, max)
                    val gainScale = remember(control.id, control.minInt, control.maxInt, control.tlvMinCentibel, control.tlvStepCentibel, baselineValue) {
                        val stock = baselineValue?.trim()?.split(Regex("\\s+"))?.firstOrNull()?.toIntOrNull() ?: firstVal
                        VolumeTruthAnalyzer.resolveGainScale(control, listOf(control.name), stock)
                    }
                    var sliderVal by remember(firstVal, control.id) { mutableFloatStateOf(firstVal.toFloat()) }
                    val displayInt = sliderVal.roundToInt()
                    val dbText = gainScale.rawToAbsoluteDb(displayInt)?.let {
                        String.format(Locale.US, "%+.1f dB", it)
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (dbText != null) "$displayInt ($dbText)" else displayInt.toString(),
                                style = MaterialTheme.typography.labelLarge.tabularMono(),
                                color = cs.primary,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = cs.surfaceContainerHigh,
                                    onClick = {
                                        val next = (displayInt - 1).coerceIn(min, max)
                                        if (next != displayInt) {
                                            haptics.tick()
                                            sliderVal = next.toFloat()
                                            onWrite(next.toString())
                                        }
                                    },
                                ) {
                                    Text("−", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = cs.surfaceContainerHigh,
                                    onClick = {
                                        val next = (displayInt + 1).coerceIn(min, max)
                                        if (next != displayInt) {
                                            haptics.tick()
                                            sliderVal = next.toFloat()
                                            onWrite(next.toString())
                                        }
                                    },
                                ) {
                                    Text("+", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                                }
                            }
                        }
                        ExpressiveSlider(
                            value = sliderVal,
                            enabled = !isWriting && max > min,
                            onValueChange = { sliderVal = it },
                            onValueChangeFinished = {
                                val target = sliderVal.roundToInt().coerceIn(min, max)
                                onWrite(target.toString())
                            },
                            valueRange = min.toFloat()..max.toFloat().coerceAtLeast(min.toFloat() + 1f),
                        )
                        Text(
                            text = "$min .. $max" + if (values.size > 1) " · ${values.size} ch ($displayValue)" else "",
                            style = MaterialTheme.typography.labelSmall.tabularMono(),
                            color = cs.onSurfaceVariant,
                        )
                    }
                } else {
                    val curLong = values.firstOrNull()
                    val canStep = curLong != null && (rawMax == null || rawMin == null || rawMax >= rawMin)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = displayValue.ifBlank { "—" },
                                style = DaxTextStyles.monoLabelSmall,
                                color = cs.onSurface,
                                modifier = Modifier.weight(1f).padding(end = 8.dp),
                            )
                            if (canStep) {
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = cs.surfaceContainerHigh,
                                        onClick = {
                                            val next = curLong - 1L
                                            if (rawMin == null || next >= rawMin.toLong()) {
                                                haptics.tick()
                                                onWrite(next.toString())
                                            }
                                        },
                                    ) {
                                        Text("−", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = cs.surfaceContainerHigh,
                                        onClick = {
                                            val next = curLong + 1L
                                            if (rawMax == null || next <= rawMax.toLong()) {
                                                haptics.tick()
                                                onWrite(next.toString())
                                            }
                                        },
                                    ) {
                                        Text("+", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                                    }
                                }
                            }
                        }
                        Text(
                            text = if (rawMin != null && rawMax != null) "$rawMin .. $rawMax" else "raw",
                            style = MaterialTheme.typography.labelSmall.tabularMono(),
                            color = cs.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        val isDeviatedFromStock = baselineValue != null && !displayValue.equals(baselineValue, ignoreCase = true)
        val showDeferredNote = deferredValue != null && !deferredReason.isNullOrBlank()
        var lastDeferredReason by remember(control.id) { mutableStateOf(deferredReason.orEmpty()) }
        if (!deferredReason.isNullOrBlank()) {
            lastDeferredReason = deferredReason
        }
        ExpressiveExpandable(visible = showDeferredNote) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.tinymix_mgr_deferred_note, lastDeferredReason),
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant,
                )
            }
        }
        val showActionRow = writable && (isLiveModified || deferredValue != null || pinnedRule != null || isDeviatedFromStock)
        ExpressiveExpandable(visible = showActionRow) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (baselineValue != null) "$baselineValue → $displayValue" else displayValue,
                        style = DaxTextStyles.monoLabelSmall,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val restoreInteraction = remember { MutableInteractionSource() }
                        OutlinedButton(
                            onClick = {
                                haptics.click()
                                onRestore()
                            },
                            interactionSource = restoreInteraction,
                            shapes = ButtonDefaults.shapes(),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.expressivePressScale(restoreInteraction, pressedScale = ExpressivePressScale.COMPACT),
                        ) {
                            Text(stringResource(R.string.tinymix_mgr_restore_stock), style = MaterialTheme.typography.labelSmall)
                        }
                        val pinInteraction = remember { MutableInteractionSource() }
                        OutlinedButton(
                            onClick = {
                                haptics.click()
                                onTogglePin()
                            },
                            interactionSource = pinInteraction,
                            shapes = ButtonDefaults.shapes(),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.expressivePressScale(pinInteraction, pressedScale = ExpressivePressScale.COMPACT),
                        ) {
                            Text(
                                text = stringResource(if (pinnedRule != null) R.string.tinymix_mgr_unpin else R.string.tinymix_mgr_pin),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }
            }
        }
    }
}
