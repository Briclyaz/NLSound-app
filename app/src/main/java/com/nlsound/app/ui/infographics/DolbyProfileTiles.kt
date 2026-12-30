package com.nlsound.app.ui.infographics

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.daxtune.core.model.DaxProfile
import com.daxtune.core.model.DaxTuning
import com.nlsound.app.R
import com.nlsound.app.ui.components.AppAdaptiveBottomSheet
import com.nlsound.app.ui.components.expressive.BadgeTone
import com.nlsound.app.ui.components.expressive.ExpressiveCard
import com.nlsound.app.ui.components.expressive.ExpressiveExpandChevron
import com.nlsound.app.ui.components.expressive.ExpressiveExpandable
import com.nlsound.app.ui.components.expressive.ExpressivePressScale
import com.nlsound.app.ui.components.expressive.SegmentedPillBar
import com.nlsound.app.ui.components.expressive.StatusBadge
import com.nlsound.app.ui.components.expressive.expressivePressScale
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.components.rememberSystemAnimationsEnabled
import com.nlsound.app.ui.theme.extendedColors
import com.nlsound.app.ui.theme.tabularMono

private val NATIVE_DOLBY_TILE_PACKAGES = listOf(
    "com.oplus.audio.effectcenter",
    "com.dolby.daxappui",
    "com.android.settings",
)

@Volatile
private var cachedDolbyTilePackage: String? = null

@Volatile
private var dolbyTilePackageResolved: Boolean = false

private fun loadNativeDolbyTileBitmap(context: Context, profileName: String): ImageBitmap? {
    val key = profileName.lowercase()
    val resName = when {
        key.contains("dynamic") || key.contains("smart") || key.contains("intel") -> "dolby_mode_intelligence"
        key.contains("movie") || key.contains("cinema") || key.contains("video") -> "dolby_mode_movie"
        key.contains("music") -> "dolby_mode_music"
        key.contains("game") -> "dolby_mode_game"
        key.contains("room") -> "dolby_mode_room"
        key.contains("commute") -> "dolby_mode_commute"
        key.contains("plane") -> "dolby_mode_plane"
        key.contains("street") -> "dolby_mode_street"
        else -> return null
    }
    return runCatching {
        val pm = context.packageManager
        val pkg = if (dolbyTilePackageResolved) {
            cachedDolbyTilePackage ?: return null
        } else {
            val found = NATIVE_DOLBY_TILE_PACKAGES.firstOrNull { candidate ->
                runCatching {
                    val res = pm.getResourcesForApplication(candidate)
                    res.getIdentifier(resName, "drawable", candidate) != 0
                }.getOrDefault(false)
            }
            if (found != null) {
                cachedDolbyTilePackage = found
                dolbyTilePackageResolved = true
            }
            found ?: return null
        }
        val res = pm.getResourcesForApplication(pkg)
        val id = res.getIdentifier(resName, "drawable", pkg)
        if (id == 0) return null
        val drawable = res.getDrawable(id, null) ?: return null
        val w = drawable.intrinsicWidth.takeIf { it > 0 } ?: 420
        val h = drawable.intrinsicHeight.takeIf { it > 0 } ?: 240
        val scale = minOf(1f, 480f / maxOf(w, h).toFloat())
        val bw = (w * scale).toInt().coerceAtLeast(64)
        val bh = (h * scale).toInt().coerceAtLeast(64)
        val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(bmp)
        drawable.setBounds(0, 0, bw, bh)
        drawable.draw(canvas)
        bmp.asImageBitmap()
    }.getOrNull()
}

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

    Column {
        ExpressiveCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                        options = listOf(stringResource(R.string.pipeline_out_speaker), stringResource(R.string.dax_endpoint_headphone)),
                        selectedIndex = if (selectedEndpoint == "headphone") 1 else 0,
                        onSelected = { idx -> onSelectEndpoint(if (idx == 1) "headphone" else "speaker") },
                        height = 38.dp,
                    )
                }

                if (matchingTunings.isNotEmpty()) {
                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.extendedColors.dividerSubtle)
                    val tuningRowInteraction = remember { MutableInteractionSource() }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .expressivePressScale(
                                tuningRowInteraction,
                                enabled = matchingTunings.size > 1,
                                pressedScale = ExpressivePressScale.CARD,
                            )
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(
                                enabled = matchingTunings.size > 1,
                                interactionSource = tuningRowInteraction,
                                indication = null,
                            ) {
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
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                                ) {
                                    Text(
                                        text = matchingTunings.size.toString(),
                                        style = MaterialTheme.typography.labelMedium.tabularMono(),
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                    ExpressiveExpandChevron(
                                        expanded = showTuningSheet,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        size = 16.dp,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        ExpressiveCard(
            onClick = { showProfileTiles = !showProfileTiles },
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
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

        ExpressiveExpandable(visible = showProfileTiles) {
            Box(modifier = Modifier.padding(top = 10.dp)) {
                DolbyProfileTilesGrid(
                    profiles = profiles,
                    selectedProfileId = selectedProfileId,
                    showUnusedProfiles = showUnusedProfiles,
                    onSelectProfile = onSelectProfile,
                )
            }
        }
    }

    if (showTuningSheet) {
        AppAdaptiveBottomSheet(
            onDismissRequest = { showTuningSheet = false },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(R.string.dax_tuner_pick_tuning_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 4.dp))
                matchingTunings.forEach { tuning ->
                    val isSelected = tuning.name == selectedTuningName
                    val itemInteraction = remember(tuning.name) { MutableInteractionSource() }
                    Surface(
                        onClick = {
                            haptics.click()
                            onSelectTuning(tuning.name)
                            showTuningSheet = false
                        },
                        interactionSource = itemInteraction,
                        shape = MaterialTheme.shapes.large,
                        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                        border = if (isSelected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else BorderStroke(1.dp, MaterialTheme.extendedColors.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .expressivePressScale(itemInteraction, pressedScale = ExpressivePressScale.CARD),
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
                                StatusBadge(
                                    text = stringResource(R.string.dax_tuning_badge_active),
                                    tone = BadgeTone.PRIMARY,
                                    showDot = true,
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
private fun DolbyProfileTileCard(
    profile: DaxProfile,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val nativeBitmap = remember(profile.name) { loadNativeDolbyTileBitmap(context, profile.name) }
    val displayTitle = localizedDolbyProfileName(profile.name)
    val interactionSource = remember { MutableInteractionSource() }
    val animationsEnabled = rememberSystemAnimationsEnabled()

    val scheme = MaterialTheme.colorScheme
    val ext = MaterialTheme.extendedColors
    val isDark = scheme.background.luminance() < 0.5f
    val key = profile.name.lowercase()
    val (baseStart, baseEnd, accent) = when {
        key.contains("dynamic") || key.contains("smart") ->
            Triple(scheme.primaryContainer, scheme.tertiaryContainer, scheme.primary)
        key.contains("movie") ->
            Triple(scheme.tertiaryContainer, scheme.secondaryContainer, scheme.tertiary)
        key.contains("game") ->
            Triple(scheme.secondaryContainer, lerp(scheme.primaryContainer, scheme.surfaceContainerHigh, 0.35f), scheme.secondary)
        else ->
            Triple(scheme.primaryContainer, scheme.secondaryContainer, scheme.primary)
    }

    val targetStart = when {
        isDark && selected -> lerp(baseStart, accent, 0.14f)
        isDark -> lerp(baseStart, scheme.surfaceContainerLow, 0.28f)
        selected -> baseStart
        else -> lerp(baseStart, scheme.surfaceContainerLow, 0.30f)
    }
    val targetEnd = when {
        isDark && selected -> lerp(baseEnd, scheme.surfaceContainerLow, 0.10f)
        isDark -> lerp(baseEnd, scheme.surfaceContainerLow, 0.42f)
        selected -> lerp(baseEnd, accent, 0.10f)
        else -> lerp(baseEnd, scheme.surfaceContainerLow, 0.45f)
    }

    val colorSpec = if (animationsEnabled) MaterialTheme.motionScheme.fastEffectsSpec<Color>() else snap()
    val gradStart by animateColorAsState(targetValue = targetStart, animationSpec = colorSpec, label = "dolbyTileGradStart")
    val gradEnd by animateColorAsState(targetValue = targetEnd, animationSpec = colorSpec, label = "dolbyTileGradEnd")
    val borderColor by animateColorAsState(
        targetValue = if (selected) scheme.primary else ext.cardBorder,
        animationSpec = colorSpec,
        label = "dolbyTileBorder",
    )

    val glyphColor = accent.copy(alpha = if (selected) 0.45f else 0.30f)
    val titleColor = if (nativeBitmap != null) Color.White else scheme.onSurface

    Card(
        onClick = onClick,
        interactionSource = interactionSource,
        modifier = modifier
            .height(92.dp)
            .expressivePressScale(interactionSource, pressedScale = ExpressivePressScale.CARD),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(if (selected) 2.dp else 1.dp, borderColor),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (nativeBitmap != null) {
                Image(
                    bitmap = nativeBitmap,
                    contentDescription = displayTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.linearGradient(listOf(gradStart, gradEnd))),
                ) {
                    FallbackProfileGlyph(
                        profileKey = key,
                        glyphColor = glyphColor,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(12.dp)
                            .size(34.dp),
                    )
                }
            }

            if (nativeBitmap != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .align(Alignment.BottomCenter)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, scheme.scrim.copy(alpha = 0.68f)))),
                )
            }

            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (selected) {
                    Surface(shape = RoundedCornerShape(50), color = scheme.primary) {
                        Box(modifier = Modifier.size(10.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun FallbackProfileGlyph(
    profileKey: String,
    glyphColor: Color = Color.White.copy(alpha = 0.85f),
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val c = glyphColor
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.10f, cap = StrokeCap.Round)
        when {
            profileKey.contains("movie") -> {
                drawRoundRect(c, Offset(w * 0.1f, h * 0.2f), Size(w * 0.8f, h * 0.62f), CornerRadius(w * 0.16f), style = stroke)
                drawLine(c, Offset(w * 0.1f, h * 0.4f), Offset(w * 0.9f, h * 0.4f), strokeWidth = w * 0.09f)
            }
            profileKey.contains("music") -> {
                drawCircle(c, radius = w * 0.15f, center = Offset(w * 0.3f, h * 0.72f))
                drawCircle(c, radius = w * 0.15f, center = Offset(w * 0.72f, h * 0.64f))
                drawLine(c, Offset(w * 0.42f, h * 0.72f), Offset(w * 0.42f, h * 0.22f), strokeWidth = w * 0.10f, cap = StrokeCap.Round)
                drawLine(c, Offset(w * 0.84f, h * 0.64f), Offset(w * 0.84f, h * 0.16f), strokeWidth = w * 0.10f, cap = StrokeCap.Round)
                drawLine(c, Offset(w * 0.42f, h * 0.22f), Offset(w * 0.84f, h * 0.16f), strokeWidth = w * 0.12f, cap = StrokeCap.Round)
            }
            profileKey.contains("game") -> {
                drawRoundRect(c, Offset(w * 0.08f, h * 0.28f), Size(w * 0.84f, h * 0.46f), CornerRadius(w * 0.23f), style = stroke)
                drawLine(c, Offset(w * 0.28f, h * 0.42f), Offset(w * 0.28f, h * 0.60f), strokeWidth = w * 0.09f, cap = StrokeCap.Round)
                drawLine(c, Offset(w * 0.19f, h * 0.51f), Offset(w * 0.37f, h * 0.51f), strokeWidth = w * 0.09f, cap = StrokeCap.Round)
                drawCircle(c, radius = w * 0.06f, center = Offset(w * 0.66f, h * 0.46f))
                drawCircle(c, radius = w * 0.06f, center = Offset(w * 0.76f, h * 0.56f))
            }
            else -> {
                drawCircle(c, radius = w * 0.18f, center = Offset(w * 0.5f, h * 0.5f))
                drawCircle(c, radius = w * 0.38f, center = Offset(w * 0.5f, h * 0.5f), style = stroke)
            }
        }
    }
}
