package com.nlsound.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import androidx.compose.foundation.interaction.MutableInteractionSource
import com.nlsound.app.ui.components.expressive.ExpressiveExpandChevron
import com.nlsound.app.ui.components.expressive.ExpressiveExpandable
import com.nlsound.app.ui.components.expressive.ExpressivePressScale
import com.nlsound.app.ui.components.expressive.expressivePressScale
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.components.rememberSystemAnimationsEnabled
import com.nlsound.app.ui.components.ReadableDiffView
import com.nlsound.app.ui.components.StatusPill
import com.nlsound.app.ui.components.expressive.AdaptiveTokenFlowLayout
import com.nlsound.app.ui.components.expressive.InfoTokenChip
import com.nlsound.app.ui.theme.tabularMono
import com.nlsound.core.audio.FileChangeRecord
import com.nlsound.core.audio.PatchPlan
import com.nlsound.core.audio.PropChangeRecord
import com.nlsound.core.audio.PropResolutionStatus
import com.nlsound.core.audio.PropTweakGroup
import com.nlsound.core.audio.PropValueOrigin
import com.nlsound.core.audio.SystemPropCatalog

/**
 * Shared review/inspection cards for [PatchPlan] changes. Plan review and the tweak
 * inspector render the same data; keeping one composable here prevents their wording,
 * ordering and formatting from drifting apart.
 */
internal data class FileChangeGroup(
    val representative: FileChangeRecord,
    val files: List<FileChangeRecord>,
) {
    val groupKey: String
        get() = "${representative.action}|${representative.stockSha256}|${representative.newSha256}|${representative.originalPath}"
}

internal fun groupIdenticalFileChanges(changes: List<FileChangeRecord>): List<FileChangeGroup> {
    val buckets = LinkedHashMap<String, MutableList<FileChangeRecord>>()
    for (fc in changes) {
        val key = if (fc.stockSha256.isNotBlank() && fc.newSha256.isNotBlank()) {
            "${fc.action}|${fc.stockSha256}|${fc.newSha256}"
        } else {
            "unique|${fc.originalPath}"
        }
        buckets.getOrPut(key) { mutableListOf() }.add(fc)
    }
    return buckets.values.map { FileChangeGroup(it.first(), it) }
}

@Composable
internal fun formatPlanSummary(plan: PatchPlan): String {
    val runtimeCount = plan.alsaChanges.size + plan.sysfsChanges.size
    val filesCount = plan.fileChanges.size
    val propsCount = plan.propChanges.size
    val parts = buildList {
        if (filesCount > 0 || (propsCount == 0 && runtimeCount == 0)) {
            add(stringResource(R.string.plan_summary_files, filesCount))
        }
        if (propsCount > 0 || (filesCount == 0 && runtimeCount == 0)) {
            add(stringResource(R.string.plan_summary_props, propsCount))
        }
        if (runtimeCount > 0) {
            add(stringResource(R.string.plan_summary_alsa, runtimeCount))
        }
    }
    return parts.joinToString(" · ")
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PlanFileChangeGroupCard(
    group: FileChangeGroup,
    expanded: Boolean,
    containerColor: Color,
    showTapHint: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val change = group.representative
    val isBatch = group.files.size > 1
    val haptics = rememberAppHaptics()
    val animationsEnabled = rememberSystemAnimationsEnabled()
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        onClick = {
            haptics.click()
            onClick()
        },
        interactionSource = interactionSource,
        shape = MaterialTheme.shapes.large,
        color = containerColor,
        modifier = modifier
            .fillMaxWidth()
            .expressivePressScale(interactionSource, pressedScale = ExpressivePressScale.CARD),
    ) {
        Column(
            modifier = Modifier
                .padding(12.dp)
                .animateContentSize(
                    animationSpec = if (animationsEnabled) {
                        MaterialTheme.motionScheme.defaultSpatialSpec()
                    } else {
                        snap()
                    },
                ),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = change.originalPath,
                    style = MaterialTheme.typography.bodySmall.tabularMono(),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = if (expanded) 3 else 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (isBatch) {
                    Spacer(Modifier.width(6.dp))
                    StatusPill(
                        text = stringResource(R.string.plan_file_batch_count, group.files.size),
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        mono = true,
                    )
                }
                Spacer(Modifier.width(8.dp))
                StatusPill(
                    text = change.action,
                    color = MaterialTheme.colorScheme.primary,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    mono = true,
                )
            }
            ExpressiveExpandable(visible = isBatch && !expanded) {
                Text(
                    text = stringResource(R.string.plan_file_batch_more, group.files.size - 1),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            ExpressiveExpandable(visible = expanded) {
                if (isBatch) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        group.files.forEach { f ->
                            Text(
                                text = f.originalPath,
                                style = MaterialTheme.typography.labelSmall.tabularMono(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                if (change.unifiedDiff.isNotBlank()) {
                    ReadableDiffView(unifiedDiff = change.unifiedDiff, maxLines = 45)
                }
            }
            ExpressiveExpandable(visible = !expanded && showTapHint && change.unifiedDiff.isNotBlank()) {
                Text(
                    text = stringResource(R.string.tweak_inspect_tap_diff_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
internal fun PlanPropChangesCard(
    plan: PatchPlan,
    containerColor: Color,
    showInactiveProps: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val inactiveDecisions = if (showInactiveProps) {
        plan.targetState.propDecisions.filter {
            it.status == PropResolutionStatus.SKIP_DEAD_PLACEBO
        }
    } else {
        emptyList()
    }
    if (plan.propChanges.isEmpty() && inactiveDecisions.isEmpty()) return

    val grouped = remember(plan.propChanges) {
        plan.propChanges.groupBy { it.group ?: SystemPropCatalog.groupForKey(it.key) }
    }
    val showGroupHeaders = grouped.size >= 2
    val defaultGroupExpanded = plan.propChanges.size <= 6
    val expandedGroups = remember(plan.propChanges) {
        mutableStateMapOf<PropTweakGroup?, Boolean>().apply {
            grouped.keys.forEach { key -> put(key, defaultGroupExpanded) }
        }
    }
    var propsExpanded by remember(plan.propChanges) {
        mutableStateOf(showGroupHeaders || plan.propChanges.size <= 5)
    }
    val haptics = rememberAppHaptics()
    var showInactive by remember(plan) { mutableStateOf(false) }

    Surface(
        shape = MaterialTheme.shapes.large,
        color = containerColor,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (plan.propChanges.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            haptics.click()
                            propsExpanded = !propsExpanded
                        }
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.plan_section_props, plan.propChanges.size),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    ExpressiveExpandChevron(
                        expanded = propsExpanded,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        size = 20.dp,
                    )
                }
            } else {
                Text(
                    text = stringResource(R.string.plan_section_props, 0),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
            }

            ExpressiveExpandable(visible = propsExpanded && plan.propChanges.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    grouped.entries.forEachIndexed { groupIdx, (group, items) ->
                        if (groupIdx > 0 && showGroupHeaders) {
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 2.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                            )
                        }
                        if (showGroupHeaders) {
                            val isOpen = expandedGroups[group] == true
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        haptics.click()
                                        expandedGroups[group] = !isOpen
                                    }
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = propGroupTitle(group),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                ) {
                                    Text(
                                        text = items.size.toString(),
                                        style = MaterialTheme.typography.labelSmall.tabularMono(),
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp),
                                    )
                                }
                                ExpressiveExpandChevron(
                                    expanded = isOpen,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    size = 20.dp,
                                )
                            }
                            ExpressiveExpandable(visible = isOpen) {
                                Column(modifier = Modifier.padding(start = 4.dp, bottom = 2.dp)) {
                                    items.forEachIndexed { idx, p ->
                                        if (idx > 0) {
                                            HorizontalDivider(
                                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f),
                                            )
                                        }
                                        PlanPropRow(p)
                                    }
                                }
                            }
                        } else {
                            items.forEachIndexed { idx, p ->
                                if (idx > 0) {
                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f),
                                    )
                                }
                                PlanPropRow(p)
                            }
                        }
                    }
                }
            }

            if (inactiveDecisions.isNotEmpty()) {
                if (plan.propChanges.isNotEmpty()) {
                    HorizontalDivider(
                        modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            haptics.click()
                            showInactive = !showInactive
                        }
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.plan_props_skipped_inactive, inactiveDecisions.size),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    ExpressiveExpandChevron(
                        expanded = showInactive,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        size = 20.dp,
                    )
                }
                ExpressiveExpandable(visible = showInactive) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        inactiveDecisions.forEach { d ->
                            Text(
                                text = d.key,
                                style = MaterialTheme.typography.labelSmall.tabularMono(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlanPropRow(p: PropChangeRecord) {
    val beforeText = p.beforeValue ?: "∅"
    val afterText = p.afterValue ?: "∅"
    val stackValues = (beforeText.length + afterText.length) > 26

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(
            text = p.key,
            style = MaterialTheme.typography.bodySmall.tabularMono(),
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
            ) {
                if (stackValues) {
                    Column(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        Text(
                            text = beforeText,
                            style = MaterialTheme.typography.labelSmall.tabularMono(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "→ $afterText",
                            style = MaterialTheme.typography.labelSmall.tabularMono(),
                            fontWeight = FontWeight.SemiBold,
                            color = if (p.afterValue == null) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = beforeText,
                            style = MaterialTheme.typography.labelSmall.tabularMono(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "→",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                        )
                        Text(
                            text = afterText,
                            style = MaterialTheme.typography.labelSmall.tabularMono(),
                            fontWeight = FontWeight.SemiBold,
                            color = if (p.afterValue == null) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                        )
                    }
                }
            }
            val meta = buildList<Pair<String, Boolean>> {
                if (p.verifiedBinaries.isNotEmpty()) {
                    val first = p.verifiedBinaries.first()
                    val extra = p.verifiedBinaries.size - 1
                    add((if (extra > 0) "$first +$extra" else first) to true)
                }
                if (p.beforeIsDefault) {
                    add(stringResource(R.string.plan_prop_origin_default) to false)
                }
                if (p.valueOrigin == PropValueOrigin.EXTERNAL_MODULE && p.originDetail.isNotBlank()) {
                    add(stringResource(R.string.plan_prop_module_override, p.originDetail) to false)
                }
            }
            if (meta.isNotEmpty()) {
                AdaptiveTokenFlowLayout(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalSpacing = 5.dp,
                    verticalSpacing = 4.dp,
                ) {
                    meta.forEach { (text, isMono) ->
                        InfoTokenChip(
                            value = text,
                            mono = isMono,
                            compact = true,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun propGroupTitle(group: PropTweakGroup?): String = when (group) {
    PropTweakGroup.VOLUME_STEPS -> stringResource(R.string.prop_group_volume_steps)
    PropTweakGroup.BIT_DEPTH -> stringResource(R.string.diag_bt_bits)
    PropTweakGroup.LIMITERS_DRC -> stringResource(R.string.prop_group_limiters_drc)
    PropTweakGroup.SAFE_VOLUME_AAC_DRC -> stringResource(R.string.prop_group_safe_vol_aac)
    PropTweakGroup.RESAMPLER_ENGINE -> stringResource(R.string.prop_group_resampler)
    PropTweakGroup.AAUDIO_MMAP -> stringResource(R.string.prop_group_aaudio)
    PropTweakGroup.HIFI_DIRECT_PATH -> stringResource(R.string.prop_group_hifi_path)
    PropTweakGroup.BLUETOOTH -> stringResource(R.string.prop_group_bluetooth)
    PropTweakGroup.SPATIALIZER -> stringResource(R.string.prop_group_spatializer)
    PropTweakGroup.OEM_DSP_BYPASS -> stringResource(R.string.prop_group_oem_dsp)
    PropTweakGroup.DISABLE_ALL_EFFECTS -> stringResource(R.string.prop_group_disable_all)
    PropTweakGroup.CUSTOM_OVERRIDES -> stringResource(R.string.prop_group_custom_overrides)
    null -> stringResource(R.string.plan_section_props, 0).substringBefore(" (")
}

@Composable
internal fun PlanRuntimeChangesCard(
    plan: PatchPlan,
    containerColor: Color,
    modifier: Modifier = Modifier,
) {
    if (plan.alsaChanges.isEmpty() && plan.sysfsChanges.isEmpty()) return
    PlanChangeSummaryCard(
        title = stringResource(
            R.string.plan_section_runtime,
            plan.alsaChanges.size + plan.sysfsChanges.size,
        ),
        containerColor = containerColor,
        modifier = modifier,
    ) {
        plan.alsaChanges.forEach { a ->
            PlanChangeLine("ALSA ${a.control}: ${a.beforeValue ?: "∅"} → ${a.afterValue ?: "∅"}")
        }
        plan.sysfsChanges.forEach { s ->
            PlanChangeLine(
                "sysfs ${s.path.substringAfterLast('/')}: ${s.beforeValue ?: "∅"} → ${s.afterValue ?: "∅"}",
            )
        }
    }
}

@Composable
internal fun PlanPackageChangesCard(
    plan: PatchPlan,
    containerColor: Color,
    modifier: Modifier = Modifier,
) {
    if (plan.packageChanges.isEmpty()) return
    PlanChangeSummaryCard(
        title = stringResource(R.string.plan_section_packages, plan.packageChanges.size),
        containerColor = containerColor,
        modifier = modifier,
    ) {
        plan.packageChanges.forEach { pkg ->
            PlanChangeLine("${pkg.packageName}: ${stringResource(if (pkg.disabledAfter) R.string.plan_pkg_disable else R.string.plan_pkg_enable)}")
        }
    }
}

@Composable
private fun PlanChangeSummaryCard(
    title: String,
    containerColor: Color,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = containerColor,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
            )
            content()
        }
    }
}

@Composable
private fun PlanChangeLine(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall.tabularMono(),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
