package io.github.romantsisyk.safehar

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.TooltipPlacement
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import java.awt.Cursor

enum class ButtonKind { Primary, Record, Tonal, Outline, Ghost }

/** 32 dp desktop button: optional leading icon, one line of text. */
@Composable
fun AppButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    iconTint: Color? = null,
    kind: ButtonKind = ButtonKind.Tonal,
    enabled: Boolean = true,
    trailing: ImageVector? = null,
) {
    val cs = MaterialTheme.colorScheme
    val (bg, fg) = when (kind) {
        ButtonKind.Primary -> cs.primary to cs.onPrimary
        ButtonKind.Record -> semantic.record to Color.White
        ButtonKind.Tonal -> cs.surfaceContainerHighest to cs.onSurface
        ButtonKind.Outline -> Color.Transparent to cs.onSurface
        ButtonKind.Ghost -> Color.Transparent to cs.primary
    }
    Surface(
        onClick = onClick, enabled = enabled, shape = RoundedCornerShape(Tokens.radius),
        color = if (enabled) bg else bg.copy(alpha = if (bg == Color.Transparent) 0f else 0.5f),
        contentColor = if (enabled) fg else fg.copy(alpha = 0.5f),
        border = if (kind == ButtonKind.Outline) BorderStroke(1.dp, cs.outline) else null,
        modifier = modifier.height(Tokens.control),
    ) {
        Row(
            Modifier.padding(horizontal = if (kind == ButtonKind.Ghost) 8.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (icon != null) Icon(icon, null, Modifier.size(16.dp), tint = iconTint ?: LocalContentColor.current)
            Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (trailing != null) Icon(trailing, null, Modifier.size(14.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WithTooltip(text: String, content: @Composable () -> Unit) {
    TooltipArea(
        tooltip = {
            Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.inverseSurface, shadowElevation = 4.dp) {
                Text(
                    text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.inverseOnSurface,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        },
        delayMillis = 450,
        tooltipPlacement = TooltipPlacement.CursorPoint(offset = DpOffset(0.dp, 18.dp)),
        content = content,
    )
}

/** Icon-only button. Always has a tooltip: an icon alone does not say what it does. */
@Composable
fun AppIconButton(
    icon: ImageVector,
    tooltip: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    selected: Boolean = false,
    tint: Color? = null,
    size: androidx.compose.ui.unit.Dp = Tokens.control,
) {
    WithTooltip(tooltip) {
        Surface(
            onClick = onClick, enabled = enabled, shape = RoundedCornerShape(Tokens.radius),
            color = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
            contentColor = (tint ?: MaterialTheme.colorScheme.onSurfaceVariant).let { if (enabled) it else it.copy(alpha = 0.55f) },
            modifier = Modifier.size(size),
        ) {
            Box(contentAlignment = Alignment.Center) { Icon(icon, tooltip, Modifier.size(18.dp)) }
        }
    }
}

/** Short coloured label: HTTP status, method, counts. Text and colour together, never colour alone. */
@Composable
fun Pill(text: String, color: Color, mono: Boolean = true, modifier: Modifier = Modifier) {
    Box(
        modifier.clip(RoundedCornerShape(4.dp)).background(color.copy(alpha = 0.14f)).padding(horizontal = 6.dp, vertical = 1.dp),
    ) {
        Text(
            text, color = color, maxLines = 1,
            style = MaterialTheme.typography.labelMedium.copy(fontFamily = if (mono) Mono else FontFamily.Default),
        )
    }
}

@Composable
fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val cs = MaterialTheme.colorScheme
    BasicTextField(
        value = value, onValueChange = onValueChange, singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = cs.onSurface),
        cursorBrush = SolidColor(cs.primary),
        interactionSource = interaction,
        modifier = modifier.height(Tokens.control).focusRequester(focusRequester),
        decorationBox = { inner ->
            Row(
                Modifier.fillMaxWidth().height(Tokens.control).clip(RoundedCornerShape(Tokens.radius))
                    .background(cs.surfaceContainerHigh)
                    .border(1.dp, if (focused) cs.primary else Color.Transparent, RoundedCornerShape(Tokens.radius))
                    .padding(start = 10.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(AppIcons.Search, null, Modifier.size(16.dp), tint = cs.onSurfaceVariant)
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) Text(placeholder, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, maxLines = 1)
                    inner()
                }
                if (value.isNotEmpty()) AppIconButton(AppIcons.Close, t("filter.clear.tip"), { onValueChange("") }, size = 24.dp)
            }
        },
    )
}

data class Segment(val key: String, val label: String, val count: Int? = null, val color: Color? = null)

/** Segmented control: one choice out of a few, all visible. */
@Composable
fun Segmented(options: List<Segment>, selected: String, onSelect: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.height(Tokens.control).clip(RoundedCornerShape(Tokens.radius)).background(cs.surfaceContainerHigh).padding(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { o ->
            val on = o.key == selected
            Surface(
                onClick = { onSelect(o.key) }, shape = RoundedCornerShape(6.dp),
                color = if (on) cs.surface else Color.Transparent,
                shadowElevation = if (on) 1.dp else 0.dp,
                modifier = Modifier.fillMaxHeight(),
            ) {
                Row(Modifier.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (o.color != null) Box(Modifier.size(6.dp).clip(CircleShape).background(o.color))
                    Text(o.label, style = MaterialTheme.typography.labelMedium, color = if (on) cs.onSurface else cs.onSurfaceVariant)
                    if (o.count != null && o.count > 0) Text(
                        o.count.toString(), style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** One-line notice. Click the text to read all of it. */
@Composable
fun Banner(hint: Hint, onClose: (() -> Unit)?) {
    var open by remember(hint.key) { mutableStateOf(false) }
    var cut by remember(hint.key) { mutableStateOf(false) }
    val cs = MaterialTheme.colorScheme
    val bg = if (hint.warning) semantic.warningContainer else cs.surfaceContainerHigh
    val fg = if (hint.warning) semantic.onWarningContainer else cs.onSurface
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Tokens.radius)).background(bg)
            .clickable { open = !open }.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = if (open) Alignment.Top else Alignment.CenterVertically,
    ) {
        Icon(
            if (hint.warning) AppIcons.Warning else AppIcons.Info, null,
            Modifier.padding(top = if (open) 4.dp else 0.dp).size(16.dp),
            tint = if (hint.warning) semantic.warning else cs.primary,
        )
        Spacer(Modifier.width(10.dp))
        Text(
            hint.text, style = MaterialTheme.typography.bodyMedium, color = fg,
            maxLines = if (open) Int.MAX_VALUE else if (hint.warning) 2 else 1, overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (!open) cut = it.hasVisualOverflow },
            modifier = Modifier.weight(1f).padding(vertical = 4.dp),
        )
        if (cut || open) Icon(
            AppIcons.ChevronDown, null,
            Modifier.padding(start = 6.dp, top = if (open) 6.dp else 0.dp).size(14.dp).graphicsLayer { rotationZ = if (open) 180f else 0f },
            tint = fg,
        )
        if (onClose != null) AppIconButton(AppIcons.Close, t("common.hide"), onClose, tint = fg, size = 28.dp)
        else Spacer(Modifier.width(8.dp))
    }
}

/** Short message at the bottom ("Copied"). */
@Composable
fun Toast(text: String) {
    Surface(shape = RoundedCornerShape(Tokens.radius), color = MaterialTheme.colorScheme.inverseSurface, shadowElevation = 6.dp) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(AppIcons.Check, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.inverseOnSurface)
            Spacer(Modifier.width(8.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.inverseOnSurface)
        }
    }
}

/** Vertical drag handle between two panes. [onDrag] gets the move in pixels. */
@Composable
fun VSplitter(onDrag: (Float) -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Box(
        Modifier.width(7.dp).fillMaxHeight()
            .pointerHoverIcon(PointerIcon(Cursor(Cursor.E_RESIZE_CURSOR)))
            .draggable(rememberDraggableState(onDrag), Orientation.Horizontal, interactionSource = interaction)
            .hoverable(interaction),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.width(if (hovered) 3.dp else 1.dp).fillMaxHeight()
                .background(if (hovered) MaterialTheme.colorScheme.primary.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outlineVariant),
        )
    }
}

@Composable
fun NumberBadge(n: Int) {
    Box(Modifier.size(22.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
        Text("$n", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
        trailing()
    }
}

@Composable
fun Card(modifier: Modifier = Modifier, padding: PaddingValues = PaddingValues(16.dp), content: @Composable () -> Unit) {
    Surface(
        modifier, shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(padding)) { content() }
    }
}
