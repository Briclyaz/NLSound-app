package com.nlsound.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nlsound.app.ui.theme.LocalStatusPalette
import com.nlsound.app.ui.theme.MonoDiffStyle
import com.nlsound.app.ui.theme.MonoTextStyle
import com.nlsound.app.ui.theme.MonoValueStyle
import com.nlsound.app.ui.theme.SectionLabelStyle

enum class StatusTone {
    NEUTRAL,
    OK,
    WARN,
    ERROR,
    ACCENT,
}

@Composable
fun ScreenHeader(
    title: String,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(top = 18.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailing != null) trailing()
    }
}

@Composable
fun SectionLabel(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 4.dp, top = 10.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title.uppercase(),
            style = SectionLabelStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (trailing != null) trailing()
    }
}

/**
 * Crisp grouped list container with subtle hairline border (iOS / Nothing / Linear aesthetic).
 */
@Composable
fun GroupedSection(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    cornerRadius: Dp = 16.dp,
    border: BorderStroke? = BorderStroke(
        width = 0.75.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
    ),
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(cornerRadius),
        color = containerColor,
        border = border,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            content = content,
        )
    }
}

@Composable
fun GroupDivider(
    insetStart: Dp = 16.dp,
    insetEnd: Dp = 16.dp,
) {
    HorizontalDivider(
        modifier = Modifier.padding(start = insetStart, end = insetEnd),
        thickness = 0.65.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
    )
}

@Composable
fun StatusDot(
    tone: StatusTone,
    size: Dp = 8.dp,
    modifier: Modifier = Modifier,
) {
    val palette = LocalStatusPalette.current
    val color = when (tone) {
        StatusTone.OK -> palette.okText
        StatusTone.WARN -> palette.warnText
        StatusTone.ERROR -> palette.errorText
        StatusTone.ACCENT -> MaterialTheme.colorScheme.primary
        StatusTone.NEUTRAL -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(color),
    )
}

@Composable
fun StatusBadge(
    text: String,
    tone: StatusTone = StatusTone.NEUTRAL,
    modifier: Modifier = Modifier,
) {
    val palette = LocalStatusPalette.current
    val (bg, fg) = when (tone) {
        StatusTone.OK -> palette.okContainer to palette.okText
        StatusTone.WARN -> palette.warnContainer to palette.warnText
        StatusTone.ERROR -> palette.errorContainer to palette.errorText
        StatusTone.ACCENT -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        StatusTone.NEUTRAL -> MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurfaceVariant
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Uniform, high-readability settings / navigation row.
 * Zero inline switches or chip clutter — clear title on the left, clean value + chevron on the right.
 */
@Composable
fun SettingValueRow(
    title: String,
    value: String? = null,
    subtitle: String? = null,
    leadingIcon: ImageVector? = null,
    indicatorTone: StatusTone? = null,
    valueTone: StatusTone = StatusTone.NEUTRAL,
    titleColor: Color = MaterialTheme.colorScheme.onSurface,
    monoValue: Boolean = false,
    enabled: Boolean = true,
    showChevron: Boolean = true,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalStatusPalette.current
    val resolvedValueColor by animateColorAsState(
        targetValue = when (valueTone) {
            StatusTone.ACCENT -> MaterialTheme.colorScheme.primary
            StatusTone.OK -> palette.okText
            StatusTone.WARN -> palette.warnText
            StatusTone.ERROR -> palette.errorText
            StatusTone.NEUTRAL -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = MotionSpecs.quickSpring(),
        label = "settingValueColor",
    )

    val interactionSource = remember { MutableInteractionSource() }
    val rowMod = modifier
        .fillMaxWidth()
        .defaultMinSize(minHeight = 54.dp)
        .then(
            if (onClick != null && enabled) {
                Modifier
                    .pressScale(interactionSource = interactionSource, enabled = true, pressedScale = 0.985f)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = ripple(),
                        onClick = onClick,
                    )
            } else {
                Modifier
            }
        )
        .alpha(if (enabled) 1f else 0.52f)
        .padding(horizontal = 16.dp, vertical = 13.dp)

    Row(
        modifier = rowMod,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = if (titleColor == MaterialTheme.colorScheme.error) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(20.dp),
            )
        } else if (indicatorTone != null) {
            StatusDot(tone = indicatorTone, size = 7.dp)
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = titleColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (!value.isNullOrBlank() || (showChevron && onClick != null)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (!value.isNullOrBlank()) {
                    Text(
                        text = value,
                        style = if (monoValue) {
                            MonoValueStyle
                        } else {
                            MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = if (valueTone == StatusTone.ACCENT || valueTone == StatusTone.OK) {
                                    FontWeight.SemiBold
                                } else {
                                    FontWeight.Normal
                                },
                            )
                        },
                        color = resolvedValueColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.End,
                    )
                }
                if (showChevron && onClick != null) {
                    Icon(
                        imageVector = AppIcons.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

/**
 * Structured two-column hardware/telemetry specification row.
 */
@Composable
fun SpecRow(
    label: String,
    value: String,
    monoValue: Boolean = false,
    valueTone: StatusTone? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalStatusPalette.current
    val valueColor = when (valueTone) {
        StatusTone.OK -> palette.okText
        StatusTone.WARN -> palette.warnText
        StatusTone.ERROR -> palette.errorText
        StatusTone.ACCENT -> MaterialTheme.colorScheme.primary
        StatusTone.NEUTRAL -> MaterialTheme.colorScheme.onSurfaceVariant
        null -> MaterialTheme.colorScheme.onSurface
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.44f).padding(end = 10.dp),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = if (monoValue) {
                MonoValueStyle
            } else {
                MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
            },
            color = valueColor,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(0.56f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Clean selectable option row used inside picker sheets (replaces FilterChips & Switches).
 */
@Composable
fun OptionSelectRow(
    label: String,
    selected: Boolean,
    subtitle: String? = null,
    caution: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalStatusPalette.current
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val bg by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            Color.Transparent
        },
        animationSpec = MotionSpecs.quickSpring(),
        label = "optionBgColor",
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(bg)
            .defaultMinSize(minHeight = 52.dp)
            .pressScale(interactionSource = interactionSource, enabled = enabled, pressedScale = 0.984f)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(),
                enabled = enabled,
            ) {
                if (!selected) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                onClick()
            }
            .alpha(if (enabled) 1f else 0.45f)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = when {
                    caution && selected -> palette.errorText
                    selected -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurface
                },
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        AnimatedVisibility(
            visible = selected,
            enter = scaleIn(MotionSpecs.quickSpring(), initialScale = 0.7f) + fadeIn(),
            exit = scaleOut(MotionSpecs.quickSpring(), targetScale = 0.7f) + fadeOut(),
        ) {
            Icon(
                imageVector = AppIcons.Check,
                contentDescription = null,
                tint = if (caution) palette.errorText else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/**
 * Understated inline system alert banner with clean typography and crisp action buttons.
 */
@Composable
fun AlertStrip(
    title: String,
    body: String,
    tone: StatusTone,
    primaryLabel: String? = null,
    onPrimaryClick: (() -> Unit)? = null,
    secondaryLabel: String? = null,
    onSecondaryClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalStatusPalette.current
    val (bg, accent) = when (tone) {
        StatusTone.WARN -> palette.warnContainer to palette.warnText
        StatusTone.ERROR -> palette.errorContainer to palette.errorText
        StatusTone.OK -> palette.okContainer to palette.okText
        StatusTone.ACCENT -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.primary
        StatusTone.NEUTRAL -> MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurface
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = bg,
        border = BorderStroke(0.75.dp, accent.copy(alpha = 0.28f)),
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatusDot(tone = tone, size = 7.dp)
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = accent,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f),
            )
            if (primaryLabel != null || secondaryLabel != null) {
                Spacer(Modifier.height(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (primaryLabel != null && onPrimaryClick != null) {
                        TextButton(onClick = onPrimaryClick) {
                            Text(
                                text = primaryLabel,
                                style = MaterialTheme.typography.labelLarge,
                                color = accent,
                            )
                        }
                    }
                    if (secondaryLabel != null && onSecondaryClick != null) {
                        TextButton(onClick = onSecondaryClick) {
                            Text(
                                text = secondaryLabel,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Counts (+added, -removed) lines in a unified diff string, ignoring --- / +++ headers.
 */
fun countDiffStats(diffText: String): Pair<Int, Int> {
    var added = 0
    var removed = 0
    for (line in diffText.lines()) {
        when {
            line.startsWith("+++") || line.startsWith("---") -> continue
            line.startsWith("+") -> added++
            line.startsWith("-") -> removed++
        }
    }
    return added to removed
}

/**
 * Splits `/vendor/etc/mixer_paths.xml` into `("mixer_paths.xml", "/vendor/etc")`.
 */
fun splitFilePath(fullPath: String): Pair<String, String> {
    val idx = fullPath.lastIndexOf('/')
    return if (idx <= 0) {
        fullPath to ""
    } else {
        fullPath.substring(idx + 1) to fullPath.substring(0, idx)
    }
}

/**
 * High-readability unified diff view:
 * - Strips redundant `---` / `+++` file headers (filename is already shown in the header card)
 * - Compact muted hunk separators for `@@ ... @@`
 * - High-contrast emerald (`+`) and crimson (`-`) lines at 13sp monospace
 * - Supports both wrapped reading mode and horizontal scroll mode
 */
@Composable
fun ReadableDiffView(
    diffText: String,
    softWrap: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val palette = LocalStatusPalette.current
    val hScroll = rememberScrollState()

    val filteredLines = diffText.lines().filterNot { line ->
        line.startsWith("---") || line.startsWith("+++")
    }

    val containerModifier = modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(12.dp))
        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
        .then(if (!softWrap) Modifier.horizontalScroll(hScroll) else Modifier)
        .padding(vertical = 8.dp, horizontal = 6.dp)

    Column(
        modifier = containerModifier,
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        for (line in filteredLines) {
            when {
                line.startsWith("@@") -> {
                    val cleanHunk = line.removePrefix("@@").substringBefore("@@").trim()
                    Text(
                        text = cleanHunk.ifBlank { line },
                        style = MonoTextStyle.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        softWrap = softWrap,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                    )
                }

                line.startsWith("+") -> {
                    Text(
                        text = line,
                        style = MonoDiffStyle,
                        color = palette.diffAddText,
                        softWrap = softWrap,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(4.dp))
                            .background(palette.diffAddBg)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }

                line.startsWith("-") -> {
                    Text(
                        text = line,
                        style = MonoDiffStyle,
                        color = palette.diffDelText,
                        softWrap = softWrap,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(4.dp))
                            .background(palette.diffDelBg)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }

                else -> {
                    Text(
                        text = line.ifEmpty { " " },
                        style = MonoDiffStyle,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f),
                        softWrap = softWrap,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                }
            }
        }
    }
}
