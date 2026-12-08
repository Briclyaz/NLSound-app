package com.nlsound.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.RootGateStatus
import com.nlsound.app.ui.components.FlatSectionCard
import com.nlsound.app.ui.components.NLMonogramLogo

@Composable
fun RootGateScreen(
    status: RootGateStatus,
    onRetry: () -> Unit,
    onOpenDemo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.Start,
    ) {
        if (status == RootGateStatus.CHECKING) {
            CircularProgressIndicator(strokeWidth = 2.5.dp)
            Spacer(modifier = Modifier.height(16.dp))
            Text(text = "NLSound", style = MaterialTheme.typography.titleLarge)
            return
        }

        NLMonogramLogo(
            size = 76.dp,
            badgeColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        )
        Spacer(modifier = Modifier.height(22.dp))
        Text(
            text = stringResource(R.string.root_required_title),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(modifier = Modifier.height(10.dp))
        FlatSectionCard(cornerRadius = 22.dp) {
            Text(
                text = stringResource(R.string.root_required_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(18.dp),
            )
        }
        Spacer(modifier = Modifier.height(24.dp))
        Button(
            onClick = onRetry,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
        ) {
            Text(stringResource(R.string.root_retry), style = MaterialTheme.typography.labelLarge)
        }
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedButton(
            onClick = onOpenDemo,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
        ) {
            Text(stringResource(R.string.root_open_demo), style = MaterialTheme.typography.labelLarge)
        }
    }
}
