package com.nlsound.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.ApplyFlowPhase
import com.nlsound.app.ui.ApplyFlowState
import com.nlsound.app.ui.ApplyPipelineStep
import com.nlsound.app.ui.components.AppAdaptiveBottomSheet
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.ExpressiveActionButtonGroup
import com.nlsound.app.ui.components.ExpressiveActionItem
import com.nlsound.app.ui.components.ExpressiveButtonStyle
import com.nlsound.app.ui.components.ExpressiveLoadingIndicator
import com.nlsound.app.ui.components.ExpressiveSwitch
import com.nlsound.app.ui.components.ExpressiveWavyLinearProgress
import com.nlsound.app.ui.components.ReadableDiffView
import com.nlsound.app.ui.components.StatusPill
import com.nlsound.app.ui.components.TonalIconContainer
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.components.rememberSystemAnimationsEnabled
import com.nlsound.app.ui.infographics.BackupVaultIllustration
import com.nlsound.app.ui.theme.LocalStatusPalette
import com.nlsound.app.ui.theme.tabularMono
import com.nlsound.core.audio.AcdbModeOption
import com.nlsound.core.audio.BitDepthOption
import com.nlsound.core.audio.EffectsPolicyOption
import com.nlsound.core.audio.PatchPlan
import com.nlsound.core.audio.SampleRateOption
import com.nlsound.core.audio.TweakConfig

private data class TweakChangeItem(
    val title: String,
    val beforeLabel: String,
    val afterLabel: String,
    val icon: ImageVector,
    val isCaution: Boolean = false,
    val isNumeric: Boolean = false,
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PlanReviewSheet(
    flow: ApplyFlowState,
    onDismiss: () -> Unit,
    onDiscard: () -> Unit,
    onConfirmApply: (hotRestartAudio: Boolean) -> Unit,
    onRebootNow: () -> Unit,
    expertMode: Boolean = false,
) {
    val animationsEnabled = rememberSystemAnimationsEnabled()
    val motion = MaterialTheme.motionScheme

    var hotRestartAudio by remember(flow.plan) { mutableStateOf(flow.hotRestartAudio) }

    AppAdaptiveBottomSheet(
        onDismissRequest = {
            if (flow.phase != ApplyFlowPhase.APPLYING) onDismiss()
        },
    ) {
        val fadeInSpec: FiniteAnimationSpec<Float> =
            if (animationsEnabled) motion.defaultEffectsSpec<Float>() else snap<Float>()
        val fadeOutSpec: FiniteAnimationSpec<Float> =
            if (animationsEnabled) motion.fastEffectsSpec<Float>() else snap<Float>()
        val slideSpec: FiniteAnimationSpec<IntOffset> =
            if (animationsEnabled) motion.defaultSpatialSpec<IntOffset>() else snap<IntOffset>()
        val sizeSpec: FiniteAnimationSpec<IntSize> =
            if (animationsEnabled) motion.defaultSpatialSpec<IntSize>() else snap<IntSize>()

        AnimatedContent(
            targetState = flow.phase,
            transitionSpec = {
                (fadeIn(fadeInSpec) + slideInVertically(slideSpec) { it / 10 })
                    .togetherWith(fadeOut(fadeOutSpec) + slideOutVertically(slideSpec) { -it / 12 })
                    .using(SizeTransform(clip = false) { _, _ -> sizeSpec })
            },
            label = "applyFlowPhase",
        ) { phase ->
            when (phase) {
                ApplyFlowPhase.REVIEW -> ApplyReviewPhase(
                    plan = flow.plan,
                    expertMode = expertMode,
                    hotRestartAudio = hotRestartAudio,
                    onHotRestartChange = { hotRestartAudio = it },
                    onDiscard = onDiscard,
                    onApply = { onConfirmApply(hotRestartAudio) },
                )
                ApplyFlowPhase.APPLYING -> ApplyProgressPhase(flow = flow)
                ApplyFlowPhase.DONE -> ApplyDonePhase(
                    flow = flow,
                    onRebootNow = onRebootNow,
                    onRebootLater = onDismiss,
                )
                ApplyFlowPhase.ERROR -> ApplyErrorPhase(
                    errorText = flow.errorText ?: stringResource(R.string.plan_error_generic),
                    onRetry = { onConfirmApply(hotRestartAudio) },
                    onClose = onDismiss,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ApplyReviewPhase(
    plan: PatchPlan,
    expertMode: Boolean,
    hotRestartAudio: Boolean,
    onHotRestartChange: (Boolean) -> Unit,
    onDiscard: () -> Unit,
    onApply: () -> Unit,
) {
    val palette = LocalStatusPalette.current
    val haptics = rememberAppHaptics()
    val animationsEnabled = rememberSystemAnimationsEnabled()

    var showTechDiff by remember(expertMode) { mutableStateOf(expertMode) }
    var expandedFilePath by remember { mutableStateOf<String?>(null) }

    val changes = collectTweakChangeItems(plan.previousConfig, plan.targetConfig)
    val totalTouchPoints = plan.fileChanges.size +
        plan.propChanges.size +
        plan.alsaChanges.size +
        plan.sysfsChanges.size +
        plan.packageChanges.size
    val showHotRestartToggle = expertMode || !plan.requiresReboot

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Expressive review header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TonalIconContainer(
                icon = AppIcons.Tune,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                size = 50.dp,
                iconSize = 24.dp,
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.plan_review_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold,
                )
                Text(
                    text = stringResource(
                        R.string.plan_review_tweaks_subtitle,
                        changes.size.coerceAtLeast(1),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (plan.requiresReboot) {
                StatusPill(
                    text = stringResource(R.string.plan_reboot_needed),
                    color = palette.warn,
                    containerColor = palette.warnContainer,
                )
            }
        }

        // Lazy scrollable middle area prevents Measure/Layout spikes when inspecting many XML diffs
        val techChevronRotation by animateFloatAsState(
            targetValue = if (showTechDiff) 180f else 0f,
            animationSpec = if (animationsEnabled) MaterialTheme.motionScheme.fastSpatialSpec<Float>() else snap<Float>(),
            label = "planTechChevron",
        )
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (plan.warnings.isNotEmpty()) {
                item(key = "warnings") {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = palette.warnContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            plan.warnings.forEach { warning ->
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Icon(
                                        imageVector = AppIcons.Warning,
                                        contentDescription = null,
                                        tint = palette.warn,
                                        modifier = Modifier
                                            .padding(top = 2.dp)
                                            .size(15.dp),
                                    )
                                    Text(
                                        text = warning,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (changes.isNotEmpty()) {
                items(changes, key = { "chg_${it.title}" }) { item ->
                    TweakChangeCard(item = item)
                }
            } else {
                item(key = "friendly_summary") {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(R.string.plan_review_friendly_summary, totalTouchPoints),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        )
                    }
                }
            }

            if (plan.fileChanges.any { it.action != "REMOVED_OVERLAY" }) {
                item(key = "backup_note") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = AppIcons.Shield,
                            contentDescription = null,
                            tint = palette.ok,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = stringResource(R.string.plan_auto_backup_note),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item(key = "tech_diff_toggle") {
                Surface(
                    onClick = {
                        haptics.click()
                        showTechDiff = !showTechDiff
                    },
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (showTechDiff) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                        } else {
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                        },
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = AppIcons.Code,
                            contentDescription = null,
                            tint = if (showTechDiff) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = stringResource(R.string.plan_tech_diff_toggle),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(
                                    R.string.plan_review_summary,
                                    plan.fileChanges.size,
                                    plan.propChanges.size,
                                    plan.alsaChanges.size + plan.sysfsChanges.size,
                                ),
                                style = MaterialTheme.typography.labelSmall.tabularMono(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            imageVector = AppIcons.ChevronDown,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(20.dp)
                                .rotate(techChevronRotation),
                        )
                    }
                }
            }

            if (showTechDiff) {
                items(plan.fileChanges, key = { "fc_${it.originalPath}" }) { fc ->
                    val expanded = expandedFilePath == fc.originalPath
                    Surface(
                        onClick = {
                            haptics.tick()
                            expandedFilePath = if (expanded) null else fc.originalPath
                        },
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = fc.originalPath,
                                    style = MaterialTheme.typography.bodySmall.tabularMono(),
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = if (expanded) 3 else 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(8.dp))
                                StatusPill(
                                    text = fc.action,
                                    color = MaterialTheme.colorScheme.primary,
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    mono = true,
                                )
                            }
                            if (expanded && fc.unifiedDiff.isNotBlank()) {
                                ReadableDiffView(unifiedDiff = fc.unifiedDiff, maxLines = 45)
                            }
                        }
                    }
                }

                if (plan.propChanges.isNotEmpty()) {
                    item(key = "props_block") {
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = stringResource(R.string.plan_section_props, plan.propChanges.size),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                )
                                plan.propChanges.forEach { p ->
                                    Text(
                                        text = "${p.key}: ${p.beforeValue ?: "∅"} → ${p.afterValue ?: "∅"}",
                                        style = MaterialTheme.typography.bodySmall.tabularMono(),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }

                if (plan.alsaChanges.isNotEmpty() || plan.sysfsChanges.isNotEmpty()) {
                    item(key = "runtime_block") {
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = stringResource(R.string.plan_section_runtime, plan.alsaChanges.size + plan.sysfsChanges.size),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                )
                                plan.alsaChanges.forEach { a ->
                                    Text(
                                        text = "ALSA ${a.control}: ${a.beforeValue ?: "∅"} → ${a.afterValue ?: "∅"}",
                                        style = MaterialTheme.typography.bodySmall.tabularMono(),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                plan.sysfsChanges.forEach { s ->
                                    Text(
                                        text = "sysfs ${s.path.substringAfterLast('/')}: ${s.beforeValue ?: "∅"} → ${s.afterValue ?: "∅"}",
                                        style = MaterialTheme.typography.bodySmall.tabularMono(),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }

                if (plan.packageChanges.isNotEmpty()) {
                    item(key = "packages_block") {
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = stringResource(R.string.plan_section_packages, plan.packageChanges.size),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                )
                                plan.packageChanges.forEach { pkg ->
                                    Text(
                                        text = "${pkg.packageName}: ${if (pkg.disabledAfter) "DISABLE" else "ENABLE"}",
                                        style = MaterialTheme.typography.bodySmall.tabularMono(),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showHotRestartToggle) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.plan_hot_restart_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(R.string.plan_hot_restart_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(10.dp))
                ExpressiveSwitch(
                    checked = hotRestartAudio,
                    onCheckedChange = onHotRestartChange,
                )
            }
        }

        ExpressiveActionButtonGroup(
            items = listOf(
                ExpressiveActionItem(
                    label = stringResource(R.string.action_discard),
                    style = ExpressiveButtonStyle.OUTLINED,
                    isDestructive = true,
                    weight = 0.62f,
                    onClick = onDiscard,
                ),
                ExpressiveActionItem(
                    label = stringResource(R.string.action_apply),
                    style = ExpressiveButtonStyle.FILLED,
                    onClick = onApply,
                ),
            ),
            height = 48.dp,
        )
    }
}

@Composable
private fun TweakChangeCard(item: TweakChangeItem) {
    val palette = LocalStatusPalette.current
    val iconContainer = if (item.isCaution) palette.warnContainer else MaterialTheme.colorScheme.secondaryContainer
    val iconTint = if (item.isCaution) palette.warn else MaterialTheme.colorScheme.onSecondaryContainer

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TonalIconContainer(
                icon = item.icon,
                containerColor = iconContainer,
                contentColor = iconTint,
                size = 38.dp,
                iconSize = 18.dp,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = item.beforeLabel,
                        style = if (item.isNumeric) {
                            MaterialTheme.typography.labelMedium.tabularMono()
                        } else {
                            MaterialTheme.typography.labelMedium
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "→",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                    Surface(
                        shape = CircleShape,
                        color = if (item.isCaution) palette.warnContainer else MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Text(
                            text = item.afterLabel,
                            style = if (item.isNumeric) {
                                MaterialTheme.typography.labelMedium.tabularMono()
                            } else {
                                MaterialTheme.typography.labelMedium
                            },
                            fontWeight = FontWeight.Bold,
                            color = if (item.isCaution) palette.warn else MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ApplyProgressPhase(flow: ApplyFlowState) {
    val palette = LocalStatusPalette.current
    val animationsEnabled = rememberSystemAnimationsEnabled()

    val totalSteps = flow.steps.size.coerceAtLeast(1)
    val completedFraction = (flow.completedSteps.size.toFloat() + if (flow.activeStep != null) 0.45f else 0f) / totalSteps.toFloat()
    val animatedProgress by animateFloatAsState(
        targetValue = completedFraction.coerceIn(0.08f, 0.96f),
        animationSpec = if (animationsEnabled) MaterialTheme.motionScheme.slowSpatialSpec<Float>() else snap<Float>(),
        label = "applyPipelineProgress",
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 22.dp)
            .padding(bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        BackupVaultIllustration(
            isBusy = true,
            modifier = Modifier.size(92.dp),
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = stringResource(R.string.plan_applying_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.plan_applying_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }

        ExpressiveWavyLinearProgress(
            progress = { animatedProgress },
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp),
        )

        // Real-time pipeline checklist
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                flow.steps.forEach { step ->
                    val isDone = step in flow.completedSteps
                    val isActive = flow.activeStep == step && !isDone
                    val labelColor by animateColorAsState(
                        targetValue = when {
                            isActive -> MaterialTheme.colorScheme.onSurface
                            isDone -> MaterialTheme.colorScheme.onSurface
                            else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                        },
                        animationSpec = if (animationsEnabled) MaterialTheme.motionScheme.fastEffectsSpec<Color>() else snap<Color>(),
                        label = "stepTextColor",
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier.size(26.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            when {
                                isDone -> {
                                    Surface(
                                        shape = CircleShape,
                                        color = palette.okContainer,
                                        modifier = Modifier.size(24.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = AppIcons.Check,
                                                contentDescription = null,
                                                tint = palette.ok,
                                                modifier = Modifier.size(14.dp),
                                            )
                                        }
                                    }
                                }
                                isActive -> {
                                    ExpressiveLoadingIndicator(
                                        size = 24.dp,
                                        contained = false,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                else -> {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.outlineVariant),
                                    )
                                }
                            }
                        }

                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = pipelineStepLabel(step),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isActive || isDone) FontWeight.SemiBold else FontWeight.Normal,
                                color = labelColor,
                            )
                            if (step == ApplyPipelineStep.BACKUP && isActive && flow.backupTotal > 0) {
                                val fileLeaf = flow.backupCurrentFile.substringAfterLast('/')
                                Text(
                                    text = if (fileLeaf.isNotBlank()) {
                                        "${flow.backupDone}/${flow.backupTotal} · $fileLeaf"
                                    } else {
                                        "${flow.backupDone}/${flow.backupTotal}"
                                    },
                                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                                    color = MaterialTheme.colorScheme.primary,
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
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ApplyDonePhase(
    flow: ApplyFlowState,
    onRebootNow: () -> Unit,
    onRebootLater: () -> Unit,
) {
    val palette = LocalStatusPalette.current
    val haptics = rememberAppHaptics()
    val animationsEnabled = rememberSystemAnimationsEnabled()
    val motion = MaterialTheme.motionScheme

    val emblemScale = remember { Animatable(if (animationsEnabled) 0.55f else 1f) }
    LaunchedEffect(Unit) {
        haptics.click()
        if (animationsEnabled) {
            emblemScale.animateTo(
                targetValue = 1f,
                animationSpec = motion.defaultSpatialSpec<Float>(),
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 22.dp)
            .padding(bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Celebratory concentric tonal emblem
        Box(
            modifier = Modifier
                .size(84.dp)
                .graphicsLayer {
                    scaleX = emblemScale.value
                    scaleY = emblemScale.value
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(84.dp)
                    .clip(CircleShape)
                    .background(palette.okContainer.copy(alpha = 0.5f)),
            )
            Surface(
                shape = CircleShape,
                color = palette.okContainer,
                modifier = Modifier.size(62.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = AppIcons.Check,
                        contentDescription = null,
                        tint = palette.ok,
                        modifier = Modifier.size(32.dp),
                    )
                }
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = stringResource(R.string.plan_done_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.plan_done_summary, flow.appliedChangeCount.coerceAtLeast(1)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }

        // Reboot recommendation card
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = if (flow.requiresReboot) palette.warnContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TonalIconContainer(
                    icon = AppIcons.Refresh,
                    containerColor = if (flow.requiresReboot) {
                        palette.warn.copy(alpha = 0.16f)
                    } else {
                        MaterialTheme.colorScheme.primaryContainer
                    },
                    contentColor = if (flow.requiresReboot) palette.warn else MaterialTheme.colorScheme.onPrimaryContainer,
                    size = 40.dp,
                    iconSize = 20.dp,
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(
                            if (flow.requiresReboot) R.string.plan_done_reboot_required_title
                            else R.string.plan_done_reboot_recommended_title,
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(
                            if (flow.requiresReboot) R.string.plan_done_reboot_required_body
                            else R.string.plan_done_reboot_recommended_body,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        ExpressiveActionButtonGroup(
            items = listOf(
                ExpressiveActionItem(
                    label = stringResource(R.string.plan_action_reboot_later),
                    style = ExpressiveButtonStyle.TONAL,
                    onClick = onRebootLater,
                ),
                ExpressiveActionItem(
                    label = stringResource(R.string.plan_action_reboot_now),
                    style = ExpressiveButtonStyle.FILLED,
                    onClick = onRebootNow,
                ),
            ),
            height = 48.dp,
        )
    }
}

@Composable
private fun ApplyErrorPhase(
    errorText: String,
    onRetry: () -> Unit,
    onClose: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 22.dp)
            .padding(bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        TonalIconContainer(
            icon = AppIcons.Warning,
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.error,
            size = 64.dp,
            iconSize = 30.dp,
        )
        Text(
            text = stringResource(R.string.plan_error_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
        )
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.errorContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = errorText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.padding(14.dp),
            )
        }
        ExpressiveActionButtonGroup(
            items = listOf(
                ExpressiveActionItem(
                    label = stringResource(R.string.action_close),
                    style = ExpressiveButtonStyle.OUTLINED,
                    onClick = onClose,
                ),
                ExpressiveActionItem(
                    label = stringResource(R.string.plan_action_retry),
                    style = ExpressiveButtonStyle.FILLED,
                    onClick = onRetry,
                ),
            ),
            height = 48.dp,
        )
    }
}

@Composable
private fun pipelineStepLabel(step: ApplyPipelineStep): String = when (step) {
    ApplyPipelineStep.BACKUP -> stringResource(R.string.plan_step_backup)
    ApplyPipelineStep.BASELINE -> stringResource(R.string.plan_step_baseline)
    ApplyPipelineStep.OVERLAYS -> stringResource(R.string.plan_step_overlays)
    ApplyPipelineStep.RUNTIME -> stringResource(R.string.plan_step_runtime)
    ApplyPipelineStep.RESTART_AUDIO -> stringResource(R.string.plan_step_restart_audio)
    ApplyPipelineStep.FINALIZE -> stringResource(R.string.plan_step_finalize)
}

@Composable
private fun collectTweakChangeItems(
    previous: TweakConfig,
    target: TweakConfig,
): List<TweakChangeItem> {
    val stockLabel = stringResource(R.string.option_stock)
    val onLabel = stringResource(R.string.plan_val_on)
    val offLabel = stringResource(R.string.plan_val_off)
    val items = mutableListOf<TweakChangeItem>()

    if (previous.volumeSteps != target.volumeSteps) {
        items.add(
            TweakChangeItem(
                title = stringResource(R.string.tweak_volume_steps_title),
                beforeLabel = previous.volumeSteps?.let { stringResource(R.string.tweak_volume_steps_selected, it) } ?: stockLabel,
                afterLabel = target.volumeSteps?.let { stringResource(R.string.tweak_volume_steps_selected, it) } ?: stockLabel,
                icon = AppIcons.Speaker,
                isNumeric = true,
            ),
        )
    }
    if (previous.mediaVolumeGain != target.mediaVolumeGain) {
        items.add(
            TweakChangeItem(
                title = stringResource(R.string.tweak_rx_gain_title),
                beforeLabel = previous.mediaVolumeGain?.toString() ?: stockLabel,
                afterLabel = target.mediaVolumeGain?.toString() ?: stockLabel,
                icon = AppIcons.Speaker,
                isNumeric = true,
            ),
        )
    }
    if (previous.micSensitivityGain != target.micSensitivityGain) {
        items.add(
            TweakChangeItem(
                title = stringResource(R.string.tweak_mic_gain_title),
                beforeLabel = previous.micSensitivityGain?.toString() ?: stockLabel,
                afterLabel = target.micSensitivityGain?.toString() ?: stockLabel,
                icon = AppIcons.Mic,
                isNumeric = true,
            ),
        )
    }
    if (previous.bitDepth != target.bitDepth) {
        items.add(
            TweakChangeItem(
                title = stringResource(R.string.tweak_bit_depth_title),
                beforeLabel = formatBitDepth(previous.bitDepth, stockLabel),
                afterLabel = formatBitDepth(target.bitDepth, stockLabel),
                icon = AppIcons.GraphicEq,
                isNumeric = true,
            ),
        )
    }
    if (previous.sampleRate != target.sampleRate) {
        items.add(
            TweakChangeItem(
                title = stringResource(R.string.tweak_sample_rate_title),
                beforeLabel = formatSampleRate(previous.sampleRate, stockLabel),
                afterLabel = formatSampleRate(target.sampleRate, stockLabel),
                icon = AppIcons.GraphicEq,
                isNumeric = true,
            ),
        )
    }
    if (previous.disableLimitersAndDrc != target.disableLimitersAndDrc) {
        items.add(
            TweakChangeItem(
                title = stringResource(R.string.tweak_drc_title),
                beforeLabel = if (previous.disableLimitersAndDrc) onLabel else offLabel,
                afterLabel = if (target.disableLimitersAndDrc) onLabel else offLabel,
                icon = AppIcons.GraphicEq,
            ),
        )
    }
    if (previous.bypassSafeVolumeAndAacDrc != target.bypassSafeVolumeAndAacDrc) {
        items.add(
            TweakChangeItem(
                title = stringResource(R.string.tweak_safe_vol_aac_title),
                beforeLabel = if (previous.bypassSafeVolumeAndAacDrc) onLabel else offLabel,
                afterLabel = if (target.bypassSafeVolumeAndAacDrc) onLabel else offLabel,
                icon = AppIcons.Speaker,
            ),
        )
    }
    if (previous.disablePalPowerThrottling != target.disablePalPowerThrottling) {
        items.add(
            TweakChangeItem(
                title = stringResource(R.string.tweak_pal_throttling_title),
                beforeLabel = if (previous.disablePalPowerThrottling) onLabel else offLabel,
                afterLabel = if (target.disablePalPowerThrottling) onLabel else offLabel,
                icon = AppIcons.Memory,
            ),
        )
    }
    if (previous.enableHalHifiAndOffload != target.enableHalHifiAndOffload) {
        items.add(
            TweakChangeItem(
                title = stringResource(R.string.tweak_hal_hifi_title),
                beforeLabel = if (previous.enableHalHifiAndOffload) onLabel else offLabel,
                afterLabel = if (target.enableHalHifiAndOffload) onLabel else offLabel,
                icon = AppIcons.Sparkle,
            ),
        )
    }
    if (previous.unlockVendorFeatures != target.unlockVendorFeatures) {
        items.add(
            TweakChangeItem(
                title = stringResource(R.string.tweak_vendor_features_title),
                beforeLabel = if (previous.unlockVendorFeatures) onLabel else offLabel,
                afterLabel = if (target.unlockVendorFeatures) onLabel else offLabel,
                icon = AppIcons.Sparkle,
            ),
        )
    }
    if (previous.headphoneHpf4Hz != target.headphoneHpf4Hz) {
        items.add(
            TweakChangeItem(
                title = stringResource(R.string.tweak_hpf_title),
                beforeLabel = if (previous.headphoneHpf4Hz) onLabel else offLabel,
                afterLabel = if (target.headphoneHpf4Hz) onLabel else offLabel,
                icon = AppIcons.Headphones,
            ),
        )
    }
    if (previous.headphoneAnalogHifi != target.headphoneAnalogHifi) {
        items.add(
            TweakChangeItem(
                title = stringResource(R.string.tweak_analog_hifi_title),
                beforeLabel = if (previous.headphoneAnalogHifi) onLabel else offLabel,
                afterLabel = if (target.headphoneAnalogHifi) onLabel else offLabel,
                icon = AppIcons.Headphones,
            ),
        )
    }
    if (previous.buildPropEngineTweaks != target.buildPropEngineTweaks) {
        items.add(
            TweakChangeItem(
                title = stringResource(R.string.tweak_buildprop_title),
                beforeLabel = if (previous.buildPropEngineTweaks) onLabel else offLabel,
                afterLabel = if (target.buildPropEngineTweaks) onLabel else offLabel,
                icon = AppIcons.Tune,
            ),
        )
    }
    if (previous.aaudioMmapLowLatency != target.aaudioMmapLowLatency) {
        items.add(
            TweakChangeItem(
                title = stringResource(R.string.tweak_aaudio_mmap_title),
                beforeLabel = if (previous.aaudioMmapLowLatency) onLabel else offLabel,
                afterLabel = if (target.aaudioMmapLowLatency) onLabel else offLabel,
                icon = AppIcons.Layers,
                isCaution = target.aaudioMmapLowLatency,
            ),
        )
    }
    if (previous.hifiDirectPathProps != target.hifiDirectPathProps) {
        items.add(
            TweakChangeItem(
                title = stringResource(R.string.tweak_hifi_direct_path_title),
                beforeLabel = if (previous.hifiDirectPathProps) onLabel else offLabel,
                afterLabel = if (target.hifiDirectPathProps) onLabel else offLabel,
                icon = AppIcons.Layers,
                isCaution = target.hifiDirectPathProps,
            ),
        )
    }
    if (previous.bluetoothOptimization != target.bluetoothOptimization) {
        items.add(
            TweakChangeItem(
                title = stringResource(R.string.tweak_bluetooth_title),
                beforeLabel = if (previous.bluetoothOptimization) onLabel else offLabel,
                afterLabel = if (target.bluetoothOptimization) onLabel else offLabel,
                icon = AppIcons.Bluetooth,
            ),
        )
    }
    if (previous.directPcmRouting != target.directPcmRouting) {
        items.add(
            TweakChangeItem(
                title = stringResource(R.string.tweak_direct_pcm_title),
                beforeLabel = if (previous.directPcmRouting) onLabel else offLabel,
                afterLabel = if (target.directPcmRouting) onLabel else offLabel,
                icon = AppIcons.Layers,
            ),
        )
    }
    if (previous.disableSpatializer != target.disableSpatializer) {
        items.add(
            TweakChangeItem(
                title = stringResource(R.string.tweak_disable_spatializer_title),
                beforeLabel = if (previous.disableSpatializer) onLabel else offLabel,
                afterLabel = if (target.disableSpatializer) onLabel else offLabel,
                icon = AppIcons.SurroundSound,
            ),
        )
    }
    if (previous.disableOemEffects != target.disableOemEffects) {
        items.add(
            TweakChangeItem(
                title = stringResource(R.string.tweak_disable_oem_fx_title),
                beforeLabel = if (previous.disableOemEffects) onLabel else offLabel,
                afterLabel = if (target.disableOemEffects) onLabel else offLabel,
                icon = AppIcons.SurroundSound,
            ),
        )
    }
    if (previous.effectsPolicy != target.effectsPolicy) {
        items.add(
            TweakChangeItem(
                title = stringResource(R.string.tweak_effects_policy_title),
                beforeLabel = formatEffectsPolicy(previous.effectsPolicy, stockLabel),
                afterLabel = formatEffectsPolicy(target.effectsPolicy, stockLabel),
                icon = AppIcons.SurroundSound,
                isCaution = target.effectsPolicy == EffectsPolicyOption.DISABLE_ALL,
            ),
        )
    }
    if (previous.hardwareTinymixTweaks != target.hardwareTinymixTweaks) {
        items.add(
            TweakChangeItem(
                title = stringResource(R.string.tweak_tinymix_title),
                beforeLabel = if (previous.hardwareTinymixTweaks) onLabel else offLabel,
                afterLabel = if (target.hardwareTinymixTweaks) onLabel else offLabel,
                icon = AppIcons.Memory,
            ),
        )
    }
    if (previous.acdbMode != target.acdbMode) {
        items.add(
            TweakChangeItem(
                title = stringResource(R.string.tweak_acdb_title),
                beforeLabel = formatAcdbMode(previous.acdbMode, stockLabel),
                afterLabel = formatAcdbMode(target.acdbMode, stockLabel),
                icon = AppIcons.Memory,
            ),
        )
    }
    if (previous.usbDacMicFix != target.usbDacMicFix) {
        items.add(
            TweakChangeItem(
                title = stringResource(R.string.tweak_usb_mic_title),
                beforeLabel = if (previous.usbDacMicFix) onLabel else offLabel,
                afterLabel = if (target.usbDacMicFix) onLabel else offLabel,
                icon = AppIcons.Mic,
            ),
        )
    }

    return items
}

private fun formatBitDepth(opt: BitDepthOption, stockLabel: String): String = when (opt) {
    BitDepthOption.STOCK -> stockLabel
    BitDepthOption.BIT_16 -> "16-bit"
    BitDepthOption.BIT_24 -> "24-bit"
    BitDepthOption.BIT_32 -> "32-bit"
    BitDepthOption.FLOAT -> "32-bit Float"
}

private fun formatSampleRate(opt: SampleRateOption, stockLabel: String): String = when (opt) {
    SampleRateOption.STOCK -> stockLabel
    SampleRateOption.HZ_44100 -> "44.1 kHz"
    SampleRateOption.HZ_48000 -> "48 kHz"
    SampleRateOption.HZ_96000 -> "96 kHz"
    SampleRateOption.HZ_192000 -> "192 kHz"
    SampleRateOption.HZ_384000 -> "384 kHz"
}

@Composable
private fun formatEffectsPolicy(opt: EffectsPolicyOption, stockLabel: String): String = when (opt) {
    EffectsPolicyOption.STOCK -> stockLabel
    EffectsPolicyOption.PARTIAL -> stringResource(R.string.effects_partial)
    EffectsPolicyOption.DISABLE_ALL -> stringResource(R.string.effects_disable_all)
}

@Composable
private fun formatAcdbMode(opt: AcdbModeOption, stockLabel: String): String = when (opt) {
    AcdbModeOption.STOCK -> stockLabel
    AcdbModeOption.ZERO_BASIC -> stringResource(R.string.acdb_zero_basic)
    AcdbModeOption.ZERO_GENERAL -> stringResource(R.string.acdb_zero_general)
    AcdbModeOption.ZERO_SPEAKER -> stringResource(R.string.acdb_zero_speaker)
    AcdbModeOption.PREPATCHED_GITHUB -> stringResource(R.string.acdb_prepatched)
}
