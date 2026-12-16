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
import androidx.activity.BackEventCompat
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.zIndex
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.state.PredictiveBackStyle
import com.nlsound.app.ui.theme.AppThemeMode
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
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

/** Adjacent-tab swipe progress: abs(dx) / content width, clamped to [0, 1]. */
private fun swipeProgressForFinger(dx: Float, contentWidthPx: Int): Float =
    (abs(dx) / contentWidthPx.coerceAtLeast(1)).coerceIn(0f, 1f)

/** Which kind of gesture currently owns the layer preview. */
private enum class TabGestureMode { NONE, SYSTEM_BACK, PAGER }

/** How a tab layer participates in the current transition. */
private enum class TabLayerRole {
    HIDDEN,
    IDLE,
    TAP_OUTGOING,
    TAP_INCOMING,
    BACK_TARGET,
    BACK_SOURCE,
    PAGER_TARGET,
    PAGER_SOURCE
}

private class BackTouchTracker(
    var startX: Float = 0f,
    var startY: Float = 0f,
    var useTouchX: Boolean = false
)


private data class AppChromeThemeSlice(
    val uiStyle: AppUiStyle,
    val miuixUseMonet: Boolean,
    val themeMode: com.nlsound.app.ui.theme.AppThemeMode,
    val themePreset: com.nlsound.app.ui.theme.AppThemePreset,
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
                            hapticsEnabled = st.hapticsEnabled,
                        )
                    }
                    .distinctUntilChanged()
            }.collectAsStateWithLifecycle(initialValue = initialSlice)

            LaunchedEffect(Unit) {
                DisplayRefreshRateController.applyMaxRefreshRate(this@MainActivity)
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

    val showDolbyTab = dax.isDolbyPresentOnDevice || uiState.diagnostics.audioFlinger.hasDolbyEffect
    val visibleTabs = remember(showDolbyTab) {
        MainTab.entries.filter { it != MainTab.DOLBY || showDolbyTab }
    }

    val tabStateHolder = rememberSaveableStateHolder()
    val haptics = rememberAppHaptics()
    var tabContentWidthPx by remember { mutableIntStateOf(0) }
    val navigationScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val warmTabsState = remember { mutableStateOf(setOf(MainTab.OVERVIEW)) }
    LaunchedEffect(selectedTab) {
        warmTabsState.value = warmTabsState.value + selectedTab
    }
    val effectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val outgoingTabState = remember { mutableStateOf<MainTab?>(null) }
    var outgoingTab by outgoingTabState
    val tapAlpha = remember { Animatable(0f) }
    var tapJob by remember { mutableStateOf<Job?>(null) }
    var tapGeneration by remember { mutableIntStateOf(0) }

    val gestureModeState = remember { mutableStateOf(TabGestureMode.NONE) }
    var gestureMode by gestureModeState
    val gestureSourceTabState = remember { mutableStateOf(MainTab.OVERVIEW) }
    var gestureSourceTab by gestureSourceTabState
    val gestureTargetTabState = remember { mutableStateOf(MainTab.OVERVIEW) }
    var gestureTargetTab by gestureTargetTabState
    val gestureSwipeEdgeState = remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }
    var gestureSwipeEdge by gestureSwipeEdgeState
    val gesturePagerForwardState = remember { mutableStateOf(true) }
    var gesturePagerForward by gesturePagerForwardState
    val gestureProgress = remember { Animatable(0f) }
    val backTouchTracker = remember { BackTouchTracker() }
    val backTouchDeltaYState = remember { mutableFloatStateOf(0f) }
    var backTouchDeltaY by backTouchDeltaYState
    var backDragJob by remember { mutableStateOf<Job?>(null) }
    var lastBackTarget by remember { mutableFloatStateOf(-1f) }
    val backCommitProgress = remember { Animatable(0f) }
    var gestureJob by remember { mutableStateOf<Job?>(null) }
    var gestureGeneration by remember { mutableIntStateOf(0) }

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

    fun cancelTapImmediately() {
        tapJob?.cancel()
        tapJob = null
        tapGeneration += 1
        outgoingTab = null
        navigationScope.launch(start = CoroutineStart.UNDISPATCHED) {
            tapAlpha.snapTo(1f)
        }
    }

    fun cancelGestureImmediately() {
        if (gestureMode == TabGestureMode.NONE && gestureJob == null && backDragJob == null) return
        backDragJob?.cancel()
        backDragJob = null
        lastBackTarget = -1f
        gestureJob?.cancel()
        gestureJob = null
        gestureGeneration += 1
        gestureMode = TabGestureMode.NONE
        backTouchDeltaY = 0f
        navigationScope.launch(start = CoroutineStart.UNDISPATCHED) {
            gestureProgress.snapTo(0f)
            backCommitProgress.snapTo(0f)
        }
    }

    fun requestTab(tab: MainTab) {
        if (tab == selectedTab && gestureMode == TabGestureMode.NONE) return
        cancelGestureImmediately()
        if (tab == selectedTab) {
            cancelTapImmediately()
            return
        }
        val from = selectedTab
        warmTabsState.value = warmTabsState.value + setOf(from, tab)
        tapJob?.cancel()
        val generation = ++tapGeneration
        outgoingTab = from
        selectedTab = tab
        tapJob = navigationScope.launch(start = CoroutineStart.UNDISPATCHED) {
            tapAlpha.snapTo(0f)
            try {
                tapAlpha.animateTo(1f, effectsSpec)
            } finally {
                if (generation == tapGeneration) {
                    outgoingTab = null
                    tapJob = null
                }
            }
        }
    }

    fun beginSystemBack(edge: Int): Boolean {
        val source = selectedTab
        if (source == MainTab.OVERVIEW) return false
        if (gestureMode != TabGestureMode.NONE) return false
        cancelTapImmediately()
        gestureJob?.cancel()
        gestureJob = null
        gestureGeneration += 1
        gestureMode = TabGestureMode.SYSTEM_BACK
        gestureSourceTab = source
        gestureTargetTab = MainTab.OVERVIEW
        gestureSwipeEdge = edge
        warmTabsState.value = warmTabsState.value + setOf(source, MainTab.OVERVIEW)
        backDragJob?.cancel()
        backDragJob = null
        lastBackTarget = -1f
        backTouchTracker.startX = 0f
        backTouchTracker.startY = 0f
        backTouchTracker.useTouchX = false
        backTouchDeltaY = 0f
        return true
    }

    fun beginPager(step: Int): Boolean {
        if (gestureMode != TabGestureMode.NONE) return false
        val source = selectedTab
        val idx = visibleTabs.indexOf(source)
        val target = if (idx >= 0) visibleTabs.getOrNull(idx + step) else null
        if (target == null) return false
        cancelTapImmediately()
        gestureJob?.cancel()
        gestureJob = null
        gestureGeneration += 1
        gestureMode = TabGestureMode.PAGER
        gestureSourceTab = source
        gestureTargetTab = target
        warmTabsState.value = warmTabsState.value + setOf(source, target)
        gesturePagerForward = step > 0
        gestureSwipeEdge = if (step > 0) BackEventCompat.EDGE_LEFT else BackEventCompat.EDGE_RIGHT
        navigationScope.launch(start = CoroutineStart.UNDISPATCHED) {
            gestureProgress.snapTo(0f)
        }
        return true
    }

    suspend fun updateGestureProgress(progress: Float) {
        if (gestureMode == TabGestureMode.NONE) return
        gestureProgress.snapTo(progress.coerceIn(0f, 1f))
    }

    fun animateSystemBackProgress(target: Float) {
        if (gestureMode != TabGestureMode.SYSTEM_BACK) return
        val clamped = target.coerceIn(0f, 1f)
        if (lastBackTarget >= 0f && abs(clamped - lastBackTarget) < 0.0005f) return
        lastBackTarget = clamped
        val dragStiffness = if (dax.predictiveBackStyle == PredictiveBackStyle.COLOR_OS) 5000f else 1500f
        backDragJob = navigationScope.launch(start = CoroutineStart.UNDISPATCHED) {
            gestureProgress.animateTo(
                targetValue = clamped,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = dragStiffness,
                    visibilityThreshold = 0.0005f
                )
            )
        }
    }

    fun finishGesture(commit: Boolean, progressVelocity: Float = 0f) {
        if (gestureMode == TabGestureMode.NONE) return
        backDragJob?.cancel()
        backDragJob = null
        lastBackTarget = -1f
        val generation = gestureGeneration
        val material3SystemBack = gestureMode == TabGestureMode.SYSTEM_BACK &&
            dax.predictiveBackStyle == PredictiveBackStyle.MATERIAL_3
        val colorOsSystemBack = gestureMode == TabGestureMode.SYSTEM_BACK &&
            dax.predictiveBackStyle == PredictiveBackStyle.COLOR_OS
        gestureJob?.cancel()
        gestureJob = navigationScope.launch {
            try {
                if (commit) {
                    haptics.click()
                    if (material3SystemBack) {
                        backCommitProgress.animateTo(1f, animationSpec = effectsSpec)
                        if (generation == gestureGeneration) {
                            selectedTab = MainTab.OVERVIEW
                            gestureMode = TabGestureMode.NONE
                            gestureProgress.snapTo(0f)
                            backCommitProgress.snapTo(0f)
                            backTouchDeltaY = 0f
                            backTouchTracker.startX = 0f
                            backTouchTracker.startY = 0f
                            backTouchTracker.useTouchX = false
                        }
                    } else if (colorOsSystemBack) {
                        val width = tabContentWidthPx.coerceAtLeast(1).toFloat()
                        val minVelocity = 120f / width
                        val maxVelocity = 10000f / width
                        gestureProgress.animateTo(
                            targetValue = 1f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = 400f,
                                visibilityThreshold = 0.0005f
                            ),
                            initialVelocity = maxOf(progressVelocity, minVelocity).coerceAtMost(maxVelocity)
                        )
                        if (generation == gestureGeneration) {
                            val target = gestureTargetTab
                            selectedTab = target
                            gestureMode = TabGestureMode.NONE
                            gestureProgress.snapTo(0f)
                        }
                    } else {
                        gestureProgress.animateTo(
                            targetValue = 1f,
                            animationSpec = effectsSpec,
                            initialVelocity = progressVelocity.coerceIn(0f, 8f)
                        )
                        if (generation == gestureGeneration) {
                            val target = gestureTargetTab
                            selectedTab = target
                            gestureMode = TabGestureMode.NONE
                            gestureProgress.snapTo(0f)
                        }
                    }
                } else {
                    if (material3SystemBack) {
                        backCommitProgress.snapTo(0f)
                    }
                    if (colorOsSystemBack) {
                        val width = tabContentWidthPx.coerceAtLeast(1).toFloat()
                        gestureProgress.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = 450f,
                                visibilityThreshold = 0.0005f
                            ),
                            initialVelocity = progressVelocity.coerceIn(-10000f / width, 0f)
                        )
                    } else {
                        gestureProgress.animateTo(
                            targetValue = 0f,
                            animationSpec = effectsSpec,
                            initialVelocity = progressVelocity.coerceIn(-8f, 0f)
                        )
                    }
                    if (generation == gestureGeneration) {
                        gestureMode = TabGestureMode.NONE
                        gestureProgress.snapTo(0f)
                        backCommitProgress.snapTo(0f)
                        backTouchDeltaY = 0f
                        backTouchTracker.startX = 0f
                        backTouchTracker.startY = 0f
                        backTouchTracker.useTouchX = false
                    }
                }
            } catch (cancelled: CancellationException) {
                if (generation == gestureGeneration) {
                    gestureJob = null
                    gestureMode = TabGestureMode.NONE
                    backTouchDeltaY = 0f
                    backTouchTracker.startX = 0f
                    backTouchTracker.startY = 0f
                    backTouchTracker.useTouchX = false
                    navigationScope.launch(start = CoroutineStart.UNDISPATCHED) {
                        gestureProgress.snapTo(0f)
                        backCommitProgress.snapTo(0f)
                    }
                }
                throw cancelled
            } finally {
                if (generation == gestureGeneration) {
                    gestureJob = null
                    if (gestureMode == TabGestureMode.NONE) {
                        backTouchDeltaY = 0f
                        backTouchTracker.startX = 0f
                        backTouchTracker.startY = 0f
                        backTouchTracker.useTouchX = false
                        navigationScope.launch(start = CoroutineStart.UNDISPATCHED) {
                            backCommitProgress.snapTo(0f)
                        }
                    }
                }
            }
        }
    }

    fun cancelGesture(progressVelocity: Float = 0f) = finishGesture(
        commit = false,
        progressVelocity = progressVelocity
    )

    LaunchedEffect(showDolbyTab) {
        if (!showDolbyTab && selectedTab == MainTab.DOLBY) {
            cancelGestureImmediately()
            cancelTapImmediately()
            selectedTab = MainTab.OVERVIEW
        }
    }

    // Bottom-sheet / sub-route back: dismiss the overlay on commit.
    PredictiveBackHandler(enabled = subRoute != null) { progressFlow ->
        try {
            progressFlow.collect { }
            subRoute = null
        } catch (_: CancellationException) {
        }
    }

    // System-edge predictive back always targets Overview; disabled on Overview so the
    // platform's back-to-home keeps working.
    PredictiveBackHandler(
        enabled = subRoute == null && selectedTab != MainTab.OVERVIEW && dax.env != null
    ) { progressFlow ->
        var started = false
        try {
            progressFlow.collect { backEvent ->
                if (!started) {
                    if (!beginSystemBack(backEvent.swipeEdge)) return@collect
                    backTouchTracker.startX = backEvent.touchX
                    backTouchTracker.startY = backEvent.touchY
                    backTouchTracker.useTouchX = backEvent.touchX > 0f || backEvent.touchY > 0f
                    started = true
                }
                backTouchDeltaY = backEvent.touchY - backTouchTracker.startY
                if (dax.predictiveBackStyle == PredictiveBackStyle.MATERIAL_3) {
                    animateSystemBackProgress(backEvent.progress)
                } else {
                    val dx = if (gestureSwipeEdge == BackEventCompat.EDGE_LEFT) {
                        backEvent.touchX - backTouchTracker.startX
                    } else {
                        backTouchTracker.startX - backEvent.touchX
                    }
                    if (backTouchTracker.useTouchX && tabContentWidthPx > 0) {
                        animateSystemBackProgress((dx / tabContentWidthPx.toFloat()).coerceIn(0f, 1f))
                    } else {
                        animateSystemBackProgress(backEvent.progress)
                    }
                }
            }
            if (started) {
                val releaseVelocity = gestureProgress.velocity
                finishGesture(commit = true, progressVelocity = releaseVelocity)
            } else {
                haptics.click()
                requestTab(MainTab.OVERVIEW)
            }
        } catch (cancelled: CancellationException) {
            if (started) cancelGesture(progressVelocity = gestureProgress.velocity)
            throw cancelled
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
                )

                RootGateState.MAIN -> {
                    val widthClass = rememberWindowWidthClass()
                    val useRail = widthClass != AppWindowWidthClass.COMPACT
                    val dolbyManualPending = if (showDolbyTab && !dax.autoPersistEnabled) dax.currentDiff.entries.size else 0
                    val navItems = buildList {
                        add(
                            NavDestinationItem(
                                id = MainTab.OVERVIEW.id,
                                label = stringResource(R.string.nav_overview),
                                icon = AppIcons.Overview,
                            ),
                        )
                        add(
                            NavDestinationItem(
                                id = MainTab.SOUND.id,
                                label = stringResource(R.string.nav_sound),
                                icon = AppIcons.Tune,
                                badgeCount = uiState.pendingSystemChangeCount,
                            ),
                        )
                        if (showDolbyTab) {
                            add(
                                NavDestinationItem(
                                    id = MainTab.DOLBY.id,
                                    label = stringResource(R.string.nav_dolby),
                                    icon = AppIcons.SurroundSound,
                                    badgeCount = dolbyManualPending,
                                ),
                            )
                        }
                        add(
                            NavDestinationItem(
                                id = MainTab.DIAGNOSTICS.id,
                                label = stringResource(R.string.nav_diagnostics),
                                icon = AppIcons.Diagnostics,
                            ),
                        )
                        add(
                            NavDestinationItem(
                                id = MainTab.RECOVERY.id,
                                label = stringResource(R.string.nav_recovery),
                                icon = AppIcons.Shield,
                            ),
                        )
                        add(
                            NavDestinationItem(
                                id = MainTab.SETTINGS.id,
                                label = stringResource(R.string.nav_settings),
                                icon = AppIcons.Settings,
                            ),
                        )
                    }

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

                                        val renderTab: @Composable (MainTab, Boolean) -> Unit = { tab, _ ->
                        tabStateHolder.SaveableStateProvider(tab.name) {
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
                                                hasDolby = showDolbyTab,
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
                                                onSetUiStyle = viewModel::setUiStyle,
                                                onSetMiuixUseMonet = viewModel::setMiuixUseMonet,
                                                onSetThemeMode = viewModel::setThemeMode,
                                                onSetThemePreset = viewModel::setThemePreset,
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
                                                onOpenAbout = { subRoute = SubRoute.ABOUT },
                                            )
                                        }
                        }
                    }

                    val contentBlock: @Composable (Modifier) -> Unit = { contentModifier ->
                        Box(
                            modifier = contentModifier
                                .fillMaxSize()
                                .pointerInput(dax.env, dax.predictiveBackFullScreenSwipe, tabContentWidthPx, density) {
                                    if (dax.env != null && dax.predictiveBackFullScreenSwipe) {
                                        awaitEachGesture {
                                            val down = awaitFirstDown(
                                                requireUnconsumed = false,
                                                pass = PointerEventPass.Initial
                                            )
                                            val velocityTracker = VelocityTracker()
                                            velocityTracker.addPosition(down.uptimeMillis, down.position)
                                            var active = false
                                            var swipeForward = true
                                            var pagerSeekJob: Job? = null
                                            fun dispatchProgress(progress: Float) {
                                                pagerSeekJob?.cancel()
                                                pagerSeekJob = navigationScope.launch(start = CoroutineStart.UNDISPATCHED) {
                                                    updateGestureProgress(progress)
                                                }
                                            }
                                            fun cancelOwnedGesture() {
                                                pagerSeekJob?.cancel()
                                                pagerSeekJob = null
                                                if (active) cancelGesture()
                                                active = false
                                            }
                                            try {
                                                val touchSlop = viewConfiguration.touchSlop
                                                val flingThresholdPx = with(density) { 400.dp.toPx() }
                                                while (true) {
                                                    val event = awaitPointerEvent(PointerEventPass.Main)
                                                    if (event.changes.any { it.id != down.id && it.pressed }) {
                                                        cancelOwnedGesture()
                                                        break
                                                    }
                                                    val change = event.changes.firstOrNull { it.id == down.id }
                                                    if (change == null) {
                                                        cancelOwnedGesture()
                                                        break
                                                    }
                                                    val dx = change.position.x - down.position.x
                                                    val dy = change.position.y - down.position.y
                                                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                                                    if (!change.pressed) {
                                                        if (active) {
                                                            if (change.changedToUp()) {
                                                                change.consume()
                                                                val progress = swipeProgressForFinger(dx, tabContentWidthPx)
                                                                val velocityX = velocityTracker.calculateVelocity().x
                                                                val towardTargetVelocity = if (swipeForward) -velocityX else velocityX
                                                                val shouldCommit = towardTargetVelocity >= flingThresholdPx ||
                                                                    (progress >= 0.30f && towardTargetVelocity > -flingThresholdPx)
                                                                val progressVelocity = towardTargetVelocity / tabContentWidthPx.coerceAtLeast(1)
                                                                pagerSeekJob?.cancel()
                                                                pagerSeekJob = null
                                                                finishGesture(commit = shouldCommit, progressVelocity = progressVelocity)
                                                                active = false
                                                            } else {
                                                                pagerSeekJob?.cancel()
                                                                pagerSeekJob = null
                                                                cancelGesture()
                                                                active = false
                                                            }
                                                        }
                                                        break
                                                    }
                                                    if (dx == 0f && dy == 0f) continue
                                                    if (change.isConsumed) {
                                                        cancelOwnedGesture()
                                                        break
                                                    }
                                                    val horizontalDominant = abs(dx) > abs(dy) * 1.5f
                                                    val verticalDominant = abs(dy) > touchSlop && abs(dy) > abs(dx) * 1.15f
                                                    if (!active) {
                                                        if (verticalDominant) break
                                                        val step = when {
                                                            dx < -touchSlop && horizontalDominant -> 1
                                                            dx > touchSlop && horizontalDominant -> -1
                                                            else -> 0
                                                        }
                                                        if (step != 0) {
                                                            if (!beginPager(step)) break
                                                            active = true
                                                            swipeForward = step > 0
                                                            change.consume()
                                                            dispatchProgress(swipeProgressForFinger(dx, tabContentWidthPx))
                                                        }
                                                    } else {
                                                        change.consume()
                                                        dispatchProgress(swipeProgressForFinger(dx, tabContentWidthPx))
                                                    }
                                                }
                                            } catch (cancelled: CancellationException) {
                                                cancelOwnedGesture()
                                                throw cancelled
                                            }
                                        }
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
                                    null -> {
                                        val isMaterial3Back = dax.predictiveBackStyle == PredictiveBackStyle.MATERIAL_3
                                        val dark = when (uiState.themeMode) {
                                            AppThemeMode.DARK, AppThemeMode.OLED -> true
                                            AppThemeMode.LIGHT -> false
                                            AppThemeMode.SYSTEM -> isSystemInDarkTheme()
                                        }
                                        val scrimBaseAlpha = if (dax.predictiveBackScrim) {
                                            if (dark) 0.32f else 0.16f
                                        } else {
                                            0f
                                        }
                                        BoxWithConstraints(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .statusBarsPadding()
                                                .clipToBounds()
                                                .onSizeChanged { tabContentWidthPx = it.width },
                                            contentAlignment = Alignment.TopCenter,
                                        ) {
                                            val widthPx = constraints.maxWidth.toFloat()
                                            val heightPx = constraints.maxHeight.toFloat()
                                            visibleTabs.filter { it in warmTabsState.value }.forEach { tab ->
                                                key(tab) {
                                                    val outgoingTab = outgoingTabState.value
                                                    val gestureMode = gestureModeState.value
                                                    val gestureSourceTab = gestureSourceTabState.value
                                                    val gestureTargetTab = gestureTargetTabState.value
                                                    val gestureSwipeEdge = gestureSwipeEdgeState.intValue
                                                    val gesturePagerForward = gesturePagerForwardState.value
                                                    val role = when {
                                                        gestureMode == TabGestureMode.SYSTEM_BACK && tab == gestureTargetTab -> TabLayerRole.BACK_TARGET
                                                        gestureMode == TabGestureMode.SYSTEM_BACK && tab == gestureSourceTab -> TabLayerRole.BACK_SOURCE
                                                        gestureMode == TabGestureMode.PAGER && tab == gestureTargetTab -> TabLayerRole.PAGER_TARGET
                                                        gestureMode == TabGestureMode.PAGER && tab == gestureSourceTab -> TabLayerRole.PAGER_SOURCE
                                                        outgoingTab == tab && tab != selectedTab -> TabLayerRole.TAP_OUTGOING
                                                        tab == selectedTab && outgoingTab != null -> TabLayerRole.TAP_INCOMING
                                                        tab == selectedTab -> TabLayerRole.IDLE
                                                        else -> TabLayerRole.HIDDEN
                                                    }
                                                    val isVisible = role != TabLayerRole.HIDDEN
                                                    val layerZ = when (role) {
                                                        TabLayerRole.HIDDEN -> -1f
                                                        TabLayerRole.TAP_OUTGOING,
                                                        TabLayerRole.BACK_TARGET,
                                                        TabLayerRole.PAGER_TARGET -> 0f
                                                        else -> 1f
                                                    }
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxSize()
                                                            .zIndex(layerZ)
                                                            .graphicsLayer {
                                                                when (role) {
                                                                    TabLayerRole.HIDDEN -> {
                                                                        alpha = 0f
                                                                        translationX = widthPx * 2f
                                                                    }
                                                                    TabLayerRole.IDLE -> Unit
                                                                    TabLayerRole.TAP_OUTGOING -> {
                                                                        alpha = 1f - tapAlpha.value
                                                                        scaleX = 1f
                                                                        scaleY = 1f
                                                                    }
                                                                    TabLayerRole.TAP_INCOMING -> {
                                                                        alpha = tapAlpha.value
                                                                        scaleX = 1f
                                                                        scaleY = 1f
                                                                    }
                                                                    TabLayerRole.BACK_TARGET -> {
                                                                        val progress = gestureProgress.value.coerceIn(0f, 1f)
                                                                        if (isMaterial3Back) {
                                                                            val eased = 1f - (1f - progress) * (1f - progress)
                                                                            val commit = backCommitProgress.value.coerceIn(0f, 1f)
                                                                            val reveal = (eased + (1f - eased) * commit).coerceIn(0f, 1f)
                                                                            val scale = 0.95f + 0.05f * reveal
                                                                            scaleX = scale
                                                                            scaleY = scale
                                                                        } else {
                                                                            translationX = -0.25f * widthPx * (1f - progress)
                                                                        }
                                                                    }
                                                                    TabLayerRole.BACK_SOURCE -> {
                                                                        val progress = gestureProgress.value.coerceIn(0f, 1f)
                                                                        if (isMaterial3Back) {
                                                                            val eased = 1f - (1f - progress) * (1f - progress)
                                                                            val commit = backCommitProgress.value.coerceIn(0f, 1f)
                                                                            val swipeDir = if (gestureSwipeEdge == BackEventCompat.EDGE_LEFT) 1f else -1f
                                                                            val maxShiftY = minOf(
                                                                                with(density) { 28.dp.toPx() },
                                                                                (heightPx * 0.05f - with(density) { 8.dp.toPx() }).coerceAtLeast(0f)
                                                                            )
                                                                            val normalizedY = (backTouchDeltaYState.floatValue / with(density) { 180.dp.toPx() }).coerceIn(-1f, 1f)
                                                                            val dragTranslationY = normalizedY * maxShiftY * eased
                                                                            val dragTranslationX = swipeDir * with(density) { 16.dp.toPx() } * eased
                                                                            val finalScale = (1f - 0.10f * eased) - 0.08f * commit
                                                                            scaleX = finalScale
                                                                            scaleY = finalScale
                                                                            translationX = dragTranslationX
                                                                            translationY = dragTranslationY
                                                                            alpha = (1f - commit * 1.15f).coerceIn(0f, 1f)
                                                                            shape = RoundedCornerShape((28.dp * maxOf(eased, commit)).toPx())
                                                                            clip = eased > 0f || commit > 0f
                                                                        } else {
                                                                            translationX = progress * widthPx
                                                                            shape = RectangleShape
                                                                            clip = false
                                                                        }
                                                                    }
                                                                    TabLayerRole.PAGER_TARGET -> {
                                                                        val progress = gestureProgress.value.coerceIn(0f, 1f)
                                                                        translationX = if (gesturePagerForward) (1f - progress) * widthPx else -(1f - progress) * widthPx
                                                                    }
                                                                    TabLayerRole.PAGER_SOURCE -> {
                                                                        val progress = gestureProgress.value.coerceIn(0f, 1f)
                                                                        translationX = if (gesturePagerForward) -progress * widthPx else progress * widthPx
                                                                    }
                                                                }
                                                            }
                                                            .then(
                                                                if (isVisible) Modifier else Modifier
                                                                    .focusProperties { canFocus = false }
                                                                    .clearAndSetSemantics { }
                                                            )
                                                            .background(
                                                                if (role == TabLayerRole.BACK_SOURCE) MaterialTheme.colorScheme.background
                                                                else MaterialTheme.colorScheme.surface
                                                            ),
                                                        contentAlignment = Alignment.TopCenter,
                                                    ) {
                                                        renderTab(tab, isVisible)
                                                    }
                                                }
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .zIndex(0.5f)
                                                    .graphicsLayer {
                                                        alpha = if (gestureModeState.value == TabGestureMode.SYSTEM_BACK) {
                                                            val progress = gestureProgress.value.coerceIn(0f, 1f)
                                                            if (isMaterial3Back) {
                                                                val eased = 1f - (1f - progress) * (1f - progress)
                                                                val commit = backCommitProgress.value.coerceIn(0f, 1f)
                                                                val reveal = (eased + (1f - eased) * commit).coerceIn(0f, 1f)
                                                                scrimBaseAlpha * (1f - reveal)
                                                            } else {
                                                                scrimBaseAlpha * (1f - progress)
                                                            }
                                                        } else {
                                                            0f
                                                        }
                                                    }
                                                    .background(Color.Black)
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.CenterStart)
                                                    .width(24.dp)
                                                    .fillMaxHeight()
                                                    .zIndex(0.6f)
                                                    .graphicsLayer {
                                                        val colorOsBack = gestureModeState.value == TabGestureMode.SYSTEM_BACK && !isMaterial3Back
                                                        val progress = if (colorOsBack) gestureProgress.value.coerceIn(0f, 1f) else 1f
                                                        translationX = progress * widthPx - 24.dp.toPx()
                                                        alpha = if (colorOsBack) 0.18f * (1f - progress) else 0f
                                                    }
                                                    .background(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black)))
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
                                        onSelect = { id -> requestTab(MainTab.entries.first { it.id == id }) },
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
                                            onSelect = { id -> requestTab(MainTab.entries.first { it.id == id }) },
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
                            onDismiss = viewModel::closePlanReviewSheet,
                            onDiscard = viewModel::discardDraftChanges,
                            onConfirmApply = { hotRestart ->
                                viewModel.requestApplyPendingPlan(summary = manualApplySummary, hotRestartAudio = hotRestart)
                            },
                            expertMode = uiState.expertMode,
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
