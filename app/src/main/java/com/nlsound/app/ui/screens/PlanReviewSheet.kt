package com.nlsound.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.core.engine.PatchPlan
import com.nlsound.app.core.rollback.AlsaChangeRecord
import com.nlsound.app.core.rollback.FileChangeRecord
import com.nlsound.app.core.rollback.PackageChangeRecord
import com.nlsound.app.core.rollback.PropChangeRecord
import com.nlsound.app.core.rollback.SysfsChangeRecord
import com.nlsound.app.ui.components.AlertStrip
import com.nlsound.app.ui.components.AnimatedChevron
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.GroupDivider
import com.nlsound.app.ui.components.GroupedSection
import com.nlsound.app.ui.components.MotionSpecs
import com.nlsound.app.ui.components.ReadableDiffView
import com.nlsound.app.ui.components.SlidingSegmentedControl
import com.nlsound.app.ui.components.StatusBadge
import com.nlsound.app.ui.components.StatusTone
import com.nlsound.app.ui.components.countDiffStats
import com.nlsound.app.ui.components.splitFilePath
import com.nlsound.app.ui.theme.LocalStatusPalette
import com.nlsound.app.ui.theme.MonoTextStyle
import com.nlsound.app.ui.theme.MonoValueStyle

@Composable
fun DiffInspectorScreen(
    plan: PatchPlan,
    isApplying: Boolean,
    isDemoMode: Boolean,
    onDismiss: () -> Unit,
    onConfirmApply: (hotRestartAudio: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var hotRestart by remember(plan) { mutableStateOf(!plan.requiresReboot && plan.fileChanges.isNotEmpty()) }
    var softWrap by rememberSaveable { mutableStateOf(true) }

    val initialTab = remember(plan) {
        when {
            plan.fileChanges.isNotEmpty() -> 0
            plan.propChanges.isNotEmpty() -> 1
            plan.alsaChanges.isNotEmpty() || plan.sysfsChanges.isNotEmpty() -> 2
            plan.packageChanges.isNotEmpty() -> 3
            else -> 0
        }
    }
    var selectedTab by remember(plan) { mutableIntStateOf(initialTab) }

    var expandedPaths by remember(plan) {
        mutableStateOf(
            plan.fileChanges.firstOrNull()?.originalPath?.let { setOf(it) } ?: emptySet(),
        )
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { if (!isApplying) onDismiss() }, enabled = !isApplying) {
                    Icon(
                        imageVector = AppIcons.ArrowBack,
                        contentDescription = stringResource(R.string.close),
                        tint = MaterialTheme.colorScheme.onBackground,
                    )
                }
                Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                    Text(
                        text = stringResource(R.string.diff_inspector_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(
                            R.string.tweaks_live_bar_summary,
                            plan.fileChanges.size,
                            plan.propChanges.size,
                            plan.alsaChanges.size + plan.sysfsChanges.size,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = { softWrap = !softWrap }) {
                    Icon(
                        imageVector = AppIcons.WrapText,
                        contentDescription = stringResource(
                            if (softWrap) R.string.diff_wrap_lines else R.string.diff_scroll_lines,
                        ),
                        tint = if (softWrap) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }

            // Segmented Category Bar
            DiffCategoryTabs(
                selectedTab = selectedTab,
                filesCount = plan.fileChanges.size,
                propsCount = plan.propChanges.size,
                alsaCount = plan.alsaChanges.size + plan.sysfsChanges.size,
                pkgsCount = plan.packageChanges.size,
                onSelect = { selectedTab = it },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )

            // Main scrollable diff content with directional spring tab switching
            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = { MotionSpecs.directionalTabTransition(forward = targetState > initialState) },
                label = "diffInspectorTabContent",
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) { tab ->
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (plan.requiresReboot) {
                        item(key = "reboot_notice") {
                            AlertStrip(
                                title = stringResource(R.string.reboot_required_title),
                                body = stringResource(R.string.reboot_required_body),
                                tone = StatusTone.WARN,
                            )
                        }
                    }

                    if (plan.warnings.isNotEmpty()) {
                        item(key = "xml_warnings") {
                            AlertStrip(
                                title = stringResource(R.string.plan_xml_warning),
                                body = plan.warnings.joinToString("\n"),
                                tone = StatusTone.ERROR,
                            )
                        }
                    }

                    if (plan.isEmpty) {
                        item(key = "empty_plan") {
                            GroupedSection {
                                Text(
                                    text = stringResource(R.string.plan_no_changes),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(16.dp),
                                )
                            }
                        }
                    } else {
                        when (tab) {
                            0 -> {
                                if (plan.fileChanges.isEmpty()) {
                                    item { EmptyTabMessage() }
                                } else {
                                    items(plan.fileChanges, key = { it.originalPath }) { fc ->
                                        val isExpanded = fc.originalPath in expandedPaths
                                        FileDiffCard(
                                            fc = fc,
                                            expanded = isExpanded,
                                            softWrap = softWrap,
                                            onToggle = {
                                                expandedPaths = if (isExpanded) {
                                                    expandedPaths - fc.originalPath
                                                } else {
                                                    expandedPaths + fc.originalPath
                                                }
                                            },
                                        )
                                    }
                                }
                            }

                            1 -> {
                                if (plan.propChanges.isEmpty()) {
                                    item { EmptyTabMessage() }
                                } else {
                                    item {
                                        PropChangesList(plan.propChanges)
                                    }
                                }
                            }

                            2 -> {
                                if (plan.alsaChanges.isEmpty() && plan.sysfsChanges.isEmpty()) {
                                    item { EmptyTabMessage() }
                                } else {
                                    item {
                                        AlsaSysfsChangesList(plan.alsaChanges, plan.sysfsChanges)
                                    }
                                }
                            }

                            3 -> {
                                if (plan.packageChanges.isEmpty()) {
                                    item { EmptyTabMessage() }
                                } else {
                                    item {
                                        PackageChangesList(plan.packageChanges)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Pinned bottom Apply Bar
            HorizontalDivider(thickness = 0.65.dp, color = MaterialTheme.colorScheme.outlineVariant)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                if (plan.fileChanges.isNotEmpty() && !isDemoMode) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = !isApplying) { hotRestart = !hotRestart }
                            .padding(vertical = 4.dp),
                    ) {
                        Checkbox(
                            checked = hotRestart,
                            enabled = !isApplying,
                            onCheckedChange = { hotRestart = it },
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.plan_hot_restart_option),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                }

                Button(
                    onClick = { onConfirmApply(hotRestart) },
                    enabled = !isApplying && !isDemoMode && !plan.isEmpty,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                ) {
                    if (isApplying) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(R.string.plan_applying), style = MaterialTheme.typography.labelLarge)
                    } else if (isDemoMode) {
                        Text(
                            stringResource(R.string.diff_demo_apply_disabled),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    } else {
                        Text(stringResource(R.string.plan_apply_now), style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

@Composable
internal fun DiffCategoryTabs(
    selectedTab: Int,
    filesCount: Int,
    propsCount: Int,
    alsaCount: Int,
    pkgsCount: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val entries = listOf(
        stringResource(R.string.history_tab_files) to filesCount,
        stringResource(R.string.history_tab_props) to propsCount,
        stringResource(R.string.history_tab_alsa) to alsaCount,
        stringResource(R.string.history_tab_packages) to pkgsCount,
    )
    val labels = entries.map { (label, count) -> if (count > 0) "$label ($count)" else label }
    val muted = entries.mapIndexedNotNull { idx, (_, count) -> if (count == 0) idx else null }.toSet()

    SlidingSegmentedControl(
        items = labels,
        selectedIndex = selectedTab,
        onSelect = onSelect,
        mutedIndices = muted,
        modifier = modifier,
    )
}

@Composable
internal fun FileDiffCard(
    fc: FileChangeRecord,
    expanded: Boolean,
    softWrap: Boolean,
    onToggle: () -> Unit,
    showShaFooter: Boolean = false,
) {
    val palette = LocalStatusPalette.current
    val (fileName, dirPath) = remember(fc.originalPath) { splitFilePath(fc.originalPath) }
    val (added, removed) = remember(fc.unifiedDiff) { countDiffStats(fc.unifiedDiff) }

    val (actionLabel, actionTone) = when (fc.action) {
        "REMOVED_OVERLAY" -> stringResource(R.string.diff_badge_removed) to StatusTone.WARN
        "ZEROED_ACDB", "PREPATCHED_ACDB", "BINARY_TFA" -> stringResource(R.string.diff_badge_binary) to StatusTone.ACCENT
        else -> stringResource(R.string.diff_badge_patched) to StatusTone.OK
    }

    GroupedSection(modifier = Modifier.animateContentSize(MotionSpecs.standardSpring())) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                    Text(
                        text = fileName,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (dirPath.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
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
                        Text(
                            text = "+$added",
                            style = MonoValueStyle,
                            color = palette.diffAddText,
                        )
                    }
                    if (removed > 0) {
                        Text(
                            text = "−$removed",
                            style = MonoValueStyle,
                            color = palette.diffDelText,
                        )
                    }
                    StatusBadge(actionLabel, actionTone)
                    AnimatedChevron(expanded = expanded)
                }
            }

            if (showShaFooter && fc.stockSha256.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "SHA256 ${fc.stockSha256.take(8)} → ${fc.newSha256.take(8)}",
                    style = MonoTextStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            AnimatedVisibility(
                visible = expanded && fc.unifiedDiff.isNotBlank(),
                enter = MotionSpecs.expandEnter,
                exit = MotionSpecs.expandExit,
            ) {
                Column {
                    Spacer(Modifier.height(10.dp))
                    ReadableDiffView(
                        diffText = fc.unifiedDiff,
                        softWrap = softWrap,
                    )
                }
            }
        }
    }
}

@Composable
internal fun PropChangesList(props: List<PropChangeRecord>) {
    val palette = LocalStatusPalette.current
    val unset = stringResource(R.string.history_unset)

    GroupedSection {
        props.forEachIndexed { idx, pc ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = pc.key,
                        style = MonoValueStyle,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                    )
                    if (pc.requiresReboot) {
                        StatusBadge(stringResource(R.string.tag_reboot), StatusTone.WARN)
                    }
                }
                Spacer(Modifier.height(4.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = pc.beforeValue ?: unset,
                        style = MonoTextStyle,
                        color = palette.diffDelText,
                    )
                    Text(
                        text = "→",
                        style = MonoTextStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = pc.afterValue ?: unset,
                        style = MonoTextStyle.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.diffAddText,
                    )
                }
            }
            if (idx < props.lastIndex) GroupDivider(insetStart = 14.dp, insetEnd = 14.dp)
        }
    }
}

@Composable
internal fun AlsaSysfsChangesList(
    alsa: List<AlsaChangeRecord>,
    sysfs: List<SysfsChangeRecord>,
) {
    val palette = LocalStatusPalette.current
    val totalEntries = alsa.size + sysfs.size
    var currentIdx = 0

    GroupedSection {
        alsa.forEach { ac ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = ac.control,
                        style = MonoValueStyle,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                    )
                    StatusBadge("ALSA", StatusTone.NEUTRAL)
                }
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(ac.beforeValue ?: "—", style = MonoTextStyle, color = palette.diffDelText)
                    Text("→", style = MonoTextStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        ac.afterValue ?: "(stock)",
                        style = MonoTextStyle.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.diffAddText,
                    )
                }
            }
            currentIdx++
            if (currentIdx < totalEntries) GroupDivider(insetStart = 14.dp, insetEnd = 14.dp)
        }

        sysfs.forEach { sc ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = sc.path,
                        style = MonoTextStyle,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                    )
                    StatusBadge("sysfs", StatusTone.NEUTRAL)
                }
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(sc.beforeValue ?: "—", style = MonoTextStyle, color = palette.diffDelText)
                    Text("→", style = MonoTextStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        sc.afterValue ?: "(stock)",
                        style = MonoTextStyle.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.diffAddText,
                    )
                }
            }
            currentIdx++
            if (currentIdx < totalEntries) GroupDivider(insetStart = 14.dp, insetEnd = 14.dp)
        }
    }
}

@Composable
internal fun PackageChangesList(packages: List<PackageChangeRecord>) {
    GroupedSection {
        packages.forEachIndexed { idx, pk ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = pk.packageName,
                    style = MonoValueStyle,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                )
                StatusBadge(
                    text = if (pk.disabledAfter) "pm disable" else "pm enable",
                    tone = if (pk.disabledAfter) StatusTone.WARN else StatusTone.OK,
                )
            }
            if (idx < packages.lastIndex) GroupDivider(insetStart = 14.dp, insetEnd = 14.dp)
        }
    }
}

@Composable
internal fun EmptyTabMessage() {
    GroupedSection {
        Text(
            text = stringResource(R.string.diff_tab_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp),
        )
    }
}
