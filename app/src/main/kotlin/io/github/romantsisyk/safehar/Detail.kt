package io.github.romantsisyk.safehar

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.nio.file.Path
import java.util.Base64

@Composable
fun DetailPane(entries: Path, row: Row, ui: UiState) {
    // The last loaded request stays on screen while the next one loads: no blank flash when you press ↓.
    var loaded by remember(entries) { mutableStateOf<Pair<Row, JsonObject>?>(null) }
    var failed by remember(row.id, entries) { mutableStateOf(false) }
    LaunchedEffect(row.id, entries) {
        val e = withContext(Dispatchers.IO) { Har.readEntry(entries, row) }
        if (e != null) loaded = row to e
        failed = e == null
    }
    val l = loaded
    when {
        failed -> EmptyHint(AppIcons.Warning, t("detail.readFailed.title"), t("detail.readFailed.text"))
        l == null -> Box(Modifier.fillMaxSize())
        else -> EntryView(l.second, l.first, ui)
    }
}

enum class Tab(private val key: String) {
    Summary("tab.summary"), Request("tab.request"), Response("tab.response"), Messages("tab.messages"), Timing("tab.timing");

    val title: String get() = t(key)
}

@Composable
private fun EntryView(e: JsonObject, row: Row, ui: UiState) {
    val notify = ui::notify
    val tabs = Tab.entries.filter { it != Tab.Messages || row.ws > 0 }
    // The tab stays when you move to the next request, as in browser dev tools.
    val current = if (ui.tab in tabs) ui.tab else Tab.Summary
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(row.method, style = MaterialTheme.typography.titleSmall.copy(fontFamily = Mono), color = methodColor(row.method))
                Pill(
                    if (row.failed) t("status.failed") else "${row.status} ${Format.str(Format.obj(e, "response"), "statusText")}".trim(),
                    statusColor(row), mono = false,
                )
                Text("${Format.size(row.size)} · ${Format.ms(row.time)}", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                Spacer(Modifier.weight(1f))
                AppIconButton(AppIcons.Link, t("detail.copyUrl"), { copyText(row.url); notify(t("toast.urlCopied")) })
                AppIconButton(AppIcons.Terminal, t("detail.copyCurl"), { copyText(Format.curl(e)); notify(t("toast.curlCopied")) })
                AppIconButton(AppIcons.Copy, t("detail.copyBody"), {
                    copyText(Format.str(Format.obj(Format.obj(e, "response"), "content"), "text")); notify(t("toast.bodyCopied"))
                })
            }
            SelectionContainer {
                Text(row.url, style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono), color = cs.onSurface, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
        TabStrip(tabs, current) { ui.tab = it }
        val scroll = rememberScrollState()
        LaunchedEffect(row.id, current) { scroll.scrollTo(0) }
        Box(Modifier.fillMaxSize()) {
            SelectionContainer {
                Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    when (current) {
                        Tab.Summary -> SummaryTab(e, row)
                        Tab.Request -> RequestTab(e)
                        Tab.Response -> ResponseTab(e)
                        Tab.Messages -> MessagesTab(e)
                        Tab.Timing -> TimingTab(e)
                    }
                }
            }
            VerticalScrollbar(rememberScrollbarAdapter(scroll), Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = 2.dp))
        }
    }
}

@Composable
private fun TabStrip(tabs: List<Tab>, selected: Tab, onSelect: (Tab) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            tabs.forEach { t ->
                val on = t == selected
                Column(
                    Modifier.clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp)).clickable { onSelect(t) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        t.title, style = MaterialTheme.typography.labelLarge, color = if (on) cs.onSurface else cs.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                    Box(Modifier.height(2.dp).width(if (on) 28.dp else 0.dp).clip(RoundedCornerShape(1.dp)).background(cs.primary))
                }
            }
        }
        HorizontalDivider(color = cs.outlineVariant)
    }
}

@Composable
private fun SummaryTab(e: JsonObject, row: Row) {
    val res = Format.obj(e, "response")
    if (row.masked > 0) Banner(Hint("masked", warning = false) { tn("detail.masked", row.masked) }, onClose = null)
    Section(t("section.general")) {
        KeyValues(
            listOf(
                t("kv.url") to row.url,
                t("kv.method") to row.method,
                t("kv.status") to if (row.failed) t("detail.failed") else "${row.status} ${Format.str(res, "statusText")}",
                t("kv.error") to (Format.str(res, "_error").ifEmpty { Format.str(e, "comment") }),
                t("kv.serverIp") to Format.str(e, "serverIPAddress"),
                t("kv.httpVersion") to Format.str(Format.obj(e, "request"), "httpVersion"),
                t("kv.type") to row.mime,
                t("kv.size") to Format.size(row.size),
                t("kv.time") to Format.ms(row.time),
                t("kv.started") to Format.str(e, "startedDateTime"),
            ).filter { it.second.isNotBlank() },
        )
    }
}

@Composable
private fun RequestTab(e: JsonObject) {
    val req = Format.obj(e, "request")
    val headers = Format.headers(req, "headers")
    Section(t("section.headers"), headers.size) { KeyValues(headers) }
    val q = Format.headers(req, "queryString")
    if (q.isNotEmpty()) Section(t("section.query"), q.size) { KeyValues(q) }
    val pd = Format.obj(req, "postData")
    if (pd != null) {
        Section(t("section.body"), label = Format.str(pd, "mimeType")) {
            val comment = Format.str(pd, "comment")
            if (comment.isNotEmpty()) Muted(comment)
            if (Format.str(pd, "_encoding") == "base64") Muted(tn("body.binary", Format.str(pd, "text").length))
            else BodyText(Format.str(pd, "text"))
        }
    }
}

@Composable
private fun ResponseTab(e: JsonObject) {
    val res = Format.obj(e, "response")
    val headers = Format.headers(res, "headers")
    Section(t("section.headers"), headers.size) { KeyValues(headers) }
    val content = Format.obj(res, "content")
    val mime = Format.str(content, "mimeType")
    val text = Format.str(content, "text")
    Section(t("section.body"), label = mime) {
        val comment = Format.str(content, "comment")
        if (comment.isNotEmpty()) Muted(comment)
        when {
            text.isEmpty() -> if (comment.isEmpty()) Muted(t("body.none"))
            Format.str(content, "encoding") == "base64" && mime.startsWith("image/") && !mime.contains("svg") -> ImageBody(text)
            Format.str(content, "encoding") == "base64" -> {
                val decoded = remember(text) { runCatching { String(Base64.getDecoder().decode(text), Charsets.UTF_8) }.getOrNull() }
                if (decoded != null && decoded.none { it == '\u0000' }) BodyText(decoded) else Muted(tn("body.binary", text.length))
            }
            else -> BodyText(text)
        }
    }
}

@Composable
private fun MessagesTab(e: JsonObject) {
    val msgs = Format.arr(e, "_webSocketMessages") ?: return
    val truncated = Format.str(e, "_webSocketMessagesTruncated")
    val cs = MaterialTheme.colorScheme
    if (truncated.isNotEmpty()) Muted(t("ws.truncated", msgs.size, truncated))
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        msgs.take(2000).forEach { el ->
            val m = runCatching { el.jsonObject }.getOrNull() ?: return@forEach
            val send = Format.str(m, "type") == "send"
            val time = m["time"]?.jsonPrimitive?.content?.toDoubleOrNull()?.let {
                java.time.Instant.ofEpochMilli((it * 1000).toLong()).toString().substringAfter('T').removeSuffix("Z")
            } ?: ""
            val accent = if (send) semantic.get else semantic.post
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(Tokens.radius)).background(cs.surfaceContainerLow)
                    .border(1.dp, cs.outlineVariant, RoundedCornerShape(Tokens.radius)),
            ) {
                Box(Modifier.width(3.dp).heightIn(min = 40.dp).fillMaxHeight().background(accent))
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(if (send) AppIcons.ArrowUp else AppIcons.ArrowDown, null, Modifier.size(12.dp), tint = accent)
                        Text(if (send) t("ws.sent") else t("ws.received"), style = MaterialTheme.typography.labelMedium, color = accent)
                        Text(time, style = MaterialTheme.typography.labelSmall.copy(fontFamily = Mono), color = cs.onSurfaceVariant)
                    }
                    if (Format.str(m, "opcode") == "2") Muted(t("ws.binary"))
                    else CodeText(Format.str(m, "data"), limit = 20_000)
                }
            }
        }
    }
    if (msgs.size > 2000) Muted(tn("ws.more", msgs.size - 2000))
}

@Composable
private fun TimingTab(e: JsonObject) {
    val t = Format.obj(e, "timings")
    val names = listOf("blocked", "connect", "ssl", "send", "wait", "receive").map { it to t("timing.$it") }
    val phases = names.map { (k, l) -> l to (Format.str(t, k).toDoubleOrNull() ?: -1.0) }.filter { it.second >= 0 }
    val total = (Format.str(e, "time").toDoubleOrNull() ?: 0.0).coerceAtLeast(phases.sumOf { it.second }).coerceAtLeast(0.001)
    val cs = MaterialTheme.colorScheme
    Section(t("section.timing")) {
        var start = 0.0
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            phases.forEachIndexed { i, (label, v) ->
                val color = semantic.timing[i % semantic.timing.size]
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(label, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.width(104.dp))
                    val track = cs.surfaceContainerHigh
                    val from = (start / total).toFloat()
                    val part = (v / total).toFloat()
                    Canvas(Modifier.weight(1f).height(14.dp)) {
                        val r = CornerRadius(3.dp.toPx())
                        drawRoundRect(track, cornerRadius = r)
                        val w = (size.width * part).coerceAtLeast(2.dp.toPx())
                        val x = (size.width * from).coerceAtMost(size.width - w)
                        drawRoundRect(color, topLeft = Offset(x, 0f), size = Size(w, size.height), cornerRadius = r)
                    }
                    Text(
                        Format.ms(v), style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono),
                        modifier = Modifier.width(76.dp).padding(start = 10.dp),
                    )
                }
                start += v
            }
            HorizontalDivider(color = cs.outlineVariant, modifier = Modifier.padding(vertical = 2.dp))
            Row {
                Text(t("timing.total"), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text(Format.ms(Format.str(e, "time").toDoubleOrNull() ?: 0.0), style = MaterialTheme.typography.titleSmall.copy(fontFamily = Mono))
            }
        }
    }
}

@Composable
private fun Section(title: String, count: Int? = null, label: String = "", content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle(title) {
            if (count != null) Text("$count", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (label.isNotBlank()) Text(label, style = MaterialTheme.typography.labelMedium.copy(fontFamily = Mono), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        content()
    }
}

@Composable
private fun KeyValues(items: List<Pair<String, String>>) {
    if (items.isEmpty()) { Muted(t("kv.none")); return }
    val cs = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(Tokens.radius), color = Color.Transparent, border = BorderStroke(1.dp, cs.outlineVariant)) {
        Column {
            items.forEachIndexed { i, (k, v) ->
                if (i > 0) HorizontalDivider(color = cs.outlineVariant)
                Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)) {
                    Text(k, style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono), color = cs.onSurfaceVariant, modifier = Modifier.width(170.dp).padding(end = 10.dp))
                    Text(highlight(v), style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono), color = cs.onSurface, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun BodyText(text: String, limit: Int = 200_000) = CodeText(text, limit)

/** Code block: pretty JSON with colours, masked values marked. */
@Composable
private fun CodeText(text: String, limit: Int) {
    val (shown, cut) = remember(text) { Format.body(text, limit) }
    val cs = MaterialTheme.colorScheme
    val colors = semantic
    val styled = remember(shown, colors) { syntax(shown, colors) }
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Tokens.radius)).background(cs.surfaceContainerLow)
            .border(1.dp, cs.outlineVariant, RoundedCornerShape(Tokens.radius)).padding(12.dp),
    ) {
        Text(styled, style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono, lineHeight = MaterialTheme.typography.bodySmall.fontSize * 1.5f), color = cs.onSurface)
    }
    if (cut) Muted(t("body.cut", limit / 1000))
}

@Composable
private fun ImageBody(b64: String) {
    val img: ImageBitmap? = remember(b64) {
        runCatching { org.jetbrains.skia.Image.makeFromEncoded(Base64.getDecoder().decode(b64)).toComposeImageBitmap() }.getOrNull()
    }
    if (img == null) Muted(t("body.imageFailed"))
    else Box(
        Modifier.clip(RoundedCornerShape(Tokens.radius)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(8.dp),
    ) { Image(img, null, Modifier.heightIn(max = 360.dp)) }
}

@Composable
private fun Muted(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private val MASK_RE = Regex("\\[REDACTED]|REDACTED")

/** Marks hidden values so people see at once what was masked. */
@Composable
private fun highlight(s: String): AnnotatedString {
    val colors = semantic
    return remember(s, colors) { buildAnnotatedString { append(s); markMasked(s, colors) } }
}

private fun AnnotatedString.Builder.markMasked(s: String, c: Semantic) {
    val style = SpanStyle(color = c.masked, background = c.maskedBg, fontWeight = FontWeight.SemiBold)
    MASK_RE.findAll(s).forEach { addStyle(style, it.range.first, it.range.last + 1) }
}

/** JSON colours by a small scanner (keys, strings, numbers, true/false/null). Other text gets only the mask marks. */
internal fun syntax(s: String, c: Semantic): AnnotatedString = buildAnnotatedString {
    append(s)
    val t = s.trimStart()
    if (t.startsWith("{") || t.startsWith("[")) {
        var i = 0
        val n = s.length
        while (i < n) {
            val ch = s[i]
            when {
                ch == '"' -> {
                    var j = i + 1
                    while (j < n && s[j] != '"') { if (s[j] == '\\') j++; j++ }
                    val end = (j + 1).coerceAtMost(n)
                    var k = end
                    while (k < n && (s[k] == ' ' || s[k] == '\t')) k++
                    val isKey = k < n && s[k] == ':'
                    addStyle(SpanStyle(color = if (isKey) c.jsonKey else c.jsonString), i, end)
                    i = end
                }
                ch == '-' || ch.isDigit() -> {
                    var j = i + 1
                    while (j < n && (s[j].isDigit() || s[j] in ".eE+-")) j++
                    addStyle(SpanStyle(color = c.jsonNumber), i, j)
                    i = j
                }
                s.startsWith("true", i) || s.startsWith("null", i) -> { addStyle(SpanStyle(color = c.jsonLiteral), i, i + 4); i += 4 }
                s.startsWith("false", i) -> { addStyle(SpanStyle(color = c.jsonLiteral), i, i + 5); i += 5 }
                else -> i++
            }
        }
    }
    markMasked(s, c)
}

private fun copyText(s: String) {
    runCatching { java.awt.Toolkit.getDefaultToolkit().systemClipboard.setContents(java.awt.datatransfer.StringSelection(s), null) }
}
