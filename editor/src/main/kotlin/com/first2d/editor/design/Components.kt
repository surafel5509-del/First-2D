package com.first2d.editor.design

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The First2D component library.
 *
 * Buttons, panels, fields and dialogs share one visual language (rounded 10 dp
 * surfaces, 1 dp borders, the graphite palette) and one interaction language
 * (press feedback via scale, 150 ms color transitions). Screens compose these
 * instead of using raw Material widgets so the editor looks the same everywhere.
 */

private val PressSpring = androidx.compose.animation.core.spring<Float>(
    dampingRatio = 0.75f,
    stiffness = 900f,
)

/** Primary filled button; use for the single most important action in a view. */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: F2Icon? = null,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 11.dp),
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed && enabled) 0.97f else 1f, PressSpring, label = "press")
    val bg by animateColorAsState(
        when {
            !enabled -> f2d.surfaceRaised
            pressed -> f2d.accentHover
            else -> f2d.accent
        },
        label = "bg",
    )
    Row(
        modifier = modifier
            .scale(scale)
            .clip(RoundedCornerShape(Radii.md))
            .background(bg)
            .clickable(interaction, indication = null, enabled = enabled, onClick = onClick)
            .padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, size = 17.dp, tint = if (enabled) f2d.onAccent else f2d.textTertiary)
            Spacer(Modifier.width(Space.sm))
        }
        Text(
            text,
            style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
            color = if (enabled) f2d.onAccent else f2d.textTertiary,
            maxLines = 1,
        )
    }
}

/** Secondary button on a raised surface, for supporting actions. */
@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: F2Icon? = null,
    enabled: Boolean = true,
    danger: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val bg by animateColorAsState(
        when {
            pressed -> f2d.toolbarHighlight
            else -> f2d.surfaceRaised
        },
        label = "bg",
    )
    val contentColor = when {
        !enabled -> f2d.textTertiary
        danger -> f2d.danger
        else -> f2d.textPrimary
    }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(Radii.md))
            .background(bg)
            .border(1.dp, if (danger) f2d.danger.copy(alpha = 0.35f) else f2d.panelBorder, RoundedCornerShape(Radii.md))
            .clickable(interaction, indication = null, enabled = enabled, onClick = onClick)
            .padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, size = 17.dp, tint = contentColor)
            Spacer(Modifier.width(Space.sm))
        }
        Text(
            text,
            style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
            color = contentColor,
            maxLines = 1,
        )
    }
}

/** Square icon-only button used in toolbars. */
@Composable
fun IconButtonF2(
    icon: F2Icon,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    active: Boolean = false,
    enabled: Boolean = true,
    size: Dp = 34.dp,
    iconSize: Dp = 19.dp,
    tint: Color? = null,
    danger: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val bg by animateColorAsState(
        when {
            active -> f2d.accentSoft
            pressed -> f2d.toolbarHighlight
            else -> Color.Transparent
        },
        label = "iconBg",
    )
    val color = when {
        !enabled -> f2d.textTertiary.copy(alpha = 0.5f)
        danger -> f2d.danger
        active -> f2d.accent
        tint != null -> tint
        else -> f2d.textSecondary
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(Radii.sm))
            .background(bg)
            .clickable(interaction, indication = null, enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, size = iconSize, tint = color, contentDescription = contentDescription)
    }
}

/** Labelled toggle in the same shape as an icon button. */
@Composable
fun ToggleChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: F2Icon? = null,
) {
    val bg by animateColorAsState(if (selected) f2d.accentSoft else f2d.surfaceRaised, label = "chipBg")
    val border by animateColorAsState(if (selected) f2d.accent.copy(alpha = 0.6f) else f2d.panelBorder, label = "chipBorder")
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(Radii.sm))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(Radii.sm))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, size = 14.dp, tint = if (selected) f2d.accent else f2d.textSecondary)
            Spacer(Modifier.width(6.dp))
        }
        Text(
            label,
            style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
            color = if (selected) f2d.accent else f2d.textSecondary,
        )
    }
}

/** Container used for hierarchy, inspector and console panels. */
@Composable
fun Panel(
    modifier: Modifier = Modifier,
    background: Color = f2d.surface,
    header: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.background(background)) {
        if (header != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(38.dp)
                    .background(f2d.toolbar)
                    .padding(horizontal = Space.md),
                verticalAlignment = Alignment.CenterVertically,
                content = header,
            )
            Box(Modifier.fillMaxWidth().height(1.dp).background(f2d.divider))
        }
        Column(Modifier.weight(1f, fill = false), content = content)
    }
}

/** Panel header label with optional trailing content. */
@Composable
fun PanelTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        modifier = modifier,
        style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
        color = f2d.textSecondary,
        letterSpacing = 0.8.sp,
        maxLines = 1,
    )
}

/** Horizontal divider matching the panel borders. */
@Composable
fun Divider(modifier: Modifier = Modifier, color: Color = f2d.divider) {
    Box(modifier.fillMaxWidth().height(1.dp).background(color))
}

/** Section header inside the inspector: icon, title and expander. */
@Composable
fun SectionHeader(
    title: String,
    icon: F2Icon,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Color = f2d.accent,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onToggle,
            )
            .padding(horizontal = Space.md, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, size = 16.dp, tint = accent)
        Spacer(Modifier.width(Space.sm))
        Text(
            title,
            style = androidx.compose.material3.MaterialTheme.typography.titleSmall,
            color = f2d.textPrimary,
            modifier = Modifier.weight(1f),
        )
        trailing?.invoke(this)
        Icon(
            if (expanded) F2Icon.ChevronDown else F2Icon.ChevronRight,
            size = 16.dp,
            tint = f2d.textTertiary,
        )
    }
}

/** Muted helper text, e.g. under a field. */
@Composable
fun HintText(text: String, modifier: Modifier = Modifier, color: Color = f2d.textTertiary) {
    Text(
        text,
        modifier = modifier,
        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
        color = color,
    )
}

/**
 * Text field with the editor's field chrome.
 *
 * Uses BasicTextField to keep full control over the visual language while
 * retaining IME behaviour (keyboard types, focus, selection).
 */
@Composable
fun TextFieldF2(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String = "",
    keyboardType: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true,
    prefix: String? = null,
    suffix: String? = null,
    isError: Boolean = false,
    enabled: Boolean = true,
    textStyle: TextStyle = androidx.compose.material3.MaterialTheme.typography.bodyLarge,
    onDone: (() -> Unit)? = null,
) {
    Column(modifier) {
        if (label != null) {
            Text(
                label,
                style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                color = if (isError) f2d.danger else f2d.textSecondary,
            )
            Spacer(Modifier.height(6.dp))
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(Radii.sm))
                .background(f2d.surfaceSunken)
                .border(
                    1.dp,
                    if (isError) f2d.danger.copy(alpha = 0.7f) else f2d.panelBorder,
                    RoundedCornerShape(Radii.sm),
                )
                .alpha(if (enabled) 1f else 0.55f)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (prefix != null) {
                Text(
                    prefix,
                    style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                    color = f2d.textTertiary,
                )
                Spacer(Modifier.width(Space.sm))
            }
            Box(Modifier.weight(1f)) {
                if (value.isEmpty()) {
                    Text(
                        placeholder,
                        style = textStyle.copy(color = f2d.textTertiary),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    enabled = enabled,
                    textStyle = textStyle.copy(color = f2d.textPrimary),
                    singleLine = singleLine,
                    cursorBrush = SolidColor(f2d.accent),
                    keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (suffix != null) {
                Spacer(Modifier.width(Space.sm))
                Text(
                    suffix,
                    style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                    color = f2d.textTertiary,
                )
            }
        }
    }
}

/** Compact numeric field with a label on the left, used by the inspector. */
@Composable
fun PropertyRow(
    label: String,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = Space.md, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
            color = f2d.textSecondary,
            modifier = Modifier.width(74.dp),
        )
        content()
    }
}

/**
 * Numeric field for the inspector. Edits are committed as the user types (so
 * the viewport updates live) but the drag handle below lets a phone user adjust
 * without the keyboard.
 */
@Composable
fun NumberField(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    step: Float = 1f,
    decimals: Int = 0,
    numeric: Boolean = true,
    onDragStep: ((Float) -> Unit)? = null,
) {
    val text = remember(value, decimals) {
        if (decimals == 0) value.toInt().toString() else String.format("%.${decimals}f", value)
    }
    var local by remember(value) { mutableStateOf(text) }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(Radii.sm))
            .background(f2d.surfaceSunken)
            .border(1.dp, f2d.panelBorder, RoundedCornerShape(Radii.sm))
            .height(30.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f).padding(horizontal = 8.dp)) {
            BasicTextField(
                value = local,
                onValueChange = { raw ->
                    local = raw
                    val parsed = raw.toFloatOrNull()
                    if (parsed != null) onValueChange(parsed)
                },
                textStyle = androidx.compose.material3.MaterialTheme.typography.bodySmall.copy(color = f2d.textPrimary),
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (numeric) KeyboardType.Number else KeyboardType.Decimal,
                ),
                cursorBrush = SolidColor(f2d.accent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (onDragStep != null) {
            Column(Modifier.height(30.dp).width(18.dp), verticalArrangement = Arrangement.Center) {
                Box(
                    Modifier.weight(1f).fillMaxWidth().clickable { onDragStep(step) },
                    contentAlignment = Alignment.Center,
                ) { Icon(F2Icon.ChevronDown, size = 10.dp, tint = f2d.textTertiary) }
            }
        }
    }
}

/** Small on/off switch used in settings and the inspector. */
@Composable
fun SwitchF2(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier.height(24.dp),
        colors = SwitchDefaults.colors(
            checkedThumbColor = Color.White,
            checkedTrackColor = f2d.accent,
            checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = f2d.textSecondary,
            uncheckedTrackColor = f2d.surfaceSunken,
            uncheckedBorderColor = f2d.panelBorder,
        ),
    )
}

/** Row used in menus and lists: leading icon, label, optional trailing. */
@Composable
fun MenuRow(
    label: String,
    icon: F2Icon,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    iconTint: Color = f2d.textSecondary,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    subtitle: String? = null,
    enabled: Boolean = true,
) {
    val bg by animateColorAsState(if (selected) f2d.accentSoft else Color.Transparent, label = "menuRow")
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(bg, RoundedCornerShape(Radii.sm))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, size = 17.dp, tint = if (selected) f2d.accent else iconTint)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                label,
                style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                color = if (enabled) f2d.textPrimary else f2d.textTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                    color = f2d.textTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        trailing?.invoke(this)
    }
}

/** Status chip: small pill with icon + label, used in cards and the console. */
@Composable
fun StatusPill(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    icon: F2Icon? = null,
) {
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.3f), CircleShape)
            .padding(horizontal = 9.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, size = 12.dp, tint = color)
            Spacer(Modifier.width(5.dp))
        }
        Text(
            text,
            style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

/** Square tile with an icon, used for asset thumbnails and object types. */
@Composable
fun IconTile(
    icon: F2Icon,
    tint: Color,
    modifier: Modifier = Modifier,
    background: Color = tint.copy(alpha = 0.15f),
    size: Dp = 40.dp,
    iconSize: Dp = 20.dp,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(Radii.sm))
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, size = iconSize, tint = tint)
    }
}

/** Simple modal dialog shell used for rename/delete/confirm flows. */
@Composable
fun F2Dialog(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    icon: F2Icon? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = modifier
                .width(400.dp)
                .clip(RoundedCornerShape(Radii.lg))
                .background(f2d.surfaceRaised)
                .border(1.dp, f2d.panelBorder, RoundedCornerShape(Radii.lg))
                .padding(Space.lg),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) {
                    Icon(icon, size = 18.dp, tint = f2d.accent)
                    Spacer(Modifier.width(Space.sm))
                }
                Text(
                    title,
                    style = androidx.compose.material3.MaterialTheme.typography.titleLarge,
                    color = f2d.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                IconButtonF2(F2Icon.Close, onClick = onDismiss, size = 28.dp, iconSize = 16.dp)
            }
            Spacer(Modifier.height(Space.md))
            content()
        }
    }
}

/** Animated expand/collapse container for inspector sections. */
@Composable
fun Collapsible(expanded: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible = expanded,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
    ) {
        content()
    }
}

/** Thin progress bar with the accent colour. */
@Composable
fun ProgressBarF2(progress: Float, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(4.dp)
            .clip(CircleShape)
            .background(f2d.surfaceSunken),
    ) {
        Box(
            Modifier
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .height(4.dp)
                .clip(CircleShape)
                .background(f2d.accent),
        )
    }
}

/** Small monospace log line for the console. */
@Composable
fun ConsoleLine(level: ConsoleLevel, text: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Space.md, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            when (level) {
                ConsoleLevel.Info -> F2Icon.Info
                ConsoleLevel.Success -> F2Icon.Success
                ConsoleLevel.Warning -> F2Icon.Warning
                ConsoleLevel.Error -> F2Icon.Error
            },
            size = 13.dp,
            tint = level.color(),
        )
        Spacer(Modifier.width(7.dp))
        Text(
            text,
            style = androidx.compose.material3.MaterialTheme.typography.bodySmall.copy(fontFamily = First2DFonts.mono, fontSize = 11.sp),
            color = if (level == ConsoleLevel.Error) f2d.danger else f2d.textSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

enum class ConsoleLevel {
    Info, Success, Warning, Error;
}

/** Semantic colour for a console line, resolved from the active palette. */
@Composable
fun ConsoleLevel.color(): Color = when (this) {
    ConsoleLevel.Info -> f2d.info
    ConsoleLevel.Success -> f2d.success
    ConsoleLevel.Warning -> f2d.warning
    ConsoleLevel.Error -> f2d.danger
}

/** Empty-state block: icon, title, guidance. */
@Composable
fun EmptyState(
    icon: F2Icon,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = modifier.padding(Space.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        IconTile(icon, tint = f2d.textTertiary, size = 52.dp, iconSize = 24.dp)
        Spacer(Modifier.height(Space.md))
        Text(
            title,
            style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
            color = f2d.textSecondary,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            message,
            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
            color = f2d.textTertiary,
            maxLines = 3,
        )
        if (action != null) {
            Spacer(Modifier.height(Space.md))
            action()
        }
    }
}

/** Banner used at the top of screens for warnings and build results. */
@Composable
fun Banner(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    icon: F2Icon = F2Icon.Info,
    action: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radii.sm))
            .background(color.copy(alpha = 0.12f))
            .border(1.dp, color.copy(alpha = 0.3f), RoundedCornerShape(Radii.sm))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, size = 15.dp, tint = color)
        Spacer(Modifier.width(Space.sm))
        Text(
            text,
            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
            color = f2d.textPrimary,
            modifier = Modifier.weight(1f),
        )
        action?.invoke(this)
    }
}

/** Kbd-style hint chip ("Space", "Drag"). */
@Composable
fun KeyHint(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(f2d.surfaceSunken)
            .border(1.dp, f2d.panelBorder, RoundedCornerShape(4.dp))
            .padding(horizontal = 5.dp, vertical = 2.dp),
        style = androidx.compose.material3.MaterialTheme.typography.labelSmall.copy(
            fontFamily = First2DFonts.mono,
            fontSize = 10.sp,
        ),
        color = f2d.textSecondary,
        maxLines = 1,
    )
}

/** Consistent minimum touch target for icon-only interactive elements. */
val MinTouchTarget = Modifier.defaultMinSize(minWidth = 40.dp, minHeight = 40.dp)
