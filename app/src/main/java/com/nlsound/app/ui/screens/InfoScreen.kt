package com.nlsound.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nlsound.app.BuildConfig
import com.nlsound.app.R
import com.nlsound.app.core.root.RootPaths
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.FactRow
import com.nlsound.app.ui.components.FlatSectionCard
import com.nlsound.app.ui.components.NLMonogramLogo
import com.nlsound.app.ui.components.ScreenTitleHeader
import com.nlsound.app.ui.components.SectionHeader
import com.nlsound.app.ui.theme.MonoTextStyle

@Composable
fun InfoScreen(
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            ScreenTitleHeader(title = stringResource(R.string.nav_info))
        }

        // Brand card with new NL monogram & factual version info
        item {
            FlatSectionCard(cornerRadius = 26.dp) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        NLMonogramLogo(
                            size = 64.dp,
                            badgeColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        )
                        Spacer(Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "NLSound",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                                style = MonoTextStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                    FactRow(
                        label = stringResource(R.string.info_engine_label),
                        value = RootPaths.COMPANION_MODULE_ID,
                        monoValue = true,
                    )
                }
            }
        }

        // Purpose of NLSound (plain, factual, zero marketing fluff)
        item {
            SectionHeader(title = stringResource(R.string.info_purpose_title))
            FlatSectionCard {
                Text(
                    text = stringResource(R.string.info_purpose_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }

        // Official Links (GitHub + Telegram Updates + Telegram Support)
        item {
            SectionHeader(title = stringResource(R.string.info_links_title))
            FlatSectionCard {
                Column {
                    InfoLinkRow(
                        icon = AppIcons.Code,
                        title = stringResource(R.string.info_github_title),
                        subtitle = stringResource(R.string.info_github_sub),
                        onClick = { onOpenUrl("https://github.com/nlsound") },
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                    InfoLinkRow(
                        icon = AppIcons.Send,
                        title = stringResource(R.string.info_tg_updates_title),
                        subtitle = stringResource(R.string.info_tg_updates_sub),
                        onClick = { onOpenUrl("https://nlsound_updates.t.me") },
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                    InfoLinkRow(
                        icon = AppIcons.Send,
                        title = stringResource(R.string.info_tg_support_title),
                        subtitle = stringResource(R.string.info_tg_support_sub),
                        onClick = { onOpenUrl("https://nlsound_support.t.me") },
                    )
                }
            }
        }

        // Principles
        item {
            SectionHeader(title = stringResource(R.string.info_principles_title))
            FlatSectionCard {
                Text(
                    text = stringResource(R.string.info_principles_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
    }
}

@Composable
private fun InfoLinkRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(38.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MonoTextStyle,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Icon(
            imageVector = AppIcons.OpenInNew,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }
}
