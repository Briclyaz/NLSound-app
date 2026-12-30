package com.nlsound.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.components.AppAdaptiveBottomSheet
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.BentoCard
import com.nlsound.app.ui.components.ExpressiveConnectedToggleGroup
import com.nlsound.app.ui.components.ExpressiveDropdownOption
import com.nlsound.app.ui.components.ExpressiveDropdownSelector
import com.nlsound.app.ui.components.ExpressiveSlider
import com.nlsound.app.ui.components.ExpressiveSwitch
import com.nlsound.app.ui.components.StatusPill
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.state.PublicAcdbRecipeFileEntry
import com.nlsound.app.ui.theme.LocalStatusPalette
import com.nlsound.app.ui.theme.tabularMono
import com.nlsound.core.audio.acdb.AcdbGeneration
import com.nlsound.core.audio.acdb.AcdbSpfFieldSchema
import com.nlsound.core.audio.acdb.AcdbSpfFieldType
import com.nlsound.core.audio.acdb.AcdbSpfMetadataCatalog
import com.nlsound.core.audio.acdb.AudioReachCalDomain
import com.nlsound.core.audio.acdb.LegacyCalTable
import com.nlsound.core.audio.acdb.codec.AcdbCodecRegistry
import com.nlsound.core.audio.acdb.codec.AcdbRawValueType
import com.nlsound.core.audio.acdb.codec.AcdbTypedBlobCodec
import com.nlsound.core.audio.acdb.inspector.AcdbGraphInspector
import com.nlsound.core.audio.acdb.inspector.AcdbInspectorLegacyDeviceNode
import com.nlsound.core.audio.acdb.inspector.AcdbInspectorParamNode
import com.nlsound.core.audio.acdb.inspector.AcdbInspectorSubgraphNode
import com.nlsound.core.audio.acdb.inspector.AcdbInspectorWorkspace
import com.nlsound.core.audio.acdb.inspector.AudioReachCloneCandidate
import com.nlsound.core.audio.acdb.inspector.LegacyCloneCandidate
import com.nlsound.core.audio.acdb.recipe.AcdbPatchRecipe
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeEngine
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeOperation
import com.nlsound.core.audio.acdb.recipe.AcdbTypedCellEdit
import com.nlsound.core.root.SavedAcdbRecipeEntry
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.roundToInt

private sealed interface BlobViewMode {
    data object Schema : BlobViewMode
    data class Standard(val type: AcdbRawValueType, val label: String) : BlobViewMode
    data object CustomQ : BlobViewMode
    data object RawHex : BlobViewMode
}

private val BLOB_VIEW_MODES: List<BlobViewMode> = listOf(
    BlobViewMode.Standard(AcdbRawValueType.INT32_LE, "Int32"),
    BlobViewMode.Standard(AcdbRawValueType.UINT32_LE, "UInt32"),
    BlobViewMode.Standard(AcdbRawValueType.INT16_LE, "Int16"),
    BlobViewMode.Standard(AcdbRawValueType.UINT16_LE, "UInt16"),
    BlobViewMode.Standard(AcdbRawValueType.FLOAT32_LE, "Float32"),
    BlobViewMode.Standard(AcdbRawValueType.Q13_GAIN_DB_16, "Q13 dB"),
    BlobViewMode.Standard(AcdbRawValueType.Q27_GAIN_DB_32, "Q27 dB"),
    BlobViewMode.Standard(AcdbRawValueType.Q28_GAIN_DB_32, "Q28 dB"),
    BlobViewMode.Standard(AcdbRawValueType.Q15_SIGNED_16, "Q15"),
    BlobViewMode.Standard(AcdbRawValueType.Q31_SIGNED_32, "Q31"),
    BlobViewMode.CustomQ,
    BlobViewMode.RawHex,
)

// ============================================================================
// Sheet 1: Typed / Q-format / Raw Hex Parameter Inspector & Patcher
// ============================================================================

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AcdbTypedBlobEditorSheet(
    param: AcdbInspectorParamNode,
    currentRecipe: AcdbPatchRecipe?,
    onDismiss: () -> Unit,
    onSavePatch: (AcdbRecipeOperation.TypedBlobPatch, Boolean) -> Unit,
    onRemovePatch: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val palette = LocalStatusPalette.current
    val haptics = rememberAppHaptics()
    val context = LocalContext.current

    val overlay = remember(param, currentRecipe) {
        AcdbGraphInspector.inspectParamLiveOverlay(param, currentRecipe)
    }
    val existingPatch = overlay.typedPatchOpEntry?.operation as? AcdbRecipeOperation.TypedBlobPatch
    val defaultExactScope = remember(param, overlay.typedPatchOpEntry) {
        val existingTarget = overlay.typedPatchOpEntry?.target
        if (existingTarget != null) {
            if (param.generation == AcdbGeneration.AUDIO_REACH) {
                existingTarget.exactKeyVector != null
            } else {
                existingTarget.sampleRatesHz.isNotEmpty() ||
                    existingTarget.legacyAppTypes.isNotEmpty() ||
                    existingTarget.legacyVolumeSteps.isNotEmpty()
            }
        } else {
            true
        }
    }

    val spfSchema = remember(param.generation, param.paramId, param.payloadSize) {
        if (param.generation == AcdbGeneration.AUDIO_REACH) {
            AcdbSpfMetadataCatalog.SPF_PARAM_SCHEMAS[param.paramId]
                ?.takeIf { it.fields.isNotEmpty() && param.payloadSize >= it.fixedByteSize }
        } else {
            null
        }
    }
    val availableModes = remember(spfSchema) {
        if (spfSchema != null) listOf(BlobViewMode.Schema) + BLOB_VIEW_MODES else BLOB_VIEW_MODES
    }

    var exactScope by remember(param.uid) { mutableStateOf(defaultExactScope) }
    var selectedMode by remember(param.uid) {
        mutableStateOf<BlobViewMode>(
            when {
                existingPatch?.replaceRawHex != null && existingPatch.cellEdits.isEmpty() ->
                    if (spfSchema != null) BlobViewMode.Schema else BlobViewMode.RawHex
                existingPatch?.cellEdits?.firstOrNull()?.customQFractionalBits != null -> BlobViewMode.CustomQ
                existingPatch?.cellEdits?.firstOrNull()?.valueType != null -> {
                    if (spfSchema != null) {
                        BlobViewMode.Schema
                    } else {
                        val vt = existingPatch.cellEdits.first().valueType!!
                        BLOB_VIEW_MODES.firstOrNull { (it as? BlobViewMode.Standard)?.type == vt }
                            ?: BLOB_VIEW_MODES.first()
                    }
                }
                spfSchema != null -> BlobViewMode.Schema
                param.payloadSize % 4 == 0 -> BLOB_VIEW_MODES[0]
                param.payloadSize % 2 == 0 -> BLOB_VIEW_MODES[2]
                else -> BlobViewMode.RawHex
            },
        )
    }
    var customQWidth by remember(param.uid) {
        mutableIntStateOf(existingPatch?.cellEdits?.firstOrNull()?.customQByteWidth ?: if (param.payloadSize >= 4) 4 else 2)
    }
    var customQBits by remember(param.uid) {
        mutableIntStateOf(existingPatch?.cellEdits?.firstOrNull()?.customQFractionalBits ?: if (customQWidth == 4) 27 else 13)
    }

    var workingBytes by remember(param.uid) { mutableStateOf(overlay.effectiveBytes.copyOf()) }
    var hexInput by remember(param.uid) {
        mutableStateOf(AcdbTypedBlobCodec.formatHex(overlay.effectiveBytes, groupBytes = 4))
    }
    var hexError by remember(param.uid) { mutableStateOf<String?>(null) }
    val editedCells = remember(param.uid) { mutableStateMapOf<Int, AcdbTypedCellEdit>() }
    val cellDraftTexts = remember(param.uid) { mutableStateMapOf<Int, String>() }
    var visibleCellCap by remember(param.uid, selectedMode) { mutableIntStateOf(32) }

    // Seed existing cell edits if reopening an active patch
    LaunchedEffect(param.uid, existingPatch) {
        editedCells.clear()
        existingPatch?.cellEdits?.forEach { editedCells[it.byteOffset] = it }
    }

    val liveDecodedSummary = remember(param, workingBytes) {
        if (param.generation == AcdbGeneration.AUDIO_REACH) {
            AcdbCodecRegistry.decodeAudioReachByIds(param.moduleId, param.paramId, workingBytes).summaryText()
        } else {
            AcdbCodecRegistry.decodeLegacyByIds(param.moduleId, param.paramId, workingBytes).summaryText()
        }
    }

    AppAdaptiveBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.acdb_insp_editor_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )

            // Metadata card
            BentoCard(
                containerColor = cs.surfaceContainer,
                contentPadding = PaddingValues(12.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "${param.moduleName} (${param.moduleHexId})",
                        style = MaterialTheme.typography.labelLarge.tabularMono(),
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "${param.paramName} (${param.paramHexId})",
                        style = MaterialTheme.typography.bodySmall.tabularMono(),
                        color = cs.primary,
                    )
                    val coords = if (param.generation == AcdbGeneration.AUDIO_REACH) {
                        "[${param.domainShortBadge}] SG ${param.subgraphHexId} · IID ${param.instanceHexId} · ${param.sourceFileName}"
                    } else {
                        "[${param.domainShortBadge}] ${param.legacyDeviceName} (id=${param.legacyDeviceId}) · ${param.sourceFileName}"
                    }
                    Text(
                        text = coords,
                        style = MaterialTheme.typography.labelSmall.tabularMono(),
                        color = cs.onSurfaceVariant,
                    )
                    if (param.keyVectorFormatted.isNotEmpty()) {
                        Text(
                            text = param.keyVectorFormatted,
                            style = MaterialTheme.typography.labelSmall.tabularMono(),
                            color = cs.onSurfaceVariant,
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StatusPill(
                            text = stringResource(
                                R.string.acdb_insp_badge_shared_pool,
                                param.poolOffset.toString(16),
                                param.poolRefCount,
                            ),
                            color = if (param.isSharedPoolBlob) palette.warn else cs.onSurfaceVariant,
                            containerColor = if (param.isSharedPoolBlob) {
                                palette.warn.copy(alpha = 0.14f)
                            } else {
                                cs.surfaceContainerHighest
                            },
                            mono = true,
                        )
                        StatusPill(
                            text = "${workingBytes.size} B",
                            color = cs.onSecondaryContainer,
                            containerColor = cs.secondaryContainer,
                            mono = true,
                        )
                    }
                    Text(
                        text = liveDecodedSummary,
                        style = MaterialTheme.typography.labelMedium.tabularMono(),
                        color = palette.ok,
                    )
                }
            }

            // CKV / Rate Scope selector
            if (param.hasKeyOrRateVariant) {
                ExpressiveConnectedToggleGroup(
                    options = listOf(
                        stringResource(R.string.acdb_insp_scope_exact),
                        stringResource(R.string.acdb_insp_scope_all),
                    ),
                    selectedIndex = if (exactScope) 0 else 1,
                    onSelected = { idx -> exactScope = idx == 0 },
                )
            }

            // Interpretation Mode chips
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(
                    count = availableModes.size,
                    key = { i -> "${availableModes[i]::class.simpleName}_$i" },
                    contentType = { "blob_mode_chip" },
                ) { i ->
                    val m = availableModes[i]
                    val label = when (m) {
                        BlobViewMode.Schema -> stringResource(R.string.acdb_insp_mode_schema)
                        is BlobViewMode.Standard -> m.label
                        BlobViewMode.CustomQ -> stringResource(R.string.acdb_insp_mode_custom_q)
                        BlobViewMode.RawHex -> stringResource(R.string.acdb_insp_mode_raw_hex)
                    }
                    FilterChip(
                        selected = selectedMode == m,
                        onClick = {
                            haptics.tick()
                            selectedMode = m
                            cellDraftTexts.clear()
                            hexInput = AcdbTypedBlobCodec.formatHex(workingBytes, groupBytes = 4)
                            hexError = null
                        },
                        label = { Text(label, style = MaterialTheme.typography.labelSmall.tabularMono()) },
                    )
                }
            }

            when (val mode = selectedMode) {
                BlobViewMode.Schema -> {
                    val schema = spfSchema
                    if (schema != null) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = stringResource(
                                    R.string.acdb_insp_schema_header,
                                    schema.sourceHeader,
                                    schema.fields.size,
                                ),
                                style = MaterialTheme.typography.labelSmall.tabularMono(),
                                color = cs.primary,
                            )
                            if (schema.description.isNotBlank()) {
                                Text(
                                    text = schema.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant,
                                )
                            }
                            for (field in schema.fields) {
                                if (field.byteOffset + field.type.byteSize > workingBytes.size) continue
                                val curVal = readSpfSchemaFieldValue(workingBytes, field)
                                val stockVal = if (field.byteOffset + field.type.byteSize <= param.rawPayload.size) {
                                    readSpfSchemaFieldValue(param.rawPayload, field)
                                } else {
                                    curVal
                                }
                                val isFieldDirty = curVal != stockVal

                                fun applyFieldValue(nextVal: Long) {
                                    val updated = writeSpfSchemaFieldValue(workingBytes, field, nextVal)
                                    workingBytes = updated
                                    hexInput = AcdbTypedBlobCodec.formatHex(updated, groupBytes = 4)
                                    hexError = null
                                    val mappedRawType = spfFieldTypeToRawValueType(field.type)
                                    if (mappedRawType != null) {
                                        if (nextVal == stockVal) {
                                            editedCells.remove(field.byteOffset)
                                        } else {
                                            editedCells[field.byteOffset] = AcdbTypedCellEdit(
                                                byteOffset = field.byteOffset,
                                                valueType = mappedRawType,
                                                newValue = nextVal.toDouble(),
                                            )
                                        }
                                    } else {
                                        editedCells.clear()
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isFieldDirty) cs.primaryContainer.copy(alpha = 0.25f) else cs.surfaceContainerLow,
                                    border = BorderStroke(
                                        1.dp,
                                        if (isFieldDirty) cs.primary.copy(alpha = 0.55f) else cs.outlineVariant.copy(alpha = 0.35f),
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = field.name,
                                                style = MaterialTheme.typography.labelMedium.tabularMono(),
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (isFieldDirty) cs.primary else cs.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f),
                                            )
                                            val qSuffix = if (field.dataFormat.isNotBlank()) " · ${field.dataFormat}" else ""
                                            Text(
                                                text = "+0x${field.byteOffset.toString(16)} · ${field.type.name}$qSuffix",
                                                style = MaterialTheme.typography.labelSmall.tabularMono(),
                                                color = cs.onSurfaceVariant,
                                            )
                                        }
                                        if (field.description.isNotBlank()) {
                                            Text(
                                                text = field.description,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = cs.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        if (field.enumValues.isNotEmpty()) {
                                            val dropdownOpts = buildList {
                                                for ((ev, label) in field.enumValues) {
                                                    add(
                                                        ExpressiveDropdownOption(
                                                            value = ev,
                                                            label = label,
                                                            subtitle = ev.toString(),
                                                            badge = if (ev == stockVal) stringResource(R.string.acdb_tuner_mfc_opt_stock) else null,
                                                        ),
                                                    )
                                                }
                                                if (curVal !in field.enumValues) {
                                                    add(
                                                        ExpressiveDropdownOption(
                                                            value = curVal,
                                                            label = "Custom ($curVal)",
                                                        ),
                                                    )
                                                }
                                            }
                                            ExpressiveDropdownSelector(
                                                options = dropdownOpts,
                                                selectedValue = curVal,
                                                onSelected = { next ->
                                                    haptics.tick()
                                                    applyFieldValue(next)
                                                },
                                                monoValue = false,
                                            )
                                        } else if (field.type == AcdbSpfFieldType.FLOAT32) {
                                            val textKey = field.byteOffset
                                            val curFloat = ByteBuffer.wrap(workingBytes).order(ByteOrder.LITTLE_ENDIAN).getFloat(field.byteOffset)
                                            val curText = cellDraftTexts[textKey] ?: String.format(Locale.US, "%.4g", curFloat)
                                            StateBackedOutlinedTextField(
                                                value = curText,
                                                onValueChange = { next ->
                                                    cellDraftTexts[textKey] = next
                                                    val parsed = next.trim().toFloatOrNull()
                                                    if (parsed != null && parsed.isFinite()) {
                                                        val updated = workingBytes.copyOf()
                                                        ByteBuffer.wrap(updated).order(ByteOrder.LITTLE_ENDIAN).putFloat(field.byteOffset, parsed)
                                                        workingBytes = updated
                                                        hexInput = AcdbTypedBlobCodec.formatHex(updated, groupBytes = 4)
                                                        hexError = null
                                                        editedCells[field.byteOffset] = AcdbTypedCellEdit(
                                                            byteOffset = field.byteOffset,
                                                            valueType = AcdbRawValueType.FLOAT32_LE,
                                                            newValue = parsed.toDouble(),
                                                        )
                                                    }
                                                },
                                                singleLine = true,
                                                textStyle = MaterialTheme.typography.bodySmall.tabularMono(),
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                        } else {
                                            val textKey = field.byteOffset
                                            val curText = cellDraftTexts[textKey] ?: curVal.toString()
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                StateBackedOutlinedTextField(
                                                    value = curText,
                                                    onValueChange = { next ->
                                                        cellDraftTexts[textKey] = next
                                                        val parsed = next.trim().toLongOrNull()
                                                        if (parsed != null && isSpfFieldValueInRange(field.type, parsed)) {
                                                            applyFieldValue(parsed)
                                                        }
                                                    },
                                                    singleLine = true,
                                                    textStyle = MaterialTheme.typography.bodySmall.tabularMono(),
                                                    modifier = Modifier.weight(1f),
                                                )
                                                val defVal = field.defaultValue
                                                if (defVal != null && curVal != defVal) {
                                                    TextButton(
                                                        onClick = {
                                                            haptics.tick()
                                                            cellDraftTexts.remove(textKey)
                                                            applyFieldValue(defVal)
                                                        },
                                                    ) {
                                                        Text(stringResource(R.string.acdb_insp_schema_default_fmt, defVal))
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

                BlobViewMode.RawHex -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.acdb_insp_hex_label, workingBytes.size),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            TextButton(
                                onClick = {
                                    haptics.click()
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(ClipData.newPlainText("acdb_hex", hexInput))
                                },
                            ) {
                                Icon(AppIcons.Copy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.acdb_insp_copy_hex))
                            }
                        }
                        StateBackedOutlinedTextField(
                            value = hexInput,
                            onValueChange = { next ->
                                hexInput = next
                                runCatching { AcdbTypedBlobCodec.parseHex(next) }
                                    .onSuccess { parsed ->
                                        if (parsed.isEmpty()) {
                                            hexError = "empty payload"
                                        } else {
                                            workingBytes = parsed
                                            editedCells.clear()
                                            hexError = null
                                        }
                                    }
                                    .onFailure { err ->
                                        hexError = err.message ?: "invalid"
                                    }
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 100.dp),
                            textStyle = MaterialTheme.typography.bodySmall.tabularMono(),
                            isError = hexError != null,
                        )
                        hexError?.let { err ->
                            Text(
                                text = stringResource(R.string.acdb_insp_hex_invalid, err),
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.error,
                            )
                        }
                    }
                }

                BlobViewMode.CustomQ -> {
                    val maxBits = if (customQWidth == 2) 15 else 31
                    val clampedBits = customQBits.coerceIn(1, maxBits)
                    Column(
                        modifier = Modifier.animateContentSize(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ExpressiveConnectedToggleGroup(
                            options = listOf("16-bit (2 B)", "32-bit (4 B)"),
                            selectedIndex = if (customQWidth == 2) 0 else 1,
                            onSelected = { idx ->
                                customQWidth = if (idx == 0) 2 else 4
                                customQBits = customQBits.coerceIn(1, if (customQWidth == 2) 15 else 31)
                                cellDraftTexts.clear()
                            },
                        )
                        Text(
                            text = stringResource(R.string.acdb_insp_custom_q_frac, clampedBits, customQWidth * 8),
                            style = MaterialTheme.typography.labelMedium.tabularMono(),
                        )
                        ExpressiveSlider(
                            value = clampedBits.toFloat(),
                            onValueChange = {
                                customQBits = it.roundToInt().coerceIn(1, maxBits)
                                cellDraftTexts.clear()
                            },
                            valueRange = 1f..maxBits.toFloat(),
                        )

                        val cellCount = workingBytes.size / customQWidth
                        Text(
                            text = stringResource(R.string.acdb_insp_cells_count, cellCount),
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant,
                        )
                        val shownCount = minOf(cellCount, visibleCellCap)
                        for (idx in 0 until shownCount) {
                            val off = idx * customQWidth
                            val curVal = AcdbTypedBlobCodec.decodeCustomQ(workingBytes, off, customQWidth, clampedBits)
                            val stockVal = if (off + customQWidth <= param.rawPayload.size) {
                                AcdbTypedBlobCodec.decodeCustomQ(param.rawPayload, off, customQWidth, clampedBits)
                            } else {
                                curVal
                            }
                            val textVal = cellDraftTexts[off] ?: String.format(Locale.US, "%.6f", curVal)
                            TypedCellEditorRow(
                                byteOffset = off,
                                stockFormatted = String.format(Locale.US, "%.6f", stockVal),
                                inputText = textVal,
                                isModified = off in editedCells,
                                onTextChanged = { txt ->
                                    cellDraftTexts[off] = txt
                                    txt.trim().replace(',', '.').toDoubleOrNull()?.let { num ->
                                        val edit = AcdbTypedCellEdit(
                                            byteOffset = off,
                                            newValue = num,
                                            customQByteWidth = customQWidth,
                                            customQFractionalBits = clampedBits,
                                        )
                                        editedCells[off] = edit
                                        workingBytes = AcdbTypedBlobCodec.patchCustomQ(
                                            bytes = workingBytes,
                                            byteOffset = off,
                                            byteWidth = customQWidth,
                                            fractionalBits = clampedBits,
                                            newValue = num,
                                        )
                                    }
                                },
                            )
                        }
                        if (cellCount > shownCount) {
                            OutlinedButton(
                                onClick = { visibleCellCap += 32 },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(stringResource(R.string.acdb_insp_show_more, cellCount - shownCount))
                            }
                        }
                    }
                }

                is BlobViewMode.Standard -> {
                    val cells = remember(workingBytes, mode.type) {
                        AcdbTypedBlobCodec.inspectCells(workingBytes, mode.type)
                    }
                    val stockCells = remember(param.rawPayload, mode.type) {
                        AcdbTypedBlobCodec.inspectCells(param.rawPayload, mode.type)
                    }
                    Text(
                        text = stringResource(R.string.acdb_insp_cells_count, cells.size),
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant,
                    )
                    val shownCount = minOf(cells.size, visibleCellCap)
                    for (idx in 0 until shownCount) {
                        val cell = cells[idx]
                        val stockCell = stockCells.getOrNull(idx)
                        val defaultTxt = if (mode.type.fractionalBits == 0 && mode.type != AcdbRawValueType.FLOAT32_LE) {
                            cell.rawInteger.toString()
                        } else {
                            String.format(Locale.US, "%.4f", cell.numericValue)
                        }
                        val textVal = cellDraftTexts[cell.byteOffset] ?: defaultTxt
                        TypedCellEditorRow(
                            byteOffset = cell.byteOffset,
                            stockFormatted = stockCell?.formattedText ?: cell.formattedText,
                            inputText = textVal,
                            isModified = cell.byteOffset in editedCells,
                            onTextChanged = { txt ->
                                cellDraftTexts[cell.byteOffset] = txt
                                val clean = txt.trim().replace(',', '.')
                                val parsedNum = if (clean.startsWith("0x", ignoreCase = true)) {
                                    clean.substring(2).toLongOrNull(16)?.toDouble()
                                } else {
                                    clean.toDoubleOrNull()
                                }
                                if (parsedNum != null) {
                                    val edit = AcdbTypedCellEdit(
                                        byteOffset = cell.byteOffset,
                                        newValue = parsedNum,
                                        valueType = mode.type,
                                    )
                                    editedCells[cell.byteOffset] = edit
                                    workingBytes = AcdbTypedBlobCodec.patchCell(
                                        bytes = workingBytes,
                                        byteOffset = cell.byteOffset,
                                        valueType = mode.type,
                                        newNumericValue = parsedNum,
                                    )
                                }
                            },
                        )
                    }
                    if (cells.size > shownCount) {
                        OutlinedButton(
                            onClick = { visibleCellCap += 32 },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.acdb_insp_show_more, cells.size - shownCount))
                        }
                    }
                }
            }

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        haptics.click()
                        workingBytes = param.rawPayload.copyOf()
                        hexInput = AcdbTypedBlobCodec.formatHex(param.rawPayload, groupBytes = 4)
                        hexError = null
                        editedCells.clear()
                        cellDraftTexts.clear()
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.acdb_insp_reset_stock))
                }

                if (overlay.isPatchedByTypedBlob) {
                    OutlinedButton(
                        onClick = {
                            haptics.click()
                            onRemovePatch()
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.acdb_insp_remove_patch))
                    }
                }
            }

            val hasDiff = workingBytes.isNotEmpty() &&
                !workingBytes.contentEquals(param.rawPayload) &&
                hexError == null
            Button(
                onClick = {
                    haptics.click()
                    val patch = if (selectedMode == BlobViewMode.RawHex || editedCells.isEmpty()) {
                        AcdbRecipeOperation.TypedBlobPatch(
                            replaceRawHex = AcdbTypedBlobCodec.formatHex(workingBytes),
                        )
                    } else {
                        // Verify cellEdits over clean stock reproduce workingBytes; otherwise commit exact hex
                        val cellPatch = AcdbRecipeOperation.TypedBlobPatch(
                            cellEdits = editedCells.values.sortedBy { it.byteOffset },
                        )
                        val reproduced = runCatching {
                            AcdbRecipeEngine.previewTypedBlobPatch(param.rawPayload, cellPatch)
                        }.getOrNull()
                        if (reproduced != null && reproduced.contentEquals(workingBytes)) {
                            cellPatch
                        } else {
                            AcdbRecipeOperation.TypedBlobPatch(
                                replaceRawHex = AcdbTypedBlobCodec.formatHex(workingBytes),
                            )
                        }
                    }
                    onSavePatch(patch, exactScope)
                    onDismiss()
                },
                enabled = hasDiff,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.acdb_insp_save_to_recipe))
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun TypedCellEditorRow(
    byteOffset: Int,
    stockFormatted: String,
    inputText: String,
    isModified: Boolean,
    onTextChanged: (String) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.width(126.dp)) {
            Text(
                text = String.format(Locale.US, "+0x%03X", byteOffset),
                style = MaterialTheme.typography.labelMedium.tabularMono(),
                fontWeight = if (isModified) FontWeight.Bold else FontWeight.Medium,
                color = if (isModified) cs.primary else cs.onSurface,
            )
            Text(
                text = stockFormatted,
                style = MaterialTheme.typography.labelSmall.tabularMono(),
                color = cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        StateBackedOutlinedTextField(
            value = inputText,
            onValueChange = onTextChanged,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodySmall.tabularMono(),
            modifier = Modifier.weight(1f),
        )
    }
}

// ============================================================================
// Sheet 2: Cross-Graph / Cross-Device Calibration Cloner
// ============================================================================

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun AcdbCrossGraphCloneSheet(
    workspace: AcdbInspectorWorkspace,
    sourceSubgraph: AcdbInspectorSubgraphNode? = null,
    sourceDevice: AcdbInspectorLegacyDeviceNode? = null,
    onDismiss: () -> Unit,
    onApplyAudioReachClone: (
        sourceSubgraph: AcdbInspectorSubgraphNode,
        candidate: AudioReachCloneCandidate,
        selectedParamIds: Set<UInt>,
        domain: AudioReachCalDomain,
        matchSampleRateFromCkv: Boolean,
    ) -> Unit,
    onApplyLegacyClone: (
        sourceDevice: AcdbInspectorLegacyDeviceNode,
        candidate: LegacyCloneCandidate,
        selectedModuleIds: Set<UInt>,
        tableFilter: LegacyCalTable?,
    ) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val haptics = rememberAppHaptics()

    var targetSearch by remember { mutableStateOf("") }
    var matchCkvRate by remember { mutableStateOf(true) }
    var selectedSourceInstanceId by remember { mutableStateOf<UInt?>(null) }
    var selectedArTargetKey by remember { mutableStateOf<String?>(null) }
    var selectedLegTargetKey by remember { mutableStateOf<String?>(null) }
    var selectedLegacyTable by remember { mutableStateOf<LegacyCalTable?>(null) }

    AppAdaptiveBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.acdb_insp_clone_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )

            if (sourceSubgraph != null) {
                val srcTitle = buildString {
                    append("SG ${sourceSubgraph.subgraphHexId}")
                    if (sourceSubgraph.sampleGraphAliases.isNotEmpty()) {
                        append(" (${sourceSubgraph.sampleGraphAliases.first()})")
                    }
                }
                Text(
                    text = stringResource(R.string.acdb_insp_clone_source, srcTitle),
                    style = MaterialTheme.typography.bodySmall.tabularMono(),
                    color = cs.primary,
                )

                // Source module filter chips
                val calibratedMods = remember(sourceSubgraph) {
                    sourceSubgraph.modules.filter { m ->
                        m.parameters.any { it.calDomain == AudioReachCalDomain.SUBGRAPH_NON_PERSIST }
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        FilterChip(
                            selected = selectedSourceInstanceId == null,
                            onClick = {
                                haptics.tick()
                                selectedSourceInstanceId = null
                                selectedArTargetKey = null
                            },
                            label = { Text(stringResource(R.string.acdb_insp_clone_all_modules)) },
                        )
                    }
                    items(calibratedMods, key = { it.key }) { mod ->
                        FilterChip(
                            selected = selectedSourceInstanceId == mod.instanceId,
                            onClick = {
                                haptics.tick()
                                selectedSourceInstanceId = mod.instanceId
                                selectedArTargetKey = null
                            },
                            label = {
                                Text(
                                    "${mod.moduleName} (${mod.instanceHexId})",
                                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                                )
                            },
                        )
                    }
                }

                val candidates = remember(workspace, sourceSubgraph, selectedSourceInstanceId) {
                    AcdbGraphInspector.findAudioReachCloneCandidates(
                        workspace = workspace,
                        sourceSubgraph = sourceSubgraph,
                        sourceInstanceIdFilter = selectedSourceInstanceId,
                    )
                }
                val filtered = remember(candidates, targetSearch) {
                    val q = targetSearch.trim().lowercase()
                    if (q.isEmpty()) candidates
                    else candidates.filter { it.targetSubgraph.searchTextLower.contains(q) }
                }
                val chosen = filtered.firstOrNull { it.targetSubgraph.key == selectedArTargetKey }
                    ?: filtered.firstOrNull()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = stringResource(R.string.acdb_insp_clone_match_ckv),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = stringResource(R.string.acdb_insp_clone_match_ckv_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                        )
                    }
                    ExpressiveSwitch(checked = matchCkvRate, onCheckedChange = { matchCkvRate = it })
                }

                StateBackedOutlinedTextField(
                    value = targetSearch,
                    onValueChange = { targetSearch = it },
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.acdb_insp_clone_target_search)) },
                    leadingIcon = { Icon(AppIcons.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.fillMaxWidth(),
                )

                if (filtered.isEmpty()) {
                    Text(
                        text = stringResource(R.string.acdb_insp_clone_no_targets),
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant,
                    )
                } else {
                    filtered.take(25).forEach { cand ->
                        val isSelected = chosen?.targetSubgraph?.key == cand.targetSubgraph.key
                        BentoCard(
                            containerColor = if (isSelected) cs.secondaryContainer else cs.surfaceContainer,
                            borderColor = if (isSelected) cs.primary else null,
                            contentPadding = PaddingValues(12.dp),
                            onClick = {
                                haptics.tick()
                                selectedArTargetKey = cand.targetSubgraph.key
                            },
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "SG ${cand.targetSubgraph.subgraphHexId}",
                                        style = MaterialTheme.typography.titleSmall.tabularMono(),
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.acdb_insp_clone_shared_meta,
                                            cand.modulePairs.size,
                                            cand.totalSharedParams,
                                        ),
                                        style = MaterialTheme.typography.labelSmall.tabularMono(),
                                        color = cs.primary,
                                    )
                                }
                                if (cand.targetSubgraph.sampleGraphAliases.isNotEmpty()) {
                                    Text(
                                        text = cand.targetSubgraph.sampleGraphAliases.joinToString(", "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = cs.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    text = cand.modulePairs.joinToString(" · ") { it.moduleName },
                                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                                    color = cs.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    Button(
                        onClick = {
                            if (chosen != null) {
                                haptics.click()
                                onApplyAudioReachClone(
                                    sourceSubgraph,
                                    chosen,
                                    emptySet(),
                                    AudioReachCalDomain.SUBGRAPH_NON_PERSIST,
                                    matchCkvRate,
                                )
                                onDismiss()
                            }
                        },
                        enabled = chosen != null,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.acdb_insp_clone_apply))
                    }
                }
            } else if (sourceDevice != null) {
                Text(
                    text = stringResource(
                        R.string.acdb_insp_clone_source,
                        "${sourceDevice.deviceName} (${sourceDevice.deviceId})",
                    ),
                    style = MaterialTheme.typography.bodySmall.tabularMono(),
                    color = cs.primary,
                )

                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        FilterChip(
                            selected = selectedLegacyTable == null,
                            onClick = { haptics.tick(); selectedLegacyTable = null },
                            label = { Text(stringResource(R.string.acdb_insp_filter_all_tables)) },
                        )
                    }
                    items(sourceDevice.tables.toList(), key = { it.name }) { tbl ->
                        FilterChip(
                            selected = selectedLegacyTable == tbl,
                            onClick = { haptics.tick(); selectedLegacyTable = tbl },
                            label = { Text(tbl.name.substringBefore('_')) },
                        )
                    }
                }

                val candidates = remember(workspace, sourceDevice, selectedLegacyTable) {
                    AcdbGraphInspector.findLegacyCloneCandidates(workspace, sourceDevice, selectedLegacyTable)
                }
                val filtered = remember(candidates, targetSearch) {
                    val q = targetSearch.trim().lowercase()
                    if (q.isEmpty()) candidates
                    else candidates.filter { it.targetDevice.searchTextLower.contains(q) }
                }
                val chosen = filtered.firstOrNull { it.targetDevice.key == selectedLegTargetKey }
                    ?: filtered.firstOrNull()

                StateBackedOutlinedTextField(
                    value = targetSearch,
                    onValueChange = { targetSearch = it },
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.acdb_insp_clone_target_search)) },
                    leadingIcon = { Icon(AppIcons.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.fillMaxWidth(),
                )

                if (filtered.isEmpty()) {
                    Text(
                        text = stringResource(R.string.acdb_insp_clone_no_targets),
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant,
                    )
                } else {
                    filtered.take(25).forEach { cand ->
                        val isSelected = chosen?.targetDevice?.key == cand.targetDevice.key
                        BentoCard(
                            containerColor = if (isSelected) cs.secondaryContainer else cs.surfaceContainer,
                            borderColor = if (isSelected) cs.primary else null,
                            contentPadding = PaddingValues(12.dp),
                            onClick = {
                                haptics.tick()
                                selectedLegTargetKey = cand.targetDevice.key
                            },
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "${cand.targetDevice.deviceName} (${cand.targetDevice.deviceId})",
                                        style = MaterialTheme.typography.titleSmall.tabularMono(),
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.acdb_insp_clone_shared_meta,
                                            cand.sharedModules.size,
                                            cand.totalSharedParams,
                                        ),
                                        style = MaterialTheme.typography.labelSmall.tabularMono(),
                                        color = cs.primary,
                                    )
                                }
                                Text(
                                    text = cand.sharedModules.joinToString(" · ") { it.second },
                                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                                    color = cs.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    Button(
                        onClick = {
                            if (chosen != null) {
                                haptics.click()
                                onApplyLegacyClone(sourceDevice, chosen, emptySet(), selectedLegacyTable)
                                onDismiss()
                            }
                        },
                        enabled = chosen != null,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.acdb_insp_clone_apply))
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

// ============================================================================
// Sheet 3: ACDB Recipe Operations & AcdbRecipeStore Manager
// ============================================================================

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun AcdbRecipeManagerSheet(
    currentRecipe: AcdbPatchRecipe?,
    savedRecipes: List<SavedAcdbRecipeEntry>,
    publicRecipeFiles: List<PublicAcdbRecipeFileEntry>,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onToggleOperation: (String, Boolean) -> Unit,
    onRemoveOperation: (String) -> Unit,
    onClearAllOperations: () -> Unit,
    onSaveNamedRecipe: (String) -> Unit,
    onLoadSavedRecipe: (String) -> Unit,
    onDeleteSavedRecipe: (String) -> Unit,
    onExportPublicRecipe: (String) -> Unit,
    onImportPublicPath: (String) -> Unit,
    onPickExternalJsonFile: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val haptics = rememberAppHaptics()
    val ops = currentRecipe?.operations.orEmpty()
    var presetName by remember(currentRecipe?.name) {
        mutableStateOf(currentRecipe?.name.orEmpty().ifBlank { "nlsound_acdb_custom" })
    }

    AppAdaptiveBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.acdb_insp_mgr_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                if (ops.isNotEmpty()) {
                    TextButton(onClick = { haptics.click(); onClearAllOperations() }) {
                        Text(stringResource(R.string.acdb_insp_mgr_clear_all))
                    }
                }
            }

            // Section 1: Active recipe operations
            Text(
                text = stringResource(R.string.acdb_insp_mgr_active_ops, ops.size),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
            if (ops.isEmpty()) {
                Text(
                    text = stringResource(R.string.acdb_insp_mgr_no_ops),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
            } else {
                ops.forEachIndexed { idx, entry ->
                    val key = AcdbGraphInspector.operationEntryKey(entry, idx)
                    BentoCard(
                        containerColor = cs.surfaceContainer,
                        contentPadding = PaddingValues(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f).padding(end = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = entry.label.ifBlank { operationKindBadge(entry.operation) },
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "${operationKindBadge(entry.operation)} · ${key}",
                                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                                    color = cs.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            ExpressiveSwitch(
                                checked = entry.enabled,
                                onCheckedChange = { on -> onToggleOperation(key, on) },
                            )
                            IconButton(onClick = { haptics.click(); onRemoveOperation(key) }) {
                                Icon(
                                    AppIcons.Delete,
                                    contentDescription = null,
                                    tint = cs.error,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider()

            // Section 2: Save / Export / Import
            StateBackedOutlinedTextField(
                value = presetName,
                onValueChange = { presetName = it },
                singleLine = true,
                label = { Text(stringResource(R.string.acdb_insp_mgr_name_label)) },
                modifier = Modifier.fillMaxWidth(),
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    onClick = { haptics.click(); onSaveNamedRecipe(presetName) },
                    enabled = ops.isNotEmpty() && !isBusy,
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(R.string.acdb_insp_mgr_save_btn))
                }
                OutlinedButton(
                    onClick = { haptics.click(); onExportPublicRecipe(presetName) },
                    enabled = ops.isNotEmpty() && !isBusy,
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Icon(AppIcons.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.acdb_insp_mgr_export_btn))
                }
                OutlinedButton(
                    onClick = { haptics.click(); onPickExternalJsonFile() },
                    enabled = !isBusy,
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Icon(AppIcons.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.acdb_insp_mgr_import_file_btn))
                }
            }

            // Section 3: Saved internal presets
            if (savedRecipes.isNotEmpty()) {
                HorizontalDivider()
                Text(
                    text = stringResource(R.string.acdb_insp_mgr_saved_header, savedRecipes.size),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                savedRecipes.forEach { saved ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = cs.surfaceContainer,
                        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.25f)),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = saved.recipe.name.ifBlank { saved.slug },
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = "${saved.slug}.json · ${saved.recipe.operations.size} ops",
                                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                                    color = cs.onSurfaceVariant,
                                )
                            }
                            TextButton(onClick = { haptics.click(); onLoadSavedRecipe(saved.slug) }) {
                                Text(stringResource(R.string.acdb_insp_mgr_load))
                            }
                            IconButton(onClick = { haptics.click(); onDeleteSavedRecipe(saved.slug) }) {
                                Icon(AppIcons.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            // Section 4: Public NLSound/acdb_recipes/*.json files
            if (publicRecipeFiles.isNotEmpty()) {
                HorizontalDivider()
                Text(
                    text = stringResource(R.string.acdb_insp_mgr_public_header, publicRecipeFiles.size),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                publicRecipeFiles.forEach { pub ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = cs.surfaceContainer,
                        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.25f)),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = pub.fileName,
                                style = MaterialTheme.typography.bodySmall.tabularMono(),
                                modifier = Modifier.weight(1f).padding(end = 8.dp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            TextButton(onClick = { haptics.click(); onImportPublicPath(pub.fullPath) }) {
                                Text(stringResource(R.string.acdb_insp_mgr_import))
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

private fun operationKindBadge(op: AcdbRecipeOperation): String = when (op) {
    is AcdbRecipeOperation.MbdrcBypass -> "MBDRC_BYPASS"
    is AcdbRecipeOperation.MbdrcTune -> "MBDRC_TUNE"
    is AcdbRecipeOperation.SalLimiterTune -> "SAL_LIMITER"
    is AcdbRecipeOperation.AigTune -> "AIG"
    is AcdbRecipeOperation.ParametricIirEq -> "PEQ_IIR"
    is AcdbRecipeOperation.GainAndVolCtrlTune -> "GAIN_VOL"
    is AcdbRecipeOperation.BassAndPbeTune -> "BASS_PBE"
    is AcdbRecipeOperation.MfcAndResamplerTune -> "MFC"
    is AcdbRecipeOperation.SpeakerProtectionTune -> "SPKR_PROT"
    is AcdbRecipeOperation.ModuleEnableOverride -> "MODULE_ENABLE"
    is AcdbRecipeOperation.CrossGraphClone -> "CROSS_CLONE"
    is AcdbRecipeOperation.TypedBlobPatch -> "BLOB_PATCH"
}

@Composable
internal fun StateBackedOutlinedTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    singleLine: Boolean = false,
    textStyle: TextStyle = LocalTextStyle.current,
    label: (@Composable () -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    isError: Boolean = false,
    shape: Shape = OutlinedTextFieldDefaults.shape,
) {
    val state = rememberTextFieldState(initialText = value)
    val latestValue by rememberUpdatedState(value)
    val latestOnChange by rememberUpdatedState(onValueChange)
    var lastEmitted by remember { mutableStateOf(value) }

    LaunchedEffect(value) {
        if (value != lastEmitted && state.text.toString() != value) {
            lastEmitted = value
            state.setTextAndPlaceCursorAtEnd(value)
        }
    }
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect { current ->
            if (current != lastEmitted) {
                lastEmitted = current
                if (current != latestValue) {
                    latestOnChange(current)
                }
            }
        }
    }

    OutlinedTextField(
        state = state,
        modifier = modifier,
        textStyle = textStyle,
        label = label?.let { content -> { content() } },
        placeholder = placeholder,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        isError = isError,
        lineLimits = if (singleLine) TextFieldLineLimits.SingleLine else TextFieldLineLimits.Default,
        shape = shape,
    )
}

internal fun readSpfSchemaFieldValue(bytes: ByteArray, field: AcdbSpfFieldSchema): Long {
    val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    return when (field.type) {
        AcdbSpfFieldType.UINT32 -> bb.getInt(field.byteOffset).toUInt().toLong()
        AcdbSpfFieldType.INT32 -> bb.getInt(field.byteOffset).toLong()
        AcdbSpfFieldType.UINT16 -> (bb.getShort(field.byteOffset).toInt() and 0xFFFF).toLong()
        AcdbSpfFieldType.INT16 -> bb.getShort(field.byteOffset).toLong()
        AcdbSpfFieldType.UINT8 -> (bytes[field.byteOffset].toInt() and 0xFF).toLong()
        AcdbSpfFieldType.INT8 -> bytes[field.byteOffset].toLong()
        AcdbSpfFieldType.FLOAT32 -> java.lang.Float.floatToRawIntBits(bb.getFloat(field.byteOffset)).toLong()
    }
}

internal fun writeSpfSchemaFieldValue(bytes: ByteArray, field: AcdbSpfFieldSchema, value: Long): ByteArray {
    val copy = bytes.copyOf()
    val bb = ByteBuffer.wrap(copy).order(ByteOrder.LITTLE_ENDIAN)
    when (field.type) {
        AcdbSpfFieldType.UINT32 -> bb.putInt(field.byteOffset, value.coerceIn(0L, 0xFFFF_FFFFL).toInt())
        AcdbSpfFieldType.INT32 -> bb.putInt(field.byteOffset, value.coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt())
        AcdbSpfFieldType.UINT16 -> bb.putShort(field.byteOffset, value.coerceIn(0L, 0xFFFFL).toInt().toShort())
        AcdbSpfFieldType.INT16 -> bb.putShort(field.byteOffset, value.coerceIn(Short.MIN_VALUE.toLong(), Short.MAX_VALUE.toLong()).toInt().toShort())
        AcdbSpfFieldType.UINT8 -> copy[field.byteOffset] = value.coerceIn(0L, 0xFFL).toByte()
        AcdbSpfFieldType.INT8 -> copy[field.byteOffset] = value.coerceIn(Byte.MIN_VALUE.toLong(), Byte.MAX_VALUE.toLong()).toByte()
        AcdbSpfFieldType.FLOAT32 -> bb.putInt(field.byteOffset, value.toInt())
    }
    return copy
}

private fun isSpfFieldValueInRange(type: AcdbSpfFieldType, value: Long): Boolean = when (type) {
    AcdbSpfFieldType.UINT32 -> value in 0L..0xFFFF_FFFFL
    AcdbSpfFieldType.INT32 -> value in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()
    AcdbSpfFieldType.UINT16 -> value in 0L..0xFFFFL
    AcdbSpfFieldType.INT16 -> value in Short.MIN_VALUE.toLong()..Short.MAX_VALUE.toLong()
    AcdbSpfFieldType.UINT8 -> value in 0L..0xFFL
    AcdbSpfFieldType.INT8 -> value in Byte.MIN_VALUE.toLong()..Byte.MAX_VALUE.toLong()
    AcdbSpfFieldType.FLOAT32 -> true
}

private fun spfFieldTypeToRawValueType(type: AcdbSpfFieldType): AcdbRawValueType? = when (type) {
    AcdbSpfFieldType.UINT32 -> AcdbRawValueType.UINT32_LE
    AcdbSpfFieldType.INT32 -> AcdbRawValueType.INT32_LE
    AcdbSpfFieldType.UINT16 -> AcdbRawValueType.UINT16_LE
    AcdbSpfFieldType.INT16 -> AcdbRawValueType.INT16_LE
    AcdbSpfFieldType.FLOAT32 -> AcdbRawValueType.FLOAT32_LE
    AcdbSpfFieldType.UINT8, AcdbSpfFieldType.INT8 -> null
}
