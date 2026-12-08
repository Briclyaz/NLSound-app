package com.nlsound.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nlsound.app.core.rollback.AuditTransactionDetail
import com.nlsound.app.ui.AppUiState
import com.nlsound.app.ui.MainViewModel
import com.nlsound.app.ui.RootGateStatus
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.DockDestination
import com.nlsound.app.ui.components.FloatingNavDock
import com.nlsound.app.ui.components.MotionSpecs
import com.nlsound.app.ui.screens.AudioFlingerInspectorScreen
import com.nlsound.app.ui.screens.BackupConfirmSheet
import com.nlsound.app.ui.screens.DiagnosticsScreen
import com.nlsound.app.ui.screens.DiffInspectorScreen
import com.nlsound.app.ui.screens.HistoryScreen
import com.nlsound.app.ui.screens.InfoScreen
import com.nlsound.app.ui.screens.OverviewScreen
import com.nlsound.app.ui.screens.RootGateScreen
import com.nlsound.app.ui.screens.SettingsScreen
import com.nlsound.app.ui.screens.SplashScreen
import com.nlsound.app.ui.screens.TweaksScreen
import com.nlsound.app.ui.theme.DisplayRefreshRateController
import com.nlsound.app.ui.theme.NLSoundTheme
import java.io.File

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Apply preferred high refresh rate (90/120/144Hz+) immediately at startup
        val initialMaxHz = DisplayRefreshRateController.apply(
            activity = this,
            mode = viewModel.uiState.value.refreshRateMode,
        )
        viewModel.updateMaxDisplayRefreshHz(initialMaxHz)

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val history by viewModel.history.collectAsStateWithLifecycle()

            LaunchedEffect(state.refreshRateMode) {
                val maxHz = DisplayRefreshRateController.apply(
                    activity = this@MainActivity,
                    mode = state.refreshRateMode,
                )
                viewModel.updateMaxDisplayRefreshHz(maxHz)
            }

            NLSoundTheme(
                themeMode = state.themeMode,
                useDynamicColor = state.useDynamicColor,
            ) {
                NLSoundRootApp(
                    viewModel = viewModel,
                    state = state,
                    history = history,
                    onShareFile = ::shareArchiveFile,
                    onOpenExternalUrl = ::openUrl,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val maxHz = DisplayRefreshRateController.apply(
            activity = this,
            mode = viewModel.uiState.value.refreshRateMode,
        )
        viewModel.updateMaxDisplayRefreshHz(maxHz)
    }

    private fun shareArchiveFile(file: File) {
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/gzip"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, getString(R.string.share)))
    }

    private fun openUrl(url: String) {
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }
}

private enum class AppStage {
    SPLASH,
    ROOT_GATE,
    MAIN,
}

private enum class MainOverlayMode {
    TABS,
    DIFF_INSPECTOR,
    HISTORY,
    AUDIO_FLINGER,
}

@Composable
private fun NLSoundRootApp(
    viewModel: MainViewModel,
    state: AppUiState,
    history: List<AuditTransactionDetail>,
    onShareFile: (File) -> Unit,
    onOpenExternalUrl: (String) -> Unit,
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var splashAnimFinished by rememberSaveable { mutableStateOf(false) }
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showHistoryScreen by rememberSaveable { mutableStateOf(false) }
    var showAudioFlingerScreen by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeSnackbar()
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            runCatching {
                val jsonText = viewModel.exportProfileJson()
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(jsonText.toByteArray(Charsets.UTF_8))
                }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                if (!text.isNullOrBlank()) {
                    viewModel.importProfileJson(text)
                }
            }
        }
    }

    val stage = when {
        !splashAnimFinished || state.isBootstrapping -> AppStage.SPLASH
        state.rootGate == RootGateStatus.DENIED || state.rootGate == RootGateStatus.CHECKING -> AppStage.ROOT_GATE
        else -> AppStage.MAIN
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Crossfade(
            targetState = stage,
            animationSpec = tween(durationMillis = 300),
            label = "appStageCrossfade",
        ) { currentStage ->
            when (currentStage) {
                AppStage.SPLASH -> {
                    SplashScreen(
                        stage = state.splashStage,
                        onAnimationFinished = { splashAnimFinished = true },
                    )
                }

                AppStage.ROOT_GATE -> {
                    RootGateScreen(
                        status = state.rootGate,
                        onRetry = {
                            splashAnimFinished = false
                            viewModel.checkRootAndBootstrap()
                        },
                        onOpenDemo = viewModel::enterDemoPreview,
                    )
                }

                AppStage.MAIN -> {
                    val overlayMode = when {
                        state.pendingPlan != null -> MainOverlayMode.DIFF_INSPECTOR
                        showAudioFlingerScreen -> MainOverlayMode.AUDIO_FLINGER
                        showHistoryScreen -> MainOverlayMode.HISTORY
                        else -> MainOverlayMode.TABS
                    }

                    AnimatedContent(
                        targetState = overlayMode,
                        transitionSpec = {
                            MotionSpecs.overlayTransition(enteringOverlay = targetState != MainOverlayMode.TABS)
                        },
                        label = "mainOverlayTransition",
                    ) { mode ->
                        when (mode) {
                            MainOverlayMode.DIFF_INSPECTOR -> {
                                state.pendingPlan?.let { activePlan ->
                                    BackHandler(enabled = !state.isApplying) {
                                        viewModel.dismissPlanPreview()
                                    }
                                    DiffInspectorScreen(
                                        plan = activePlan,
                                        isApplying = state.isApplying,
                                        isDemoMode = state.rootGate != RootGateStatus.GRANTED,
                                        onDismiss = viewModel::dismissPlanPreview,
                                        onConfirmApply = viewModel::commitPendingPlan,
                                    )
                                }
                            }

                            MainOverlayMode.AUDIO_FLINGER -> {
                                BackHandler { showAudioFlingerScreen = false }
                                AudioFlingerInspectorScreen(
                                    report = state.diagnostics.audioFlinger,
                                    appliedConfig = state.appliedConfig,
                                    onRefresh = viewModel::refreshDiagnostics,
                                    onBack = { showAudioFlingerScreen = false },
                                )
                            }

                            MainOverlayMode.HISTORY -> {
                                BackHandler { showHistoryScreen = false }
                                HistoryScreen(
                                    transactions = history,
                                    isApplying = state.isApplying,
                                    isDemoMode = state.rootGate != RootGateStatus.GRANTED,
                                    onBack = { showHistoryScreen = false },
                                    onUndoTransaction = viewModel::undoTransaction,
                                    onRestoreToTransaction = viewModel::restoreToTransaction,
                                    onFullStockRestore = viewModel::restoreFullStock,
                                )
                            }

                            MainOverlayMode.TABS -> {
                                val destinations = listOf(
                                    DockDestination(0, stringResource(R.string.nav_overview), AppIcons.Overview),
                                    DockDestination(1, stringResource(R.string.nav_tweaks), AppIcons.Tune),
                                    DockDestination(2, stringResource(R.string.nav_diagnostics), AppIcons.Diagnostics),
                                    DockDestination(3, stringResource(R.string.nav_settings), AppIcons.Settings),
                                    DockDestination(4, stringResource(R.string.nav_info), AppIcons.Info),
                                )

                                Box(modifier = Modifier.fillMaxSize()) {
                                    AnimatedContent(
                                        targetState = selectedTab,
                                        transitionSpec = {
                                            MotionSpecs.directionalTabTransition(
                                                forward = targetState > initialState,
                                            )
                                        },
                                        label = "tabTransition",
                                    ) { tab ->
                                        when (tab) {
                                            0 -> OverviewScreen(
                                                state = state,
                                                history = history,
                                                onRescan = viewModel::refreshSystemState,
                                                onReboot = viewModel::rebootDevice,
                                                onDismissWatchdog = viewModel::dismissWatchdogReport,
                                                onImportLegacy = viewModel::importLegacyAndDisable,
                                                onDisableLegacy = viewModel::disableLegacyOnly,
                                                onOpenTweaks = { selectedTab = 1 },
                                                onOpenHistory = { showHistoryScreen = true },
                                            )

                                            1 -> TweaksScreen(
                                                state = state,
                                                onUpdateDraft = viewModel::updateDraft,
                                                onSelectPreset = { id, title ->
                                                    viewModel.applyPresetToDraft(id, title, openInspector = false)
                                                },
                                                onPreviewTweakDelta = viewModel::previewTweakDelta,
                                                onOpenPlan = viewModel::openPlanPreview,
                                                onDiscardDraft = viewModel::discardDraft,
                                            )

                                            2 -> DiagnosticsScreen(
                                                state = state,
                                                onRefresh = viewModel::refreshDiagnostics,
                                                onToggleUsbMic = viewModel::toggleUsbMicLive,
                                                onRestartAudio = viewModel::restartAudioStack,
                                                onBuildSupportPack = { viewModel.createSupportPack(onShareFile) },
                                                onOpenAudioFlinger = { showAudioFlingerScreen = true },
                                            )

                                            3 -> SettingsScreen(
                                                state = state,
                                                historyCount = history.size,
                                                onSetThemeMode = viewModel::setThemeMode,
                                                onSetDynamicColor = viewModel::setDynamicColor,
                                                onSetRefreshRateMode = viewModel::setRefreshRateMode,
                                                onSetLanguage = viewModel::setAppLanguage,
                                                onExportJson = {
                                                    exportLauncher.launch("nlsound_${state.hardware.deviceCodename}.json")
                                                },
                                                onImportJson = {
                                                    importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                                                },
                                                onSyncProfiles = viewModel::syncProfilesFromGitHub,
                                                onOpenHistory = { showHistoryScreen = true },
                                                onFullStockRestore = viewModel::restoreFullStock,
                                            )

                                            4 -> InfoScreen(
                                                onOpenUrl = onOpenExternalUrl,
                                            )
                                        }
                                    }

                                    FloatingNavDock(
                                        destinations = destinations,
                                        selectedIndex = selectedTab,
                                        onSelect = { selectedTab = it },
                                        modifier = Modifier.align(Alignment.BottomCenter),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Pre-apply Backup Confirmation Sheet (with SHA-256 verification progress & safe abort)
        state.backupPrompt?.let { prompt ->
            BackupConfirmSheet(
                prompt = prompt,
                backupStatus = state.backupStatus,
                onConfirmWithBackup = { viewModel.confirmBackupAndExecute(createBackup = true) },
                onConfirmWithoutBackup = { viewModel.confirmBackupAndExecute(createBackup = false) },
                onDismiss = viewModel::dismissBackupPrompt,
            )
        }

        // Snackbar hovers cleanly above the floating dock
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 86.dp),
        )
    }
}
