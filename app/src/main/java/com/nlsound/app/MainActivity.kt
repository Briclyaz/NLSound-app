package com.nlsound.app

import android.Manifest
import android.app.LocaleManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.LocaleList
import androidx.activity.ComponentActivity
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nlsound.app.service.IntegrityNotificationHelper
import com.nlsound.app.ui.MainViewModel
import com.nlsound.app.ui.UiMessage
import com.nlsound.app.ui.components.AppAdaptiveDialog
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.AppWindowWidthClass
import com.nlsound.app.ui.components.ExpressiveFloatingToolbar
import com.nlsound.app.ui.components.ExpressiveNavigationRail
import com.nlsound.app.ui.components.LocalHapticEnabled
import com.nlsound.app.ui.components.LocalVisitedScreens
import com.nlsound.app.ui.components.NavDestinationItem
import com.nlsound.app.ui.components.VisitedScreensRegistry
import com.nlsound.app.ui.components.expressiveTabTransition
import com.nlsound.app.ui.components.rememberWindowWidthClass
import com.nlsound.app.ui.screens.AboutScreen
import com.nlsound.app.ui.screens.BackupConfirmSheet
import com.nlsound.app.ui.screens.DiagnosticsScreen
import com.nlsound.app.ui.screens.DolbyTuningContent
import com.nlsound.app.ui.screens.IntegrityRepairSheet
import com.nlsound.app.ui.screens.OverviewScreen
import com.nlsound.app.ui.screens.PlanReviewSheet
import com.nlsound.app.ui.screens.RecoveryCenterScreen
import com.nlsound.app.ui.screens.RootGateScreen
import com.nlsound.app.ui.screens.SettingsScreen
import com.nlsound.app.ui.screens.SplashScreen
import com.nlsound.app.ui.screens.SystemTuningContent
import com.nlsound.app.ui.theme.AppUiStyle
import com.nlsound.app.ui.theme.DisplayRefreshRateController
import com.nlsound.app.ui.theme.LocalMiuixBackdrop
import com.nlsound.app.ui.theme.NLSoundTheme
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.File
import java.util.Locale

private enum class MainTab(val id: String) {
    OVERVIEW("overview"),
    SOUND("sound"),
    DOLBY("dolby"),
    DIAGNOSTICS("diagnostics"),
    RECOVERY("recovery"),
    SETTINGS("settings"),
}

private enum class SubRoute {
    ABOUT,
}

private enum class RootGateState {
    SPLASH,
    ROOT_BLOCKED,
    MAIN,
}

private data class AppChromeThemeSlice(
    val uiStyle: AppUiStyle,
    val miuixUseMonet: Boolean,
    val themeMode: com.nlsound.app.ui.theme.AppThemeMode,
    val themePreset: com.nlsound.app.ui.theme.AppThemePreset,
    val refreshRateMode: com.nlsound.app.ui.theme.RefreshRateMode,
    val hapticsEnabled: Boolean,
)

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun attachBaseContext(newBase: Context) {
        val prefs = newBase.getSharedPreferences("nlsound_v2_prefs", Context.MODE_PRIVATE)
        val tag = prefs.getString("language_tag", "").orEmpty()
        if (tag.isNotBlank() && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            val locale = Locale.forLanguageTag(tag)
            Locale.setDefault(locale)
            val cfg = Configuration(newBase.resources.configuration)
            cfg.setLocale(locale)
            super.attachBaseContext(newBase.createConfigurationContext(cfg))
        } else {
            super.attachBaseContext(newBase)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        WindowCompat.enableEdgeToEdge(window)
        super.onCreate(savedInstanceState)
        handleIncomingIntent(intent)

        setContent {
            val initial = viewModel.uiState.value
            val initialSlice = remember {
                AppChromeThemeSlice(
                    uiStyle = initial.uiStyle,
                    miuixUseMonet = initial.miuixUseMonet,
                    themeMode = initial.themeMode,
                    themePreset = initial.themePreset,
                    refreshRateMode = initial.refreshRateMode,
                    hapticsEnabled = initial.hapticsEnabled,
                )
            }
            val themeSlice by remember(viewModel) {
                viewModel.uiState
                    .map { st ->
                        AppChromeThemeSlice(
                            uiStyle = st.uiStyle,
                            miuixUseMonet = st.miuixUseMonet,
                            themeMode = st.themeMode,
                            themePreset = st.themePreset,
                            refreshRateMode = st.refreshRateMode,
                            hapticsEnabled = st.hapticsEnabled,
                        )
                    }
                    .distinctUntilChanged()
            }.collectAsStateWithLifecycle(initialValue = initialSlice)
            var maxRefreshRateHz by remember { mutableIntStateOf(60) }

            LaunchedEffect(themeSlice.refreshRateMode) {
                maxRefreshRateHz = DisplayRefreshRateController.apply(this@MainActivity, themeSlice.refreshRateMode)
            }

            CompositionLocalProvider(LocalHapticEnabled provides themeSlice.hapticsEnabled) {
                NLSoundTheme(
                    uiStyle = themeSlice.uiStyle,
                    miuixUseMonet = themeSlice.miuixUseMonet,
                    themeMode = themeSlice.themeMode,
                    themePreset = themeSlice.themePreset,
                ) {
                    NLSoundAppRoot(
                        viewModel = viewModel,
                        maxRefreshRateHz = maxRefreshRateHz,
                        onApplyLanguage = ::applyAppLanguage,
                        onShareSupportPack = ::shareSupportPackFile,
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(IntegrityNotificationHelper.EXTRA_OPEN_INTEGRITY_SHEET, false) == true) {
            intent.removeExtra(IntegrityNotificationHelper.EXTRA_OPEN_INTEGRITY_SHEET)
            viewModel.runIntegrityCheck(silent = true)
            viewModel.openIntegritySheet()
        }
    }

    private fun applyAppLanguage(tag: String) {
        viewModel.setLanguageTag(tag)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val lm = getSystemService(LocaleManager::class.java)
            lm?.applicationLocales = if (tag.isBlank()) {
                LocaleList.getEmptyLocaleList()
            } else {
                LocaleList.forLanguageTags(tag)
            }
        } else {
            recreate()
        }
    }

    private fun shareSupportPackFile(file: File) {
        runCatching {
            val uri = FileProvider.getUriForFile(this, "${BuildConfig.APPLICATION_ID}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/zip"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, getString(R.string.diag_export_pack)))
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NLSoundAppRoot(
    viewModel: MainViewModel,
    maxRefreshRateHz: Int,
    onApplyLanguage: (String) -> Unit,
    onShareSupportPack: (File) -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val dax = viewModel.dax
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    val visitedScreens = remember { VisitedScreensRegistry() }

    var selectedTab by rememberSaveable { mutableStateOf(MainTab.OVERVIEW) }
    var subRoute by rememberSaveable { mutableStateOf<SubRoute?>(null) }
    var splashAnimationDone by rememberSaveable { mutableStateOf(false) }
    var isForeground by remember { mutableStateOf(true) }
    var backSwipeProgress by remember { mutableFloatStateOf(0f) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> isForeground = true
                Lifecycle.Event.ON_STOP -> isForeground = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(isForeground, selectedTab, subRoute, uiState.isInitializing, uiState.isRootBlocked) {
        val ready = isForeground && !uiState.isInitializing && !uiState.isRootBlocked
        val pipelineVisible = subRoute == null && (selectedTab == MainTab.OVERVIEW || selectedTab == MainTab.DIAGNOSTICS)
        viewModel.updateLivePipelineVisibility(foreground = ready, pipelineScreenVisible = pipelineVisible)
    }

    val exportSystemProfileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) viewModel.exportSystemProfileToUri(uri)
    }

    val importSystemProfileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) viewModel.importSystemProfileFromUri(uri)
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        viewModel.setIntegrityNotificationsEnabled(granted)
    }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { msg ->
            val text = when (msg) {
                is UiMessage.Raw -> msg.text
                is UiMessage.Res -> {
                    if (msg.args.isEmpty()) context.getString(msg.resId)
                    else context.getString(msg.resId, *msg.args.toTypedArray())
                }
            }
            snackbarHostState.showSnackbar(text)
        }
    }

    // Real interactive Predictive Back gesture with visual scale/shift feedback
    PredictiveBackHandler(enabled = subRoute != null || selectedTab != MainTab.OVERVIEW) { progress ->
        try {
            progress.collect { backEvent ->
                backSwipeProgress = backEvent.progress.coerceIn(0f, 1f)
            }
            backSwipeProgress = 0f
            if (subRoute != null) {
                subRoute = null
            } else if (selectedTab != MainTab.OVERVIEW) {
                selectedTab = MainTab.OVERVIEW
            }
        } catch (_: CancellationException) {
            backSwipeProgress = 0f
        }
    }

    // Dolby first-time auto-persist into unified `nlsound_engine` confirmation dialog
    if (dax.showFirstAutoApplyDialog) {
        val installedMsg = stringResource(R.string.dax_first_persist_done)
        AppAdaptiveDialog(
            title = stringResource(R.string.dax_first_persist_title),
            text = stringResource(R.string.dax_first_persist_body),
            confirmLabel = stringResource(R.string.action_apply),
            onConfirm = { dax.confirmFirstAutoApply(installedMsg) },
            dismissLabel = stringResource(R.string.action_cancel),
            onDismiss = { dax.dismissFirstAutoApply() },
            icon = AppIcons.SurroundSound,
        )
    }

    val gateState = when {
        uiState.isInitializing || !splashAnimationDone -> RootGateState.SPLASH
        uiState.isRootBlocked -> RootGateState.ROOT_BLOCKED
        else -> RootGateState.MAIN
    }
    val motion = MaterialTheme.motionScheme

    CompositionLocalProvider(LocalVisitedScreens provides visitedScreens) {
        AnimatedContent(
            targetState = gateState,
            transitionSpec = {
                (fadeIn(animationSpec = motion.defaultEffectsSpec()) +
                    scaleIn(initialScale = 0.96f, animationSpec = motion.defaultSpatialSpec()))
                    .togetherWith(
                        fadeOut(animationSpec = motion.fastEffectsSpec()) +
                            scaleOut(targetScale = 1.03f, animationSpec = motion.fastSpatialSpec()),
                    )
            },
            label = "rootGateTransition",
        ) { gate ->
            when (gate) {
                RootGateState.SPLASH -> SplashScreen(
                    stage = uiState.splashStage,
                    onAnimationFinished = { splashAnimationDone = true },
                )

                RootGateState.ROOT_BLOCKED -> RootGateScreen(
                    onRetryRoot = { viewModel.bootstrapEnvironment() },
                    onEnterDemoMode = { viewModel.enterDemoMode() },
                )

                RootGateState.MAIN -> {
                    val widthClass = rememberWindowWidthClass()
                    val useRail = widthClass != AppWindowWidthClass.COMPACT
                    val dolbyManualPending = if (!dax.autoPersistEnabled) dax.currentDiff.entries.size else 0
                    val navItems = listOf(
                        NavDestinationItem(
                            id = MainTab.OVERVIEW.id,
                            label = stringResource(R.string.nav_overview),
                            icon = AppIcons.Overview,
                        ),
                        NavDestinationItem(
                            id = MainTab.SOUND.id,
                            label = stringResource(R.string.nav_sound),
                            icon = AppIcons.Tune,
                            badgeCount = uiState.pendingSystemChangeCount,
                        ),
                        NavDestinationItem(
                            id = MainTab.DOLBY.id,
                            label = stringResource(R.string.nav_dolby),
                            icon = AppIcons.SurroundSound,
                            badgeCount = dolbyManualPending,
                        ),
                        NavDestinationItem(
                            id = MainTab.DIAGNOSTICS.id,
                            label = stringResource(R.string.nav_diagnostics),
                            icon = AppIcons.Diagnostics,
                        ),
                        NavDestinationItem(
                            id = MainTab.RECOVERY.id,
                            label = stringResource(R.string.nav_recovery),
                            icon = AppIcons.Shield,
                        ),
                        NavDestinationItem(
                            id = MainTab.SETTINGS.id,
                            label = stringResource(R.string.nav_settings),
                            icon = AppIcons.Settings,
                        ),
                    )

                    // On System Sound tab, pending changes are handled by a dedicated docked bar;
                    // show contextual FAB elsewhere when changes are staged.
                    val contextualCount = when {
                        selectedTab == MainTab.SOUND -> 0
                        selectedTab == MainTab.DOLBY && uiState.pendingSystemChangeCount == 0 -> dolbyManualPending
                        else -> uiState.pendingSystemChangeCount
                    }
                    val dolbyCommittedMsg = stringResource(R.string.dax_manual_commit_done)
                    val usbMicSummary = stringResource(R.string.tx_trigger_usb_tile)
                    val manualApplySummary = stringResource(R.string.tx_trigger_manual)
                    val cleanReapplySummary = stringResource(R.string.tx_trigger_clean_reapply)

                    val onContextualFab: () -> Unit = {
                        if (selectedTab == MainTab.DOLBY && uiState.pendingSystemChangeCount == 0 && dolbyManualPending > 0) {
                            dax.commitManuallyNow(dolbyCommittedMsg)
                        } else if (uiState.pendingSystemChangeCount > 0) {
                            viewModel.openPlanReviewSheet()
                        }
                    }

                    val pipelineSnapshot = remember(
                        uiState.diagnostics,
                        uiState.activeConfig,
                        uiState.draftConfig,
                        uiState.hardware.codecChip,
                        uiState.hardware.ampChip,
                        dax.env,
                        dax.isDolbyDetected,
                        dax.dolbyProcessingEnabled,
                        dax.selectedProfileId,
                        dax.workingDocument,
                    ) {
                        viewModel.computeAudioPipelineSnapshot()
                    }

                    val contentBlock: @Composable (Modifier) -> Unit = { contentModifier ->
                        Box(
                            modifier = contentModifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    if (backSwipeProgress > 0f) {
                                        val s = 1f - backSwipeProgress * 0.06f
                                        scaleX = s
                                        scaleY = s
                                        translationX = backSwipeProgress * 28.dp.toPx()
                                    }
                                },
                        ) {
                            AnimatedContent(
                                targetState = subRoute,
                                transitionSpec = {
                                    if (targetState != null) {
                                        (slideInHorizontally(motion.defaultSpatialSpec()) { it / 5 } +
                                            fadeIn(motion.fastEffectsSpec()))
                                            .togetherWith(
                                                scaleOut(targetScale = 0.96f, animationSpec = motion.defaultSpatialSpec()) +
                                                    fadeOut(motion.fastEffectsSpec()),
                                            )
                                    } else {
                                        (scaleIn(initialScale = 0.96f, animationSpec = motion.defaultSpatialSpec()) +
                                            fadeIn(motion.fastEffectsSpec()))
                                            .togetherWith(
                                                slideOutHorizontally(motion.defaultSpatialSpec()) { it / 5 } +
                                                    fadeOut(motion.fastEffectsSpec()),
                                            )
                                    }
                                },
                                label = "subRouteTransition",
                            ) { activeSubRoute ->
                                when (activeSubRoute) {
                                    SubRoute.ABOUT -> AboutScreen(
                                        onBack = { subRoute = null },
                                    )

                                    null -> AnimatedContent(
                                        targetState = selectedTab,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .statusBarsPadding(),
                                        transitionSpec = {
                                            expressiveTabTransition(
                                                direction = targetState.ordinal - initialState.ordinal,
                                                motionScheme = motion,
                                            )
                                        },
                                        label = "mainTabTransition",
                                    ) { tab ->
                                        when (tab) {
                                            MainTab.OVERVIEW -> OverviewScreen(
                                                uiState = uiState,
                                                dax = dax,
                                                pipelineSnapshot = pipelineSnapshot,
                                                onOpenSystemTuning = { selectedTab = MainTab.SOUND },
                                                onOpenDolbyStudio = { selectedTab = MainTab.DOLBY },
                                                onOpenDiagnostics = { selectedTab = MainTab.DIAGNOSTICS },
                                                onOpenRecoveryCenter = { selectedTab = MainTab.RECOVERY },
                                                onToggleUsbMic = { viewModel.toggleUsbMicFixQuick(usbMicSummary) },
                                                onOpenIntegritySheet = viewModel::openIntegritySheet,
                                                onRefreshScan = { viewModel.refreshHardwareAndState() },
                                            )

                                            MainTab.SOUND -> SystemTuningContent(
                                                uiState = uiState,
                                                onUpdateDraft = viewModel::updateDraft,
                                                onResetDraftToStock = viewModel::resetDraftToStock,
                                                onDiscardDraft = viewModel::discardDraftChanges,
                                                onOpenPlanReview = viewModel::openPlanReviewSheet,
                                                onCheckRemoteAcdb = viewModel::checkRemoteAcdbAvailability,
                                            )

                                            MainTab.DOLBY -> DolbyTuningContent(
                                                uiState = uiState,
                                                dax = dax,
                                                onOpenSystemTuning = { selectedTab = MainTab.SOUND },
                                            )

                                            MainTab.DIAGNOSTICS -> DiagnosticsScreen(
                                                uiState = uiState,
                                                dax = dax,
                                                pipelineSnapshot = pipelineSnapshot,
                                                onRefresh = viewModel::refreshDiagnostics,
                                                onToggleLivePoll = viewModel::toggleLiveDiagnosticsPolling,
                                                onRestartAudio = viewModel::restartAudioStack,
                                                onExportSupportPack = { viewModel.exportSupportPack(onShareSupportPack) },
                                            )

                                            MainTab.RECOVERY -> RecoveryCenterScreen(
                                                uiState = uiState,
                                                dax = dax,
                                                onUndoTransaction = viewModel::undoTransaction,
                                                onRestoreToTransaction = viewModel::restoreToTransaction,
                                                onReapplyAllTweaks = { viewModel.reapplyActiveTweaksFromScratch(cleanReapplySummary) },
                                                onClearDolbyOnly = { dax.clearDolbyOverlayOnly() },
                                                onFullStockRestore = viewModel::fullStockRestore,
                                                onRebootDevice = viewModel::rebootDevice,
                                                onRunIntegrityCheck = { viewModel.runIntegrityCheck(silent = false) },
                                                onOpenIntegritySheet = viewModel::openIntegritySheet,
                                                onClearIgnoredIntegrity = viewModel::clearIgnoredIntegrity,
                                                onSetForcePriorityOnBoot = viewModel::setForcePriorityOnBoot,
                                            )

                                            MainTab.SETTINGS -> SettingsScreen(
                                                uiState = uiState,
                                                dax = dax,
                                                maxRefreshRateHz = maxRefreshRateHz,
                                                onSetUiStyle = viewModel::setUiStyle,
                                                onSetMiuixUseMonet = viewModel::setMiuixUseMonet,
                                                onSetThemeMode = viewModel::setThemeMode,
                                                onSetThemePreset = viewModel::setThemePreset,
                                                onSetRefreshRateMode = viewModel::setRefreshRateMode,
                                                onSetHapticsEnabled = viewModel::setHapticsEnabled,
                                                onSetExpertMode = viewModel::setExpertMode,
                                                onSetIntegrityNotifications = { enabled ->
                                                    if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                                        !IntegrityNotificationHelper.hasNotificationPermission(context)
                                                    ) {
                                                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                                    } else {
                                                        viewModel.setIntegrityNotificationsEnabled(enabled)
                                                    }
                                                },
                                                onSetLanguageTag = onApplyLanguage,
                                                onExportSystemProfile = {
                                                    exportSystemProfileLauncher.launch("nlsound_profile_${uiState.hardware.deviceCodename.ifBlank { "device" }}.json")
                                                },
                                                onImportSystemProfile = {
                                                    importSystemProfileLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                                                },
                                                onOpenRecoveryCenter = { selectedTab = MainTab.RECOVERY },
                                                onOpenAbout = { subRoute = SubRoute.ABOUT },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    val miuixBackdrop = if (uiState.uiStyle == AppUiStyle.MIUIX && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S_V2) {
                        rememberLayerBackdrop()
                    } else {
                        null
                    }
                    CompositionLocalProvider(LocalMiuixBackdrop provides miuixBackdrop) {
                        if (useRail) {
                            Row(modifier = Modifier.fillMaxSize()) {
                                if (subRoute == null) {
                                    ExpressiveNavigationRail(
                                        items = navItems,
                                        selectedId = selectedTab.id,
                                        onSelect = { id -> selectedTab = MainTab.entries.first { it.id == id } },
                                        contextualFabCount = contextualCount,
                                        contextualFabContentDescription = stringResource(R.string.action_review_apply),
                                        onContextualFabClick = onContextualFab,
                                    )
                                }
                                Scaffold(
                                    snackbarHost = { SnackbarHost(snackbarHostState) },
                                    containerColor = MaterialTheme.colorScheme.background,
                                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                                ) { innerPadding ->
                                    contentBlock(Modifier.padding(innerPadding))
                                }
                            }
                        } else {
                            Scaffold(
                                snackbarHost = { SnackbarHost(snackbarHostState) },
                                containerColor = MaterialTheme.colorScheme.background,
                                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                                bottomBar = {
                                    if (subRoute == null) {
                                        ExpressiveFloatingToolbar(
                                            items = navItems,
                                            selectedId = selectedTab.id,
                                            onSelect = { id -> selectedTab = MainTab.entries.first { it.id == id } },
                                            contextualFabCount = contextualCount,
                                            contextualFabContentDescription = stringResource(R.string.action_review_apply),
                                            onContextualFabClick = onContextualFab,
                                        )
                                    }
                                },
                            ) { innerPadding ->
                                val bgMod = if (miuixBackdrop != null) {
                                    Modifier.layerBackdrop(miuixBackdrop).padding(innerPadding)
                                } else {
                                    Modifier.padding(innerPadding)
                                }
                                contentBlock(bgMod)
                            }
                        }
                    }

                    // Pending Plan Review & Diff Sheet
                    val plan = uiState.pendingPlan
                    if (uiState.showPlanReviewSheet && plan != null) {
                        PlanReviewSheet(
                            plan = plan,
                            isApplying = uiState.isApplying,
                            isDemoMode = uiState.rootStatus.isDemoMode,
                            onDismiss = viewModel::closePlanReviewSheet,
                            onDiscard = viewModel::discardDraftChanges,
                            onConfirmApply = { hotRestart ->
                                viewModel.requestApplyPendingPlan(summary = manualApplySummary, hotRestartAudio = hotRestart)
                            },
                        )
                    }

                    // Pre-Apply SHA-256 Backup Confirmation Sheet
                    uiState.pendingBackupConfirmation?.let { pending ->
                        BackupConfirmSheet(
                            pending = pending,
                            onDismiss = viewModel::dismissBackupConfirmation,
                            onConfirm = viewModel::confirmBackupAndApply,
                        )
                    }

                    // Integrity Guard Tamper / AML / OTA Repair Sheet
                    if (uiState.showIntegritySheet) {
                        IntegrityRepairSheet(
                            report = uiState.integrityReport,
                            isRepairing = uiState.isRepairingIntegrity,
                            isDemoMode = uiState.rootStatus.isDemoMode,
                            onDismiss = viewModel::closeIntegritySheet,
                            onRepair = viewModel::repairIntegrity,
                            onRebaseOta = viewModel::rebaseAfterOta,
                            onIgnoreCurrent = viewModel::ignoreCurrentIntegrityIssues,
                        )
                    }
                }
            }
        }
    }
}
