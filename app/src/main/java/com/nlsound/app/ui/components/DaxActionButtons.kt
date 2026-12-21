package com.nlsound.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nlsound.app.ui.components.expressive.ExpressivePressScale
import com.nlsound.app.ui.components.expressive.expressivePressScale

/**
 * Shared action button for reorder/remove/add controls. The tint animates between
 * enabled/disabled states; [containerColor] and [iconPadding] let callers keep the
 * expressive circular look or a bare icon without duplicating the colour logic.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DaxIconActionButton(
    icon: ImageVector,
    description: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    iconSize: Dp = 30.dp,
    iconPadding: Dp = 8.dp,
    animationsEnabled: Boolean = rememberSystemAnimationsEnabled(),
) {
    val interactionSource = remember { MutableInteractionSource() }
    val tint by animateColorAsState(
        targetValue = if (enabled) {
            contentColor
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
        },
        animationSpec = if (animationsEnabled) {
            MaterialTheme.motionScheme.fastEffectsSpec()
        } else {
            snap()
        },
        label = "daxIconActionTint",
    )
    IconButton(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        modifier = modifier.expressivePressScale(
            interactionSource = interactionSource,
            enabled = enabled,
            pressedScale = ExpressivePressScale.COMPACT,
        ),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = tint,
            modifier = Modifier
                .size(iconSize)
                .background(containerColor, CircleShape)
                .padding(iconPadding),
        )
    }
}

/** Shared circular "+" indicator used by the reorderable customize lists. */
@Composable
fun DaxAddIconBadge(
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    icon: ImageVector = AppIcons.Add,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
) {
    Box(
        modifier = modifier.background(containerColor, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = contentColor,
            modifier = Modifier.size(18.dp),
        )
    }
}
