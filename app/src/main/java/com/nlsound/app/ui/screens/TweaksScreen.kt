package com.nlsound.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.core.engine.AcdbModeOption
import com.nlsound.app.core.engine.BitDepthOption
import com.nlsound.app.core.engine.CuratedPresets
import com.nlsound.app.core.engine.EffectsPolicyOption
import com.nlsound.app.core.engine.MixerGainOption
import com.nlsound.app.core.engine.PatchPlan
import com.nlsound.app.core.engine.PresetId
import com.nlsound.app.core.engine.SampleRateOption
import com.nlsound.app.core.engine.TweakConfig
import com.nlsound.app.core.engine.VolumeStepsOption
import com.nlsound.app.core.hardware.DeviceHardwareProfile
import com.nlsound.app.ui.AppUiState
import com.nlsound.app.ui.components.AnimatedChevron
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.GroupDivider
import com.nlsound.app.ui.components.GroupedSection
import com.nlsound.app.ui.components.MotionSpecs
import com.nlsound.app.ui.components.OptionSelectRow
import com.nlsound.app.ui.components.ReadableDiffView
import com.nlsound.app.ui.components.ScreenHeader
import com.nlsound.app.ui.components.SectionLabel
import com.nlsound.app.ui.components.SettingValueRow
import com.nlsound.app.ui.components.StatusBadge
import com.nlsound.app.ui.components.StatusDot
import com.nlsound.app.ui.components.StatusTone
import com.nlsound.app.ui.components.countDiffStats
import com.nlsound.app.ui.components.splitFilePath
import com.nlsound.app.ui.theme.LocalStatusPalette
import com.nlsound.app.ui.theme.MonoTextStyle

private enum class TweakId {
    BIT_DEPTH,
    SAMPLE_RATE,
    DIRECT_PCM,
    BUILD_PROP,
    VOLUME_STEPS,
    MEDIA_GAIN,
    MIC_GAIN,
    DISABLE_DRC,
    HEADPHONE_HPF,
    EFFECTS_POLICY,
    DOLBY_ATMOS,
    VENDOR_FEATURES,
    HW_TINYMIX,
    BLUETOOTH,
    USB_MIC_FIX,
    ACDB_MODE,
}

private enum class TweakSection {
    FORMAT,
    VOLUME,
    EFFECTS,
    HARDWARE,
}

private data class TweakRowItem(
    val id: TweakId,
    val section: TweakSection,
    val title: String,
    val currentValue: String,
    val isStock: Boolean,
    val isModified: Boolean,
    val available: Boolean,
    val unavailableReason: String? = null,
)

@Composable
fun TweaksScreen(
    state: AppUiState,
    onUpdateDraft: ((TweakConfig) -> TweakConfig) -> Unit,
    onSelectPreset: (PresetId, String) -> Unit,
    onPreviewTweakDelta: suspend (TweakConfig, TweakConfig) -> PatchPlan,
    onOpenPlan: () -> Unit,
    onDiscardDraft: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var editingTweak by rememberSaveable { mutableStateOf<TweakId?>(null) }
    var showPresetsSheet by rememberSaveable { mutableStateOf(false) }
    var showUnavailable by rememberSaveable { mutableStateOf(false) }

    val draft = state.draftConfig
    val applied = state.appliedConfig
    val hw = state.hardware
    val hasPending = state.pendingChangesCount > 0

    val allItems = buildTweakRowItems(draft, applied, hw)
    val availableBySection = TweakSection.entries.map { section ->
        section to allItems.filter { it.section == section && it.available }
    }.filter { it.second.isNotEmpty() }
    val unavailableItems = allItems.filter { !it.available }

    val headerSubtitle = if (applied.activeCount > 0) {
        stringResource(R.string.tweaks_subtitle_active, applied.activeCount)
    } else {
        stringResource(R.string.tweaks_subtitle_stock)
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                bottom = if (hasPending) 186.dp else 112.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                ScreenHeader(
                    title = stringResource(R.string.nav_tweaks),
                    subtitle = headerSubtitle,
                )
            }

            // Ready-made Presets entry row (moved cleanly from Overview)
            item {
                GroupedSection {
                    SettingValueRow(
                        title = stringResource(R.string.tweaks_presets_row),
                        subtitle = stringResource(R.string.tweaks_presets_sub),
                        leadingIcon = AppIcons.Layers,
                        value = stringResource(R.string.tweaks_presets_choose),
                        valueTone = StatusTone.ACCENT,
                        onClick = { showPresetsSheet = true },
                    )
                }
            }

            // Clean vertical grouped sections (zero horizontal chip tabs, zero switches)
            for ((section, items) in availableBySection) {
                item(key = section.name) {
                    val sectionTitle = when (section) {
                        TweakSection.FORMAT -> stringResource(R.string.cat_format)
                        TweakSection.VOLUME -> stringResource(R.string.cat_volume)
                        TweakSection.EFFECTS -> stringResource(R.string.cat_effects)
                        TweakSection.HARDWARE -> stringResource(R.string.cat_hardware)
                    }
                    SectionLabel(title = sectionTitle)
                    GroupedSection {
                        items.forEachIndexed { idx, row ->
                            val indicatorTone = when {
                                row.isModified -> StatusTone.ACCENT
                                !row.isStock -> StatusTone.OK
                                else -> null
                            }
                            val valueTone = when {
                                row.isModified -> StatusTone.ACCENT
                                !row.isStock -> StatusTone.OK
                                else -> StatusTone.NEUTRAL
                            }
                            SettingValueRow(
                                title = row.title,
                                value = row.currentValue,
                                indicatorTone = indicatorTone,
                                valueTone = valueTone,
                                onClick = { editingTweak = row.id },
                            )
                            if (idx < items.lastIndex) GroupDivider()
                        }
                    }
                }
            }

            // Collapsed Unavailable Tweaks section (keeps the main list spotless)
            if (unavailableItems.isNotEmpty()) {
                item(key = "unavailable_section") {
                    Spacer(Modifier.height(4.dp))
                    GroupedSection(modifier = Modifier.animateContentSize(MotionSpecs.standardSpring())) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showUnavailable = !showUnavailable }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = stringResource(R.string.tweaks_unavailable_section, unavailableItems.size),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            AnimatedChevron(expanded = showUnavailable)
                        }
                        AnimatedVisibility(
                            visible = showUnavailable,
                            enter = MotionSpecs.expandEnter,
                            exit = MotionSpecs.expandExit,
                        ) {
                            Column {
                                unavailableItems.forEach { item ->
                                    GroupDivider()
                                    SettingValueRow(
                                        title = item.title,
                                        subtitle = item.unavailableReason,
                                        enabled = false,
                                        showChevron = false,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Live floating changes summary bar (updates in real time above FloatingNavDock)
        AnimatedVisibility(
            visible = hasPending,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, bottom = 84.dp),
        ) {
            LiveChangesBar(
                pendingCount = state.pendingChangesCount,
                livePlan = state.livePlan,
                isComputing = state.isComputingLivePlan || state.isBuildingPlan,
                isApplying = state.isApplying,
                onDiscard = onDiscardDraft,
                onOpenInspector = onOpenPlan,
            )
        }
    }

    // Presets Picker Bottom Sheet
    if (showPresetsSheet) {
        PresetsPickerSheet(
            hw = hw,
            onDismiss = { showPresetsSheet = false },
            onChoose = { id, title ->
                showPresetsSheet = false
                onSelectPreset(id, title)
            },
        )
    }

    // Focused Tweak Editor Bottom Sheet with Live Real-Time Diff Preview
    editingTweak?.let { tweakId ->
        TweakEditorSheet(
            tweakId = tweakId,
            draft = draft,
            applied = applied,
            hw = hw,
            onUpdateDraft = onUpdateDraft,
            onPreviewTweakDelta = onPreviewTweakDelta,
            onDismiss = { editingTweak = null },
        )
    }
}

@Composable
private fun LiveChangesBar(
    pendingCount: Int,
    livePlan: PatchPlan?,
    isComputing: Boolean,
    isApplying: Boolean,
    onDiscard: () -> Unit,
    onOpenInspector: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 6.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            IconButton(
                onClick = onDiscard,
                enabled = !isApplying,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    imageVector = AppIcons.Close,
                    contentDescription = stringResource(R.string.plan_discard),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                val primaryLine = when {
                    isComputing && livePlan == null -> stringResource(R.string.tweaks_live_bar_calculating)
                    livePlan != null -> stringResource(
                        R.string.tweaks_live_bar_summary,
                        livePlan.fileChanges.size,
                        livePlan.propChanges.size,
                        livePlan.alsaChanges.size + livePlan.sysfsChanges.size,
                    )
                    else -> stringResource(R.string.plan_bar_pending, pendingCount)
                }
                AnimatedContent(
                    targetState = primaryLine,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "liveBarPrimary",
                ) { text ->
                    Text(
                        text = text,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val secondaryLine = when {
                    livePlan?.requiresReboot == true -> stringResource(R.string.tweaks_live_bar_reboot)
                    livePlan != null -> stringResource(R.string.tweaks_live_bar_no_reboot)
                    else -> stringResource(R.string.plan_bar_pending, pendingCount)
                }
                Text(
                    text = secondaryLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (livePlan?.requiresReboot == true) {
                        LocalStatusPalette.current.warnText
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Button(
                onClick = onOpenInspector,
                enabled = !isApplying,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            ) {
                if (isComputing && livePlan == null) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(15.dp),
                    )
                } else {
                    Text(
                        text = stringResource(R.string.tweaks_live_bar_cta),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PresetsPickerSheet(
    hw: DeviceHardwareProfile,
    onDismiss: () -> Unit,
    onChoose: (PresetId, String) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val presets = listOf(
        Triple(PresetId.BASIC, stringResource(R.string.preset_basic_title), stringResource(R.string.preset_basic_desc)),
        Triple(PresetId.NO_DSP, stringResource(R.string.preset_no_dsp_title), stringResource(R.string.preset_no_dsp_desc)),
        Triple(PresetId.HIGHER_VOLUME, stringResource(R.string.preset_louder_title), stringResource(R.string.preset_louder_desc)),
        Triple(PresetId.BT_AND_DIRECT, stringResource(R.string.preset_bt_direct_title), stringResource(R.string.preset_bt_direct_desc)),
        Triple(PresetId.STOCK, stringResource(R.string.preset_stock_title), stringResource(R.string.preset_stock_desc)),
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = stringResource(R.string.presets_section),
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(Modifier.height(14.dp))

            GroupedSection {
                presets.forEachIndexed { idx, (id, title, desc) ->
                    val count = remember(id, hw) { CuratedPresets.configFor(id, hw).activeCount }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onChoose(id, title) }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                if (count > 0) {
                                    StatusBadge(
                                        text = stringResource(R.string.tweaks_preset_tweaks_count, count),
                                        tone = StatusTone.NEUTRAL,
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = desc,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            imageVector = AppIcons.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    if (idx < presets.lastIndex) GroupDivider()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TweakEditorSheet(
    tweakId: TweakId,
    draft: TweakConfig,
    applied: TweakConfig,
    hw: DeviceHardwareProfile,
    onUpdateDraft: ((TweakConfig) -> TweakConfig) -> Unit,
    onPreviewTweakDelta: suspend (TweakConfig, TweakConfig) -> PatchPlan,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scrollState = rememberScrollState()

    val (title, description, needsReboot, showCaution) = tweakMeta(tweakId, draft, hw)

    // Real-time isolated diff calculation for THIS specific tweak
    var previewPlan by remember(tweakId) { mutableStateOf<PatchPlan?>(null) }
    var isCalculating by remember(tweakId) { mutableStateOf(false) }
    var expandedFilePath by remember(tweakId) { mutableStateOf<String?>(null) }

    val isGithubAcdbSelected = tweakId == TweakId.ACDB_MODE && draft.acdbMode == AcdbModeOption.PREPATCHED_GITHUB
    val isCurrentlyStock = draft.isStockFor(tweakId)
    val wasAppliedStock = applied.isStockFor(tweakId)

    LaunchedEffect(tweakId, draft, applied) {
        if (isGithubAcdbSelected || (isCurrentlyStock && wasAppliedStock)) {
            previewPlan = null
            isCalculating = false
            return@LaunchedEffect
        }
        isCalculating = true
        val prevForDelta = if (!isCurrentlyStock) {
            draft.withStockValueFor(tweakId)
        } else {
            draft.withValueFrom(tweakId, applied)
        }
        val computed = runCatching { onPreviewTweakDelta(prevForDelta, draft) }.getOrNull()
        previewPlan = computed
        if (expandedFilePath != null && computed?.fileChanges?.none { it.originalPath == expandedFilePath } == true) {
            expandedFilePath = null
        }
        isCalculating = false
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
        ) {
            // Header + minimal semantic tag
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StatusBadge(
                    text = stringResource(if (needsReboot) R.string.tag_reboot else R.string.tag_live),
                    tone = if (needsReboot) StatusTone.WARN else StatusTone.OK,
                )
                if (showCaution) {
                    StatusBadge(
                        text = stringResource(R.string.tag_caution),
                        tone = StatusTone.ERROR,
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(16.dp))

            // Clean Option Selector (vertical radio list — works cleanly for both choices & booleans)
            TweakOptionList(
                tweakId = tweakId,
                draft = draft,
                hw = hw,
                onUpdateDraft = onUpdateDraft,
            )

            Spacer(Modifier.height(16.dp))

            // Real-time System Impact Preview
            SectionLabel(
                title = stringResource(R.string.tweaks_live_impact_title),
                trailing = {
                    if (isCalculating) {
                        CircularProgressIndicator(
                            strokeWidth = 1.8.dp,
                            modifier = Modifier.size(14.dp),
                        )
                    } else {
                        StatusDot(
                            tone = if (previewPlan != null && !previewPlan!!.isEmpty) StatusTone.ACCENT else StatusTone.NEUTRAL,
                            size = 7.dp,
                        )
                    }
                },
            )

            GroupedSection(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.animateContentSize(MotionSpecs.standardSpring()),
            ) {
                when {
                    isGithubAcdbSelected -> {
                        Text(
                            text = stringResource(R.string.tweaks_live_impact_acdb_github),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(14.dp),
                        )
                    }

                    isCurrentlyStock && wasAppliedStock -> {
                        Text(
                            text = stringResource(R.string.tweaks_live_impact_none),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(14.dp),
                        )
                    }

                    isCalculating && previewPlan == null -> {
                        Text(
                            text = stringResource(R.string.tweaks_live_impact_calculating),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(14.dp),
                        )
                    }

                    previewPlan == null || previewPlan!!.totalChanges == 0 -> {
                        Text(
                            text = stringResource(R.string.tweaks_live_impact_no_files_device),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(14.dp),
                        )
                    }

                    else -> {
                        val plan = previewPlan!!
                        val palette = LocalStatusPalette.current

                        // Summary line
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (plan.fileChanges.isNotEmpty()) {
                                StatusBadge(stringResource(R.string.plan_summary_files, plan.fileChanges.size))
                            }
                            if (plan.propChanges.isNotEmpty()) {
                                StatusBadge(stringResource(R.string.plan_summary_props, plan.propChanges.size))
                            }
                            if (plan.alsaChanges.isNotEmpty() || plan.sysfsChanges.isNotEmpty()) {
                                StatusBadge(
                                    stringResource(
                                        R.string.plan_summary_alsa,
                                        plan.alsaChanges.size + plan.sysfsChanges.size,
                                    )
                                )
                            }
                            if (plan.packageChanges.isNotEmpty()) {
                                StatusBadge(stringResource(R.string.plan_summary_pkgs, plan.packageChanges.size))
                            }
                        }

                        // Touched files (tappable to inspect live unified diff inline!)
                        plan.fileChanges.forEach { fc ->
                            GroupDivider(insetStart = 14.dp, insetEnd = 14.dp)
                            val (fileName, dirPath) = splitFilePath(fc.originalPath)
                            val (added, removed) = remember(fc.unifiedDiff) { countDiffStats(fc.unifiedDiff) }
                            val isExpanded = expandedFilePath == fc.originalPath

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = fc.unifiedDiff.isNotBlank()) {
                                        expandedFilePath = if (isExpanded) null else fc.originalPath
                                    }
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                        Text(
                                            text = fileName,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (dirPath.isNotBlank()) {
                                            Text(
                                                text = dirPath,
                                                style = MonoTextStyle,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        if (added > 0) {
                                            Text("+$added", style = MonoTextStyle, color = palette.diffAddText)
                                        }
                                        if (removed > 0) {
                                            Text("−$removed", style = MonoTextStyle, color = palette.diffDelText)
                                        }
                                        if (fc.unifiedDiff.isNotBlank()) {
                                            AnimatedChevron(expanded = isExpanded)
                                        }
                                    }
                                }
                                AnimatedVisibility(
                                    visible = isExpanded && fc.unifiedDiff.isNotBlank(),
                                    enter = MotionSpecs.expandEnter,
                                    exit = MotionSpecs.expandExit,
                                ) {
                                    Column {
                                        Spacer(Modifier.height(8.dp))
                                        ReadableDiffView(diffText = fc.unifiedDiff, softWrap = true)
                                    }
                                }
                            }
                        }

                        // Touched properties preview
                        if (plan.propChanges.isNotEmpty()) {
                            GroupDivider(insetStart = 14.dp, insetEnd = 14.dp)
                            Column(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                plan.propChanges.take(8).forEach { pc ->
                                    val after = pc.afterValue ?: stringResource(R.string.history_unset)
                                    Text(
                                        text = "${pc.key} = $after",
                                        style = MonoTextStyle,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                if (plan.propChanges.size > 8) {
                                    Text(
                                        text = "+${plan.propChanges.size - 8} …",
                                        style = MonoTextStyle,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }

                        // Touched ALSA / sysfs preview
                        if (plan.alsaChanges.isNotEmpty() || plan.sysfsChanges.isNotEmpty()) {
                            GroupDivider(insetStart = 14.dp, insetEnd = 14.dp)
                            Column(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                plan.alsaChanges.take(6).forEach { ac ->
                                    Text(
                                        text = "${ac.control} → ${ac.afterValue ?: "(stock)"}",
                                        style = MonoTextStyle,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                if (plan.alsaChanges.size > 6) {
                                    Text(
                                        text = "+${plan.alsaChanges.size - 6} ALSA …",
                                        style = MonoTextStyle,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                plan.sysfsChanges.forEach { sc ->
                                    Text(
                                        text = "${sc.path.substringAfterLast('/')} → ${sc.afterValue ?: "(stock)"}",
                                        style = MonoTextStyle,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }

                        // Packages preview
                        if (plan.packageChanges.isNotEmpty()) {
                            GroupDivider(insetStart = 14.dp, insetEnd = 14.dp)
                            Column(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                plan.packageChanges.forEach { pk ->
                                    val verb = if (pk.disabledAfter) "pm disable" else "pm enable"
                                    Text(
                                        text = "$verb ${pk.packageName}",
                                        style = MonoTextStyle,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            Button(
                onClick = onDismiss,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            ) {
                Text(stringResource(R.string.tweaks_done), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun TweakOptionList(
    tweakId: TweakId,
    draft: TweakConfig,
    hw: DeviceHardwareProfile,
    onUpdateDraft: ((TweakConfig) -> TweakConfig) -> Unit,
) {
    val stockLabel = stringResource(R.string.option_stock)
    val offStockLabel = stringResource(R.string.tweaks_option_off_stock)
    val onLabel = stringResource(R.string.tweaks_option_on)

    GroupedSection {
        when (tweakId) {
            TweakId.BIT_DEPTH -> {
                BitDepthOption.entries.forEachIndexed { idx, opt ->
                    val label = when (opt) {
                        BitDepthOption.STOCK -> stockLabel
                        BitDepthOption.BIT_16 -> "16 bit"
                        BitDepthOption.BIT_24 -> "24 bit"
                        BitDepthOption.BIT_32 -> "32 bit"
                        BitDepthOption.FLOAT -> "Float"
                    }
                    OptionSelectRow(
                        label = label,
                        selected = draft.bitDepth == opt,
                        onClick = { onUpdateDraft { it.copy(bitDepth = opt) } },
                    )
                    if (idx < BitDepthOption.entries.lastIndex) GroupDivider()
                }
            }

            TweakId.SAMPLE_RATE -> {
                SampleRateOption.entries.forEachIndexed { idx, opt ->
                    val label = when (opt) {
                        SampleRateOption.STOCK -> stockLabel
                        SampleRateOption.HZ_44100 -> "44.1 kHz"
                        SampleRateOption.HZ_48000 -> "48 kHz"
                        SampleRateOption.HZ_96000 -> "96 kHz"
                        SampleRateOption.HZ_192000 -> "192 kHz"
                        SampleRateOption.HZ_384000 -> "384 kHz"
                    }
                    OptionSelectRow(
                        label = label,
                        selected = draft.sampleRate == opt,
                        onClick = { onUpdateDraft { it.copy(sampleRate = opt) } },
                    )
                    if (idx < SampleRateOption.entries.lastIndex) GroupDivider()
                }
            }

            TweakId.VOLUME_STEPS -> {
                VolumeStepsOption.entries.forEachIndexed { idx, opt ->
                    val label = opt.steps?.toString() ?: stockLabel
                    OptionSelectRow(
                        label = label,
                        selected = draft.volumeSteps == opt,
                        onClick = { onUpdateDraft { it.copy(volumeSteps = opt) } },
                    )
                    if (idx < VolumeStepsOption.entries.lastIndex) GroupDivider()
                }
            }

            TweakId.MEDIA_GAIN -> {
                MixerGainOption.entries.forEachIndexed { idx, opt ->
                    val label = opt.level?.toString() ?: "$stockLabel (84)"
                    OptionSelectRow(
                        label = label,
                        selected = draft.mediaVolumeGain == opt,
                        caution = (opt.level ?: 0) > 96,
                        onClick = { onUpdateDraft { it.copy(mediaVolumeGain = opt) } },
                    )
                    if (idx < MixerGainOption.entries.lastIndex) GroupDivider()
                }
            }

            TweakId.MIC_GAIN -> {
                MixerGainOption.entries.forEachIndexed { idx, opt ->
                    val label = opt.level?.toString() ?: "$stockLabel (84)"
                    OptionSelectRow(
                        label = label,
                        selected = draft.micSensitivityGain == opt,
                        onClick = { onUpdateDraft { it.copy(micSensitivityGain = opt) } },
                    )
                    if (idx < MixerGainOption.entries.lastIndex) GroupDivider()
                }
            }

            TweakId.EFFECTS_POLICY -> {
                val opts = listOf(
                    EffectsPolicyOption.STOCK to stringResource(R.string.effects_keep),
                    EffectsPolicyOption.PARTIAL to stringResource(R.string.effects_part),
                    EffectsPolicyOption.DISABLE_ALL to stringResource(R.string.effects_full),
                )
                opts.forEachIndexed { idx, (opt, label) ->
                    OptionSelectRow(
                        label = label,
                        selected = draft.effectsPolicy == opt,
                        onClick = { onUpdateDraft { it.copy(effectsPolicy = opt) } },
                    )
                    if (idx < opts.lastIndex) GroupDivider()
                }
            }

            TweakId.ACDB_MODE -> {
                val hasZero = hw.inventory.acdbFiles.isNotEmpty()
                val hasDownload = hw.supportsPrePatchedAcdb
                val opts = buildList {
                    add(AcdbModeOption.STOCK to stringResource(R.string.acdb_stock))
                    if (hasZero) {
                        add(AcdbModeOption.ZERO_BASIC to stringResource(R.string.acdb_basic))
                        add(AcdbModeOption.ZERO_GENERAL to stringResource(R.string.acdb_general))
                        add(AcdbModeOption.ZERO_SPEAKER to stringResource(R.string.acdb_speaker))
                    }
                    if (hasDownload) {
                        add(AcdbModeOption.PREPATCHED_GITHUB to stringResource(R.string.acdb_download))
                    }
                }
                opts.forEachIndexed { idx, (opt, label) ->
                    OptionSelectRow(
                        label = label,
                        selected = draft.acdbMode == opt,
                        caution = opt == AcdbModeOption.ZERO_SPEAKER,
                        onClick = { onUpdateDraft { it.copy(acdbMode = opt) } },
                    )
                    if (idx < opts.lastIndex) GroupDivider()
                }
            }

            TweakId.DIRECT_PCM -> BooleanOptionPair(
                offLabel = offStockLabel,
                onLabel = onLabel,
                checked = draft.directPcmRouting,
                onSelect = { v -> onUpdateDraft { it.copy(directPcmRouting = v) } },
            )

            TweakId.BUILD_PROP -> BooleanOptionPair(
                offLabel = offStockLabel,
                onLabel = onLabel,
                checked = draft.buildPropEngineTweaks,
                onSelect = { v -> onUpdateDraft { it.copy(buildPropEngineTweaks = v) } },
            )

            TweakId.DISABLE_DRC -> BooleanOptionPair(
                offLabel = offStockLabel,
                onLabel = onLabel,
                checked = draft.disableLimitersAndDrc,
                cautionOn = true,
                onSelect = { v -> onUpdateDraft { it.copy(disableLimitersAndDrc = v) } },
            )

            TweakId.HEADPHONE_HPF -> BooleanOptionPair(
                offLabel = offStockLabel,
                onLabel = onLabel,
                checked = draft.headphoneHpf4Hz,
                onSelect = { v -> onUpdateDraft { it.copy(headphoneHpf4Hz = v) } },
            )

            TweakId.DOLBY_ATMOS -> BooleanOptionPair(
                offLabel = offStockLabel,
                onLabel = onLabel,
                checked = draft.dolbyAtmosTuning,
                onSelect = { v -> onUpdateDraft { it.copy(dolbyAtmosTuning = v) } },
            )

            TweakId.VENDOR_FEATURES -> BooleanOptionPair(
                offLabel = offStockLabel,
                onLabel = onLabel,
                checked = draft.unlockVendorFeatures,
                onSelect = { v -> onUpdateDraft { it.copy(unlockVendorFeatures = v) } },
            )

            TweakId.HW_TINYMIX -> BooleanOptionPair(
                offLabel = offStockLabel,
                onLabel = onLabel,
                checked = draft.hardwareTinymixTweaks,
                onSelect = { v -> onUpdateDraft { it.copy(hardwareTinymixTweaks = v) } },
            )

            TweakId.BLUETOOTH -> BooleanOptionPair(
                offLabel = offStockLabel,
                onLabel = onLabel,
                checked = draft.bluetoothOptimization,
                onSelect = { v -> onUpdateDraft { it.copy(bluetoothOptimization = v) } },
            )

            TweakId.USB_MIC_FIX -> BooleanOptionPair(
                offLabel = offStockLabel,
                onLabel = onLabel,
                checked = draft.usbDacMicFix,
                onSelect = { v -> onUpdateDraft { it.copy(usbDacMicFix = v) } },
            )
        }
    }
}

@Composable
private fun BooleanOptionPair(
    offLabel: String,
    onLabel: String,
    checked: Boolean,
    cautionOn: Boolean = false,
    onSelect: (Boolean) -> Unit,
) {
    OptionSelectRow(
        label = offLabel,
        selected = !checked,
        onClick = { onSelect(false) },
    )
    GroupDivider()
    OptionSelectRow(
        label = onLabel,
        selected = checked,
        caution = cautionOn,
        onClick = { onSelect(true) },
    )
}

private data class TweakMeta(
    val title: String,
    val description: String,
    val needsReboot: Boolean,
    val showCaution: Boolean,
)

@Composable
private fun tweakMeta(
    id: TweakId,
    draft: TweakConfig,
    hw: DeviceHardwareProfile,
): TweakMeta = when (id) {
    TweakId.BIT_DEPTH -> TweakMeta(
        stringResource(R.string.tweak_bit_depth_title),
        stringResource(R.string.tweak_bit_depth_desc),
        needsReboot = true,
        showCaution = false,
    )
    TweakId.SAMPLE_RATE -> TweakMeta(
        stringResource(R.string.tweak_sample_rate_title),
        stringResource(R.string.tweak_sample_rate_desc),
        needsReboot = true,
        showCaution = false,
    )
    TweakId.DIRECT_PCM -> TweakMeta(
        stringResource(R.string.tweak_direct_pcm_title),
        stringResource(R.string.tweak_direct_pcm_desc),
        needsReboot = false,
        showCaution = false,
    )
    TweakId.BUILD_PROP -> TweakMeta(
        stringResource(R.string.tweak_build_prop_title),
        stringResource(R.string.tweak_build_prop_desc),
        needsReboot = true,
        showCaution = false,
    )
    TweakId.VOLUME_STEPS -> TweakMeta(
        stringResource(R.string.tweak_vol_steps_title),
        stringResource(R.string.tweak_vol_steps_desc),
        needsReboot = true,
        showCaution = false,
    )
    TweakId.MEDIA_GAIN -> TweakMeta(
        stringResource(R.string.tweak_vol_media_title),
        stringResource(R.string.tweak_vol_media_desc),
        needsReboot = false,
        showCaution = (draft.mediaVolumeGain.level ?: 0) > 96,
    )
    TweakId.MIC_GAIN -> TweakMeta(
        stringResource(R.string.tweak_vol_mic_title),
        stringResource(R.string.tweak_vol_mic_desc),
        needsReboot = false,
        showCaution = false,
    )
    TweakId.DISABLE_DRC -> TweakMeta(
        stringResource(R.string.tweak_disable_drc_title),
        stringResource(R.string.tweak_disable_drc_desc),
        needsReboot = false,
        showCaution = draft.disableLimitersAndDrc,
    )
    TweakId.HEADPHONE_HPF -> TweakMeta(
        stringResource(R.string.tweak_hpf_title),
        stringResource(R.string.tweak_hpf_desc),
        needsReboot = false,
        showCaution = false,
    )
    TweakId.EFFECTS_POLICY -> TweakMeta(
        stringResource(R.string.tweak_effects_title),
        stringResource(R.string.tweak_effects_desc),
        needsReboot = true,
        showCaution = false,
    )
    TweakId.DOLBY_ATMOS -> TweakMeta(
        stringResource(R.string.tweak_dolby_title),
        stringResource(R.string.tweak_dolby_desc),
        needsReboot = true,
        showCaution = false,
    )
    TweakId.VENDOR_FEATURES -> TweakMeta(
        stringResource(R.string.tweak_vendor_features_title),
        stringResource(R.string.tweak_vendor_features_desc),
        needsReboot = true,
        showCaution = false,
    )
    TweakId.HW_TINYMIX -> TweakMeta(
        stringResource(R.string.tweak_hw_tinymix_title),
        stringResource(R.string.tweak_hw_tinymix_desc) +
            (hw.matchedTinymixProfileId?.let { " (Profile: $it)" } ?: ""),
        needsReboot = false,
        showCaution = false,
    )
    TweakId.BLUETOOTH -> TweakMeta(
        stringResource(R.string.tweak_bluetooth_title),
        stringResource(R.string.tweak_bluetooth_desc),
        needsReboot = true,
        showCaution = false,
    )
    TweakId.USB_MIC_FIX -> TweakMeta(
        stringResource(R.string.tweak_usb_mic_title),
        stringResource(R.string.tweak_usb_mic_desc),
        needsReboot = false,
        showCaution = false,
    )
    TweakId.ACDB_MODE -> TweakMeta(
        stringResource(R.string.tweak_acdb_title),
        stringResource(R.string.tweak_acdb_desc),
        needsReboot = true,
        showCaution = draft.acdbMode == AcdbModeOption.ZERO_SPEAKER,
    )
}

@Composable
private fun buildTweakRowItems(
    draft: TweakConfig,
    applied: TweakConfig,
    hw: DeviceHardwareProfile,
): List<TweakRowItem> {
    val stock = stringResource(R.string.option_stock)
    val onStr = stringResource(R.string.tweaks_state_on)
    val offStr = stringResource(R.string.tweaks_state_off)
    val reasonRom = stringResource(R.string.tweaks_unavailable_reason_rom)
    val reasonFiles = stringResource(R.string.tweaks_unavailable_reason_no_files)
    val reasonEffects = stringResource(R.string.tweaks_unavailable_reason_effects_off)

    val dolbyAvailable = hw.inventory.hasDolbyFiles && draft.effectsPolicy != EffectsPolicyOption.DISABLE_ALL
    val dolbyReason = when {
        !hw.inventory.hasDolbyFiles -> reasonFiles
        draft.effectsPolicy == EffectsPolicyOption.DISABLE_ALL -> reasonEffects
        else -> null
    }
    val hasAcdb = hw.inventory.acdbFiles.isNotEmpty() || hw.supportsPrePatchedAcdb

    return listOf(
        // FORMAT
        TweakRowItem(
            id = TweakId.BIT_DEPTH,
            section = TweakSection.FORMAT,
            title = stringResource(R.string.tweak_bit_depth_title),
            currentValue = when (draft.bitDepth) {
                BitDepthOption.STOCK -> stock
                BitDepthOption.BIT_16 -> "16 bit"
                BitDepthOption.BIT_24 -> "24 bit"
                BitDepthOption.BIT_32 -> "32 bit"
                BitDepthOption.FLOAT -> "Float"
            },
            isStock = draft.bitDepth == BitDepthOption.STOCK,
            isModified = draft.bitDepth != applied.bitDepth,
            available = true,
        ),
        TweakRowItem(
            id = TweakId.SAMPLE_RATE,
            section = TweakSection.FORMAT,
            title = stringResource(R.string.tweak_sample_rate_title),
            currentValue = when (draft.sampleRate) {
                SampleRateOption.STOCK -> stock
                SampleRateOption.HZ_44100 -> "44.1 kHz"
                SampleRateOption.HZ_48000 -> "48 kHz"
                SampleRateOption.HZ_96000 -> "96 kHz"
                SampleRateOption.HZ_192000 -> "192 kHz"
                SampleRateOption.HZ_384000 -> "384 kHz"
            },
            isStock = draft.sampleRate == SampleRateOption.STOCK,
            isModified = draft.sampleRate != applied.sampleRate,
            available = true,
        ),
        TweakRowItem(
            id = TweakId.DIRECT_PCM,
            section = TweakSection.FORMAT,
            title = stringResource(R.string.tweak_direct_pcm_title),
            currentValue = if (draft.directPcmRouting) onStr else offStr,
            isStock = !draft.directPcmRouting,
            isModified = draft.directPcmRouting != applied.directPcmRouting,
            available = hw.inventory.hasDirectPcmPolicies,
            unavailableReason = if (!hw.inventory.hasDirectPcmPolicies) reasonFiles else null,
        ),
        TweakRowItem(
            id = TweakId.BUILD_PROP,
            section = TweakSection.FORMAT,
            title = stringResource(R.string.tweak_build_prop_title),
            currentValue = if (draft.buildPropEngineTweaks) onStr else offStr,
            isStock = !draft.buildPropEngineTweaks,
            isModified = draft.buildPropEngineTweaks != applied.buildPropEngineTweaks,
            available = true,
        ),

        // VOLUME
        TweakRowItem(
            id = TweakId.VOLUME_STEPS,
            section = TweakSection.VOLUME,
            title = stringResource(R.string.tweak_vol_steps_title),
            currentValue = draft.volumeSteps.steps?.toString() ?: stock,
            isStock = draft.volumeSteps == VolumeStepsOption.STOCK,
            isModified = draft.volumeSteps != applied.volumeSteps,
            available = !hw.isVolumeStepsProtected,
            unavailableReason = if (hw.isVolumeStepsProtected) reasonRom else null,
        ),
        TweakRowItem(
            id = TweakId.MEDIA_GAIN,
            section = TweakSection.VOLUME,
            title = stringResource(R.string.tweak_vol_media_title),
            currentValue = draft.mediaVolumeGain.level?.toString() ?: stock,
            isStock = draft.mediaVolumeGain == MixerGainOption.STOCK,
            isModified = draft.mediaVolumeGain != applied.mediaVolumeGain,
            available = true,
        ),
        TweakRowItem(
            id = TweakId.MIC_GAIN,
            section = TweakSection.VOLUME,
            title = stringResource(R.string.tweak_vol_mic_title),
            currentValue = draft.micSensitivityGain.level?.toString() ?: stock,
            isStock = draft.micSensitivityGain == MixerGainOption.STOCK,
            isModified = draft.micSensitivityGain != applied.micSensitivityGain,
            available = true,
        ),
        TweakRowItem(
            id = TweakId.DISABLE_DRC,
            section = TweakSection.VOLUME,
            title = stringResource(R.string.tweak_disable_drc_title),
            currentValue = if (draft.disableLimitersAndDrc) onStr else offStr,
            isStock = !draft.disableLimitersAndDrc,
            isModified = draft.disableLimitersAndDrc != applied.disableLimitersAndDrc,
            available = true,
        ),
        TweakRowItem(
            id = TweakId.HEADPHONE_HPF,
            section = TweakSection.VOLUME,
            title = stringResource(R.string.tweak_hpf_title),
            currentValue = if (draft.headphoneHpf4Hz) onStr else offStr,
            isStock = !draft.headphoneHpf4Hz,
            isModified = draft.headphoneHpf4Hz != applied.headphoneHpf4Hz,
            available = true,
        ),

        // EFFECTS
        TweakRowItem(
            id = TweakId.EFFECTS_POLICY,
            section = TweakSection.EFFECTS,
            title = stringResource(R.string.tweak_effects_title),
            currentValue = when (draft.effectsPolicy) {
                EffectsPolicyOption.STOCK -> stringResource(R.string.effects_keep)
                EffectsPolicyOption.PARTIAL -> stringResource(R.string.effects_part)
                EffectsPolicyOption.DISABLE_ALL -> stringResource(R.string.effects_full)
            },
            isStock = draft.effectsPolicy == EffectsPolicyOption.STOCK,
            isModified = draft.effectsPolicy != applied.effectsPolicy,
            available = true,
        ),
        TweakRowItem(
            id = TweakId.DOLBY_ATMOS,
            section = TweakSection.EFFECTS,
            title = stringResource(R.string.tweak_dolby_title),
            currentValue = if (draft.dolbyAtmosTuning && dolbyAvailable) onStr else offStr,
            isStock = !(draft.dolbyAtmosTuning && dolbyAvailable),
            isModified = draft.dolbyAtmosTuning != applied.dolbyAtmosTuning,
            available = dolbyAvailable,
            unavailableReason = dolbyReason,
        ),
        TweakRowItem(
            id = TweakId.VENDOR_FEATURES,
            section = TweakSection.EFFECTS,
            title = stringResource(R.string.tweak_vendor_features_title),
            currentValue = if (draft.unlockVendorFeatures) onStr else offStr,
            isStock = !draft.unlockVendorFeatures,
            isModified = draft.unlockVendorFeatures != applied.unlockVendorFeatures,
            available = hw.inventory.hasVendorFeatures,
            unavailableReason = if (!hw.inventory.hasVendorFeatures) reasonFiles else null,
        ),

        // HARDWARE
        TweakRowItem(
            id = TweakId.HW_TINYMIX,
            section = TweakSection.HARDWARE,
            title = stringResource(R.string.tweak_hw_tinymix_title),
            currentValue = if (draft.hardwareTinymixTweaks) onStr else offStr,
            isStock = !draft.hardwareTinymixTweaks,
            isModified = draft.hardwareTinymixTweaks != applied.hardwareTinymixTweaks,
            available = true,
        ),
        TweakRowItem(
            id = TweakId.BLUETOOTH,
            section = TweakSection.HARDWARE,
            title = stringResource(R.string.tweak_bluetooth_title),
            currentValue = if (draft.bluetoothOptimization) onStr else offStr,
            isStock = !draft.bluetoothOptimization,
            isModified = draft.bluetoothOptimization != applied.bluetoothOptimization,
            available = true,
        ),
        TweakRowItem(
            id = TweakId.USB_MIC_FIX,
            section = TweakSection.HARDWARE,
            title = stringResource(R.string.tweak_usb_mic_title),
            currentValue = if (draft.usbDacMicFix) onStr else offStr,
            isStock = !draft.usbDacMicFix,
            isModified = draft.usbDacMicFix != applied.usbDacMicFix,
            available = hw.inventory.audioPolicies.isNotEmpty(),
            unavailableReason = if (hw.inventory.audioPolicies.isEmpty()) reasonFiles else null,
        ),
        TweakRowItem(
            id = TweakId.ACDB_MODE,
            section = TweakSection.HARDWARE,
            title = stringResource(R.string.tweak_acdb_title),
            currentValue = when (draft.acdbMode) {
                AcdbModeOption.STOCK -> stringResource(R.string.acdb_stock)
                AcdbModeOption.ZERO_BASIC -> "Basic"
                AcdbModeOption.ZERO_GENERAL -> "General"
                AcdbModeOption.ZERO_SPEAKER -> "Speaker"
                AcdbModeOption.PREPATCHED_GITHUB -> "GitHub"
            },
            isStock = draft.acdbMode == AcdbModeOption.STOCK,
            isModified = draft.acdbMode != applied.acdbMode,
            available = hasAcdb,
            unavailableReason = if (!hasAcdb) reasonFiles else null,
        ),
    )
}

private fun TweakConfig.isStockFor(id: TweakId): Boolean = when (id) {
    TweakId.BIT_DEPTH -> bitDepth == BitDepthOption.STOCK
    TweakId.SAMPLE_RATE -> sampleRate == SampleRateOption.STOCK
    TweakId.DIRECT_PCM -> !directPcmRouting
    TweakId.BUILD_PROP -> !buildPropEngineTweaks
    TweakId.VOLUME_STEPS -> volumeSteps == VolumeStepsOption.STOCK
    TweakId.MEDIA_GAIN -> mediaVolumeGain == MixerGainOption.STOCK
    TweakId.MIC_GAIN -> micSensitivityGain == MixerGainOption.STOCK
    TweakId.DISABLE_DRC -> !disableLimitersAndDrc
    TweakId.HEADPHONE_HPF -> !headphoneHpf4Hz
    TweakId.EFFECTS_POLICY -> effectsPolicy == EffectsPolicyOption.STOCK
    TweakId.DOLBY_ATMOS -> !dolbyAtmosTuning
    TweakId.VENDOR_FEATURES -> !unlockVendorFeatures
    TweakId.HW_TINYMIX -> !hardwareTinymixTweaks
    TweakId.BLUETOOTH -> !bluetoothOptimization
    TweakId.USB_MIC_FIX -> !usbDacMicFix
    TweakId.ACDB_MODE -> acdbMode == AcdbModeOption.STOCK
}

private fun TweakConfig.withStockValueFor(id: TweakId): TweakConfig = when (id) {
    TweakId.BIT_DEPTH -> copy(bitDepth = BitDepthOption.STOCK)
    TweakId.SAMPLE_RATE -> copy(sampleRate = SampleRateOption.STOCK)
    TweakId.DIRECT_PCM -> copy(directPcmRouting = false)
    TweakId.BUILD_PROP -> copy(buildPropEngineTweaks = false)
    TweakId.VOLUME_STEPS -> copy(volumeSteps = VolumeStepsOption.STOCK)
    TweakId.MEDIA_GAIN -> copy(mediaVolumeGain = MixerGainOption.STOCK)
    TweakId.MIC_GAIN -> copy(micSensitivityGain = MixerGainOption.STOCK)
    TweakId.DISABLE_DRC -> copy(disableLimitersAndDrc = false)
    TweakId.HEADPHONE_HPF -> copy(headphoneHpf4Hz = false)
    TweakId.EFFECTS_POLICY -> copy(effectsPolicy = EffectsPolicyOption.STOCK)
    TweakId.DOLBY_ATMOS -> copy(dolbyAtmosTuning = false)
    TweakId.VENDOR_FEATURES -> copy(unlockVendorFeatures = false)
    TweakId.HW_TINYMIX -> copy(hardwareTinymixTweaks = false)
    TweakId.BLUETOOTH -> copy(bluetoothOptimization = false)
    TweakId.USB_MIC_FIX -> copy(usbDacMicFix = false)
    TweakId.ACDB_MODE -> copy(acdbMode = AcdbModeOption.STOCK)
}

private fun TweakConfig.withValueFrom(id: TweakId, source: TweakConfig): TweakConfig = when (id) {
    TweakId.BIT_DEPTH -> copy(bitDepth = source.bitDepth)
    TweakId.SAMPLE_RATE -> copy(sampleRate = source.sampleRate)
    TweakId.DIRECT_PCM -> copy(directPcmRouting = source.directPcmRouting)
    TweakId.BUILD_PROP -> copy(buildPropEngineTweaks = source.buildPropEngineTweaks)
    TweakId.VOLUME_STEPS -> copy(volumeSteps = source.volumeSteps)
    TweakId.MEDIA_GAIN -> copy(mediaVolumeGain = source.mediaVolumeGain)
    TweakId.MIC_GAIN -> copy(micSensitivityGain = source.micSensitivityGain)
    TweakId.DISABLE_DRC -> copy(disableLimitersAndDrc = source.disableLimitersAndDrc)
    TweakId.HEADPHONE_HPF -> copy(headphoneHpf4Hz = source.headphoneHpf4Hz)
    TweakId.EFFECTS_POLICY -> copy(effectsPolicy = source.effectsPolicy)
    TweakId.DOLBY_ATMOS -> copy(dolbyAtmosTuning = source.dolbyAtmosTuning)
    TweakId.VENDOR_FEATURES -> copy(unlockVendorFeatures = source.unlockVendorFeatures)
    TweakId.HW_TINYMIX -> copy(hardwareTinymixTweaks = source.hardwareTinymixTweaks)
    TweakId.BLUETOOTH -> copy(bluetoothOptimization = source.bluetoothOptimization)
    TweakId.USB_MIC_FIX -> copy(usbDacMicFix = source.usbDacMicFix)
    TweakId.ACDB_MODE -> copy(acdbMode = source.acdbMode)
}
