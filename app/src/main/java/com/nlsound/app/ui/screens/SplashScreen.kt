package com.nlsound.app.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.SplashStage
import com.nlsound.app.ui.components.ExpressiveShapeKind
import com.nlsound.app.ui.components.ExpressiveWavyLinearProgress
import com.nlsound.app.ui.components.NLMonogramLogo
import com.nlsound.app.ui.components.expressivePolygonShape
import com.nlsound.app.ui.theme.tabularMono
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Material 3 Expressive animated launch splash screen drawing the NL monogram inside a
 * `MaterialShapes.Cookie9Sided` geometric container with an animated wavy progress indicator.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SplashScreen(
    stage: SplashStage,
    onAnimationFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val progressN = remember { Animatable(0f) }
    val progressL = remember { Animatable(0f) }
    val dotScale = remember { Animatable(0f) }
    val wordmarkAlpha = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        val jobN = launch {
            progressN.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 440, easing = FastOutSlowInEasing),
            )
        }
        val jobL = launch {
            delay(170L)
            progressL.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
            )
        }
        val jobDot = launch {
            delay(430L)
            dotScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            )
        }
        val jobWord = launch {
            delay(340L)
            wordmarkAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 340),
            )
        }
        jobN.join()
        jobL.join()
        jobDot.join()
        jobWord.join()
        delay(160L)
        onAnimationFinished()
    }

    val animatedProgress by animateFloatAsState(
        targetValue = stage.progress,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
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

    val bgBrush = Brush.verticalGradient(
        colors = listOf(
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.32f),
            MaterialTheme.colorScheme.background,
            MaterialTheme.colorScheme.background,
        ),
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .background(bgBrush)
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
                    .size(134.dp)
                    .clip(expressivePolygonShape(ExpressiveShapeKind.COOKIE_9))
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center,
            ) {
                NLMonogramLogo(
                    size = 94.dp,
                    progressN = progressN.value,
                    progressL = progressL.value,
                    dotScale = dotScale.value,
                    showBadgeBackground = false,
                    monogramColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    accentColor = MaterialTheme.colorScheme.primary,
                    badgeColor = MaterialTheme.colorScheme.surfaceContainer,
                )
            }
            Spacer(Modifier.height(22.dp))
            Text(
                text = "NLSound",
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.alpha(wordmarkAlpha.value),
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
                style = MaterialTheme.typography.labelMedium.tabularMono(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
