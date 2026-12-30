package com.nlsound.app.ui.screens

import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.AppUiState
import com.nlsound.app.ui.MainViewModel
import com.nlsound.app.ui.OnboardingLaunchMode
import com.nlsound.app.ui.TweakInspectId
import com.nlsound.app.ui.components.AdaptiveContentContainer
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.BentoCard
import com.nlsound.app.ui.components.ExpressiveActionButtonGroup
import com.nlsound.app.ui.components.ExpressiveActionItem
import com.nlsound.app.ui.components.ExpressiveButtonStyle
import com.nlsound.app.ui.components.ExpressiveLoadingIndicator
import com.nlsound.app.ui.components.NLMonogramLogo
import com.nlsound.app.ui.components.PredictiveBackDrillHost
import com.nlsound.app.ui.components.ThemeStudioCard
import com.nlsound.app.ui.components.TonalIconContainer
import com.nlsound.app.ui.components.expressive.BadgeTone
import com.nlsound.app.ui.components.expressive.ExpressivePressScale
import com.nlsound.app.ui.components.expressive.StatusBadge
import com.nlsound.app.ui.components.expressive.expressivePressScale
import com.nlsound.app.ui.components.expressiveBrandMonogramShape
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.components.rememberSystemAnimationsEnabled
import com.nlsound.app.ui.theme.AppThemeMode
import com.nlsound.app.ui.theme.AppThemePreset
import com.nlsound.app.ui.theme.LocalStatusPalette
import com.nlsound.core.audio.OnboardingWizardPlanner
import com.nlsound.core.audio.PcmOutputRoute
import com.nlsound.core.audio.TweakConfig

private const val STAGE_QUICK_START = 0
private const val STAGE_HARDWARE_GUIDE = 1
private const val STAGE_TELEMETRY = 2
private const val STAGE_DISCLAIMER = 3
private const val STAGE_PATH_CHOICE = 4
private const val STAGE_AUDIO_BASE = 100
private const val STAGE_SUMMARY = 200

/**
 * Setup Wizard 2.0 (merged v2.1 cold-start Disclaimer Gate + Onboarding 2.0 Audio Wizard).
 *
 * Supports three entry modes via [AppUiState.onboardingMode]:
 * - [OnboardingLaunchMode.FULL_COLD_START]: Quick Start (Language+Theme) -> Hardware Proof & Guide
 *   -> Anonymous Telemetry Notice & Opt-out -> Mandatory Disclaimer Gate (non-bypassable)
 *   -> Path Choice -> Optional 6-step Audio Wizard / 1-tap Smart Hi-Fi.
 * - [OnboardingLaunchMode.DISCLAIMER_ONLY]: Upgrading user with onboarding already completed -> single
 *   non-bypassable Disclaimer Gate, then enters MAIN immediately.
 * - [OnboardingLaunchMode.REOPENED_FROM_SETTINGS]: Re-opened after disclaimer acceptance -> Hardware & Guide
 *   and Path Choice without forcing disclaimer re-entry.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun OnboardingScreen(
    uiState: AppUiState,
    isDolbyDetected: Boolean,
    onSetLanguageTag: (String) -> Unit,
    onSetThemeMode: (AppThemeMode) -> Unit,
    onSetThemePreset: (AppThemePreset) -> Unit,
    onSetTelemetrySelection: (Boolean) -> Unit = {},
    onConfirmTelemetry: (Boolean) -> Unit = {},
    onRescanHardware: () -> Unit,
    onInspectTweak: (TweakInspectId) -> Unit,
    onCheckRemoteAcdb: () -> Unit,
    onAcceptDisclaimer: () -> Unit,
    onFinish: (applyDraft: TweakConfig?, openPlanSheet: Boolean) -> Unit,
) {
    val haptics = rememberAppHaptics()
    val animationsEnabled = rememberSystemAnimationsEnabled()
    val motion = MaterialTheme.motionScheme
    val launchMode = uiState.onboardingMode
    val disclaimerAccepted = uiState.disclaimerAcceptedVersion >= MainViewModel.CURRENT_DISCLAIMER_VERSION

    val initialStage = when (launchMode) {
        OnboardingLaunchMode.DISCLAIMER_ONLY -> STAGE_DISCLAIMER
        OnboardingLaunchMode.REOPENED_FROM_SETTINGS -> STAGE_HARDWARE_GUIDE
        OnboardingLaunchMode.FULL_COLD_START -> STAGE_QUICK_START
    }

    var stage by rememberSaveable(launchMode) { mutableIntStateOf(initialStage) }
    var wizardDraft by remember { mutableStateOf(uiState.draftConfig) }
    var enteredViaSmartHifi by rememberSaveable { mutableStateOf(false) }

    val wizardPlan = remember(uiState.hardware, isDolbyDetected, wizardDraft) {
        OnboardingWizardPlanner.analyze(
            hw = uiState.hardware,
            isDolbyDetected = isDolbyDetected,
            currentDraft = wizardDraft,
        )
    }
    val audioSteps = wizardPlan.visibleSteps

    val expectedDisclaimerPhrase = stringResource(R.string.wizard_disclaimer_phrase)
    val disclaimerInputState = rememberTextFieldState()
    val disclaimerValid = OnboardingWizardPlanner.isDisclaimerPhraseValid(
        input = disclaimerInputState.text.toString(),
        expectedPhrase = expectedDisclaimerPhrase,
    )

    fun previousStageFor(current: Int): Int? = when {
        launchMode == OnboardingLaunchMode.DISCLAIMER_ONLY -> null
        current == STAGE_QUICK_START -> null
        current == STAGE_HARDWARE_GUIDE -> if (launchMode == OnboardingLaunchMode.FULL_COLD_START) STAGE_QUICK_START else null
        current == STAGE_TELEMETRY -> STAGE_HARDWARE_GUIDE
        current == STAGE_DISCLAIMER -> if (launchMode == OnboardingLaunchMode.FULL_COLD_START) STAGE_TELEMETRY else STAGE_HARDWARE_GUIDE
        current == STAGE_PATH_CHOICE -> if (launchMode == OnboardingLaunchMode.REOPENED_FROM_SETTINGS) STAGE_HARDWARE_GUIDE else null
        current >= STAGE_AUDIO_BASE && current < STAGE_SUMMARY -> {
            val idx = current - STAGE_AUDIO_BASE
            if (idx > 0) STAGE_AUDIO_BASE + idx - 1 else STAGE_PATH_CHOICE
        }
        current == STAGE_SUMMARY -> {
            if (enteredViaSmartHifi || audioSteps.isEmpty()) STAGE_PATH_CHOICE
            else STAGE_AUDIO_BASE + (audioSteps.size - 1)
        }
        else -> null
    }

    val backTarget = previousStageFor(stage)

    // Block system back on mandatory non-bypassable stages (Disclaimer Gate / Cold Start root)
    val rootBackNavState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = rootBackNavState,
        isBackEnabled = backTarget == null,
        onBackCompleted = {
            if (launchMode == OnboardingLaunchMode.REOPENED_FROM_SETTINGS && disclaimerAccepted) {
                onFinish(null, false)
            }
            // Otherwise intentionally consume back so Disclaimer Gate / mandatory cold-start cannot be bypassed into MAIN.
        },
    )

    // Progress bar calculation
    val (progressIndex, progressTotal) = when {
        launchMode == OnboardingLaunchMode.DISCLAIMER_ONLY -> 0 to 1
        stage < STAGE_AUDIO_BASE -> {
            val phaseStages = if (launchMode == OnboardingLaunchMode.REOPENED_FROM_SETTINGS) {
                listOf(STAGE_HARDWARE_GUIDE, STAGE_PATH_CHOICE)
            } else {
                listOf(STAGE_QUICK_START, STAGE_HARDWARE_GUIDE, STAGE_TELEMETRY, STAGE_DISCLAIMER, STAGE_PATH_CHOICE)
            }
            phaseStages.indexOf(stage).coerceAtLeast(0) to phaseStages.size
        }
        stage == STAGE_SUMMARY -> audioSteps.size to (audioSteps.size + 1)
        else -> (stage - STAGE_AUDIO_BASE).coerceIn(0, audioSteps.size) to (audioSteps.size + 1)
    }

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
                    .imePadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
            ) {
                // Top progress pills + optional close button (ONLY when reopened from Settings after consent)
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
                        for (idx in 0 until progressTotal.coerceAtLeast(1)) {
                            val active = idx <= progressIndex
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
                                    .weight(if (idx == progressIndex) 1.6f else 1f)
                                    .height(5.dp)
                                    .clip(CircleShape)
                                    .background(barColor),
                            )
                        }
                    }

                    if (launchMode == OnboardingLaunchMode.REOPENED_FROM_SETTINGS && disclaimerAccepted) {
                        val closeInteraction = remember { MutableInteractionSource() }
                        TextButton(
                            onClick = {
                                haptics.click()
                                onFinish(null, false)
                            },
                            interactionSource = closeInteraction,
                            modifier = Modifier.expressivePressScale(closeInteraction, pressedScale = ExpressivePressScale.COMPACT),
                        ) {
                            Text(
                                text = stringResource(R.string.wizard_reopen_close),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    } else {
                        Spacer(Modifier.height(40.dp))
                    }
                }

                Spacer(Modifier.height(8.dp))

                // Main animated step container with predictive back between internal steps
                PredictiveBackDrillHost(
                    current = stage,
                    canGoBack = backTarget != null,
                    backTarget = backTarget ?: stage,
                    onBackCommit = {
                        backTarget?.let { stage = it }
                    },
                    isForward = { from, to -> to >= from },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) { activeStage ->
                    when {
                        activeStage == STAGE_QUICK_START -> OnboardingQuickStartStep(
                            currentLanguageTag = uiState.languageTag,
                            themeMode = uiState.themeMode,
                            themePreset = uiState.themePreset,
                            onSelectLanguage = { tag ->
                                haptics.click()
                                onSetLanguageTag(tag)
                            },
                            onSetThemeMode = onSetThemeMode,
                            onSetThemePreset = onSetThemePreset,
                        )
                        activeStage == STAGE_HARDWARE_GUIDE -> OnboardingHardwareAndGuideStep(
                            uiState = uiState,
                            isDolbyDetected = isDolbyDetected,
                            onRescan = {
                                haptics.click()
                                onRescanHardware()
                            },
                        )
                        activeStage == STAGE_TELEMETRY -> OnboardingTelemetryStep(
                            telemetryEnabled = uiState.telemetryEnabled,
                            onToggleTelemetry = { enabled ->
                                haptics.toggle(enabled)
                                onSetTelemetrySelection(enabled)
                            },
                        )
                        activeStage == STAGE_DISCLAIMER -> OnboardingDisclaimerGateStep(
                            expectedPhrase = expectedDisclaimerPhrase,
                            inputState = disclaimerInputState,
                            isValid = disclaimerValid,
                        )
                        activeStage == STAGE_PATH_CHOICE -> OnboardingPathChoiceStep(
                            audioStepCount = audioSteps.size,
                            smartHifiChangeCount = OnboardingWizardPlanner
                                .summarizeChangedItems(uiState.activeConfig, wizardPlan.smartHifiConfig).size,
                            onStartGuided = {
                                haptics.click()
                                enteredViaSmartHifi = false
                                wizardDraft = uiState.activeConfig
                                stage = if (audioSteps.isNotEmpty()) STAGE_AUDIO_BASE else STAGE_SUMMARY
                            },
                            onStartSmartHifi = {
                                haptics.click()
                                enteredViaSmartHifi = true
                                wizardDraft = wizardPlan.smartHifiConfig
                                stage = STAGE_SUMMARY
                            },
                            onSkipToStock = {
                                haptics.click()
                                onFinish(null, false)
                            },
                        )
                        activeStage == STAGE_SUMMARY -> WizardSummaryStep(
                            baseConfig = uiState.activeConfig,
                            draft = wizardDraft,
                            plan = wizardPlan,
                            detailedMode = uiState.detailedMode,
                        )
                        activeStage >= STAGE_AUDIO_BASE -> {
                            val idx = (activeStage - STAGE_AUDIO_BASE).coerceIn(0, (audioSteps.size - 1).coerceAtLeast(0))
                            val stepId = audioSteps.getOrNull(idx)
                            if (stepId != null) {
                                WizardAudioStepContent(
                                    stepId = stepId,
                                    stepIndex = idx,
                                    totalSteps = audioSteps.size,
                                    uiState = uiState,
                                    isDolbyDetected = isDolbyDetected,
                                    draft = wizardDraft,
                                    plan = wizardPlan,
                                    onInspectTweak = onInspectTweak,
                                    onCheckRemoteAcdb = onCheckRemoteAcdb,
                                    onUpdateDraft = { transform -> wizardDraft = transform(wizardDraft) },
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Bottom action buttons per stage
                val bottomActions: List<ExpressiveActionItem> = when {
                    stage == STAGE_QUICK_START -> listOf(
                        ExpressiveActionItem(
                            label = stringResource(R.string.onboarding_next),
                            style = ExpressiveButtonStyle.FILLED,
                            onClick = { stage = STAGE_HARDWARE_GUIDE },
                        ),
                    )
                    stage == STAGE_HARDWARE_GUIDE -> buildList {
                        if (backTarget != null) {
                            add(
                                ExpressiveActionItem(
                                    label = stringResource(R.string.action_back),
                                    style = ExpressiveButtonStyle.TONAL,
                                    weight = 0.62f,
                                    onClick = { stage = backTarget },
                                ),
                            )
                        }
                        add(
                            ExpressiveActionItem(
                                label = stringResource(R.string.onboarding_next),
                                style = ExpressiveButtonStyle.FILLED,
                                onClick = {
                                    stage = when {
                                        launchMode == OnboardingLaunchMode.FULL_COLD_START -> STAGE_TELEMETRY
                                        disclaimerAccepted -> STAGE_PATH_CHOICE
                                        else -> STAGE_DISCLAIMER
                                    }
                                },
                            ),
                        )
                    }
                    stage == STAGE_TELEMETRY -> buildList {
                        if (backTarget != null) {
                            add(
                                ExpressiveActionItem(
                                    label = stringResource(R.string.action_back),
                                    style = ExpressiveButtonStyle.TONAL,
                                    weight = 0.62f,
                                    onClick = { stage = backTarget },
                                ),
                            )
                        }
                        add(
                            ExpressiveActionItem(
                                label = stringResource(R.string.onboarding_next),
                                style = ExpressiveButtonStyle.FILLED,
                                onClick = {
                                    onConfirmTelemetry(uiState.telemetryEnabled)
                                    stage = if (disclaimerAccepted) STAGE_PATH_CHOICE else STAGE_DISCLAIMER
                                },
                            ),
                        )
                    }
                    stage == STAGE_DISCLAIMER -> buildList {
                        if (backTarget != null) {
                            add(
                                ExpressiveActionItem(
                                    label = stringResource(R.string.action_back),
                                    style = ExpressiveButtonStyle.TONAL,
                                    weight = 0.56f,
                                    onClick = { stage = backTarget },
                                ),
                            )
                        }
                        add(
                            ExpressiveActionItem(
                                label = stringResource(R.string.wizard_disclaimer_accept),
                                style = ExpressiveButtonStyle.FILLED,
                                enabled = disclaimerValid,
                                onClick = {
                                    onAcceptDisclaimer()
                                    if (launchMode != OnboardingLaunchMode.DISCLAIMER_ONLY) {
                                        stage = STAGE_PATH_CHOICE
                                    }
                                },
                            ),
                        )
                    }
                    stage == STAGE_PATH_CHOICE -> buildList {
                        if (backTarget != null) {
                            add(
                                ExpressiveActionItem(
                                    label = stringResource(R.string.action_back),
                                    style = ExpressiveButtonStyle.TONAL,
                                    onClick = { stage = backTarget },
                                ),
                            )
                        }
                    }
                    stage == STAGE_SUMMARY -> {
                        val hasChanges = OnboardingWizardPlanner
                            .summarizeChangedItems(uiState.activeConfig, wizardDraft).isNotEmpty()
                        buildList {
                            if (backTarget != null) {
                                add(
                                    ExpressiveActionItem(
                                        label = stringResource(R.string.action_back),
                                        style = ExpressiveButtonStyle.TONAL,
                                        weight = 0.48f,
                                        onClick = { stage = backTarget },
                                    ),
                                )
                            }
                            if (hasChanges) {
                                add(
                                    ExpressiveActionItem(
                                        label = stringResource(R.string.wizard_action_save_draft),
                                        style = ExpressiveButtonStyle.TONAL,
                                        weight = 0.72f,
                                        onClick = { onFinish(wizardDraft, false) },
                                    ),
                                )
                                add(
                                    ExpressiveActionItem(
                                        label = stringResource(R.string.wizard_action_apply_plan),
                                        style = ExpressiveButtonStyle.FILLED,
                                        onClick = { onFinish(wizardDraft, true) },
                                    ),
                                )
                            } else {
                                add(
                                    ExpressiveActionItem(
                                        label = stringResource(R.string.wizard_action_open_app),
                                        style = ExpressiveButtonStyle.FILLED,
                                        onClick = { onFinish(null, false) },
                                    ),
                                )
                            }
                        }
                    }
                    stage >= STAGE_AUDIO_BASE -> {
                        val idx = stage - STAGE_AUDIO_BASE
                        val isLastAudio = idx >= audioSteps.size - 1
                        listOf(
                            ExpressiveActionItem(
                                label = stringResource(R.string.action_back),
                                style = ExpressiveButtonStyle.TONAL,
                                weight = 0.62f,
                                onClick = { backTarget?.let { stage = it } },
                            ),
                            ExpressiveActionItem(
                                label = stringResource(R.string.onboarding_next),
                                style = ExpressiveButtonStyle.FILLED,
                                onClick = {
                                    stage = if (isLastAudio) STAGE_SUMMARY else STAGE_AUDIO_BASE + idx + 1
                                },
                            ),
                        )
                    }
                    else -> emptyList()
                }

                if (bottomActions.isNotEmpty()) {
                    ExpressiveActionButtonGroup(
                        items = bottomActions,
                        height = 50.dp,
                    )
                }
            }
        }
    }
}

@Composable
private fun OnboardingQuickStartStep(
    currentLanguageTag: String,
    themeMode: AppThemeMode,
    themePreset: AppThemePreset,
    onSelectLanguage: (String) -> Unit,
    onSetThemeMode: (AppThemeMode) -> Unit,
    onSetThemePreset: (AppThemePreset) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val languages = remember {
        listOf(
            "ru" to "Русский",
            "en" to "English",
            "zh-CN" to "简体中文",
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Spacer(Modifier.height(4.dp))

        Box(
            modifier = Modifier.size(84.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(expressiveBrandMonogramShape())
                    .background(cs.primaryContainer),
            )
            NLMonogramLogo(
                size = 56.dp,
                showBadgeBackground = false,
                monogramColor = cs.onPrimaryContainer,
                accentColor = cs.primary,
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = stringResource(R.string.onboarding_welcome_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.wizard_quick_start_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }

        // Compact language selector (zero code chips like RU/EN/ZH)
        BentoCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = stringResource(R.string.onboarding_choose_language),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                languages.forEach { (tag, label) ->
                    val selected = currentLanguageTag.equals(tag, ignoreCase = true) ||
                        (tag == "zh-CN" && currentLanguageTag.startsWith("zh", ignoreCase = true))
                    val interaction = remember { MutableInteractionSource() }
                    val haptics = rememberAppHaptics()
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .expressivePressScale(interaction, pressedScale = ExpressivePressScale.COMPACT)
                            .clickable(interactionSource = interaction, indication = null) {
                                haptics.click()
                                onSelectLanguage(tag)
                            },
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) cs.primaryContainer else cs.surfaceContainerHigh,
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) cs.primary else cs.outlineVariant.copy(alpha = 0.25f),
                        ),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) cs.onPrimaryContainer else cs.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        // Theme & palette on the same Quick Start screen
        ThemeStudioCard(
            themeMode = themeMode,
            themePreset = themePreset,
            onSetThemeMode = onSetThemeMode,
            onSetThemePreset = onSetThemePreset,
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(8.dp))
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OnboardingHardwareAndGuideStep(
    uiState: AppUiState,
    isDolbyDetected: Boolean,
    onRescan: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val hw = uiState.hardware
    val caps = hw.capabilities
    val wiredCap = caps.pcmTruth.route(PcmOutputRoute.WIRED)
    val speakerCap = caps.pcmTruth.route(PcmOutputRoute.SPEAKER)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.onboarding_hw_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold,
                )
                Text(
                    text = stringResource(R.string.onboarding_hw_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
            }
            if (uiState.isScanningHardware) {
                ExpressiveLoadingIndicator(modifier = Modifier.size(28.dp))
            } else {
                val rescanInteraction = remember { MutableInteractionSource() }
                val haptics = rememberAppHaptics()
                IconButton(
                    onClick = {
                        haptics.click()
                        onRescan()
                    },
                    interactionSource = rescanInteraction,
                    modifier = Modifier.expressivePressScale(rescanInteraction, pressedScale = ExpressivePressScale.COMPACT),
                ) {
                    Icon(AppIcons.Refresh, contentDescription = null)
                }
            }
        }

        // Proven Hardware Bento Summary (generous internal breathing room)
        BentoCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = hw.marketName.ifBlank { hw.model }.ifBlank { hw.deviceCodename },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    StatusBadge(
                        text = stringResource(
                            if (uiState.isScanningHardware) R.string.wizard_hw_scanning_badge else R.string.onboarding_hw_verified,
                        ),
                        tone = if (uiState.isScanningHardware) BadgeTone.INFO else BadgeTone.SUCCESS,
                        showDot = true,
                    )
                }

                OnboardingSpecRow(
                    icon = AppIcons.Memory,
                    label = stringResource(R.string.onboarding_hw_codec),
                    value = hw.codecChip?.chipModel?.ifBlank { null } ?: hw.socPlatform.ifBlank { "—" },
                )
                OnboardingSpecRow(
                    icon = AppIcons.Speaker,
                    label = stringResource(R.string.onboarding_hw_amp),
                    value = hw.ampChip?.chipModel?.ifBlank { null } ?: stringResource(R.string.onboarding_hw_integrated),
                )
                if (isDolbyDetected) {
                    OnboardingSpecRow(
                        icon = AppIcons.SurroundSound,
                        label = "Dolby Atmos",
                        value = stringResource(R.string.onboarding_hw_dolby_yes),
                    )
                }
                OnboardingSpecRow(
                    icon = AppIcons.FileCode,
                    label = stringResource(R.string.onboarding_hw_configs),
                    value = stringResource(
                        R.string.onboarding_hw_configs_val,
                        (hw.inventory.totalDiscoveredFiles - hw.inventory.acdbFiles.size).coerceAtLeast(0),
                        hw.inventory.acdbFiles.size,
                    ),
                )
                OnboardingSpecRow(
                    icon = AppIcons.Shield,
                    label = stringResource(R.string.onboarding_hw_root),
                    value = buildString {
                        append(uiState.rootStatus.managerType.name)
                        if (uiState.rootStatus.managerVersion.isNotBlank()) {
                            append(" ")
                            append(uiState.rootStatus.managerVersion)
                        }
                    },
                )

                if (wiredCap != null || speakerCap != null) {
                    Spacer(Modifier.height(2.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        wiredCap?.let { cap ->
                            StatusBadge(
                                text = "DAC: ${formatBitDepthLabel(cap.maxBitDepth)} / ${formatSampleRateLabel(cap.maxSampleRate)}",
                                tone = BadgeTone.SUCCESS,
                            )
                        }
                        speakerCap?.let { cap ->
                            StatusBadge(
                                text = "SPK: ${formatBitDepthLabel(cap.maxBitDepth)} / ${formatSampleRateLabel(cap.maxSampleRate)}",
                                tone = BadgeTone.INFO,
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun OnboardingTelemetryStep(
    telemetryEnabled: Boolean,
    onToggleTelemetry: (Boolean) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val toggleInteraction = remember { MutableInteractionSource() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TonalIconContainer(
                icon = AppIcons.Shield,
                containerColor = cs.primaryContainer,
                contentColor = cs.primary,
                size = 48.dp,
                iconSize = 24.dp,
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.wizard_telemetry_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold,
                )
                Text(
                    text = stringResource(R.string.wizard_telemetry_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
            }
        }

        // Card 1: What data is sent
        BentoCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.wizard_telemetry_sent_heading),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = cs.onSurface,
                )
                OnboardingTelemetryRow(
                    icon = AppIcons.Memory,
                    title = stringResource(R.string.wizard_telemetry_item_device_title),
                    description = stringResource(R.string.wizard_telemetry_item_device_desc),
                )
                OnboardingTelemetryRow(
                    icon = AppIcons.Diagnostics,
                    title = stringResource(R.string.wizard_telemetry_item_events_title),
                    description = stringResource(R.string.wizard_telemetry_item_events_desc),
                )
                OnboardingTelemetryRow(
                    icon = AppIcons.Info,
                    title = stringResource(R.string.wizard_telemetry_item_app_title),
                    description = stringResource(R.string.wizard_telemetry_item_app_desc),
                )
            }
        }

        // Card 2: Purpose + No PII guarantee
        BentoCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.wizard_telemetry_purpose_heading),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = cs.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    StatusBadge(
                        text = stringResource(R.string.wizard_telemetry_no_pii_badge),
                        tone = BadgeTone.SUCCESS,
                        showDot = true,
                    )
                }
                Text(
                    text = stringResource(R.string.wizard_telemetry_purpose_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.wizard_telemetry_never_sent),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = cs.onSurface,
                )
            }
        }

        // Card 3: Opt-out checkbox
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .expressivePressScale(toggleInteraction, pressedScale = ExpressivePressScale.CARD)
                .clickable(interactionSource = toggleInteraction, indication = null) {
                    onToggleTelemetry(!telemetryEnabled)
                },
            shape = RoundedCornerShape(18.dp),
            color = if (telemetryEnabled) cs.primaryContainer.copy(alpha = 0.45f) else cs.surfaceContainerHigh,
            border = BorderStroke(
                width = if (telemetryEnabled) 1.5.dp else 1.dp,
                color = if (telemetryEnabled) cs.primary else cs.outlineVariant.copy(alpha = 0.35f),
            ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Checkbox(
                    checked = telemetryEnabled,
                    onCheckedChange = onToggleTelemetry,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(R.string.wizard_telemetry_checkbox_label),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = cs.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.wizard_telemetry_checkbox_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun OnboardingTelemetryRow(
    icon: ImageVector,
    title: String,
    description: String,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = cs.primary,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(18.dp),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = cs.onSurface,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun OnboardingDisclaimerGateStep(
    expectedPhrase: String,
    inputState: androidx.compose.foundation.text.input.TextFieldState,
    isValid: Boolean,
) {
    val cs = MaterialTheme.colorScheme
    val palette = LocalStatusPalette.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TonalIconContainer(
                icon = AppIcons.Warning,
                containerColor = palette.errorContainer,
                contentColor = palette.error,
                size = 48.dp,
                iconSize = 24.dp,
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.wizard_disclaimer_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold,
                )
                Text(
                    text = stringResource(R.string.wizard_disclaimer_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = palette.errorContainer.copy(alpha = 0.45f),
            border = BorderStroke(1.dp, palette.error.copy(alpha = 0.4f)),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.wizard_disclaimer_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurface,
                )
                Text(
                    text = stringResource(R.string.wizard_disclaimer_required_hint),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.error,
                )
            }
        }

        BentoCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = stringResource(R.string.wizard_disclaimer_prompt, expectedPhrase),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
            OutlinedTextField(
                state = inputState,
                modifier = Modifier.fillMaxWidth(),
                lineLimits = TextFieldLineLimits.SingleLine,
                label = { Text(stringResource(R.string.wizard_disclaimer_input_label)) },
                placeholder = { Text(expectedPhrase) },
                trailingIcon = if (isValid) {
                    {
                        Icon(
                            imageVector = AppIcons.Check,
                            contentDescription = null,
                            tint = palette.ok,
                        )
                    }
                } else {
                    null
                },
                shape = RoundedCornerShape(14.dp),
            )
        }
    }
}

@Composable
private fun OnboardingPathChoiceStep(
    audioStepCount: Int,
    smartHifiChangeCount: Int,
    onStartGuided: () -> Unit,
    onStartSmartHifi: () -> Unit,
    onSkipToStock: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(R.string.wizard_path_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
            )
            Text(
                text = stringResource(R.string.wizard_path_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant,
            )
        }

        WizardSelectableCard(
            title = stringResource(R.string.wizard_path_guided_title),
            subtitle = stringResource(R.string.wizard_path_guided_desc, audioStepCount.coerceAtLeast(1)),
            selected = true,
            badgeText = stringResource(R.string.wizard_badge_recommended),
            badgeTone = BadgeTone.SUCCESS,
            onClick = onStartGuided,
        )

        WizardSelectableCard(
            title = stringResource(R.string.wizard_path_smart_title),
            subtitle = stringResource(R.string.wizard_path_smart_desc, smartHifiChangeCount),
            selected = false,
            badgeText = stringResource(R.string.wizard_badge_safe),
            badgeTone = BadgeTone.INFO,
            onClick = onStartSmartHifi,
        )

        WizardSelectableCard(
            title = stringResource(R.string.wizard_path_skip_title),
            subtitle = stringResource(R.string.wizard_path_skip_desc),
            selected = false,
            onClick = onSkipToStock,
        )
    }
}

@Composable
private fun OnboardingSpecRow(
    icon: ImageVector,
    label: String,
    value: String,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = cs.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = cs.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = cs.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
