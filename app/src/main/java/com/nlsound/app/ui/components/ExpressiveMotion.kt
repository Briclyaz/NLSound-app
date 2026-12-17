package com.nlsound.app.ui.components

import android.provider.Settings
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset

/**
 * True only when the hosting tab/screen is visible and not obscured by a blocking modal sheet.
 * Infinite ambient animations check this to avoid burning 120fps frames off-screen.
 */
val LocalTabActive = compositionLocalOf { true }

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
    return (fadeIn(animationSpec = motionScheme.defaultEffectsSpec()) +
        scaleIn(initialScale = 0.96f, animationSpec = motionScheme.fastSpatialSpec()))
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
    val spatialInt = motionScheme.fastSpatialSpec<IntOffset>()
    val spatialFloat = motionScheme.fastSpatialSpec<Float>()
    val effectsFade = motionScheme.fastEffectsSpec<Float>()

    val enterSlide = slideInHorizontally(animationSpec = spatialInt) { fullWidth ->
        val dist = (fullWidth * 0.09f).toInt().coerceAtLeast(24)
        if (direction >= 0) dist else -dist
    }
    val exitSlide = slideOutHorizontally(animationSpec = spatialInt) { fullWidth ->
        val dist = (fullWidth * 0.06f).toInt().coerceAtLeast(16)
        if (direction >= 0) -dist else dist
    }

    return (enterSlide +
        scaleIn(initialScale = 0.97f, animationSpec = spatialFloat) +
        fadeIn(animationSpec = effectsFade))
        .togetherWith(exitSlide + fadeOut(animationSpec = effectsFade))
}

/**
 * Material 3 Expressive Shared-Axis X + subtle depth scale transition for hierarchical drill-in / drill-out
 * navigation (Sound Hub <-> Category Detail, Main <-> About).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
fun expressiveDrillTransition(
    forward: Boolean,
    motionScheme: MotionScheme,
    animationsEnabled: Boolean = true,
): ContentTransform {
    if (!animationsEnabled) {
        return EnterTransition.None togetherWith ExitTransition.None
    }
    val spatialInt = motionScheme.defaultSpatialSpec<IntOffset>()
    val spatialFloat = motionScheme.defaultSpatialSpec<Float>()
    val effectsFade = motionScheme.fastEffectsSpec<Float>()

    return if (forward) {
        (slideInHorizontally(animationSpec = spatialInt) { (it * 0.16f).toInt().coerceAtLeast(36) } +
            fadeIn(animationSpec = effectsFade))
            .togetherWith(
                slideOutHorizontally(animationSpec = spatialInt) { -(it * 0.08f).toInt().coerceAtLeast(20) } +
                    scaleOut(targetScale = 0.95f, animationSpec = spatialFloat) +
                    fadeOut(animationSpec = effectsFade),
            )
    } else {
        (slideInHorizontally(animationSpec = spatialInt) { -(it * 0.08f).toInt().coerceAtLeast(20) } +
            scaleIn(initialScale = 0.95f, animationSpec = spatialFloat) +
            fadeIn(animationSpec = effectsFade))
            .togetherWith(
                slideOutHorizontally(animationSpec = spatialInt) { (it * 0.16f).toInt().coerceAtLeast(36) } +
                    fadeOut(animationSpec = effectsFade),
            )
    }
}
