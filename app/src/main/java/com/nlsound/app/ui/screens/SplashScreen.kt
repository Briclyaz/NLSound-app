package com.nlsound.app.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.SplashStage
import com.nlsound.app.ui.components.ExpressiveWavyLinearProgress
import com.nlsound.app.ui.components.NLMonogramLogo
import com.nlsound.app.ui.components.expressiveBrandMonogramShape
import com.nlsound.app.ui.components.rememberSystemAnimationsEnabled
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Material 3 Expressive launch screen featuring the authored `Cookie9Sided` NL monogram
 * and an official wavy linear progress indicator on a clean background surface.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SplashScreen(
    stage: SplashStage,
    onAnimationFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val animationsEnabled = rememberSystemAnimationsEnabled()
    val progressN = remember { Animatable(if (animationsEnabled) 0f else 1f) }
    val progressL = remember { Animatable(if (animationsEnabled) 0f else 1f) }
    val dotScale = remember { Animatable(if (animationsEnabled) 0f else 1f) }
    val wordmarkAlpha = remember { Animatable(if (animationsEnabled) 0f else 1f) }

    LaunchedEffect(animationsEnabled) {
        if (!animationsEnabled) {
            onAnimationFinished()
            return@LaunchedEffect
        }
        val jobN = launch {
            progressN.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
            )
        }
        val jobL = launch {
            delay(90L)
            progressL.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
            )
        }
        val jobDot = launch {
            delay(220L)
            dotScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            )
        }
        val jobWord = launch {
            delay(160L)
            wordmarkAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 200),
            )
        }
        jobN.join()
        jobL.join()
        jobDot.join()
        jobWord.join()
        onAnimationFinished()
    }

    val animatedProgress by animateFloatAsState(
        targetValue = stage.progress,
        animationSpec = if (animationsEnabled) MaterialTheme.motionScheme.defaultEffectsSpec() else snap(),
        label = "splashProgress",
    )

    val stageLabel = when (stage) {
        SplashStage.CHECKING_ROOT -> stringResource(R.string.splash_step_root)
        SplashStage.CONNECTING_SERVICE -> stringResource(R.string.splash_step_service)
        SplashStage.SCANNING_HARDWARE -> stringResource(R.string.splash_step_hardware)
        SplashStage.PROBING_DOLBY -> stringResource(R.string.splash_step_dolby)
        SplashStage.LOADING_CONFIG -> stringResource(R.string.splash_step_config)
        SplashStage.READY -> stringResource(R.string.splash_step_ready)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
            .padding(horizontal = 32.dp),
    ) {
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(128.dp)
                    .clip(expressiveBrandMonogramShape())
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                NLMonogramLogo(
                    size = 90.dp,
                    progressN = { progressN.value },
                    progressL = { progressL.value },
                    dotScale = { dotScale.value },
                    showBadgeBackground = false,
                    monogramColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    accentColor = MaterialTheme.colorScheme.primary,
                    badgeColor = MaterialTheme.colorScheme.surfaceContainer,
                )
            }
            Spacer(Modifier.height(20.dp))
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.graphicsLayer { alpha = wordmarkAlpha.value },
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(bottom = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ExpressiveWavyLinearProgress(
                progress = { animatedProgress },
                modifier = Modifier.width(216.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = stageLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
