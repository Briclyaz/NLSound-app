package com.nlsound.app.ui.infographics

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.daxtune.core.model.DaxProfile
import com.daxtune.core.model.DaxTuning
import com.nlsound.app.R
import com.nlsound.app.ui.components.DaxPredictiveModalSheet
import com.nlsound.app.ui.components.expressive.ExpressiveMotionSpecs
import com.nlsound.app.ui.components.expressive.SegmentedPillBar
import com.nlsound.app.ui.components.expressive.expressivePressScale
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.components.rememberSystemAnimationsEnabled
import com.nlsound.app.ui.theme.extendedColors
import com.nlsound.app.ui.theme.tabularMono

@Composable
fun localizedDolbyProfileName(rawName: String): String {
    val key = rawName.lowercase()
    return when {
        key.contains("dynamic") || key.contains("smart") -> stringResource(R.string.dax_profile_dynamic)
        key.contains("movie") -> stringResource(R.string.dax_profile_movie)
        key.contains("music") -> stringResource(R.string.dax_profile_music)
        key == "game2" || key.contains("game 2") -> "${stringResource(R.string.dax_profile_game)} 2"
        key.contains("game") -> stringResource(R.string.dax_profile_game)
        key.contains("voice") -> stringResource(R.string.dax_profile_voice)
        key.startsWith("mobility_") -> rawName.removePrefix("Mobility_").replace('_', ' ').replaceFirstChar { it.uppercase() }
        key == "bcap" -> stringResource(R.string.dax_profile_capture)
        else -> rawName.replace('_', ' ')
    }
}

private fun formatTuningDisplayName(tuning: DaxTuning): String =
    tuning.name.replace("_", " ").split(" ").filter { it.isNotBlank() }
        .joinToString(" ") { w -> w.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() } }

fun filterVisibleDolbyProfiles(
    profiles: List<DaxProfile>,
    selectedProfileId: Int,
    showUnusedProfiles: Boolean,
): List<DaxProfile> = if (showUnusedProfiles) {
    profiles
} else {
    val core = profiles.filter { it.group == "default" && it.id in 0..3 }
    val activeExtra = profiles.firstOrNull { it.id == selectedProfileId && core.none { c -> c.id == it.id } }
    val combined = if (activeExtra != null) core + activeExtra else core
    combined.ifEmpty { profiles.take(4) }
}

@Composable
fun DolbyProfileTilesGrid(
    profiles: List<DaxProfile>,
    selectedProfileId: Int,
    showUnusedProfiles: Boolean = false,
    onSelectProfile: (DaxProfile) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberAppHaptics()
    val visibleProfiles = remember(profiles, selectedProfileId, showUnusedProfiles) {
        filterVisibleDolbyProfiles(profiles, selectedProfileId, showUnusedProfiles)
    }
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        visibleProfiles.chunked(2).forEach { rowProfiles ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                rowProfiles.forEach { profile ->
                    DolbyProfileTileCard(
                        profile = profile,
                        selected = profile.id == selectedProfileId,
                        onClick = {
                            haptics.click()
                            onSelectProfile(profile)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (rowProfiles.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DolbyRouteAndProfileSelector(
    selectedEndpoint: String,
    detectedRouteLabel: String,
    selectedProfileId: Int,
    selectedTuningName: String,
    profiles: List<DaxProfile>,
    matchingTunings: List<DaxTuning>,
    showUnusedProfiles: Boolean = false,
    defaultProfilesExpanded: Boolean = false,
    onSelectEndpoint: (String) -> Unit,
    onSelectProfile: (DaxProfile) -> Unit,
    onSelectTuning: (String) -> Unit,
    systemActiveTuningName: String? = null,
    onRefreshLiveState: (() -> Unit)? = null,
) {
    val haptics = rememberAppHaptics()
    var showProfileTiles by rememberSaveable { mutableStateOf(defaultProfilesExpanded) }
    var showTuningSheet by remember { mutableStateOf(false) }

    val visibleProfiles = remember(profiles, selectedProfileId, showUnusedProfiles) {
        filterVisibleDolbyProfiles(profiles, selectedProfileId, showUnusedProfiles)
    }
    val activeProfile = visibleProfiles.firstOrNull { it.id == selectedProfileId } ?: visibleProfiles.firstOrNull()
    val activeTuning = matchingTunings.firstOrNull { it.name == selectedTuningName } ?: matchingTunings.firstOrNull()
    val liveTuningName = systemActiveTuningName ?: selectedTuningName

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(26.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(stringResource(R.string.dax_tuner_output_device), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(detectedRouteLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    SegmentedPillBar(
                        options = listOf(stringResource(R.string.dax_endpoint_speaker), stringResource(R.string.dax_endpoint_headphone)),
                        selectedIndex = if (selectedEndpoint == "headphone") 1 else 0,
                        onSelected = { idx -> onSelectEndpoint(if (idx == 1) "headphone" else "speaker") },
                        height = 38.dp,
                    )
                }

                if (matchingTunings.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(enabled = matchingTunings.size > 1) {
                                haptics.click()
                                onRefreshLiveState?.invoke()
                                showTuningSheet = true
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            val label = if (liveTuningName == activeTuning?.name) {
                                R.string.dax_tuner_active_tuning
                            } else {
                                R.string.dsp_tuner_selected_tuning
                            }
                            Text(stringResource(label), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = activeTuning?.let(::formatTuningDisplayName) ?: selectedTuningName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (systemActiveTuningName != null && liveTuningName.isNotBlank() && liveTuningName != activeTuning?.name) {
                                Text(
                                    text = stringResource(R.string.dsp_tuner_live_tuning, liveTuningName),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (matchingTunings.size > 1) {
                            Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.secondaryContainer) {
                                Text(
                                    text = "${matchingTunings.size} ▾",
                                    style = MaterialTheme.typography.labelMedium.tabularMono(),
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        Surface(
            onClick = {
                haptics.click()
                showProfileTiles = !showProfileTiles
            },
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.dax_tuner_profile_tiles_title), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (!showProfileTiles && activeProfile != null) {
                        Text(
                            text = localizedDolbyProfileName(activeProfile.name),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Text(
                    text = if (showProfileTiles) stringResource(R.string.action_collapse) else stringResource(R.string.action_expand),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

        AnimatedVisibility(
            visible = showProfileTiles,
            enter = expandVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeIn(),
            exit = shrinkVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeOut(),
        ) {
            DolbyProfileTilesGrid(
                profiles = profiles,
                selectedProfileId = selectedProfileId,
                showUnusedProfiles = showUnusedProfiles,
                onSelectProfile = onSelectProfile,
            )
        }
    }

    if (showTuningSheet) {
        val sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))
        DaxPredictiveModalSheet(
            onDismissRequest = { showTuningSheet = false },
            sheetState = sheetState,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(R.string.dax_tuner_pick_tuning_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 4.dp))
                matchingTunings.forEach { tuning ->
                    val isSelected = tuning.name == selectedTuningName
                    Surface(
                        onClick = {
                            haptics.click()
                            onSelectTuning(tuning.name)
                            showTuningSheet = false
                        },
                        shape = MaterialTheme.shapes.large,
                        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                        border = if (isSelected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                Text(
                                    text = formatTuningDisplayName(tuning),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                )
                                val ports = tuning.deviceRefs.map { it.endpointPort }.distinct().joinToString(", ")
                                Text(
                                    text = if (ports.isNotBlank()) "${tuning.name}  •  $ports" else tuning.name,
                                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (tuning.name == liveTuningName) {
                                Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primary) {
                                    Text(
                                        text = stringResource(R.string.dax_tuning_badge_active),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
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

@Composable
private fun DolbyProfileTileCard(
    profile: DaxProfile,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val ext = MaterialTheme.extendedColors
    val animationsEnabled = rememberSystemAnimationsEnabled()
    val interactionSource = remember { MutableInteractionSource() }
    val displayTitle = localizedDolbyProfileName(profile.name)
    val key = profile.name.lowercase()

    val containerColor by animateColorAsState(
        targetValue = if (selected) cs.primaryContainer else cs.surfaceContainer,
        animationSpec = if (animationsEnabled) ExpressiveMotionSpecs.fastSpring<Color>() else snap<Color>(),
        label = "dolbyTileBg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) cs.primary else ext.cardBorder,
        animationSpec = if (animationsEnabled) ExpressiveMotionSpecs.fastSpring<Color>() else snap<Color>(),
        label = "dolbyTileBorder",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) cs.onPrimaryContainer else cs.onSurface,
        animationSpec = if (animationsEnabled) ExpressiveMotionSpecs.fastSpring<Color>() else snap<Color>(),
        label = "dolbyTileContent",
    )
    val glyphColor by animateColorAsState(
        targetValue = if (selected) cs.primary else ext.secondaryText,
        animationSpec = if (animationsEnabled) ExpressiveMotionSpecs.fastSpring<Color>() else snap<Color>(),
        label = "dolbyTileGlyph",
    )

    Card(
        onClick = onClick,
        interactionSource = interactionSource,
        modifier = modifier
            .height(94.dp)
            .expressivePressScale(interactionSource, pressedScale = 0.96f),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
        ) {
            // Top-left active indicator dot
            if (selected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(cs.primary),
                )
            }

            // Top-right profile glyph
            ProfileTileGlyph(
                profileKey = key,
                tint = glyphColor,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(22.dp),
            )

            // Bottom-left profile title
            Text(
                text = displayTitle,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun ProfileTileGlyph(
    profileKey: String,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.09f, cap = StrokeCap.Round)
        when {
            profileKey.contains("movie") -> {
                drawRoundRect(tint, Offset(w * 0.1f, h * 0.2f), Size(w * 0.8f, h * 0.62f), CornerRadius(w * 0.16f), style = stroke)
                drawLine(tint, Offset(w * 0.1f, h * 0.4f), Offset(w * 0.9f, h * 0.4f), strokeWidth = w * 0.08f)
            }
            profileKey.contains("music") -> {
                drawCircle(tint, radius = w * 0.14f, center = Offset(w * 0.3f, h * 0.72f))
                drawCircle(tint, radius = w * 0.14f, center = Offset(w * 0.72f, h * 0.64f))
                drawLine(tint, Offset(w * 0.42f, h * 0.72f), Offset(w * 0.42f, h * 0.22f), strokeWidth = w * 0.09f, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.84f, h * 0.64f), Offset(w * 0.84f, h * 0.16f), strokeWidth = w * 0.09f, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.42f, h * 0.22f), Offset(w * 0.84f, h * 0.16f), strokeWidth = w * 0.11f, cap = StrokeCap.Round)
            }
            profileKey.contains("game") -> {
                drawRoundRect(tint, Offset(w * 0.08f, h * 0.28f), Size(w * 0.84f, h * 0.46f), CornerRadius(w * 0.23f), style = stroke)
                drawLine(tint, Offset(w * 0.28f, h * 0.42f), Offset(w * 0.28f, h * 0.60f), strokeWidth = w * 0.08f, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.19f, h * 0.51f), Offset(w * 0.37f, h * 0.51f), strokeWidth = w * 0.08f, cap = StrokeCap.Round)
                drawCircle(tint, radius = w * 0.06f, center = Offset(w * 0.66f, h * 0.46f))
                drawCircle(tint, radius = w * 0.06f, center = Offset(w * 0.76f, h * 0.56f))
            }
            profileKey.contains("custom") || profileKey.contains("voice") -> {
                drawLine(tint, Offset(w * 0.15f, h * 0.28f), Offset(w * 0.85f, h * 0.28f), strokeWidth = w * 0.08f, cap = StrokeCap.Round)
                drawCircle(tint, radius = w * 0.10f, center = Offset(w * 0.35f, h * 0.28f))
                drawLine(tint, Offset(w * 0.15f, h * 0.52f), Offset(w * 0.85f, h * 0.52f), strokeWidth = w * 0.08f, cap = StrokeCap.Round)
                drawCircle(tint, radius = w * 0.10f, center = Offset(w * 0.68f, h * 0.52f))
                drawLine(tint, Offset(w * 0.15f, h * 0.76f), Offset(w * 0.85f, h * 0.76f), strokeWidth = w * 0.08f, cap = StrokeCap.Round)
                drawCircle(tint, radius = w * 0.10f, center = Offset(w * 0.44f, h * 0.76f))
            }
            else -> {
                drawCircle(tint, radius = w * 0.16f, center = Offset(w * 0.5f, h * 0.5f))
                drawCircle(tint, radius = w * 0.38f, center = Offset(w * 0.5f, h * 0.5f), style = stroke)
            }
        }
    }
}
