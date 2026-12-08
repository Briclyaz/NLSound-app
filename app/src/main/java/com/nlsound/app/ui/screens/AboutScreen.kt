package com.nlsound.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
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
import com.nlsound.app.ui.components.NLMonogramLogo
import com.nlsound.app.ui.components.SectionHeader
import com.nlsound.app.ui.components.StatusPill
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.theme.tabularMono
import com.nlsound.core.root.RootPaths

private const val NLSOUND_GITHUB_URL = "https://github.com/Briclyaz/NLSound-app"
private const val NLSOUND_TELEGRAM_URL = "https://t.me/nlsound_team"
private const val DAXTUNE_GITHUB_URL = "https://github.com/pohorg43/daxtune"

@Composable
fun AboutScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val haptics = rememberAppHaptics()

    fun openUrl(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    AdaptiveContentContainer {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IconButton(
                    onClick = {
                        haptics.click()
                        onBack()
                    },
                ) {
                    Icon(AppIcons.ArrowBack, contentDescription = null)
                }
                Text(
                    text = stringResource(R.string.about_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
            }

            // Hero Brand Card
            BentoCard(
                modifier = Modifier.fillMaxWidth(),
                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.3f),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    NLMonogramLogo(size = 84.dp)
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatusPill(
                            text = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                            color = MaterialTheme.colorScheme.primary,
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            mono = true,
                        )
                        StatusPill(
                            text = RootPaths.COMPANION_MODULE_ID,
                            color = MaterialTheme.colorScheme.tertiary,
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            mono = true,
                        )
                    }
                    Text(
                        text = stringResource(R.string.about_tagline),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Dedicated Co-Developer Attribution: DaxTune (GPL-3.0)
            SectionHeader(
                title = stringResource(R.string.about_daxtune_section),
                subtitle = stringResource(R.string.about_daxtune_license),
            )
            BentoCard(
                modifier = Modifier.fillMaxWidth(),
                containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.42f),
                borderColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = AppIcons.SurroundSound,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp),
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
                Spacer(Modifier.height(8.dp))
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
            SectionHeader(title = stringResource(R.string.about_links_title))
            BentoCard(modifier = Modifier.fillMaxWidth()) {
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

            // Architecture Specs
            SectionHeader(title = stringResource(R.string.about_architecture_title))
            BentoCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AdaptiveKeyValueRow(stringResource(R.string.about_spec_design), "Material 3 Expressive + Bento")
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                    AdaptiveKeyValueRow(stringResource(R.string.about_spec_fonts), "Onest · JetBrains Mono", monoValue = true)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                    AdaptiveKeyValueRow(stringResource(R.string.about_spec_root), "UID 0 Pure-Kotlin Binder")
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                    AdaptiveKeyValueRow(stringResource(R.string.about_spec_module), RootPaths.COMPANION_DIR, monoValue = true)
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}
