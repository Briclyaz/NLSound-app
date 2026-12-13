package com.nlsound.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nlsound.app.ui.theme.AppUiStyle
import com.nlsound.app.ui.theme.LocalUiStyle
import com.nlsound.app.ui.theme.tabularMono
import top.yukonga.miuix.kmp.utils.overScrollVertical

enum class AppWindowWidthClass {
    COMPACT,
    MEDIUM,
    EXPANDED,
}

@Composable
fun rememberWindowWidthClass(): AppWindowWidthClass {
    val widthDp = LocalConfiguration.current.screenWidthDp
    return when {
        widthDp >= 840 -> AppWindowWidthClass.EXPANDED
        widthDp >= 600 -> AppWindowWidthClass.MEDIUM
        else -> AppWindowWidthClass.COMPACT
    }
}

@Composable
fun shouldStackAdaptively(): Boolean {
    val widthDp = LocalConfiguration.current.screenWidthDp
    val fontScale = LocalDensity.current.fontScale
    return widthDp < 360 || fontScale > 1.15f
}

/**
 * Centers wide-screen content cleanly up to [maxWidth] while keeping full-bleed padding on phones.
 */
@Composable
fun AdaptiveContentContainer(
    modifier: Modifier = Modifier,
    maxWidth: Dp = 1040.dp,
    content: @Composable () -> Unit,
) {
    val isMiuix = LocalUiStyle.current == AppUiStyle.MIUIX
    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(if (isMiuix) Modifier.overScrollVertical() else Modifier),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(modifier = Modifier.fillMaxWidth().widthIn(max = maxWidth)) {
            content()
        }
    }
}

/**
 * Responsive Bento 2-tile row that automatically stacks into a vertical Column on very narrow
 * screens or enlarged accessibility font scales (`fontScale > 1.25f`) so tiles NEVER crush text.
 */
@Composable
fun AdaptiveBentoPair(
    modifier: Modifier = Modifier,
    spacing: Dp = 12.dp,
    first: @Composable (Modifier) -> Unit,
    second: @Composable (Modifier) -> Unit,
) {
    val widthDp = LocalConfiguration.current.screenWidthDp
    val fontScale = LocalDensity.current.fontScale
    val stack = widthDp < 350 || fontScale > 1.25f

    if (stack) {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(spacing),
        ) {
            first(Modifier.fillMaxWidth())
            second(Modifier.fillMaxWidth())
        }
    } else {
        Row(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing),
        ) {
            first(Modifier.weight(1f))
            second(Modifier.weight(1f))
        }
    }
}

/**
 * Responsive key-value telemetry row: displays horizontally on standard displays, and stacks
 * cleanly on narrow widths or large fontScale without truncating critical values.
 */
@Composable
fun AdaptiveKeyValueRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    monoValue: Boolean = false,
) {
    val stack = shouldStackAdaptively() || value.length > 22 || (label.length + value.length) > 32
    val valStyle = if (monoValue) {
        MaterialTheme.typography.bodyMedium.tabularMono()
    } else {
        MaterialTheme.typography.bodyMedium
    }

    if (stack) {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = valStyle,
                fontWeight = FontWeight.SemiBold,
                color = valueColor,
            )
        }
    } else {
        Row(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = value,
                style = valStyle,
                fontWeight = FontWeight.SemiBold,
                color = valueColor,
                textAlign = TextAlign.End,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
