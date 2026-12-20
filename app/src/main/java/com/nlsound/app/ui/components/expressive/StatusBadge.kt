package com.nlsound.app.ui.components.expressive

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nlsound.app.ui.theme.AppMonoTypography
import com.nlsound.app.ui.theme.extendedColors

enum class BadgeTone {
    SUCCESS,
    WARNING,
    ERROR,
    INFO,
    PRIMARY,
    NEUTRAL,
}

/**
 * Compact pill-shaped semantic status badge (`Активно`, `Воспроизведение`, `OK`, `Расхождение`, `ВЫКЛ`, `Pro`)
 * with an optional glowing indicator dot or icon. Uses theme tokens exclusively.
 */
@Composable
fun StatusBadge(
    text: String,
    modifier: Modifier = Modifier,
    tone: BadgeTone = BadgeTone.NEUTRAL,
    showDot: Boolean = false,
    leadingIcon: ImageVector? = null,
    mono: Boolean = false,
    customContentColor: Color? = null,
    customContainerColor: Color? = null,
) {
    val ext = MaterialTheme.extendedColors
    val cs = MaterialTheme.colorScheme
    val (defaultFg, defaultBg) = when (tone) {
        BadgeTone.SUCCESS -> ext.statusSuccess to ext.statusSuccessContainer
        BadgeTone.WARNING -> ext.statusWarning to ext.statusWarningContainer
        BadgeTone.ERROR -> ext.statusError to ext.statusErrorContainer
        BadgeTone.INFO -> ext.statusInfo to ext.statusInfoContainer
        BadgeTone.PRIMARY -> cs.primary to cs.primaryContainer
        BadgeTone.NEUTRAL -> cs.onSurfaceVariant to cs.surfaceContainerHigh
    }
    val fg = customContentColor ?: defaultFg
    val bg = customContainerColor ?: defaultBg

    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = bg,
        contentColor = fg,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(12.dp),
                )
            } else if (showDot) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(fg),
                )
            }
            Text(
                text = text,
                style = if (mono) AppMonoTypography.caption else MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = fg,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Wrapping token chip for hardware/telemetry values that must never truncate with ellipsis.
 */
@Composable
fun InfoTokenChip(
    value: String,
    modifier: Modifier = Modifier,
    label: String? = null,
    tone: BadgeTone = BadgeTone.NEUTRAL,
    mono: Boolean = true,
    compact: Boolean = false,
) {
    val ext = MaterialTheme.extendedColors
    val cs = MaterialTheme.colorScheme
    val (fg, bg) = when (tone) {
        BadgeTone.SUCCESS -> ext.statusSuccess to ext.statusSuccessContainer
        BadgeTone.WARNING -> ext.statusWarning to ext.statusWarningContainer
        BadgeTone.ERROR -> ext.statusError to ext.statusErrorContainer
        BadgeTone.INFO -> ext.statusInfo to ext.statusInfoContainer
        BadgeTone.PRIMARY -> cs.primary to cs.primaryContainer
        BadgeTone.NEUTRAL -> cs.onSurface to cs.surfaceContainerHigh
    }
    val borderColor = if (tone == BadgeTone.NEUTRAL) ext.cardBorder else fg.copy(alpha = 0.22f)

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(if (compact) 8.dp else 10.dp),
        color = bg,
        contentColor = fg,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = if (compact) 7.dp else 10.dp,
                vertical = if (compact) 3.dp else 5.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(
                if (compact) 4.dp else 5.dp,
                Alignment.CenterHorizontally,
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!label.isNullOrBlank()) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = ext.secondaryText,
                )
            }
            Text(
                text = value,
                style = if (mono) AppMonoTypography.caption else MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = fg,
            )
        }
    }
}

/**
 * Adaptive justified flow layout that stretches each row's chips evenly across full width
 * while supporting variable chip heights and natural text wrapping.
 */
@Composable
fun AdaptiveTokenFlowLayout(
    modifier: Modifier = Modifier,
    horizontalSpacing: Dp = 6.dp,
    verticalSpacing: Dp = 6.dp,
    content: @Composable () -> Unit,
) {
    Layout(
        content = content,
        modifier = modifier,
    ) { measurables, constraints ->
        if (measurables.isEmpty()) {
            return@Layout layout(constraints.minWidth, 0) {}
        }
        val hGap = horizontalSpacing.roundToPx()
        val vGap = verticalSpacing.roundToPx()
        val maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth else Int.MAX_VALUE

        val rows = mutableListOf<MutableList<Pair<Measurable, Int>>>()
        var currentRow = mutableListOf<Pair<Measurable, Int>>()
        var usedWidth = 0

        for (measurable in measurables) {
            val naturalW = measurable.maxIntrinsicWidth(Constraints.Infinity).coerceIn(1, maxWidth)
            val needed = if (currentRow.isEmpty()) naturalW else hGap + naturalW
            if (currentRow.isNotEmpty() && usedWidth + needed > maxWidth) {
                rows.add(currentRow)
                currentRow = mutableListOf()
                usedWidth = 0
            }
            usedWidth += if (currentRow.isEmpty()) naturalW else hGap + naturalW
            currentRow.add(measurable to naturalW)
        }
        if (currentRow.isNotEmpty()) {
            rows.add(currentRow)
        }

        val measuredRows = rows.map { row ->
            val gapsTotal = hGap * (row.size - 1)
            val contentWidth = row.sumOf { it.second } + gapsTotal
            val remaining = if (maxWidth != Int.MAX_VALUE) (maxWidth - contentWidth).coerceAtLeast(0) else 0
            val baseExtra = remaining / row.size
            val remainder = remaining % row.size
            row.mapIndexed { idx, (measurable, naturalW) ->
                val targetW = (naturalW + baseExtra + if (idx < remainder) 1 else 0).coerceAtMost(maxWidth)
                measurable.measure(
                    Constraints(
                        minWidth = targetW,
                        maxWidth = targetW,
                        minHeight = 0,
                        maxHeight = Constraints.Infinity,
                    ),
                )
            }
        }

        val rowHeights = measuredRows.map { row -> row.maxOf { it.height } }
        val totalHeight = rowHeights.sum() + (rowHeights.size - 1).coerceAtLeast(0) * vGap
        val layoutWidth = if (maxWidth != Int.MAX_VALUE) {
            maxWidth
        } else {
            measuredRows.maxOf { row -> row.sumOf { it.width } + hGap * (row.size - 1) }
        }

        layout(layoutWidth, totalHeight) {
            var y = 0
            measuredRows.forEachIndexed { rowIdx, row ->
                val rowH = rowHeights[rowIdx]
                var x = 0
                row.forEach { placeable ->
                    val yOffset = (rowH - placeable.height) / 2
                    placeable.placeRelative(x = x, y = y + yOffset)
                    x += placeable.width + hGap
                }
                y += rowH + vGap
            }
        }
    }
}
