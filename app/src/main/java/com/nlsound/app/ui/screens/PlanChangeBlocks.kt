package com.nlsound.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.components.ReadableDiffView
import com.nlsound.app.ui.components.StatusPill
import com.nlsound.app.ui.theme.tabularMono
import com.nlsound.core.audio.FileChangeRecord
import com.nlsound.core.audio.PatchPlan

/**
 * Shared review/inspection cards for [PatchPlan] changes. Plan review and the tweak
 * inspector render the same data; keeping one composable here prevents their wording,
 * ordering and formatting from drifting apart.
 */
@Composable
internal fun PlanFileChangeCard(
    change: FileChangeRecord,
    expanded: Boolean,
    containerColor: Color,
    showTapHint: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = containerColor,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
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
                Spacer(Modifier.width(8.dp))
                StatusPill(
                    text = change.action,
                    color = MaterialTheme.colorScheme.primary,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    mono = true,
                )
            }
            if (expanded && change.unifiedDiff.isNotBlank()) {
                ReadableDiffView(unifiedDiff = change.unifiedDiff, maxLines = 45)
            } else if (showTapHint && change.unifiedDiff.isNotBlank()) {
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
    modifier: Modifier = Modifier,
) {
    if (plan.propChanges.isEmpty()) return
    PlanChangeSummaryCard(
        title = stringResource(R.string.plan_section_props, plan.propChanges.size),
        containerColor = containerColor,
        modifier = modifier,
    ) {
        plan.propChanges.forEach { p ->
            PlanChangeLine("${p.key}: ${p.beforeValue ?: "∅"} → ${p.afterValue ?: "∅"}")
        }
    }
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
            PlanChangeLine("${pkg.packageName}: ${if (pkg.disabledAfter) "DISABLE" else "ENABLE"}")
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
