package com.nlsound.app.ui.components

import android.provider.Settings
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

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
 * Material 3 Fade Through transition for top-level navigation destinations,
 * respecting the system animator scale setting.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
fun expressiveTabTransition(
    motionScheme: MotionScheme,
    animationsEnabled: Boolean = true,
): ContentTransform {
    if (!animationsEnabled) {
        return EnterTransition.None togetherWith ExitTransition.None
    }
    return fadeIn(animationSpec = motionScheme.defaultEffectsSpec())
        .togetherWith(fadeOut(animationSpec = motionScheme.fastEffectsSpec()))
}

/**
 * Directional shared-axis transition for peer sub-tabs (Dolby Remote/DSP/Presets, Diagnostics),
 * respecting the system animator scale setting.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
fun expressiveSubTabTransition(
    direction: Int,
    motionScheme: MotionScheme,
    animationsEnabled: Boolean = true,
): ContentTransform {
    if (!animationsEnabled) {
        return EnterTransition.None togetherWith ExitTransition.None
    }
    val spatialInt = motionScheme.fastSpatialSpec<androidx.compose.ui.unit.IntOffset>()
    val effectsFade = motionScheme.fastEffectsSpec<Float>()

    val enterSlide = slideInHorizontally(animationSpec = spatialInt) { fullWidth ->
        val dist = (fullWidth * 0.08f).toInt().coerceAtLeast(24)
        if (direction >= 0) dist else -dist
    }
    val exitSlide = slideOutHorizontally(animationSpec = spatialInt) { fullWidth ->
        val dist = (fullWidth * 0.06f).toInt().coerceAtLeast(16)
        if (direction >= 0) -dist else dist
    }

    return (enterSlide + fadeIn(animationSpec = effectsFade))
        .togetherWith(exitSlide + fadeOut(animationSpec = effectsFade))
}
