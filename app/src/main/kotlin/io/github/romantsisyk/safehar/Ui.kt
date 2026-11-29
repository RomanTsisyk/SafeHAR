package io.github.romantsisyk.safehar

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.awt.Desktop
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.nio.file.Path
import javax.swing.JFileChooser

/** Screen state that the menu bar and shortcuts also change. */
class UiState {
    var selected by mutableStateOf<Row?>(null)
    var query by mutableStateOf("")
    var status by mutableStateOf("all")
    var showSettings by mutableStateOf(false)
    var showCert by mutableStateOf(false)
    var split by mutableFloatStateOf(0.56f)
    var tab by mutableStateOf(Tab.Summary)
    var menuOpen by mutableStateOf(false)
    var toast by mutableStateOf<String?>(null)
        private set
    var toastId by mutableIntStateOf(0)
        private set
    val filterFocus = FocusRequester()

    /** Rows on screen after the filter, for ↑/↓ (set by [AppScreen]). */
    var visibleRows: List<Row> = emptyList()

    /** ↑/↓/Page keys anywhere in the window, as in browser dev tools. */
    fun moveSelection(delta: Int): Boolean {
        val rows = visibleRows
        if (rows.isEmpty() || showSettings || showCert || menuOpen) return false
        val cur = rows.indexOf(selected)
        selected = rows[if (cur < 0) 0 else (cur + delta).coerceIn(0, rows.size - 1)]
        return true
    }

    fun notify(text: String) { toast = text; toastId++ }
    fun focusFilter() = runCatching { filterFocus.requestFocus() }
}

private val STATUS_FILTERS = listOf("all" to "filter.all", "2xx" to "2xx", "3xx" to "3xx", "4xx" to "4xx", "5xx" to "5xx", "failed" to "filter.failed")

@Composable
fun AppScreen(rec: Recorder, ui: UiState) {
    val filtered by remember {
        derivedStateOf {
            val words = ui.query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
            rec.rows.filter { r ->
                (ui.status == "all" || r.statusClass == ui.status) &&
                    words.all { w -> r.url.lowercase().contains(w) || r.method.lowercase() == w || r.status.toString() == w }
            }
        }
    }
    val counts by remember { derivedStateOf { rec.rows.groupingBy { it.statusClass }.eachCount() } }
    SideEffect { ui.visibleRows = filtered }
    LaunchedEffect(rec.lastSaved) { rec.lastSaved?.let { ui.notify(t("toast.saved", it.fileName)) } }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                TopBar(rec, ui)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Hints(rec)
                Box(Modifier.weight(1f)) {
                    if (rec.rows.isEmpty() && rec.state !is RecState.Recording && rec.state != RecState.Starting) {
                        Welcome(rec, ui)
                    } else {
                        Workspace(rec, ui, filtered, counts)
                    }
                }
                StatusBar(rec)
            }
            ToastHost(ui, Modifier.align(Alignment.BottomCenter).padding(bottom = 44.dp))
        }
    }
    if (ui.showSettings) SettingsDialog(rec.settings, enabled = rec.state == RecState.Idle, onDismiss = { ui.showSettings = false }) {
        rec.updateSettings(it); ui.showSettings = false; ui.notify(t("toast.settingsSaved"))
    }
    if (ui.showCert) CertDialog(rec) { ui.showCert = false }
}

// ---------- top bar ----------

@Composable
private fun TopBar(rec: Recorder, ui: UiState) {
    val st = rec.state
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().height(52.dp).background(cs.surface).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Logo(28.dp)
        Text("SafeHAR", style = MaterialTheme.typography.titleMedium, maxLines = 1)
        VerticalDivider(Modifier.height(20.dp).padding(horizontal = 4.dp), color = cs.outlineVariant)
        DevicePicker(rec, ui, enabled = st == RecState.Idle)
        when (st) {
            RecState.Idle -> WithTooltip(t("top.record.tip")) {
                AppButton(t("top.record"), { rec.start() }, icon = AppIcons.Record, kind = ButtonKind.Record)
            }
            RecState.Starting -> AppButton(t("top.starting"), {}, enabled = false, kind = ButtonKind.Tonal)
            is RecState.Recording -> WithTooltip(t("top.stop.tip")) {
                AppButton(t("top.stop"), { rec.stop() }, icon = AppIcons.Stop, iconTint = semantic.record, kind = ButtonKind.Tonal)
            }
            RecState.Stopping -> AppButton(t("top.saving"), {}, enabled = false, kind = ButtonKind.Tonal)
        }
        if (st is RecState.Recording) RecordingPill(st, rec.rows.size)
        Spacer(Modifier.weight(1f))
        rec.lastSaved?.let { saved ->
            WithTooltip(saved.toString()) { AppButton(t("top.showFile"), { reveal(saved) }, icon = AppIcons.Folder, kind = ButtonKind.Ghost) }
        }
        MaskToggle(rec)
        AppIconButton(AppIcons.Key, t("top.cert.tip"), { ui.showCert = true })
        AppIconButton(AppIcons.Settings, t("top.settings.tip"), { ui.showSettings = true })
    }
}

@Composable
fun Logo(size: Dp) {
    val icon = AppLogo.painter
    if (size < 40.dp) {
        // Below 40 dp the full icon's flow lines blur into the shield: draw the simpler mark.
        Box(
            Modifier.size(size).clip(RoundedCornerShape(size * 0.26f))
                .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFF5B7BFF), Color(0xFF2F49C9)))),
            contentAlignment = Alignment.Center,
        ) { Icon(AppIcons.LogoMark, null, Modifier.size(size * 0.7f), tint = Color.White) }
        return
    }
    if (icon == null) {
        Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.28f)).background(MaterialTheme.colorScheme.primary))
        return
    }
    // The icon file has the macOS margin around the tile (824 of 1024 px): crop it off.
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.24f))) {
        androidx.compose.foundation.Image(
            icon, null,
            Modifier.fillMaxSize().graphicsLayer { scaleX = 1024f / 824f; scaleY = 1024f / 824f },
        )
    }
}

/** The app icon (resources/app-icon.png), loaded once. Also the window icon. */
object AppLogo {
    val painter: androidx.compose.ui.graphics.painter.Painter? by lazy {
        Thread.currentThread().contextClassLoader.getResourceAsStream("app-icon.png")?.use {
            androidx.compose.ui.graphics.painter.BitmapPainter(
                org.jetbrains.skia.Image.makeFromEncoded(it.readBytes()).toComposeImageBitmap(),
            )
        }
    }
}

@Composable
private fun DevicePicker(rec: Recorder, ui: UiState, enabled: Boolean) {
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(open) { ui.menuOpen = open } // arrow keys belong to the menu while it is open
    val cs = MaterialTheme.colorScheme
    val current = rec.devices.firstOrNull { it.serial == rec.selectedSerial }
    val (label, dot) = when {
        rec.adbMissing -> t("device.adbMissing") to cs.error
        current != null -> current.title to semantic.success
        rec.devices.isEmpty() -> t("device.none") to cs.outline
        else -> t("device.choose") to semantic.warning
    }
    Box {
        WithTooltip(if (enabled) t("device.tip") else t("device.tip.locked")) {
            Surface(
                onClick = { rec.refreshDevices(); open = true }, enabled = enabled,
                shape = RoundedCornerShape(Tokens.radius), color = cs.surfaceContainerHigh,
                modifier = Modifier.height(Tokens.control),
            ) {
                Row(Modifier.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box {
                        Icon(AppIcons.Phone, null, Modifier.size(16.dp), tint = cs.onSurfaceVariant)
                        Box(Modifier.align(Alignment.BottomEnd).size(7.dp).clip(CircleShape).background(cs.surfaceContainerHigh).padding(1.dp).clip(CircleShape).background(dot))
                    }
                    Text(
                        label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = if (enabled) cs.onSurface else cs.onSurfaceVariant, modifier = Modifier.widthIn(max = 220.dp),
                    )
                    Icon(AppIcons.ChevronDown, null, Modifier.size(14.dp), tint = cs.onSurfaceVariant)
                }
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, shape = RoundedCornerShape(10.dp), containerColor = cs.surfaceContainerLow) {
            if (rec.devices.isEmpty()) {
                Text(
                    if (rec.adbMissing) t("device.menu.adbMissing") else t("device.menu.empty"),
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                    modifier = Modifier.widthIn(max = 280.dp).padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
            rec.devices.forEach { d ->
                DropdownMenuItem(
                    leadingIcon = { Icon(AppIcons.Phone, null, Modifier.size(18.dp)) },
                    text = {
                        Column {
                            Text(d.title, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                d.serial + if (d.ready) "" else " · ${stateText(d.state)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (d.ready) cs.onSurfaceVariant else semantic.warning,
                            )
                        }
                    },
                    trailingIcon = { if (d.serial == rec.selectedSerial) Icon(AppIcons.Check, null, Modifier.size(16.dp), tint = cs.primary) },
                    enabled = d.ready,
                    onClick = { rec.selectDevice(d.serial); open = false },
                )
            }
            HorizontalDivider(Modifier.padding(vertical = 4.dp), color = cs.outlineVariant)
            DropdownMenuItem(
                leadingIcon = { Icon(AppIcons.Terminal, null, Modifier.size(18.dp)) },
                text = { Text(t("device.menu.manual"), style = MaterialTheme.typography.bodyMedium) },
                trailingIcon = { if (rec.selectedSerial == null) Icon(AppIcons.Check, null, Modifier.size(16.dp), tint = cs.primary) },
                onClick = { rec.selectDevice(null); open = false },
            )
            DropdownMenuItem(
                leadingIcon = { Icon(AppIcons.Refresh, null, Modifier.size(18.dp)) },
                text = { Text(t("device.menu.refresh"), style = MaterialTheme.typography.bodyMedium) },
                onClick = { rec.refreshDevices() },
            )
        }
    }
}

private val Device.title get() = model.ifBlank { serial }

private fun stateText(s: String) = when (s) {
    "unauthorized" -> t("device.state.unauthorized")
    "offline" -> t("device.state.offline")
    else -> s
}

@Composable
private fun RecordingPill(st: RecState.Recording, count: Int) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(st) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
    val sec = ((now - st.startedAt) / 1000).coerceAtLeast(0)
    val pulse by rememberInfiniteTransition().animateFloat(1f, 0.45f, infiniteRepeatable(tween(900), RepeatMode.Reverse))
    Row(
        Modifier.height(Tokens.control).clip(RoundedCornerShape(Tokens.radius)).background(semantic.record.copy(alpha = 0.12f))
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(8.dp).alpha(pulse).clip(CircleShape).background(semantic.record))
        Text("REC", style = MaterialTheme.typography.labelMedium, color = semantic.record)
        Text(
            "%02d:%02d · %s".format(sec / 60, sec % 60, tn("count.requests", count)),
            style = MaterialTheme.typography.labelLarge.copy(fontFamily = Mono), color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun MaskToggle(rec: Recorder) {
    val on = rec.maskForToggle
    val enabled = rec.state == RecState.Idle
    val color = if (on) semantic.success else semantic.warning
    WithTooltip(
        when {
            !enabled -> t("mask.tip.locked")
            on -> t("mask.tip.on")
            else -> t("mask.tip.off")
        },
    ) {
        Surface(
            onClick = { rec.updateSettings(rec.settings.copy(mask = !on)) }, enabled = enabled,
            shape = RoundedCornerShape(Tokens.radius), color = color.copy(alpha = 0.10f),
            border = BorderStroke(1.dp, color.copy(alpha = 0.35f)),
            modifier = Modifier.height(Tokens.control),
        ) {
            Row(Modifier.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(if (on) AppIcons.Shield else AppIcons.ShieldOff, null, Modifier.size(16.dp), tint = color)
                Text(if (on) t("mask.on") else t("mask.off"), style = MaterialTheme.typography.labelLarge, color = color)
            }
        }
    }
}

@Composable
private fun Hints(rec: Recorder) {
    if (rec.hints.isEmpty()) return
    // "+ N more" opens the rest; the list closes again when it gets short.
    var all by remember { mutableStateOf(false) }
    if (rec.hints.size <= 3) all = false
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        (if (all) rec.hints else rec.hints.take(3)).forEach { h -> Banner(h) { rec.dismissHint(h) } }
        if (rec.hints.size > 3 && !all) Text(
            tn("hints.more", rec.hints.size - 3), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.clip(RoundedCornerShape(4.dp)).clickable { all = true }.padding(start = 12.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
        )
    }
}

// ---------- first screen ----------

@Composable
private fun Welcome(rec: Recorder, ui: UiState) {
    val cs = MaterialTheme.colorScheme
    val scroll = rememberScrollState()
    Box(Modifier.fillMaxSize().verticalScroll(scroll), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 720.dp).padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Logo(56.dp)
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(t("welcome.title"), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                Text(
                    t("welcome.subtitle"),
                    style = MaterialTheme.typography.bodyLarge, color = cs.onSurfaceVariant, textAlign = TextAlign.Center, minLines = 2,
                )
            }
            DeviceCard(rec)
            Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StepCard(1, t("welcome.step1.title"), t("welcome.step1.text"), Modifier.weight(1f))
                StepCard(2, t("welcome.step2.title"), t("welcome.step2.text"), Modifier.weight(1f)) {
                    AppButton(t("welcome.step2.action"), { ui.showCert = true }, icon = AppIcons.Key, kind = ButtonKind.Ghost)
                }
                StepCard(3, t("welcome.step3.title"), t("welcome.step3.text"), Modifier.weight(1f))
                StepCard(4, t("welcome.step4.title"), t("welcome.step4.text"), Modifier.weight(1f))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(AppIcons.Shield, null, Modifier.size(14.dp), tint = cs.onSurfaceVariant)
                Text(
                    t("welcome.privacy", rec.settings.recordings),
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun DeviceCard(rec: Recorder) {
    val cs = MaterialTheme.colorScheme
    val current = rec.devices.firstOrNull { it.serial == rec.selectedSerial }
    Card(Modifier.fillMaxWidth(), padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(
                Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(if (current != null) semantic.success.copy(alpha = 0.12f) else cs.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                Icon(if (current != null) AppIcons.Phone else AppIcons.Usb, null, Modifier.size(20.dp), tint = if (current != null) semantic.success else cs.onSurfaceVariant)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    when {
                        rec.adbMissing -> t("devcard.adbMissing.title")
                        current != null -> current.title
                        rec.devices.isEmpty() -> t("devcard.waiting.title")
                        else -> t("devcard.choose.title")
                    },
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    when {
                        rec.adbMissing -> t("devcard.adbMissing.text")
                        current != null -> t("devcard.ready", current.serial)
                        rec.devices.isEmpty() -> t("devcard.waiting.text")
                        else -> tn("devcard.count", rec.devices.size)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (rec.adbMissing) cs.error else cs.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun StepCard(n: Int, title: String, text: String, modifier: Modifier, action: (@Composable () -> Unit)? = null) {
    Card(modifier.fillMaxHeight(), padding = androidx.compose.foundation.layout.PaddingValues(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberBadge(n)
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            action?.invoke()
        }
    }
}

// ---------- list + details ----------

@Composable
private fun Workspace(rec: Recorder, ui: UiState, rows: List<Row>, counts: Map<String, Int>) {
    Column(Modifier.fillMaxSize()) {
        FilterBar(rec, ui, rows.size, counts)
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val width = with(LocalDensity.current) { maxWidth.toPx() }
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(ui.split).fillMaxHeight().background(MaterialTheme.colorScheme.surface)) {
                    RequestTable(rec, ui, rows)
                }
                VSplitter { dx -> ui.split = (ui.split + dx / width).coerceIn(0.3f, 0.78f) }
                Box(Modifier.weight(1f - ui.split).fillMaxHeight().background(MaterialTheme.colorScheme.surface)) {
                    // A row of an earlier recording points into another file: a new recording starts with no selection.
                    val sel = ui.selected?.takeIf { it in rec.rows }
                    val file = rec.entriesFile
                    if (sel != null && file != null) DetailPane(file, sel, ui)
                    else EmptyHint(AppIcons.Inbox, t("list.select.title"), t("list.select.text"))
                }
            }
        }
    }
}

@Composable
private fun FilterBar(rec: Recorder, ui: UiState, shown: Int, counts: Map<String, Int>) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SearchField(ui.query, { ui.query = it }, t("filter.placeholder"), ui.filterFocus, Modifier.width(320.dp))
        val colors = mapOf("2xx" to semantic.success, "3xx" to semantic.redirect, "4xx" to semantic.warning, "5xx" to MaterialTheme.colorScheme.error, "failed" to MaterialTheme.colorScheme.error)
        Segmented(
            STATUS_FILTERS.map { (k, l) -> Segment(k, if (l.contains('.')) t(l) else l, if (k == "all") null else counts[k] ?: 0, colors[k]) },
            ui.status,
        ) { ui.status = it }
        Spacer(Modifier.weight(1f))
        val total = rec.rows.size
        Text(
            if (shown == total) tn("count.requests", total) else t("count.shownOf", shown, total),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
        )
        AppIconButton(
            AppIcons.Trash, if (rec.state is RecState.Recording) t("clear.tip.locked") else t("clear.tip"),
            { rec.clearList(); ui.selected = null }, enabled = rec.state !is RecState.Recording && total > 0,
        )
    }
}

private class Col(val title: String, val width: Dp?, val end: Boolean = false)

private val COLS = listOf(
    Col("#", 44.dp), Col("col.status", 64.dp), Col("col.method", 76.dp), Col("col.host", 170.dp), Col("col.path", null),
    Col("col.type", 58.dp), Col("col.size", 68.dp, end = true), Col("col.time", 64.dp, end = true),
)

@Composable
private fun RowScope.Cell(i: Int, content: @Composable () -> Unit) {
    val c = COLS[i]
    Box(
        (if (c.width == null) Modifier.weight(1f) else Modifier.width(c.width)).padding(end = 10.dp),
        contentAlignment = if (c.end) Alignment.CenterEnd else Alignment.CenterStart,
    ) { content() }
}

@Composable
private fun RequestTable(rec: Recorder, ui: UiState, rows: List<Row>) {
    val list = rememberLazyListState()
    val follow = rec.state is RecState.Recording
    LaunchedEffect(rows.size, follow) {
        if (follow && rows.isNotEmpty() && list.layoutInfo.visibleItemsInfo.lastOrNull()?.index?.let { it >= rows.size - 4 } != false) {
            list.scrollToItem(rows.size - 1)
        }
    }
    // Keep the selected row in view when the keyboard moves it.
    LaunchedEffect(ui.selected?.id) {
        val i = rows.indexOfFirst { it.id == ui.selected?.id }
        if (i < 0) return@LaunchedEffect
        val visible = list.layoutInfo.visibleItemsInfo
        val first = visible.firstOrNull()?.index ?: 0
        val last = visible.lastOrNull()?.index ?: 0
        if (i <= first) list.scrollToItem(i)
        else if (i >= last) list.scrollToItem((i - (last - first) + 1).coerceAtLeast(0))
    }
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().height(30.dp).background(cs.surfaceContainerLow).padding(start = 12.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            COLS.forEachIndexed { i, c ->
                Cell(i) { Text(if (c.title.startsWith("col.")) t(c.title) else c.title, style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant, maxLines = 1) }
            }
        }
        HorizontalDivider(color = cs.outlineVariant)
        Box(Modifier.fillMaxSize()) {
            if (rows.isEmpty()) {
                if (rec.rows.isEmpty()) EmptyHint(AppIcons.Pulse, t("list.waiting.title"), t("list.waiting.text"))
                else EmptyHint(AppIcons.Search, t("list.nomatch.title"), null) {
                    AppButton(t("list.nomatch.action"), { ui.query = ""; ui.status = "all" }, kind = ButtonKind.Ghost)
                }
            }
            LazyColumn(state = list, modifier = Modifier.fillMaxSize()) {
                itemsIndexed(rows, key = { _, r -> r.id }) { i, r ->
                    TableRow(r, selected = ui.selected == r, odd = i % 2 == 1) { ui.selected = r }
                }
            }
            VerticalScrollbar(rememberScrollbarAdapter(list), Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = 2.dp))
        }
    }
}

@Composable
private fun TableRow(r: Row, selected: Boolean, odd: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val bg = when {
        selected -> cs.primaryContainer
        hovered -> cs.surfaceContainerHigh
        odd -> cs.surfaceContainerLow
        else -> Color.Transparent
    }
    val text = if (selected) cs.onPrimaryContainer else cs.onSurface
    val muted = if (selected) cs.onPrimaryContainer.copy(alpha = 0.75f) else cs.onSurfaceVariant
    val mono = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono)
    Row(
        Modifier.fillMaxWidth().height(Tokens.row).background(bg).hoverable(interaction).clickable(interaction, null, onClick = onClick)
            .padding(start = 12.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cell(0) { Text(r.id.toString(), style = mono, color = muted, maxLines = 1) }
        // "ERR" fits the narrow column in every language; the detail header shows the full word.
        Cell(1) { Pill(if (r.failed) "ERR" else r.status.toString(), statusColor(r), mono = true) }
        Cell(2) { Text(r.method, style = MaterialTheme.typography.labelMedium.copy(fontFamily = Mono), color = methodColor(r.method), maxLines = 1) }
        Cell(3) { Text(r.host, style = MaterialTheme.typography.bodySmall, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        Cell(4) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(r.path, style = mono, color = if (r.failed) cs.error else text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (r.masked > 0) Icon(AppIcons.Shield, "masked", Modifier.size(12.dp), tint = semantic.success.copy(alpha = 0.8f))
            }
        }
        Cell(5) { Text(Format.type(r.mime, r.ws), style = MaterialTheme.typography.bodySmall, color = muted, maxLines = 1) }
        Cell(6) { Text(Format.size(r.size), style = mono, color = muted, maxLines = 1) }
        Cell(7) { Text(Format.ms(r.time), style = mono, color = if (r.time >= 1000) semantic.warning else muted, maxLines = 1) }
    }
}

@Composable
fun EmptyHint(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, text: String?, action: (@Composable () -> Unit)? = null) {
    val cs = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(cs.surfaceContainerHigh), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(20.dp), tint = cs.onSurfaceVariant)
            }
            Text(title, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
            if (text != null) Text(text, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 320.dp))
            action?.invoke()
        }
    }
}

@Composable
fun Placeholder(text: String) = EmptyHint(AppIcons.Info, text, null)

// ---------- status bar, toast ----------

@Composable
private fun StatusBar(rec: Recorder) {
    val cs = MaterialTheme.colorScheme
    val bytes by remember { derivedStateOf { rec.rows.sumOf { it.size.coerceAtLeast(0) } } }
    Column {
        HorizontalDivider(color = cs.outlineVariant)
        Row(
            Modifier.fillMaxWidth().height(26.dp).background(cs.surfaceContainerLow).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            val (dot, text) = when (val st = rec.state) {
                RecState.Idle -> cs.outline to t("sb.ready")
                RecState.Starting -> semantic.warning to t("sb.starting")
                is RecState.Recording -> semantic.record to (st.device?.let { t("sb.recordingDevice", it.title) } ?: t("sb.recordingPort", st.port))
                RecState.Stopping -> semantic.warning to t("sb.saving")
            }
            StatusItem { Box(Modifier.size(7.dp).clip(CircleShape).background(dot)); Text(text) }
            StatusItem { Text(tn("count.requests", rec.rows.size) + if (bytes > 0) " · ${Format.size(bytes)}" else "") }
            Spacer(Modifier.weight(1f))
            rec.lastSaved?.let { saved ->
                Row(
                    Modifier.clip(RoundedCornerShape(4.dp)).clickable { reveal(saved) }.padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(AppIcons.File, null, Modifier.size(12.dp), tint = cs.onSurfaceVariant)
                    Text(saved.fileName.toString(), style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 360.dp))
                }
            }
            StatusItem {
                val masked = rec.maskOnScreen
                Icon(if (masked) AppIcons.Shield else AppIcons.ShieldOff, null, Modifier.size(12.dp), tint = if (masked) semantic.success else semantic.warning)
                Text(if (masked) t("mask.on") else t("mask.off"))
            }
            StatusItem { Text("v${Har.VERSION}" + rec.engineInfo.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()) }
        }
    }
}

@Composable
private fun StatusItem(content: @Composable RowScope.() -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalTextStyle provides MaterialTheme.typography.labelSmall,
            androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant,
        ) { content() }
    }
}

@Composable
private fun ToastHost(ui: UiState, modifier: Modifier) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(ui.toastId) {
        if (ui.toast == null) return@LaunchedEffect
        visible = true; delay(1800); visible = false
    }
    AnimatedVisibility(visible, modifier, enter = fadeIn() + slideInVertically { it / 2 }, exit = fadeOut() + slideOutVertically { it / 2 }) {
        ui.toast?.let { Toast(it) }
    }
}

// ---------- dialogs ----------

@Composable
private fun SettingsDialog(s: Settings, enabled: Boolean, onDismiss: () -> Unit, onSave: (Settings) -> Unit) {
    var port by remember { mutableStateOf(s.port.toString()) }
    var dir by remember { mutableStateOf(s.recordingsDir) }
    var cert by remember { mutableStateOf(s.clientCert) }
    var ca by remember { mutableStateOf(s.upstreamCa) }
    var pass by remember { mutableStateOf(s.passthrough) }
    var body by remember { mutableStateOf(s.maxBodyMb.toString()) }
    var adb by remember { mutableStateOf(s.adbPath) }
    var mitm by remember { mutableStateOf(s.mitmdumpPath) }
    var theme by remember { mutableStateOf(s.theme) }
    var language by remember { mutableStateOf(s.language) }
    var textScale by remember { mutableStateOf(s.textScale) }
    val portOk = port.toIntOrNull()?.let { it in 1024..65535 } == true
    val synced = remember(dir) { runCatching { Paths.looksSynced(java.nio.file.Path.of(dir)) }.getOrDefault(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(16.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        // A thin edge: in the dark theme the dialog is close to the dimmed background.
        modifier = Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)),
        icon = { Icon(AppIcons.Settings, null) },
        title = { Text(t("settings.title"), style = MaterialTheme.typography.titleLarge) },
        text = {
            val dialogScroll = rememberScrollState()
            Box(Modifier.width(572.dp).heightIn(max = 600.dp)) {
            Column(Modifier.padding(end = 12.dp).verticalScroll(dialogScroll), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!enabled) Banner(Hint("settings") { t("settings.locked") }, onClose = null)
                Group(t("settings.appearance"))
                Segmented(listOf(Segment("system", t("settings.theme.system")), Segment("light", t("settings.theme.light")), Segment("dark", t("settings.theme.dark"))), theme) { theme = it }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LanguagePicker(language) { language = it }
                    Segmented(
                        listOf(Segment("0.9", "A−"), Segment("1.0", "A"), Segment("1.15", "A+")), when { textScale < 0.95f -> "0.9"; textScale > 1.05f -> "1.15"; else -> "1.0" },
                    ) { textScale = it.toFloat() }
                }
                Group(t("settings.recording"))
                Field(t("settings.dir"), dir, enabled, if (synced) t("settings.dir.synced") else t("settings.dir.help"), isError = synced, browse = { pickPath(t("settings.dir"), true, dir) }) { dir = it }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Field(t("settings.port"), port, enabled, if (portOk) t("settings.port.help") else t("settings.port.error"), isError = !portOk, modifier = Modifier.weight(1f)) { port = it.filter(Char::isDigit).take(5) }
                    Field(t("settings.body"), body, enabled, t("settings.body.help"), modifier = Modifier.weight(1f)) { body = it.filter(Char::isDigit).take(2) }
                }
                Field(t("settings.pass"), pass, enabled, t("settings.pass.help")) { pass = it }
                Group(t("settings.tls"))
                Field(t("settings.cert"), cert, enabled, t("settings.cert.help"), browse = { pickPath(t("settings.cert"), false, cert) }) { cert = it }
                Field(t("settings.ca"), ca, enabled, t("settings.ca.help"), browse = { pickPath(t("settings.ca"), false, ca) }) { ca = it }
                Group(t("settings.tools"))
                Field("adb", adb, enabled, t("settings.adb.help"), browse = { pickPath("adb", false, adb) }) { adb = it }
                Field("mitmdump", mitm, enabled, t("settings.mitm.help"), browse = { pickPath("mitmdump", false, mitm) }) { mitm = it }
            }
            VerticalScrollbar(rememberScrollbarAdapter(dialogScroll), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
            }
        },
        confirmButton = {
            AppButton(t("common.save"), {
                onSave(
                    s.copy(
                        port = port.toIntOrNull()?.takeIf { it in 1024..65535 } ?: s.port,
                        recordingsDir = dir.ifBlank { Paths.defaultRecordings.toString() },
                        clientCert = cert.trim(), upstreamCa = ca.trim(), passthrough = pass.trim(),
                        maxBodyMb = body.toIntOrNull()?.coerceIn(0, 64) ?: s.maxBodyMb,
                        adbPath = adb.trim(), mitmdumpPath = mitm.trim(), theme = theme, language = language, textScale = textScale,
                    ),
                )
            }, kind = ButtonKind.Primary, enabled = enabled && portOk)
        },
        dismissButton = { AppButton(t("common.cancel"), onDismiss, kind = ButtonKind.Ghost) },
    )
}

@Composable
private fun Group(title: String) {
    Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 6.dp))
}

@Composable
private fun Field(
    label: String,
    value: String,
    enabled: Boolean,
    help: String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    isError: Boolean = false,
    browse: (() -> String?)? = null,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value, onValueChange = onChange, singleLine = true, enabled = enabled, isError = isError,
        label = { Text(label) },
        supportingText = { Text(help) },
        textStyle = MaterialTheme.typography.bodyMedium,
        shape = RoundedCornerShape(Tokens.radius),
        trailingIcon = browse?.let { pick -> { AppIconButton(AppIcons.Folder, t("common.choose"), { pick()?.let(onChange) }, enabled = enabled) } },
        modifier = modifier,
    )
}

/** Native file or folder chooser. Returns null when cancelled. */
private fun pickPath(title: String, directory: Boolean, current: String): String? {
    val mac = System.getProperty("os.name").lowercase().contains("mac")
    val start = current.takeIf { it.isNotBlank() }?.let { File(it) }?.let { if (it.isDirectory) it else it.parentFile }
    if (directory && !mac) {
        val ch = JFileChooser(start).apply { fileSelectionMode = JFileChooser.DIRECTORIES_ONLY; dialogTitle = title }
        return if (ch.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) ch.selectedFile.path else null
    }
    if (directory) System.setProperty("apple.awt.fileDialogForDirectories", "true")
    return try {
        val d = FileDialog(null as Frame?, title, FileDialog.LOAD)
        if (start != null) d.directory = start.path
        d.isVisible = true
        d.file?.let { File(d.directory, it).path }
    } finally {
        if (directory) System.setProperty("apple.awt.fileDialogForDirectories", "false")
    }
}

@Composable
private fun CertDialog(rec: Recorder, onDismiss: () -> Unit) {
    var msg by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val cs = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(16.dp),
        containerColor = cs.surface,
        modifier = Modifier.border(1.dp, cs.outlineVariant, RoundedCornerShape(16.dp)),
        icon = { Icon(AppIcons.Key, null) },
        title = { Text(t("cert.title"), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.width(540.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    t("cert.intro"),
                    style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
                )
                CertStep(1, t("cert.step1"), done = msg == "OK")
                CertStep(2, t("cert.step2"))
                CertStep(3, t("cert.step3"))
                CertStep(4, t("cert.step4"))
                msg?.let {
                    if (it == "OK") Banner(Hint("cert-ok", warning = false) { t("cert.copied") }) { msg = null }
                    else Banner(Hint("cert-err") { it }) { msg = null }
                }
                Text(
                    t("cert.remove"),
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            AppButton(
                if (busy) t("cert.copying") else t("cert.copy"),
                { busy = true; rec.pushCertificate { msg = it; busy = false } },
                icon = AppIcons.Phone, kind = ButtonKind.Primary, enabled = !busy && rec.selectedSerial != null,
            )
        },
        dismissButton = { AppButton(t("common.close"), onDismiss, kind = ButtonKind.Ghost) },
    )
}

@Composable
private fun CertStep(n: Int, text: String, done: Boolean = false) {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (done) Box(Modifier.size(22.dp).clip(CircleShape).background(semantic.success), contentAlignment = Alignment.Center) {
            Icon(AppIcons.Check, null, Modifier.size(14.dp), tint = Color.White)
        } else NumberBadge(n)
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 2.dp))
    }
}

fun reveal(p: Path) {
    runCatching {
        val d = Desktop.getDesktop()
        if (d.isSupported(Desktop.Action.BROWSE_FILE_DIR)) d.browseFileDirectory(p.toFile()) else d.open(p.parent.toFile())
    }
}

object Keys {
    val mac = System.getProperty("os.name").lowercase().contains("mac")
    val mod = if (mac) "⌘" else "Ctrl+"
}

@Composable
private fun LanguagePicker(value: String, onChange: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val cs = MaterialTheme.colorScheme
    val label = if (value == "system") t("language.system") + " · " + I18n.languages[I18n.resolve("system")] else I18n.languages[value] ?: value
    Box {
        AppButton(label, { open = true }, icon = AppIcons.Globe, trailing = AppIcons.ChevronDown, kind = ButtonKind.Outline)
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, shape = RoundedCornerShape(10.dp), containerColor = cs.surfaceContainerLow) {
            (listOf("system" to t("language.system")) + I18n.languages.toList()).forEach { (code, name) ->
                DropdownMenuItem(
                    text = { Text(name, style = MaterialTheme.typography.bodyMedium) },
                    trailingIcon = { if (code == value) Icon(AppIcons.Check, null, Modifier.size(16.dp), tint = cs.primary) },
                    onClick = { onChange(code); open = false },
                )
            }
        }
    }
}
