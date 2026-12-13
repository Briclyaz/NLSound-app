package com.nlsound.app.ui.components

import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun rememberSystemAnimationsEnabled(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
        }.getOrDefault(true)
    }
}

/**
 * Odometer-style vertical slide+fade numeric counter that respects Android's system animator scale
 * and renders zero overhead when idle or when animations are disabled.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AnimatedNumericText(
    value: String,
    style: TextStyle,
    color: Color,
    fontWeight: FontWeight? = null,
    modifier: Modifier = Modifier,
) {
    val animEnabled = rememberSystemAnimationsEnabled()
    if (!animEnabled) {
        Text(
            text = value,
            style = style,
            color = color,
            fontWeight = fontWeight,
            maxLines = 1,
            softWrap = false,
            modifier = modifier,
        )
        return
    }
    val motion = MaterialTheme.motionScheme
    AnimatedContent(
        targetState = value,
        transitionSpec = {
            val prevNum = initialState.filter { it.isDigit() || it == '-' }.toLongOrNull()
            val nextNum = targetState.filter { it.isDigit() || it == '-' }.toLongOrNull()
            val up = if (prevNum != null && nextNum != null) nextNum >= prevNum else true
            (slideInVertically(motion.fastSpatialSpec()) { h -> if (up) h / 2 else -h / 2 } +
                fadeIn(motion.fastEffectsSpec()))
                .togetherWith(
                    slideOutVertically(motion.fastSpatialSpec()) { h -> if (up) -h / 2 else h / 2 } +
                        fadeOut(motion.fastEffectsSpec()),
                )
        },
        modifier = modifier,
        label = "odometerNumeric",
    ) { target ->
        Text(
            text = target,
            style = style,
            color = color,
            fontWeight = fontWeight,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/**
 * Tracks screen IDs whose first-open staggered entrance has already played in this session,
 * so returning to a visited tab stays crisp while first-open screens reveal expressively.
 */
class VisitedScreensRegistry {
    private val visited = HashSet<String>()

    fun isVisited(screenKey: String): Boolean = screenKey in visited

    fun markVisited(screenKey: String) {
        visited.add(screenKey)
    }
}

val LocalVisitedScreens = compositionLocalOf { VisitedScreensRegistry() }

/**
 * Marks [screenKey] as visited after its initial staggered choreography finishes.
 */
@Composable
fun RememberScreenFirstOpenEffect(screenKey: String) {
    val registry = LocalVisitedScreens.current
    LaunchedEffect(screenKey) {
        if (!registry.isVisited(screenKey)) {
            delay(460L)
            registry.markVisited(screenKey)
        }
    }
}

/**
 * Material 3 Expressive staggered spring entrance animation (`fade + gentle vertical rise + subtle scale`)
 * powered by `MotionScheme.expressive()`. Runs once per screen first-open, capped at index 7 so deep
 * scrolled elements never lag.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
fun Modifier.expressiveEntrance(
    index: Int,
    screenKey: String,
    staggerDelayMs: Long = 38L,
): Modifier = composed {
    val registry = LocalVisitedScreens.current
    val animationsEnabled = rememberSystemAnimationsEnabled()
    val alreadyVisited = remember(screenKey) { registry.isVisited(screenKey) }
    if (!animationsEnabled || alreadyVisited || index > 7) return@composed this

    val density = LocalDensity.current
    val slideOffsetPx = with(density) { 20.dp.toPx() }
    val spatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val effectsSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()

    val alphaAnim = remember(screenKey, index) { Animatable(0f) }
    val progressAnim = remember(screenKey, index) { Animatable(0f) }

    LaunchedEffect(screenKey, index) {
        val delayMs = (index.coerceIn(0, 7) * staggerDelayMs)
        if (delayMs > 0L) delay(delayMs)
        launch { alphaAnim.animateTo(1f, animationSpec = effectsSpec) }
        launch { progressAnim.animateTo(1f, animationSpec = spatialSpec) }
    }

    this.graphicsLayer {
        val p = progressAnim.value
        alpha = alphaAnim.value.coerceIn(0f, 1f)
        translationY = slideOffsetPx * (1f - p)
        val sc = 0.965f + 0.035f * p
        scaleX = sc
        scaleY = sc
    }
}

/**
 * Directional horizontal spring tab transition using MD3 Expressive spatial & effects physics.
 * [direction] > 0 slides content right-to-left (advancing to a later tab); < 0 slides left-to-right.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
fun expressiveTabTransition(
    direction: Int,
    motionScheme: MotionScheme,
): ContentTransform {
    val spatialInt = motionScheme.defaultSpatialSpec<androidx.compose.ui.unit.IntOffset>()
    val spatialFloat = motionScheme.defaultSpatialSpec<Float>()
    val effectsFade = motionScheme.fastEffectsSpec<Float>()

    val enterSlide = slideInHorizontally(animationSpec = spatialInt) { fullWidth ->
        val dist = (fullWidth * 0.14f).toInt().coerceAtLeast(36)
        if (direction >= 0) dist else -dist
    }
    val exitSlide = slideOutHorizontally(animationSpec = spatialInt) { fullWidth ->
        val dist = (fullWidth * 0.10f).toInt().coerceAtLeast(24)
        if (direction >= 0) -dist else dist
    }

    return (enterSlide + fadeIn(animationSpec = effectsFade) + scaleIn(initialScale = 0.975f, animationSpec = spatialFloat))
        .togetherWith(exitSlide + fadeOut(animationSpec = effectsFade) + scaleOut(targetScale = 0.985f, animationSpec = spatialFloat))
}

/**
 * Snappier directional horizontal spring transition for sub-tabs (Dolby Remote/DSP/Presets, Diagnostics).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
fun expressiveSubTabTransition(
    direction: Int,
    motionScheme: MotionScheme,
): ContentTransform {
    val spatialInt = motionScheme.fastSpatialSpec<androidx.compose.ui.unit.IntOffset>()
    val effectsFade = motionScheme.fastEffectsSpec<Float>()

    val enterSlide = slideInHorizontally(animationSpec = spatialInt) { fullWidth ->
        val dist = (fullWidth * 0.10f).toInt().coerceAtLeast(28)
        if (direction >= 0) dist else -dist
    }
    val exitSlide = slideOutHorizontally(animationSpec = spatialInt) { fullWidth ->
        val dist = (fullWidth * 0.08f).toInt().coerceAtLeast(20)
        if (direction >= 0) -dist else dist
    }

    return (enterSlide + fadeIn(animationSpec = effectsFade))
        .togetherWith(exitSlide + fadeOut(animationSpec = effectsFade))
}
