package com.nlsound.app.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.components.AppAdaptiveDialog
import com.nlsound.app.ui.components.ExpressiveConnectedToggleGroup
import com.nlsound.app.ui.components.ExpressiveLoadingIndicator
import com.nlsound.app.ui.components.ExpressiveSlider
import com.nlsound.app.ui.components.ExpressiveSwitch
import com.nlsound.app.ui.components.expressive.BadgeTone
import com.nlsound.app.ui.components.expressive.ExpressiveCard
import com.nlsound.app.ui.components.expressive.StatusBadge
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.ButtonDefaults
import com.nlsound.app.ui.components.expressive.ExpressivePressScale
import com.nlsound.app.ui.components.expressive.expressivePressScale
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.state.DaxTuneStateHolder
import com.nlsound.app.ui.theme.tabularMono
import com.nlsound.core.root.DolbySystemProperty
import com.nlsound.core.root.PropValueKind
import com.nlsound.core.root.PropVerificationStatus
import kotlin.math.roundToInt

/**
 * Pure-Kotlin AArch64 ELF64 binary-verified Dolby system property editor (integrated from DaxTune).
 */
@Composable
fun DolbyPropsSection(dax: DaxTuneStateHolder) {
    LaunchedEffect(Unit) {
        if (dax.dolbyProps.isEmpty() && !dax.isScanningProps) dax.scanDolbyProperties()
    }

    var showInactive by rememberSaveable { mutableStateOf(false) }
    var editingPropName by rememberSaveable { mutableStateOf<String?>(null) }

    val showDetailed = dax.detailedModeEnabled
    val allProps = dax.dolbyProps
    val activeProps = allProps.filter { it.status != PropVerificationStatus.UNVERIFIED_PLACEBO }
    val inactiveProps = if (showDetailed) {
        allProps.filter { it.status == PropVerificationStatus.UNVERIFIED_PLACEBO }
    } else {
        emptyList()
    }
    val effectiveShowInactive = showDetailed && showInactive
    val displayed = if (effectiveShowInactive) inactiveProps else activeProps

    val haptics = rememberAppHaptics()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ExpressiveCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(stringResource(R.string.dax_props_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.dax_props_subtitle), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (dax.isScanningProps) {
                    ExpressiveLoadingIndicator(size = 38.dp)
                } else {
                    val scanInteraction = remember { MutableInteractionSource() }
                    OutlinedButton(
                        onClick = { haptics.click(); dax.scanDolbyProperties() },
                        interactionSource = scanInteraction,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.expressivePressScale(scanInteraction, pressedScale = ExpressivePressScale.COMPACT),
                    ) {
                        Text(stringResource(R.string.action_rescan))
                    }
                }
            }
            if (showDetailed) {
                Spacer(Modifier.height(12.dp))
                ExpressiveConnectedToggleGroup(
                    options = listOf(
                        stringResource(R.string.dax_props_verified_count, activeProps.size),
                        stringResource(R.string.dax_props_inactive_count, inactiveProps.size),
                    ),
                    selectedIndex = if (effectiveShowInactive) 1 else 0,
                    onSelected = { idx -> showInactive = idx == 1 },
                    height = 40.dp,
                )
            }
        }

        if (effectiveShowInactive && displayed.isNotEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.tertiaryContainer,
            ) {
                Text(
                    text = stringResource(R.string.dax_props_inactive_notice),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.padding(14.dp),
                )
            }
        }

        if (dax.isScanningProps && allProps.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ExpressiveLoadingIndicator(size = 48.dp)
                Text(stringResource(R.string.dax_props_scanning), style = MaterialTheme.typography.bodySmall)
            }
        } else if (displayed.isEmpty()) {
            Text(
                text = stringResource(R.string.dax_props_empty_tab),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            )
        } else {
            displayed.forEach { prop ->
                key(prop.name) {
                    DolbyPropCard(
                        prop = prop,
                        onDirectValueChange = { newVal -> dax.setDolbyProperty(prop.name, newVal, persistToModule = true) },
                        onTapStringEdit = { editingPropName = prop.name },
                    )
                }
            }
        }
    }

    val target = allProps.firstOrNull { it.name == editingPropName }
    if (target != null) {
        val initialVal = target.persistedValue.ifBlank { target.currentValue.ifBlank { target.defaultValue } }
        val valueState = androidx.compose.foundation.text.input.rememberTextFieldState(initialText = initialVal)
        androidx.compose.runtime.LaunchedEffect(target.name) {
            if (valueState.text.toString() != initialVal) {
                valueState.edit { replace(0, length, initialVal) }
            }
        }
        AppAdaptiveDialog(
            title = stringResource(R.string.dax_props_edit_title),
            confirmLabel = stringResource(R.string.action_apply),
            onConfirm = {
                haptics.click()
                editingPropName = null
                dax.setDolbyProperty(target.name, valueState.text.toString(), persistToModule = true)
            },
            dismissLabel = stringResource(R.string.action_cancel),
            onDismiss = {
                haptics.click()
                editingPropName = null
            },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(target.name, style = MaterialTheme.typography.labelLarge.tabularMono())
                val note = resolveLocalizedPropNote(target.note)
                if (note.isNotBlank()) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    state = valueState,
                    label = { Text(stringResource(R.string.dax_props_value_label)) },
                    lineLimits = androidx.compose.foundation.text.input.TextFieldLineLimits.SingleLine,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

private fun parseIntRange(hint: String): IntRange? {
    val m = Regex("""(-?\d+)\s*[–\-]\s*(-?\d+)""").find(hint) ?: return null
    val a = m.groupValues[1].toIntOrNull() ?: return null
    val b = m.groupValues[2].toIntOrNull() ?: return null
    return if (b > a) a..b else null
}

@Composable
private fun DolbyPropCardContainer(
    isInactive: Boolean,
    onClick: (() -> Unit)?,
    content: @Composable ColumnScope.() -> Unit,
) {
    ExpressiveCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = if (isInactive) {
            MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.72f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        onClick = onClick,
        content = content,
    )
}

@Composable
private fun DolbyPropCard(
    prop: DolbySystemProperty,
    onDirectValueChange: (String) -> Unit,
    onTapStringEdit: () -> Unit,
) {
    val isInactive = prop.status == PropVerificationStatus.UNVERIFIED_PLACEBO
    val isBoolFlag = !isInactive && !prop.isReadOnly &&
        (prop.valueKind == PropValueKind.BOOL_ZERO_ONE || prop.valueKind == PropValueKind.BOOL_TRUE_FALSE)
    val intRange = if (!isInactive && prop.valueKind == PropValueKind.INT_RANGE) parseIntRange(prop.rangeHint) else null
    val isStringEditable = !isInactive && !isBoolFlag && intRange == null

    val boolChecked = prop.currentValue.equals("1", true) || prop.currentValue.equals("true", true)
    val currentInt = prop.currentValue.toIntOrNull() ?: prop.persistedValue.toIntOrNull() ?: prop.defaultValue.toIntOrNull() ?: intRange?.first ?: 0
    var sliderInt by remember(prop.name, currentInt) { mutableIntStateOf(currentInt) }

    DolbyPropCardContainer(
        isInactive = isInactive,
        onClick = if (isStringEditable) onTapStringEdit else null,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = if (isInactive) Arrangement.spacedBy(10.dp) else Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(prop.name, style = MaterialTheme.typography.labelLarge.tabularMono(), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            when {
                isBoolFlag -> ExpressiveSwitch(
                    checked = boolChecked,
                    onCheckedChange = { on ->
                        val v = if (prop.valueKind == PropValueKind.BOOL_TRUE_FALSE) on.toString() else if (on) "1" else "0"
                        onDirectValueChange(v)
                    },
                )
                intRange != null -> StatusBadge(
                    text = sliderInt.toString(),
                    tone = BadgeTone.PRIMARY,
                    mono = true,
                )
                else -> StatusBadge(
                    text = prop.currentValue.ifBlank { prop.defaultValue.ifBlank { stringResource(R.string.dax_props_unset) } },
                    tone = BadgeTone.INFO,
                    mono = true,
                )
            }
        }

        if (intRange != null) {
            Spacer(Modifier.height(6.dp))
            val span = intRange.last - intRange.first
            ExpressiveSlider(
                value = sliderInt.coerceIn(intRange.first, intRange.last).toFloat(),
                onValueChange = { sliderInt = it.roundToInt().coerceIn(intRange.first, intRange.last) },
                onValueChangeFinished = { if (sliderInt.toString() != prop.currentValue.trim()) onDirectValueChange(sliderInt.toString()) },
                valueRange = intRange.first.toFloat()..intRange.last.toFloat(),
                steps = if (span in 2..16) span - 1 else 0,
            )
        }

        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StatusBadge(
                text = if (isInactive) stringResource(R.string.dax_props_badge_inactive) else stringResource(R.string.dax_props_badge_verified),
                tone = if (isInactive) BadgeTone.NEUTRAL else BadgeTone.SUCCESS,
                showDot = !isInactive,
            )
            if (prop.isReadOnly) {
                StatusBadge(
                    text = stringResource(R.string.dsp_props_badge_ro),
                    tone = BadgeTone.NEUTRAL,
                )
            }
            if (prop.rangeHint.isNotBlank() && !isBoolFlag) {
                StatusBadge(
                    text = stringResource(R.string.dsp_props_range_label, prop.rangeHint),
                    tone = BadgeTone.INFO,
                )
            }
            prop.verifiedBinaries.take(2).forEach { bin ->
                StatusBadge(
                    text = bin,
                    tone = BadgeTone.NEUTRAL,
                    mono = true,
                )
            }
        }

        val localizedNote = resolveLocalizedPropNote(prop.note)
        if (localizedNote.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(localizedNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun resolveLocalizedPropNote(code: String): String = when (code) {
    "note_tee" -> stringResource(R.string.dax_prop_note_tee)
    "note_mi_log" -> stringResource(R.string.dax_prop_note_mi_log)
    "note_pcm_dump" -> stringResource(R.string.dax_prop_note_pcm_dump)
    "note_loglevel" -> stringResource(R.string.dax_prop_note_loglevel)
    "note_oem_id" -> stringResource(R.string.dax_prop_note_oem_id)
    "note_factory_info" -> stringResource(R.string.dax_prop_note_factory_info)
    "note_amlogic" -> stringResource(R.string.dax_prop_note_amlogic)
    "note_legacy_ds2" -> stringResource(R.string.dax_prop_note_legacy_ds2)
    "note_legacy_fade" -> stringResource(R.string.dax_prop_note_legacy_fade)
    "note_legacy_profile" -> stringResource(R.string.dax_prop_note_legacy_profile)
    "note_legacy_dax2" -> stringResource(R.string.dax_prop_note_legacy_dax2)
    "note_unused_generic" -> stringResource(R.string.dax_prop_note_unused_generic)
    else -> code
}
