package com.nlsound.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.components.AdaptiveContentContainer
import com.nlsound.app.ui.components.BentoCard
import com.nlsound.app.ui.components.ExpressiveActionButtonGroup
import com.nlsound.app.ui.components.ExpressiveActionItem
import com.nlsound.app.ui.components.ExpressiveButtonStyle
import com.nlsound.app.ui.components.ExpressiveShapeKind
import com.nlsound.app.ui.components.NLMonogramLogo
import com.nlsound.app.ui.components.expressivePolygonShape

@Composable
fun RootGateScreen(
    onRetryRoot: () -> Unit,
    onEnterDemoMode: () -> Unit,
) {
    AdaptiveContentContainer(maxWidth = 560.dp) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(116.dp)
                    .clip(expressivePolygonShape(ExpressiveShapeKind.COOKIE_9))
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)),
                contentAlignment = Alignment.Center,
            ) {
                NLMonogramLogo(
                    size = 82.dp,
                    showBadgeBackground = false,
                    monogramColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    accentColor = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.height(22.dp))
            Text(
                text = stringResource(R.string.root_gate_title),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.root_gate_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(22.dp))
            BentoCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.root_gate_demo_card_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.root_gate_demo_card_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(24.dp))
            ExpressiveActionButtonGroup(
                items = listOf(
                    ExpressiveActionItem(
                        label = stringResource(R.string.action_retry_root),
                        style = ExpressiveButtonStyle.FILLED,
                        onClick = onRetryRoot,
                    ),
                    ExpressiveActionItem(
                        label = stringResource(R.string.action_demo_mode),
                        style = ExpressiveButtonStyle.TONAL,
                        onClick = onEnterDemoMode,
                    ),
                ),
                height = 50.dp,
            )
        }
    }
}
