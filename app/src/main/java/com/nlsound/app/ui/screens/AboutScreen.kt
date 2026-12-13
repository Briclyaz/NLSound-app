package com.nlsound.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nlsound.app.BuildConfig
import com.nlsound.app.R
import com.nlsound.app.ui.components.AdaptiveContentContainer
import com.nlsound.app.ui.components.AdaptiveKeyValueRow
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.BentoCard
import com.nlsound.app.ui.components.ExpressiveActionButtonGroup
import com.nlsound.app.ui.components.ExpressiveActionItem
import com.nlsound.app.ui.components.ExpressiveButtonStyle
import com.nlsound.app.ui.components.ExpressiveScreenTopBar
import com.nlsound.app.ui.components.ExpressiveSegmentedColumn
import com.nlsound.app.ui.components.ExpressiveSegmentedItem
import com.nlsound.app.ui.components.ExpressiveShapeBadge
import com.nlsound.app.ui.components.ExpressiveShapeKind
import com.nlsound.app.ui.components.NLMonogramLogo
import com.nlsound.app.ui.components.RememberScreenFirstOpenEffect
import com.nlsound.app.ui.components.SectionHeader
import com.nlsound.app.ui.components.SegmentedPosition
import com.nlsound.app.ui.components.StatusPill
import com.nlsound.app.ui.components.expressiveEntrance
import com.nlsound.app.ui.components.expressivePolygonShape
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.theme.tabularMono
import com.nlsound.core.root.RootPaths

private const val NLSOUND_GITHUB_URL = "https://github.com/Briclyaz/NLSound-app"
private const val NLSOUND_TELEGRAM_URL = "https://t.me/nlsound_team"
private const val DAXTUNE_GITHUB_URL = "https://github.com/pohorg43/daxtune"

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AboutScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val haptics = rememberAppHaptics()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val screenKey = "about"

    RememberScreenFirstOpenEffect(screenKey)

    fun openUrl(url: String) {
        runCatching {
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
                    IconButton(
                        onClick = {
                            haptics.click()
                            onBack()
                        },
                    ) {
                        Icon(AppIcons.ArrowBack, contentDescription = null)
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
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Hero Brand Card with Cookie9Sided expressive monogram container
                BentoCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .expressiveEntrance(0, screenKey),
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(104.dp)
                                .clip(expressivePolygonShape(ExpressiveShapeKind.COOKIE_9))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            NLMonogramLogo(
                                size = 76.dp,
                                showBadgeBackground = false,
                                monogramColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                accentColor = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.ExtraBold,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        Text(
                            text = stringResource(R.string.about_tagline),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }

                // Co-Developer Attribution: DaxTune (GPL-3.0)
                SectionHeader(
                    title = stringResource(R.string.about_daxtune_section),
                    subtitle = stringResource(R.string.about_daxtune_license),
                    modifier = Modifier.expressiveEntrance(1, screenKey),
                )
                BentoCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .expressiveEntrance(2, screenKey),
                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.48f),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        ExpressiveShapeBadge(
                            icon = AppIcons.SurroundSound,
                            kind = ExpressiveShapeKind.CLOVER_4,
                            containerColor = MaterialTheme.colorScheme.secondary,
                            contentColor = MaterialTheme.colorScheme.onSecondary,
                            size = 42.dp,
                            iconSize = 21.dp,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "DaxTune",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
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
                        height = 42.dp,
                    )
                }

                // Community & Source Code Links
                SectionHeader(
                    title = stringResource(R.string.about_links_title),
                    modifier = Modifier.expressiveEntrance(3, screenKey),
                )
                BentoCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .expressiveEntrance(4, screenKey),
                ) {
                    ExpressiveActionButtonGroup(
                        items = listOf(
                            ExpressiveActionItem(
                                label = "GitHub",
                                style = ExpressiveButtonStyle.FILLED,
                                onClick = { openUrl(NLSOUND_GITHUB_URL) },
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

                // Architecture Specs (Segmented List)
                SectionHeader(
                    title = stringResource(R.string.about_architecture_title),
                    modifier = Modifier.expressiveEntrance(5, screenKey),
                )
                ExpressiveSegmentedColumn(
                    modifier = Modifier.expressiveEntrance(6, screenKey),
                ) {
                    ExpressiveSegmentedItem(position = SegmentedPosition.FIRST) {
                        AdaptiveKeyValueRow(stringResource(R.string.about_spec_design), "Material 3 Expressive")
                    }
                    ExpressiveSegmentedItem(position = SegmentedPosition.MIDDLE) {
                        AdaptiveKeyValueRow(stringResource(R.string.about_spec_fonts), "Onest · JetBrains Mono", monoValue = true)
                    }
                    ExpressiveSegmentedItem(position = SegmentedPosition.MIDDLE) {
                        AdaptiveKeyValueRow(stringResource(R.string.about_spec_root), "UID 0 Pure-Kotlin Binder")
                    }
                    ExpressiveSegmentedItem(position = SegmentedPosition.LAST) {
                        AdaptiveKeyValueRow(stringResource(R.string.about_spec_module), RootPaths.COMPANION_DIR, monoValue = true)
                    }
                }

                Spacer(Modifier.height(14.dp))
            }
        }
    }
}
