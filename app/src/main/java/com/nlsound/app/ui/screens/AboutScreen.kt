package com.nlsound.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nlsound.app.BuildConfig
import com.nlsound.app.R
import com.nlsound.app.ui.components.AdaptiveContentContainer
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.BentoCard
import com.nlsound.app.ui.components.ExpressiveActionButtonGroup
import com.nlsound.app.ui.components.ExpressiveActionItem
import com.nlsound.app.ui.components.ExpressiveButtonStyle
import com.nlsound.app.ui.components.ExpressiveScreenTopBar
import com.nlsound.app.ui.components.NLMonogramLogo
import com.nlsound.app.ui.components.SectionHeader
import com.nlsound.app.ui.components.StatusPill
import com.nlsound.app.ui.components.TonalIconContainer
import com.nlsound.app.ui.components.expressiveBrandMonogramShape
import com.nlsound.app.ui.components.expressive.ExpressivePressScale
import com.nlsound.app.ui.components.expressive.expressivePressScale
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.components.rememberSystemAnimationsEnabled
import com.nlsound.app.ui.theme.tabularMono
import com.nlsound.core.root.RootPaths
import kotlinx.coroutines.launch

private const val NLSOUND_APP_GITHUB_URL = "https://github.com/Briclyaz/NLSound-app"
private const val NLSOUND_MODULE_GITHUB_URL = "https://github.com/briclyaz/nlsound"
private const val NLSOUND_TELEGRAM_URL = "https://t.me/nlsound_team"
private const val DAXTUNE_GITHUB_URL = "https://github.com/pohorg43/daxtune"
private const val OVERRIDIFY_GITHUB_URL = "https://github.com/pohorg43/Overridify"

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AboutScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val haptics = rememberAppHaptics()
    val animationsEnabled = rememberSystemAnimationsEnabled()
    val motion = MaterialTheme.motionScheme
    val scope = rememberCoroutineScope()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    val tapSpin = remember { Animatable(0f) }

    val ambientRotationState: State<Float>? = if (animationsEnabled) {
        val infiniteTransition = rememberInfiniteTransition(label = "brandCookieSpin")
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 28_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "cookieAngle",
        )
    } else {
        null
    }

    fun openUrl(url: String) {
        val _ = runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            ExpressiveScreenTopBar(
                title = stringResource(R.string.about_title),
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    val backInteraction = remember { MutableInteractionSource() }
                    IconButton(
                        onClick = {
                            haptics.click()
                            onBack()
                        },
                        interactionSource = backInteraction,
                        modifier = Modifier.expressivePressScale(backInteraction, pressedScale = ExpressivePressScale.COMPACT),
                    ) {
                        Icon(AppIcons.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { innerPadding ->
        AdaptiveContentContainer(modifier = Modifier.padding(innerPadding)) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Hero brand showcase with gently rotating Cookie9Sided seal + tap spring delight
                BentoCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(104.dp)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) {
                                    haptics.click()
                                    if (animationsEnabled) {
                                        scope.launch {
                                            tapSpin.animateTo(
                                                targetValue = tapSpin.value + 90f,
                                                animationSpec = motion.defaultSpatialSpec(),
                                            )
                                        }
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        rotationZ = (ambientRotationState?.value ?: 0f) + tapSpin.value
                                    }
                                    .clip(expressiveBrandMonogramShape())
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                            )
                            NLMonogramLogo(
                                size = 72.dp,
                                showBadgeBackground = false,
                                monogramColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                accentColor = MaterialTheme.colorScheme.primary,
                            )
                        }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                StatusPill(
                                    text = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    mono = true,
                                )
                                StatusPill(
                                    text = RootPaths.COMPANION_MODULE_ID,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                    mono = true,
                                )
                            }
                        }

                        Text(
                            text = stringResource(R.string.about_tagline),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }

                // Lineage card: evolution of github.com/briclyaz/nlsound
                SectionHeader(title = stringResource(R.string.about_lineage_section))
                BentoCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        TonalIconContainer(
                            icon = AppIcons.GraphicEq,
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.about_lineage_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "briclyaz/nlsound · Magisk · KernelSU · APatch",
                                style = MaterialTheme.typography.labelSmall.tabularMono(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.about_lineage_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Spacer(Modifier.height(12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AboutFeatureHighlight(
                            icon = AppIcons.Tune,
                            text = stringResource(R.string.about_lineage_point_1),
                        )
                        AboutFeatureHighlight(
                            icon = AppIcons.Speaker,
                            text = stringResource(R.string.about_lineage_point_2),
                        )
                        AboutFeatureHighlight(
                            icon = AppIcons.Shield,
                            text = stringResource(R.string.about_lineage_point_3),
                        )
                    }

                    Spacer(Modifier.height(14.dp))
                    ExpressiveActionButtonGroup(
                        items = listOf(
                            ExpressiveActionItem(
                                label = stringResource(R.string.about_open_module_github),
                                style = ExpressiveButtonStyle.TONAL,
                                onClick = { openUrl(NLSOUND_MODULE_GITHUB_URL) },
                            ),
                        ),
                        height = 44.dp,
                    )
                }

                // DaxTune attribution
                SectionHeader(title = stringResource(R.string.about_daxtune_section))
                BentoCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        TonalIconContainer(
                            icon = AppIcons.SurroundSound,
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "DaxTune",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "pohorg43/daxtune · GNU GPL-3.0",
                                style = MaterialTheme.typography.labelSmall.tabularMono(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.about_daxtune_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    ExpressiveActionButtonGroup(
                        items = listOf(
                            ExpressiveActionItem(
                                label = stringResource(R.string.about_open_daxtune_github),
                                style = ExpressiveButtonStyle.TONAL,
                                onClick = { openUrl(DAXTUNE_GITHUB_URL) },
                            ),
                        ),
                        height = 44.dp,
                    )
                }

                // Overridify attribution
                SectionHeader(title = stringResource(R.string.about_overridify_section))
                BentoCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        TonalIconContainer(
                            icon = AppIcons.Shield,
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Overridify",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "pohorg43/Overridify · GNU GPL-3.0",
                                style = MaterialTheme.typography.labelSmall.tabularMono(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.about_overridify_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    ExpressiveActionButtonGroup(
                        items = listOf(
                            ExpressiveActionItem(
                                label = stringResource(R.string.about_open_overridify_github),
                                style = ExpressiveButtonStyle.TONAL,
                                onClick = { openUrl(OVERRIDIFY_GITHUB_URL) },
                            ),
                        ),
                        height = 44.dp,
                    )
                }

                // Source & Community links
                SectionHeader(title = stringResource(R.string.about_links_title))
                BentoCard(modifier = Modifier.fillMaxWidth()) {
                    ExpressiveActionButtonGroup(
                        items = listOf(
                            ExpressiveActionItem(
                                label = stringResource(R.string.about_open_app_github),
                                style = ExpressiveButtonStyle.FILLED,
                                onClick = { openUrl(NLSOUND_APP_GITHUB_URL) },
                            ),
                            ExpressiveActionItem(
                                label = "Telegram",
                                style = ExpressiveButtonStyle.OUTLINED,
                                onClick = { openUrl(NLSOUND_TELEGRAM_URL) },
                            ),
                        ),
                        height = 44.dp,
                    )
                }

                Spacer(Modifier.height(14.dp))
            }
        }
    }
}

@Composable
private fun AboutFeatureHighlight(
    icon: ImageVector,
    text: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            modifier = Modifier.size(26.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .weight(1f)
                .padding(top = 3.dp),
        )
    }
}
