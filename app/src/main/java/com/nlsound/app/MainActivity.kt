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
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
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
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nlsound.app.service.IntegrityNotificationHelper
import com.nlsound.app.ui.MainViewModel
import com.nlsound.app.ui.UiMessage
import com.nlsound.app.ui.resolveAppLanguageTag
import com.nlsound.app.ui.components.AppAdaptiveDialog
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.AppWindowWidthClass
import com.nlsound.app.ui.components.ExpressiveNavigationRail
import com.nlsound.app.ui.components.LocalHapticEnabled
import com.nlsound.app.ui.components.LocalTabActive
import com.nlsound.app.ui.components.NavDestinationItem
import com.nlsound.app.ui.components.PredictiveBackConfig
import com.nlsound.app.ui.components.PredictiveBackDrillHost
import com.nlsound.app.ui.components.LocalPredictiveBackConfig
import com.nlsound.app.ui.infographics.LocalShowStockCurve
import com.nlsound.app.ui.components.materialBackReveal
import com.nlsound.app.ui.components.expressive.ExpressiveBottomBar
import com.nlsound.app.ui.components.rememberSystemAnimationsEnabled
import com.nlsound.app.ui.components.rememberWindowWidthClass
import com.nlsound.app.ui.screens.AboutScreen
import com.nlsound.app.ui.screens.AcdbGraphInspectorScreen
import com.nlsound.app.ui.screens.AcdbTunerScreen
import com.nlsound.app.ui.screens.AmpInspectorScreen
import com.nlsound.app.ui.screens.AmpTunerScreen
import com.nlsound.app.ui.screens.DiagnosticsScreen
import com.nlsound.app.ui.screens.TinymixManagerScreen
import com.nlsound.app.ui.screens.DolbyTuningContent
import com.nlsound.app.ui.screens.IntegrityRepairSheet
import com.nlsound.app.ui.screens.OnboardingScreen
import com.nlsound.app.ui.screens.OverviewScreen
import com.nlsound.app.ui.screens.PlanReviewSheet
import com.nlsound.app.ui.screens.RecoveryCenterScreen
import com.nlsound.app.ui.screens.RootGateScreen
import com.nlsound.app.ui.screens.SettingsScreen
import com.nlsound.app.ui.screens.SplashScreen
import com.nlsound.app.ui.screens.SystemTuningContent
import com.nlsound.app.ui.screens.TweakInspectorSheet
import com.nlsound.app.ui.theme.DisplayRefreshRateController
import com.nlsound.app.ui.theme.NLSoundTheme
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
    TINYMIX_MANAGER,
    OVERRIDIFY_CENTER,
    ACDB_TUNER,
    ACDB_GRAPH_INSPECTOR,
    AMP_TUNER,
    AMP_INSPECTOR,
}

private enum class RootGateState {
    SPLASH,
    ROOT_BLOCKED,
    ONBOARDING,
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
    val themeMode: com.nlsound.app.ui.theme.AppThemeMode,
    val themePreset: com.nlsound.app.ui.theme.AppThemePreset,
    val hapticsEnabled: Boolean,
)

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by lazy {
        ViewModelProvider(
            owner = application as NLSoundApplication,
            factory = ViewModelProvider.AndroidViewModelFactory.getInstance(application),
        )[MainViewModel::class.java]
    }

    override fun attachBaseContext(newBase: Context) {
        val prefs = newBase.getSharedPreferences(AppPreferences.MAIN_PREFS, Context.MODE_PRIVATE)
        val systemLocale = newBase.resources.configuration.locales.get(0) ?: Locale.getDefault()
        val tag = resolveAppLanguageTag(prefs.getString("language_tag", null), systemLocale)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val prefs = getSharedPreferences(AppPreferences.MAIN_PREFS, MODE_PRIVATE)
            val desiredTag = resolveAppLanguageTag(prefs.getString("language_tag", null))
            val lm = getSystemService(LocaleManager::class.java)
            val currentLocales = lm?.applicationLocales
            if (currentLocales == null || currentLocales.isEmpty ||
                !currentLocales.toLanguageTags().equals(desiredTag, ignoreCase = true)
            ) {
                lm?.applicationLocales = LocaleList.forLanguageTags(desiredTag)
            }
        }
        handleIncomingIntent(intent)

        setContent {
            val initial = viewModel.uiState.value
            val initialSlice = remember {
                AppChromeThemeSlice(
                    themeMode = initial.themeMode,
                    themePreset = initial.themePreset,
                    hapticsEnabled = initial.hapticsEnabled,
                )
            }
            val themeSlice by remember(viewModel) {
                viewModel.uiState
                    .map { st ->
                        AppChromeThemeSlice(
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

    override fun onStop() {
        super.onStop()
        (application as? NLSoundApplication)?.container?.telemetry?.flush()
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
        val resolved = resolveAppLanguageTag(tag)
        viewModel.setLanguageTag(resolved)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val lm = getSystemService(LocaleManager::class.java)
            lm?.applicationLocales = LocaleList.forLanguageTags(resolved)
        } else {
            recreate()
        }
    }

    private fun shareSupportPackFile(file: File) {
        val _ = runCatching {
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
    val animationsEnabled = rememberSystemAnimationsEnabled()

    var selectedTab by rememberSaveable { mutableStateOf(MainTab.OVERVIEW) }
    var subRoute by rememberSaveable { mutableStateOf<SubRoute?>(null) }
    var inspectorParentRoute by rememberSaveable { mutableStateOf<SubRoute?>(null) }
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
                Lifecycle.Event.ON_STOP -> {
                    isForeground = false
                    viewModel.updateLivePipelineVisibility(foreground = false, pipelineScreenVisible = false)
                    dax.flushPendingAutoPersist()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.updateLivePipelineVisibility(foreground = false, pipelineScreenVisible = false)
        }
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

    var pendingOverridifyReportText by remember { mutableStateOf<String?>(null) }
    val exportOverridifyReportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri ->
        val text = pendingOverridifyReportText
        pendingOverridifyReportText = null
        if (uri != null && text != null) viewModel.exportOverridifyReportToUri(uri, text)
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

    val gateState = when {
        uiState.isInitializing || !viewModel.splashAnimationDone -> RootGateState.SPLASH
        uiState.isRootBlocked -> RootGateState.ROOT_BLOCKED
        uiState.showOnboarding -> RootGateState.ONBOARDING
        else -> RootGateState.MAIN
    }

    LaunchedEffect(gateState, selectedTab, subRoute) {
        if (gateState == RootGateState.MAIN) {
            val screenName = subRoute?.name?.lowercase() ?: selectedTab.id
            viewModel.trackScreenView(screenName)
        }
    }

    // System-edge predictive back always targets Overview; disabled on Overview so the
    // platform's back-to-home keeps working.
    PredictiveBackHandler(
        enabled = gateState == RootGateState.MAIN && subRoute == null && selectedTab != MainTab.OVERVIEW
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
                backTouchDeltaY = if (backTouchTracker.useTouchX && (backEvent.touchX > 0f || backEvent.touchY > 0f)) {
                    backEvent.touchY - backTouchTracker.startY
                } else {
                    0f
                }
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

    val motion = MaterialTheme.motionScheme

    CompositionLocalProvider(
        LocalPredictiveBackConfig provides PredictiveBackConfig(
            style = dax.predictiveBackStyle,
            scrimEnabled = dax.predictiveBackScrim,
        ),
        LocalShowStockCurve provides dax.showStockCurve,
    ) {
    AnimatedContent(
        targetState = gateState,
        transitionSpec = {
            if (!animationsEnabled) {
                EnterTransition.None togetherWith ExitTransition.None
            } else {
                fadeIn(animationSpec = motion.defaultEffectsSpec())
                    .togetherWith(fadeOut(animationSpec = motion.fastEffectsSpec()))
            }
        },
        label = "rootGateTransition",
    ) { gate ->
            when (gate) {
                RootGateState.SPLASH -> SplashScreen(
                    stage = uiState.splashStage,
                    onAnimationFinished = { viewModel.markSplashAnimationDone() },
                )

                RootGateState.ROOT_BLOCKED -> RootGateScreen(
                    onRetryRoot = { viewModel.bootstrapEnvironment() },
                )

                RootGateState.ONBOARDING -> OnboardingScreen(
                    uiState = uiState,
                    isDolbyDetected = showDolbyTab,
                    onSetLanguageTag = onApplyLanguage,
                    onSetThemeMode = viewModel::setThemeMode,
                    onSetThemePreset = viewModel::setThemePreset,
                    onSetTelemetrySelection = viewModel::setOnboardingTelemetrySelection,
                    onConfirmTelemetry = viewModel::confirmOnboardingTelemetry,
                    onRescanHardware = { viewModel.refreshHardwareAndState() },
                    onInspectTweak = viewModel::inspectTweak,
                    onCheckRemoteAcdb = viewModel::checkRemoteAcdbAvailability,
                    onAcceptDisclaimer = viewModel::acceptDisclaimer,
                    onFinish = { draft, openPlan ->
                        viewModel.completeOnboarding(applyDraft = draft, openPlanSheet = openPlan)
                    },
                )

                RootGateState.MAIN -> {
                    val widthClass = rememberWindowWidthClass()
                    val useRail = widthClass != AppWindowWidthClass.COMPACT
                    val dolbyManualPending = if (showDolbyTab && !dax.autoPersistEnabled) dax.currentDiff.entries.size else 0
                    val integrityAlertCount = if (uiState.integrityReport.hasAlert) {
                        uiState.integrityReport.totalActiveIssueCount.coerceAtLeast(1)
                    } else {
                        0
                    }
                    val navOverviewLabel = stringResource(R.string.nav_overview)
                    val navSoundLabel = stringResource(R.string.nav_sound)
                    val navDolbyLabel = stringResource(R.string.nav_dolby)
                    val navDiagnosticsLabel = stringResource(R.string.nav_diagnostics)
                    val navRecoveryLabel = stringResource(R.string.nav_recovery)
                    val navSettingsLabel = stringResource(R.string.nav_settings)
                    val navItems = remember(
                        showDolbyTab,
                        uiState.pendingSystemChangeCount,
                        dolbyManualPending,
                        integrityAlertCount,
                        navOverviewLabel,
                        navSoundLabel,
                        navDolbyLabel,
                        navDiagnosticsLabel,
                        navRecoveryLabel,
                        navSettingsLabel,
                    ) {
                        buildList {
                            add(
                                NavDestinationItem(
                                    id = MainTab.OVERVIEW.id,
                                    label = navOverviewLabel,
                                    icon = AppIcons.Overview,
                                ),
                            )
                            add(
                                NavDestinationItem(
                                    id = MainTab.SOUND.id,
                                    label = navSoundLabel,
                                    icon = AppIcons.Tune,
                                    badgeCount = uiState.pendingSystemChangeCount,
                                ),
                            )
                            if (showDolbyTab) {
                                add(
                                    NavDestinationItem(
                                        id = MainTab.DOLBY.id,
                                        label = navDolbyLabel,
                                        icon = AppIcons.SurroundSound,
                                        badgeCount = dolbyManualPending,
                                    ),
                                )
                            }
                            add(
                                NavDestinationItem(
                                    id = MainTab.DIAGNOSTICS.id,
                                    label = navDiagnosticsLabel,
                                    icon = AppIcons.Diagnostics,
                                ),
                            )
                            add(
                                NavDestinationItem(
                                    id = MainTab.RECOVERY.id,
                                    label = navRecoveryLabel,
                                    icon = AppIcons.Shield,
                                    badgeCount = integrityAlertCount,
                                ),
                            )
                            add(
                                NavDestinationItem(
                                    id = MainTab.SETTINGS.id,
                                    label = navSettingsLabel,
                                    icon = AppIcons.Settings,
                                ),
                            )
                        }
                    }

                    val usbMicSummary = stringResource(R.string.tx_trigger_usb_tile)
                    val manualApplySummary = stringResource(R.string.tx_trigger_manual)
                    val cleanReapplySummary = stringResource(R.string.tx_trigger_clean_reapply)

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
                                                onOpenSystemTuning = { requestTab(MainTab.SOUND) },
                                                onOpenDolbyStudio = { requestTab(MainTab.DOLBY) },
                                                onOpenDiagnostics = { requestTab(MainTab.DIAGNOSTICS) },
                                                onOpenRecoveryCenter = { requestTab(MainTab.RECOVERY) },
                                                onToggleUsbMic = { viewModel.toggleUsbMicFixQuick(usbMicSummary) },
                                                onOpenIntegritySheet = viewModel::openIntegritySheet,
                                                onRefreshScan = { viewModel.refreshHardwareAndState() },
                                                onSetOverviewCards = viewModel::setOverviewCards,
                                                onResetOverviewCards = viewModel::resetOverviewCards,
                                            )

                                            MainTab.SOUND -> SystemTuningContent(
                                                uiState = uiState,
                                                propTruthScanState = viewModel.propTruthScanState,
                                                hasDolby = showDolbyTab,
                                                onUpdateDraft = viewModel::updateDraft,
                                                onResetDraftToStock = viewModel::resetDraftToStock,
                                                onDiscardDraft = viewModel::discardDraftChanges,
                                                onOpenPlanReview = viewModel::openPlanReviewSheet,
                                                onCheckRemoteAcdb = viewModel::checkRemoteAcdbAvailability,
                                                onInspectTweak = viewModel::inspectTweak,
                                                onOpenTinymixManager = {
                                                    viewModel.openTinymixManager()
                                                    subRoute = SubRoute.TINYMIX_MANAGER
                                                },
                                                onOpenOverridifyCenter = {
                                                    viewModel.loadOverridifyCenter()
                                                    subRoute = SubRoute.OVERRIDIFY_CENTER
                                                },
                                                onOpenAcdbTuner = {
                                                    viewModel.openAcdbTuner()
                                                    subRoute = SubRoute.ACDB_TUNER
                                                },
                                                onOpenAcdbGraphInspector = {
                                                    inspectorParentRoute = null
                                                    viewModel.openAcdbGraphInspector()
                                                    subRoute = SubRoute.ACDB_GRAPH_INSPECTOR
                                                },
                                                onOpenAmpTuner = {
                                                    viewModel.openAmpTuner()
                                                    subRoute = SubRoute.AMP_TUNER
                                                },
                                                onOpenAmpInspector = {
                                                    inspectorParentRoute = null
                                                    viewModel.openAmpTuner()
                                                    subRoute = SubRoute.AMP_INSPECTOR
                                                },
                                            )

                                            MainTab.DOLBY -> DolbyTuningContent(
                                                uiState = uiState,
                                                dax = dax,
                                                onOpenSystemTuning = { requestTab(MainTab.SOUND) },
                                            )

                                            MainTab.DIAGNOSTICS -> DiagnosticsScreen(
                                                uiState = uiState,
                                                dax = dax,
                                                pipelineSnapshot = pipelineSnapshot,
                                                onRefresh = viewModel::refreshDiagnostics,
                                                onToggleLivePoll = viewModel::toggleLiveDiagnosticsPolling,
                                                onRestartAudio = viewModel::restartAudioStack,
                                                onExportSupportPack = { viewModel.exportSupportPack(onShareSupportPack) },
                                                onOpenTinymixManager = {
                                                    viewModel.openTinymixManager()
                                                    subRoute = SubRoute.TINYMIX_MANAGER
                                                },
                                            )

                                            MainTab.RECOVERY -> RecoveryCenterScreen(
                                                uiState = uiState,
                                                dax = dax,
                                                onUndoTransaction = viewModel::undoTransaction,
                                                onRestoreToTransaction = viewModel::restoreToTransaction,
                                                onReapplyAllTweaks = { viewModel.reapplyActiveTweaksFromScratch(cleanReapplySummary) },
                                                onClearDolbyOnly = { dax.clearDolbyOverlayOnly() },
                                                onFullStockRestore = viewModel::fullStockRestore,
                                                onFullCleanWipe = viewModel::fullCleanWipe,
                                                onRebootDevice = viewModel::rebootDevice,
                                                onRunIntegrityCheck = { viewModel.runIntegrityCheck(silent = false) },
                                                onOpenIntegritySheet = viewModel::openIntegritySheet,
                                                onClearIgnoredIntegrity = viewModel::clearIgnoredIntegrity,
                                                onSetForcePriorityOnBoot = viewModel::setForcePriorityOnBoot,
                                                onExportSystemProfile = {
                                                    exportSystemProfileLauncher.launch("nlsound_profile_${uiState.hardware.deviceCodename.ifBlank { "device" }}.json")
                                                },
                                                onImportSystemProfile = {
                                                    importSystemProfileLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                                                },
                                            )

                                            MainTab.SETTINGS -> SettingsScreen(
                                                uiState = uiState,
                                                dax = dax,
                                                onSetThemeMode = viewModel::setThemeMode,
                                                onSetThemePreset = viewModel::setThemePreset,
                                                onSetHapticsEnabled = viewModel::setHapticsEnabled,
                                                onSetExpertMode = viewModel::setExpertMode,
                                                onSetDetailedMode = viewModel::setDetailedMode,
                                                onSetIntegrityNotifications = { enabled ->
                                                    if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                                        !IntegrityNotificationHelper.hasNotificationPermission(context)
                                                    ) {
                                                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                                    } else {
                                                        viewModel.setIntegrityNotificationsEnabled(enabled)
                                                    }
                                                },
                                                onSetTelemetryEnabled = viewModel::setTelemetryEnabled,
                                                onSetLanguageTag = onApplyLanguage,
                                                onOpenAbout = { subRoute = SubRoute.ABOUT },
                                                onOpenOnboarding = viewModel::openOnboarding,
                                            )
                                        }
                        }
                    }

                    val contentBlock: @Composable (Modifier) -> Unit = { contentModifier ->
                        Box(
                            modifier = contentModifier
                                .fillMaxSize()
                                .pointerInput(subRoute, dax.predictiveBackFullScreenSwipe, tabContentWidthPx, density) {
                                    if (subRoute == null && dax.predictiveBackFullScreenSwipe) {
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
                                                                        val slidePx = with(density) { 24.dp.toPx() }
                                                                        val dir = if (outgoingTab != null && visibleTabs.indexOf(selectedTab) >= visibleTabs.indexOf(outgoingTab)) -1f else 1f
                                                                        alpha = 1f - tapAlpha.value
                                                                        translationX = dir * slidePx * tapAlpha.value
                                                                    }
                                                                    TabLayerRole.TAP_INCOMING -> {
                                                                        val slidePx = with(density) { 24.dp.toPx() }
                                                                        val dir = if (outgoingTab != null && visibleTabs.indexOf(selectedTab) >= visibleTabs.indexOf(outgoingTab)) 1f else -1f
                                                                        alpha = tapAlpha.value
                                                                        translationX = dir * slidePx * (1f - tapAlpha.value)
                                                                    }
                                                                    TabLayerRole.BACK_TARGET -> {
                                                                        val progress = gestureProgress.value.coerceIn(0f, 1f)
                                                                        if (isMaterial3Back) {
                                                                            val reveal = materialBackReveal(progress, backCommitProgress.value).reveal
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
                                                                            val reveal = materialBackReveal(progress, backCommitProgress.value)
                                                                            val eased = reveal.eased
                                                                            val commit = reveal.commit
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
                                                        val hasBlockingModal = uiState.applyFlow != null ||
                                                            uiState.showIntegritySheet ||
                                                            uiState.inspectedTweak != null
                                                        CompositionLocalProvider(
                                                            LocalTabActive provides (isVisible && !hasBlockingModal),
                                                        ) {
                                                            renderTab(tab, isVisible)
                                                        }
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
                                                                val reveal = materialBackReveal(progress, backCommitProgress.value).reveal
                                                                scrimBaseAlpha * (1f - reveal)
                                                            } else {
                                                                scrimBaseAlpha * (1f - progress)
                                                            }
                                                        } else {
                                                            0f
                                                        }
                                                    }
                                                    .background(MaterialTheme.colorScheme.scrim)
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
                                                    .background(Brush.horizontalGradient(listOf(Color.Transparent, MaterialTheme.colorScheme.scrim)))
                                            )
                                        }
                                    }
                    }
                    PredictiveBackDrillHost(
                        current = subRoute,
                        canGoBack = subRoute != null,
                        backTarget = if (subRoute == SubRoute.ACDB_GRAPH_INSPECTOR || subRoute == SubRoute.AMP_INSPECTOR) inspectorParentRoute else null,
                        onBackCommit = {
                            subRoute = if (subRoute == SubRoute.ACDB_GRAPH_INSPECTOR || subRoute == SubRoute.AMP_INSPECTOR) inspectorParentRoute else null
                        },
                        isForward = { from, to ->
                            to != null &&
                                !(from == SubRoute.ACDB_GRAPH_INSPECTOR && to == SubRoute.ACDB_TUNER) &&
                                !(from == SubRoute.AMP_INSPECTOR && to == SubRoute.AMP_TUNER)
                        },
                        modifier = Modifier.fillMaxSize(),
                    ) { activeSubRoute ->
                        when (activeSubRoute) {
                            SubRoute.ABOUT -> AboutScreen(
                                onBack = { subRoute = null },
                            )
                            SubRoute.TINYMIX_MANAGER -> {
                                val tmState by viewModel.tinymixState.collectAsStateWithLifecycle()
                                TinymixManagerScreen(
                                    state = tmState,
                                    customRules = uiState.draftConfig.customTinymixRules,
                                    activeCustomRules = uiState.activeConfig.customTinymixRules,
                                    onBack = { subRoute = null },
                                    onRefresh = { viewModel.refreshTinymixControls() },
                                    onSelectCard = viewModel::selectTinymixCard,
                                    onWriteControl = viewModel::writeTinymixControlLive,
                                    onRestoreControl = viewModel::restoreTinymixControlToBaseline,
                                    onToggleFavorite = viewModel::toggleTinymixFavorite,
                                    onTogglePinRule = viewModel::togglePinTinymixRule,
                                    onStageAndSave = viewModel::stageAllLiveTinymixChangesToModule,
                                    onClearAll = { viewModel.clearCustomTinymixRules(restoreLive = true) },
                                )
                            }
                            SubRoute.OVERRIDIFY_CENTER -> {
                                val overridifyState by viewModel.overridifyCenterState.collectAsStateWithLifecycle()
                                com.nlsound.app.ui.screens.OverridifyCenterScreen(
                                    propTruth = uiState.hardware.propTruth,
                                    propTruthScanState = viewModel.propTruthScanState,
                                    centerState = overridifyState,
                                    activeCustomProps = uiState.activeConfig.customSystemProps,
                                    draftCustomProps = uiState.draftConfig.customSystemProps,
                                    onBack = { subRoute = null },
                                    onRescan = viewModel::rescanOverridifyEngine,
                                    onSetCustomProp = viewModel::setCustomSystemProp,
                                    onSetCustomPropsBatch = viewModel::setCustomSystemPropsBatch,
                                    onRemoveCustomProp = viewModel::removeCustomSystemProp,
                                    onClearCustomProps = viewModel::clearCustomSystemProps,
                                    onOpenApplyPlan = viewModel::openPlanReviewSheet,
                                    onExportReport = { text ->
                                        pendingOverridifyReportText = text
                                        exportOverridifyReportLauncher.launch("nlsound_overridify_report.txt")
                                    },
                                )
                            }
                            SubRoute.AMP_TUNER -> {
                                val ampState by viewModel.ampTunerState.collectAsStateWithLifecycle()
                                AmpTunerScreen(
                                    state = ampState,
                                    currentRecipe = uiState.draftConfig.smartPaRecipe,
                                    hasPendingChanges = uiState.hasPendingSmartPaChanges,
                                    detailedMode = uiState.detailedMode,
                                    onBack = { subRoute = null },
                                    onRefresh = { viewModel.openAmpTuner(forceReload = true) },
                                    onSelectProfile = viewModel::selectAmpProfile,
                                    onSelectChip = viewModel::selectAmpChip,
                                    onUpdateFirmwareParam = viewModel::updateAmpFirmwareParam,
                                    onUpdateLiveParam = viewModel::updateAmpLiveParam,
                                    onUpdateBqfbBand = viewModel::updateAmpBqfbBand,
                                    onFlattenBqfbChannel = viewModel::flattenAmpBqfbChannel,
                                    onResetBqfbChannel = viewModel::resetAmpBqfbChannel,
                                    onUpdateSpeakerProtFlag = viewModel::updateAmpSpeakerProtFlag,
                                    onUpdateSpeakerProtWord = viewModel::updateAmpSpeakerProtWord,
                                    onResetSpeakerProtBlock = viewModel::resetAmpSpeakerProtBlock,
                                    onUpdateFirBlock = viewModel::updateAmpFirBlock,
                                    onResetFirBlock = viewModel::resetAmpFirBlock,
                                    onUpdateDspModuleToggle = viewModel::updateAmpDspModuleToggle,
                                    onUpdatePostEffectU32 = viewModel::updateAmpPostEffectU32,
                                    onUpdatePostEffectF32 = viewModel::updateAmpPostEffectF32,
                                    onUpdatePostEffectBiquad = viewModel::updateAmpPostEffectBiquad,
                                    onResetPostEffectProfile = viewModel::resetAmpPostEffectProfile,
                                    onOpenAcdbTuner = {
                                        viewModel.openAcdbTuner()
                                        subRoute = SubRoute.ACDB_TUNER
                                    },
                                    onUpdateMonitorFlag = viewModel::updateAmpMonitorFlag,
                                    onUpdateMonitorZoneField = viewModel::updateAmpMonitorZoneField,
                                    onApplyLiveNow = viewModel::applyAmpLiveNow,
                                    onResetAll = viewModel::resetAmpTunerAll,
                                    onReviewAndApply = {
                                        subRoute = null
                                        viewModel.openPlanReviewSheet()
                                    },
                                    onOpenInspector = {
                                        inspectorParentRoute = SubRoute.AMP_TUNER
                                        subRoute = SubRoute.AMP_INSPECTOR
                                    },
                                )
                            }
                            SubRoute.AMP_INSPECTOR -> {
                                val ampState by viewModel.ampTunerState.collectAsStateWithLifecycle()
                                AmpInspectorScreen(
                                    state = ampState,
                                    onBack = { subRoute = inspectorParentRoute },
                                    onRefresh = { viewModel.openAmpTuner(forceReload = true) },
                                )
                            }
                            SubRoute.ACDB_TUNER -> {
                                val acdbState by viewModel.acdbTunerState.collectAsStateWithLifecycle()
                                AcdbTunerScreen(
                                    state = acdbState,
                                    onBack = { subRoute = null },
                                    onRefresh = { viewModel.openAcdbTuner(forceReload = true) },
                                    onSelectTract = viewModel::selectAcdbTunerTract,
                                    onSelectGlobalTab = viewModel::selectAcdbTunerGlobalTab,
                                    onSelectChannel = viewModel::selectAcdbTunerChannel,
                                    onSelectMbdrcBand = viewModel::selectAcdbMbdrcBand,
                                    onSelectEqBand = viewModel::selectAcdbEqBand,
                                    onSelectSharedEqBand = viewModel::selectAcdbSharedEqBand,
                                    onUpdateTractDraft = viewModel::updateAcdbTractDraft,
                                    onUpdateSharedStreamDraft = viewModel::updateAcdbSharedStreamDraft,
                                    onSelectGlobalResamplerPreset = viewModel::selectAcdbGlobalResamplerPreset,
                                    onSelectOemCloneProfile = viewModel::selectAcdbOemCloneProfile,
                                    onResetTract = viewModel::resetAcdbTunerTract,
                                    onResetAll = viewModel::resetAcdbTunerAll,
                                    hasPendingChanges = uiState.hasPendingAcdbChanges,
                                    smartPaRecipe = uiState.draftConfig.smartPaRecipe,
                                    onUpdateBqfbBand = viewModel::updateAmpBqfbBand,
                                    onFlattenBqfbChannel = viewModel::flattenAmpBqfbChannel,
                                    onResetBqfbChannel = viewModel::resetAmpBqfbChannel,
                                    onUpdateSpeakerProtFlag = viewModel::updateAmpSpeakerProtFlag,
                                    onUpdateSpeakerProtWord = viewModel::updateAmpSpeakerProtWord,
                                    onResetSpeakerProtBlock = viewModel::resetAmpSpeakerProtBlock,
                                    onUpdateDspModuleToggle = viewModel::updateAmpDspModuleToggle,
                                    onUpdatePostEffectU32 = viewModel::updateAmpPostEffectU32,
                                    onUpdatePostEffectF32 = viewModel::updateAmpPostEffectF32,
                                    onUpdatePostEffectBiquad = viewModel::updateAmpPostEffectBiquad,
                                    onResetPostEffectProfile = viewModel::resetAmpPostEffectProfile,
                                    onReviewAndApply = {
                                        subRoute = null
                                        viewModel.openPlanReviewSheet()
                                    },
                                    detailedMode = uiState.detailedMode,
                                    onOpenGraphInspector = {
                                        inspectorParentRoute = SubRoute.ACDB_TUNER
                                        viewModel.openAcdbGraphInspector()
                                        subRoute = SubRoute.ACDB_GRAPH_INSPECTOR
                                    },
                                )
                            }
                            SubRoute.ACDB_GRAPH_INSPECTOR -> {
                                val inspState by viewModel.acdbInspectorState.collectAsStateWithLifecycle()
                                AcdbGraphInspectorScreen(
                                    state = inspState,
                                    currentRecipe = uiState.draftConfig.acdbRecipe,
                                    onBack = { subRoute = inspectorParentRoute },
                                    onRefresh = { viewModel.openAcdbGraphInspector(forceReload = true) },
                                    onRunLiveVerify = { viewModel.verifyCurrentAcdbRecipeLive(debounceMs = 0L) },
                                    onSetBrowseMode = viewModel::setAcdbInspectorBrowseMode,
                                    onSetSearchQuery = viewModel::setAcdbInspectorSearchQuery,
                                    onSetTractFilter = viewModel::setAcdbInspectorTractFilter,
                                    onSetDomainFilter = viewModel::setAcdbInspectorDomainFilter,
                                    onSetLegacyTableFilter = viewModel::setAcdbInspectorLegacyTableFilter,
                                    onSetVendorOnly = viewModel::setAcdbInspectorVendorOnly,
                                    onToggleModuleEnable = { param, enabled ->
                                        viewModel.toggleInspectorModuleEnable(param, enabled)
                                    },
                                    onApplyTypedBlobPatch = viewModel::applyInspectorTypedBlobPatch,
                                    onRemoveTypedBlobPatch = viewModel::removeInspectorTypedBlobPatch,
                                    onApplyAudioReachClone = viewModel::applyInspectorAudioReachClone,
                                    onApplyLegacyClone = viewModel::applyInspectorLegacyClone,
                                    onToggleRecipeOperation = viewModel::setInspectorRecipeOperationEnabled,
                                    onRemoveRecipeOperation = viewModel::removeInspectorRecipeOperation,
                                    onClearAllRecipeOperations = viewModel::clearAllAcdbRecipeOperations,
                                    onSaveNamedRecipe = viewModel::saveCurrentAcdbRecipeNamed,
                                    onLoadSavedRecipe = viewModel::loadSavedAcdbRecipe,
                                    onDeleteSavedRecipe = viewModel::deleteSavedAcdbRecipe,
                                    onExportPublicRecipe = viewModel::exportCurrentAcdbRecipeToPublic,
                                    onImportPublicPath = viewModel::importAcdbRecipeFromPublicPath,
                                    onImportRecipeFromUri = viewModel::importAcdbRecipeFromUri,
                                    hasPendingChanges = uiState.hasPendingAcdbChanges,
                                    onReviewAndApply = {
                                        subRoute = null
                                        inspectorParentRoute = null
                                        viewModel.openPlanReviewSheet()
                                    },
                                )
                            }
                            null -> if (useRail) {
                                Row(modifier = Modifier.fillMaxSize()) {
                                    ExpressiveNavigationRail(
                                        items = navItems,
                                        selectedId = selectedTab.id,
                                        onSelect = { id -> requestTab(MainTab.entries.first { it.id == id }) },
                                    )
                                    Scaffold(
                                        snackbarHost = { SnackbarHost(snackbarHostState) },
                                        containerColor = MaterialTheme.colorScheme.background,
                                        contentWindowInsets = WindowInsets.navigationBars.only(WindowInsetsSides.Bottom + WindowInsetsSides.End),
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
                                        ExpressiveBottomBar(
                                            items = navItems,
                                            selectedId = selectedTab.id,
                                            onSelect = { id -> requestTab(MainTab.entries.first { it.id == id }) },
                                        )
                                    },
                                ) { innerPadding ->
                                    contentBlock(Modifier.padding(innerPadding))
                                }
                            }
                        }
                    }

                    // Unified Phased Tweak Inspector, Live Apply Progress & Reboot Sheet
                    uiState.applyFlow?.let { flow ->
                        PlanReviewSheet(
                            flow = flow,
                            onDismiss = viewModel::closePlanReviewSheet,
                            onDiscard = viewModel::discardDraftChanges,
                            onConfirmApply = { hotRestart ->
                                viewModel.requestApplyPendingPlan(summary = manualApplySummary, hotRestartAudio = hotRestart)
                            },
                            onRebootNow = viewModel::rebootAfterApply,
                            expertMode = uiState.expertMode,
                            detailedMode = uiState.detailedMode,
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

        // Per-Tweak System Change Inspector Sheet (shared across MAIN and Setup Wizard 2.0)
        uiState.inspectedTweak?.let { inspected ->
            TweakInspectorSheet(
                state = inspected,
                hasDolby = showDolbyTab,
                detailedMode = uiState.detailedMode,
                onToggleTweak = { viewModel.toggleInspectedTweak(inspected.tweakId) },
                onDismiss = viewModel::closeTweakInspector,
            )
        }
    }
}
