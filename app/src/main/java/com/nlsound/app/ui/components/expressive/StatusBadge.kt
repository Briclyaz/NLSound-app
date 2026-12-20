package com.nlsound.app.ui.components.expressive

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
