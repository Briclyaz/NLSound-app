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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nlsound.app.ui.theme.tabularMono

object AdaptiveBreakpoints {
    const val COMPACT_MAX_DP = 600
    const val MEDIUM_MAX_DP = 840
    const val NARROW_STACK_DP = 360
    const val BENTO_STACK_DP = 350
    const val STACK_FONT_SCALE = 1.15f
    const val BENTO_STACK_FONT_SCALE = 1.25f
    val MAX_CONTENT_WIDTH: Dp = 1040.dp
    const val KV_VALUE_MAX_LEN = 22
    const val KV_TOTAL_MAX_LEN = 32
}

enum class AppWindowWidthClass {
    COMPACT,
    MEDIUM,
    EXPANDED,
}

@Composable
private fun currentWindowWidthDp(): Int {
    val widthPx = LocalWindowInfo.current.containerSize.width
    return with(LocalDensity.current) { widthPx.toDp().value.toInt() }
}

@Composable
fun rememberWindowWidthClass(): AppWindowWidthClass {
    val widthDp = currentWindowWidthDp()
    return when {
        widthDp >= AdaptiveBreakpoints.MEDIUM_MAX_DP -> AppWindowWidthClass.EXPANDED
        widthDp >= AdaptiveBreakpoints.COMPACT_MAX_DP -> AppWindowWidthClass.MEDIUM
        else -> AppWindowWidthClass.COMPACT
    }
}

@Composable
fun shouldStackAdaptively(): Boolean {
    val widthDp = currentWindowWidthDp()
    val fontScale = LocalDensity.current.fontScale
    return widthDp < AdaptiveBreakpoints.NARROW_STACK_DP || fontScale > AdaptiveBreakpoints.STACK_FONT_SCALE
}

/**
 * Centers wide-screen content cleanly up to [maxWidth] while keeping full-bleed padding on phones.
 */
@Composable
fun AdaptiveContentContainer(
    modifier: Modifier = Modifier,
    maxWidth: Dp = AdaptiveBreakpoints.MAX_CONTENT_WIDTH,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier.fillMaxWidth(),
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
    val widthDp = currentWindowWidthDp()
    val fontScale = LocalDensity.current.fontScale
    val stack = widthDp < AdaptiveBreakpoints.BENTO_STACK_DP || fontScale > AdaptiveBreakpoints.BENTO_STACK_FONT_SCALE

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
    forceStack: Boolean = false,
) {
    val stack = forceStack || shouldStackAdaptively() ||
        value.length > AdaptiveBreakpoints.KV_VALUE_MAX_LEN ||
        (label.length + value.length) > AdaptiveBreakpoints.KV_TOTAL_MAX_LEN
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
