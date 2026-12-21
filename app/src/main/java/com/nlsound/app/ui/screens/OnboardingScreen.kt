package com.nlsound.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.AppUiState
import com.nlsound.app.ui.components.AdaptiveContentContainer
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.BentoCard
import com.nlsound.app.ui.components.ExpressiveActionButtonGroup
import com.nlsound.app.ui.components.ExpressiveActionItem
import com.nlsound.app.ui.components.ExpressiveButtonStyle
import com.nlsound.app.ui.components.ExpressiveLoadingIndicator
import com.nlsound.app.ui.components.PredictiveBackDrillHost
import com.nlsound.app.ui.components.NLMonogramLogo
import com.nlsound.app.ui.components.StatusPill
import com.nlsound.app.ui.components.ThemeStudioCard
import com.nlsound.app.ui.components.TonalIconContainer
import com.nlsound.app.ui.components.expressiveBrandMonogramShape
import androidx.compose.foundation.interaction.MutableInteractionSource
import com.nlsound.app.ui.components.expressive.ExpressivePressScale
import com.nlsound.app.ui.components.expressive.expressivePressScale
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.components.rememberSystemAnimationsEnabled
import com.nlsound.app.ui.components.themePresetTitleRes
import com.nlsound.app.ui.theme.AppThemeMode
import com.nlsound.app.ui.theme.AppThemePreset
import com.nlsound.app.ui.theme.LocalStatusPalette
import com.nlsound.app.ui.theme.tabularMono

private const val ONBOARDING_STEP_COUNT = 4

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun OnboardingScreen(
    uiState: AppUiState,
    isDolbyDetected: Boolean,
    onSetLanguageTag: (String) -> Unit,
    onSetThemeMode: (AppThemeMode) -> Unit,
    onSetThemePreset: (AppThemePreset) -> Unit,
    onRescanHardware: () -> Unit,
    onFinish: () -> Unit,
) {
    val haptics = rememberAppHaptics()
    val animationsEnabled = rememberSystemAnimationsEnabled()
    val motion = MaterialTheme.motionScheme
    var step by rememberSaveable { mutableIntStateOf(0) }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        AdaptiveContentContainer {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
            ) {
                // Top step progress pills + Skip
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        for (idx in 0 until ONBOARDING_STEP_COUNT) {
                            val active = idx <= step
                            val barColor by animateColorAsState(
                                targetValue = if (active) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHighest
                                },
                                animationSpec = if (animationsEnabled) motion.fastEffectsSpec<Color>() else snap<Color>(),
                                label = "onbStepBar$idx",
                            )
                            Box(
                                modifier = Modifier
                                    .weight(if (idx == step) 1.6f else 1f)
                                    .height(5.dp)
                                    .clip(CircleShape)
                                    .background(barColor),
                            )
                        }
                    }

                    if (step < ONBOARDING_STEP_COUNT - 1) {
                        val skipInteraction = remember { MutableInteractionSource() }
                        TextButton(
                            onClick = {
                                haptics.click()
                                onFinish()
                            },
                            interactionSource = skipInteraction,
                            modifier = Modifier.expressivePressScale(skipInteraction, pressedScale = ExpressivePressScale.COMPACT),
                        ) {
                            Text(
                                text = stringResource(R.string.onboarding_skip),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    } else {
                        Spacer(Modifier.height(40.dp))
                    }
                }

                Spacer(Modifier.height(8.dp))

                // Main step content
                PredictiveBackDrillHost(
                    current = step,
                    canGoBack = step > 0,
                    backTarget = (step - 1).coerceAtLeast(0),
                    onBackCommit = { step = (step - 1).coerceAtLeast(0) },
                    isForward = { from, to -> to >= from },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) { activeStep ->
                    when (activeStep) {
                        0 -> OnboardingWelcomeLanguageStep(
                            currentLanguageTag = uiState.languageTag,
                            onSelectLanguage = { tag ->
                                haptics.click()
                                onSetLanguageTag(tag)
                            },
                        )
                        1 -> OnboardingHardwareCheckStep(
                            uiState = uiState,
                            isDolbyDetected = isDolbyDetected,
                            onRescan = {
                                haptics.click()
                                onRescanHardware()
                            },
                        )
                        2 -> OnboardingAppearanceStep(
                            themeMode = uiState.themeMode,
                            themePreset = uiState.themePreset,
                            onSetThemeMode = onSetThemeMode,
                            onSetThemePreset = onSetThemePreset,
                        )
                        else -> OnboardingReadyStep(
                            uiState = uiState,
                            isDolbyDetected = isDolbyDetected,
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Bottom navigation action group
                val actions = if (step == 0) {
                    listOf(
                        ExpressiveActionItem(
                            label = stringResource(R.string.onboarding_next),
                            style = ExpressiveButtonStyle.FILLED,
                            onClick = { step = 1 },
                        ),
                    )
                } else if (step < ONBOARDING_STEP_COUNT - 1) {
                    listOf(
                        ExpressiveActionItem(
                            label = stringResource(R.string.action_back),
                            style = ExpressiveButtonStyle.TONAL,
                            weight = 0.62f,
                            onClick = { step -= 1 },
                        ),
                        ExpressiveActionItem(
                            label = stringResource(R.string.onboarding_next),
                            style = ExpressiveButtonStyle.FILLED,
                            onClick = { step += 1 },
                        ),
                    )
                } else {
                    listOf(
                        ExpressiveActionItem(
                            label = stringResource(R.string.action_back),
                            style = ExpressiveButtonStyle.TONAL,
                            weight = 0.58f,
                            onClick = { step -= 1 },
                        ),
                        ExpressiveActionItem(
                            label = stringResource(R.string.onboarding_finish),
                            style = ExpressiveButtonStyle.FILLED,
                            onClick = onFinish,
                        ),
                    )
                }

                ExpressiveActionButtonGroup(
                    items = actions,
                    height = 50.dp,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OnboardingWelcomeLanguageStep(
    currentLanguageTag: String,
    onSelectLanguage: (String) -> Unit,
) {
    val animationsEnabled = rememberSystemAnimationsEnabled()
    val motion = MaterialTheme.motionScheme
    val languages = remember {
        listOf(
            Triple("ru", "Русский", "Интерфейс на русском языке"),
            Triple("en", "English", "English interface"),
            Triple("zh-CN", "中文", "简体中文界面"),
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(8.dp))

        // Signature NL brand seal (Cookie9Sided reserved for brand mark)
        Box(
            modifier = Modifier.size(92.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(expressiveBrandMonogramShape())
                    .background(MaterialTheme.colorScheme.primaryContainer),
            )
            NLMonogramLogo(
                size = 62.dp,
                showBadgeBackground = false,
                monogramColor = MaterialTheme.colorScheme.onPrimaryContainer,
                accentColor = MaterialTheme.colorScheme.primary,
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(R.string.onboarding_welcome_title),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.onboarding_welcome_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }

        Spacer(Modifier.height(4.dp))

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.onboarding_choose_language),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 4.dp),
            )

            languages.forEach { (tag, title, subtitle) ->
                val selected = currentLanguageTag.equals(tag, ignoreCase = true)
                val bgColor by animateColorAsState(
                    targetValue = if (selected) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainer
                    },
                    animationSpec = if (animationsEnabled) motion.fastEffectsSpec<Color>() else snap<Color>(),
                    label = "onbLangBg_$tag",
                )
                val langInteraction = remember(tag) { MutableInteractionSource() }
                Card(
                    onClick = { onSelectLanguage(tag) },
                    interactionSource = langInteraction,
                    shape = MaterialTheme.shapes.extraLarge,
                    colors = CardDefaults.cardColors(containerColor = bgColor),
                    border = if (selected) BorderStroke(1.8.dp, MaterialTheme.colorScheme.primary) else null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .expressivePressScale(langInteraction, pressedScale = ExpressivePressScale.CARD),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.size(40.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = tag.substringBefore("-").uppercase(),
                                    style = MaterialTheme.typography.labelMedium.tabularMono(),
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.78f)
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                        if (selected) {
                            Icon(
                                imageVector = AppIcons.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OnboardingHardwareCheckStep(
    uiState: AppUiState,
    isDolbyDetected: Boolean,
    onRescan: () -> Unit,
) {
    val palette = LocalStatusPalette.current
    val hw = uiState.hardware
    val deviceTitle = hw.marketName.ifBlank { hw.model }.ifBlank { hw.deviceCodename }
    val codecLabel = hw.codecChip?.let { "${it.vendorName} ${it.chipModel}".trim() }
        ?.takeIf { it.isNotBlank() }
        ?: hw.codecVendor.name
    val ampLabel = hw.ampChip?.let { "${it.vendorName} ${it.chipModel}".trim() }
        ?.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.onboarding_hw_integrated)
    val configCount = hw.inventory.mixerPaths.size +
        hw.inventory.audioPolicies.size +
        hw.inventory.audioEffectsXml.size +
        hw.inventory.resourceManagers.size

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(R.string.onboarding_hw_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
            )
            Text(
                text = stringResource(R.string.onboarding_hw_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        BentoCard(
            modifier = Modifier.fillMaxWidth(),
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f),
                    ) {
                        TonalIconContainer(
                            icon = AppIcons.Memory,
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            size = 42.dp,
                            iconSize = 20.dp,
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = deviceTitle,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = listOf(hw.socPlatform, hw.deviceCodename)
                                    .filter { it.isNotBlank() }
                                    .joinToString(" · "),
                                style = MaterialTheme.typography.labelMedium.tabularMono(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    if (uiState.isScanningHardware) {
                        ExpressiveLoadingIndicator(size = 26.dp, contained = false)
                    } else {
                        StatusPill(
                            text = stringResource(R.string.onboarding_hw_verified),
                            color = palette.ok,
                            containerColor = palette.okContainer,
                            leadingIcon = AppIcons.Check,
                        )
                    }
                }

                Spacer(Modifier.height(6.dp))

                OnboardingSpecRow(
                    icon = AppIcons.GraphicEq,
                    label = stringResource(R.string.onboarding_hw_codec),
                    value = codecLabel,
                )
                OnboardingSpecRow(
                    icon = AppIcons.Speaker,
                    label = stringResource(R.string.onboarding_hw_amp),
                    value = ampLabel,
                )
                OnboardingSpecRow(
                    icon = AppIcons.SurroundSound,
                    label = stringResource(R.string.nav_dolby),
                    value = stringResource(
                        if (isDolbyDetected) R.string.onboarding_hw_dolby_yes
                        else R.string.onboarding_hw_dolby_no,
                    ),
                )
                OnboardingSpecRow(
                    icon = AppIcons.Layers,
                    label = stringResource(R.string.onboarding_hw_configs),
                    value = stringResource(
                        R.string.onboarding_hw_configs_val,
                        configCount,
                        hw.inventory.acdbFiles.size,
                    ),
                )
                OnboardingSpecRow(
                    icon = AppIcons.Shield,
                    label = stringResource(R.string.onboarding_hw_root),
                    value = listOf(uiState.rootStatus.managerType.name, uiState.rootStatus.managerVersion)
                        .filter { it.isNotBlank() }
                        .joinToString(" "),
                )
            }
        }

        ExpressiveActionButtonGroup(
            items = listOf(
                ExpressiveActionItem(
                    label = stringResource(R.string.action_rescan),
                    style = ExpressiveButtonStyle.TONAL,
                    enabled = !uiState.isScanningHardware,
                    onClick = onRescan,
                ),
            ),
            height = 44.dp,
        )
    }
}

@Composable
private fun OnboardingSpecRow(
    icon: ImageVector,
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge.tabularMono(),
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun OnboardingAppearanceStep(
    themeMode: AppThemeMode,
    themePreset: AppThemePreset,
    onSetThemeMode: (AppThemeMode) -> Unit,
    onSetThemePreset: (AppThemePreset) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(R.string.onboarding_theme_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
            )
            Text(
                text = stringResource(R.string.onboarding_theme_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        ThemeStudioCard(
            themeMode = themeMode,
            themePreset = themePreset,
            onSetThemeMode = onSetThemeMode,
            onSetThemePreset = onSetThemePreset,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OnboardingReadyStep(
    uiState: AppUiState,
    isDolbyDetected: Boolean,
) {
    val palette = LocalStatusPalette.current
    val animationsEnabled = rememberSystemAnimationsEnabled()
    val motion = MaterialTheme.motionScheme
    val emblemScale = remember { Animatable(if (animationsEnabled) 0.55f else 1f) }

    LaunchedEffect(Unit) {
        if (animationsEnabled) {
            emblemScale.animateTo(
                targetValue = 1f,
                animationSpec = motion.defaultSpatialSpec<Float>(),
            )
        }
    }

    val langDisplay = when {
        uiState.languageTag.equals("ru", ignoreCase = true) -> "Русский"
        uiState.languageTag.equals("zh-CN", ignoreCase = true) -> "中文"
        else -> "English"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(16.dp))

        Box(
            modifier = Modifier
                .size(92.dp)
                .graphicsLayer {
                    scaleX = emblemScale.value
                    scaleY = emblemScale.value
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(92.dp)
                    .clip(CircleShape)
                    .background(palette.okContainer.copy(alpha = 0.5f)),
            )
            Surface(
                shape = CircleShape,
                color = palette.okContainer,
                modifier = Modifier.size(68.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = AppIcons.Check,
                        contentDescription = null,
                        tint = palette.ok,
                        modifier = Modifier.size(34.dp),
                    )
                }
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(R.string.onboarding_ready_title),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.onboarding_ready_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }

        BentoCard(
            modifier = Modifier.fillMaxWidth(),
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OnboardingSpecRow(
                    icon = AppIcons.Language,
                    label = stringResource(R.string.settings_language_label),
                    value = langDisplay,
                )
                OnboardingSpecRow(
                    icon = AppIcons.Palette,
                    label = stringResource(R.string.settings_theme_studio_title),
                    value = stringResource(themePresetTitleRes(uiState.themePreset)),
                )
                OnboardingSpecRow(
                    icon = AppIcons.SurroundSound,
                    label = stringResource(R.string.nav_dolby),
                    value = stringResource(
                        if (isDolbyDetected) R.string.onboarding_hw_dolby_yes
                        else R.string.onboarding_hw_dolby_no,
                    ),
                )
            }
        }

        Surface(
            shape = MaterialTheme.shapes.large,
            color = palette.okContainer.copy(alpha = 0.7f),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = AppIcons.Shield,
                    contentDescription = null,
                    tint = palette.ok,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.plan_auto_backup_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}
