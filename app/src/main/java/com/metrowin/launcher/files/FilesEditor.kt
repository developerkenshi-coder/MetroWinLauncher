package com.metrowin.launcher.files

import androidx.compose.foundation.layout.width
import com.metrowin.launcher.ui.tablet.tabletWide
import com.metrowin.launcher.ui.components.Mark
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.metrowin.launcher.ui.components.MetroTextField
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.ui.components.AppBar
import com.metrowin.launcher.ui.components.AppBarItem
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.mini.MiniFrame
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.components.DialogFrame
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.fieldTextStyle
import java.io.File
import java.nio.charset.Charset

/**
 * A text file opened to be read and changed. Over a megabyte, or when it cannot be read, it is not opened (a text field would not hold
 * it, and an empty field saved would erase it). It is written back with its own code and line ends, beside and moved over, and leaving with
 * changes not saved asks first. The menu has the wrap, the line numbers, the size of the letters, the code and the line ends.
 */
@Composable
fun TextEditor(file: File, onClose: () -> Unit) {
    val context = LocalContext.current
    val colors = LocalMetroColors.current
    val prefs = remember { FilesPrefs(context) }
    val tooBig = file.length() > 1_000_000L
    val loaded = remember(file) { if (tooBig) null else runCatching { TextFiles.read(file) }.getOrNull() }
    val readable = loaded != null
    var field by remember(file) { mutableStateOf(TextFieldValue(loaded?.text.orEmpty())) }
    val text = field.text
    var saved by remember(file) { mutableStateOf(field.text) }
    val past = remember(file) { ArrayDeque<String>() }
    val future = remember(file) { ArrayDeque<String>() }
    var lastStep by remember { mutableStateOf(0L) }
    var finding by remember { mutableStateOf(false) }
    var find by remember { mutableStateOf("") }
    var replace by remember { mutableStateOf("") }
    var going by remember { mutableStateOf(false) }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val vertical = rememberScrollState()
    val scope = rememberCoroutineScope()
    var charset by remember(file) { mutableStateOf<Charset>(loaded?.charset ?: Charsets.UTF_8) }
    var crlf by remember(file) { mutableStateOf(loaded?.crlf ?: false) }
    val bom = loaded?.bom ?: false
    var savedCrlf by remember(file) { mutableStateOf(loaded?.crlf ?: false) }
    // The file as it was read or last written, to tell when something else has changed it.
    var stamp by remember(file) { mutableStateOf(file.lastModified() to file.length()) }
    var overwrite by remember { mutableStateOf(false) }
    var wrap by remember { mutableStateOf(prefs.editorWrap) }
    var numbers by remember { mutableStateOf(prefs.editorNumbers) }
    var fontSize by remember { mutableIntStateOf(prefs.editorSize) }
    var asking by remember { mutableStateOf(false) }
    val dirty = text != saved || crlf != savedCrlf

    fun leave() { if (dirty) asking = true else onClose() }
    /** Keeps [old] to come back to; the oldest go when they hold more than a few million letters. */
    fun remember(old: String) {
        past.addLast(old)
        future.clear()
        while (past.size > 1 && past.sumOf { it.length } > 4_000_000) past.removeFirst()
    }
    fun change(value: TextFieldValue) {
        // A step back each word or each pause, not each letter.
        if (value.text != field.text) {
            val now = System.currentTimeMillis()
            if (past.isEmpty() || now - lastStep > 800 || value.text.getOrNull(value.selection.start - 1)?.isWhitespace() == true) remember(field.text)
            lastStep = now
        }
        field = value
    }
    fun step(from: ArrayDeque<String>, to: ArrayDeque<String>) {
        val old = from.removeLastOrNull() ?: return
        to.addLast(field.text)
        field = TextFieldValue(old, TextRange(field.selection.start.coerceAtMost(old.length)))
    }
    fun show(at: Int, end: Int = at) {
        field = field.copy(selection = TextRange(at, end))
        layout?.let { l -> scope.launch { vertical.animateScrollTo(l.getLineTop(l.getLineForOffset(at.coerceAtMost(l.layoutInput.text.length))).toInt()) } }
    }
    fun next() {
        if (find.isEmpty()) return
        var at = field.text.indexOf(find, field.selection.max, true)
        if (at < 0) at = field.text.indexOf(find, 0, true)
        if (at < 0) MetroToast.show(context, R.string.fmp_not_found) else show(at, at + find.length)
    }
    fun save(force: Boolean = false): Boolean {
        if (!readable) return false
        if (!force && stamp != file.lastModified() to file.length()) { overwrite = true; return false }
        if (!charset.newEncoder().canEncode(text)) { MetroToast.show(context, R.string.fmx_cannot_encode); return false }
        val ok = TextFiles.writeAtomic(file, TextFiles.encode(text, charset, crlf, bom))
        if (ok) { saved = field.text; savedCrlf = crlf; stamp = file.lastModified() to file.length() }
        MetroToast.show(context, if (ok) R.string.fm_saved else R.string.fm_save_failed)
        return ok
    }
    androidx.activity.compose.BackHandler { if (asking) asking = false else leave() }

    MiniFrame {
        MetroText(file.name + if (dirty) " •" else "", size = 24.sp, maxLines = 1, modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 8.dp))
        when {
            tooBig -> BigText(file, Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp))
            !readable -> PageNote(stringResource(R.string.fmx_cannot_read), Modifier.padding(horizontal = 24.dp))
            else -> {
                val style = fieldTextStyle(colors.foreground, fontSize.sp).copy(fontFamily = FontFamily.Monospace, lineHeight = (fontSize * 1.4f).sp)
                // On a wide tablet find and replace are a column at the side, and the text keeps its height.
                val side = tabletWide()
                val findPanel: @Composable (Modifier) -> Unit = { m ->
                    Column(m.padding(horizontal = 24.dp)) {
                    MetroTextField(find, { find = it.take(100) }, stringResource(R.string.fm_search_hint), Modifier.testTag("fm:editor:find"), onSearch = { next() })
                    MetroTextField(replace, { replace = it.take(100) }, stringResource(R.string.fmx_bulk_replace), Modifier.testTag("fm:editor:replace"))
                    Row {
                        LinkText(stringResource(R.string.fmp_next), "fm:editor:next") { next() }
                        LinkText(stringResource(R.string.fm_replace), "fm:editor:one") {
                            val s = field.selection
                            if (find.isNotEmpty() && field.text.substring(s.min, s.max).equals(find, true)) {
                                remember(field.text)
                                field = TextFieldValue(field.text.replaceRange(s.min, s.max, replace), TextRange(s.min + replace.length))
                            }
                            next()
                        }
                        LinkText(stringResource(R.string.fmp_replace_all), "fm:editor:all") {
                            if (find.isNotEmpty() && field.text.contains(find, true)) { remember(field.text); field = TextFieldValue(field.text.replace(find, replace, true)) }
                        }
                        LinkText("✕", "fm:editor:find:close", stringResource(R.string.fmx_close)) { finding = false }
                    }
                }
                }
                if (finding && !side) findPanel(Modifier)
                Row(Modifier.weight(1f).fillMaxWidth()) {
                if (finding && side) findPanel(Modifier.width(320.dp))
                Box(Modifier.weight(1f).fillMaxWidth().imePadding().padding(horizontal = 24.dp).verticalScroll(vertical)) {
                    Row {
                        if (numbers && !wrap) MetroText(
                            (1..text.count { it == '\n' } + 1).joinToString("\n"), size = fontSize.sp, weight = FontWeight.Normal, color = colors.subtle,
                            lineHeight = (fontSize * 1.4f).sp, minScale = 1f, maxLines = Int.MAX_VALUE, modifier = Modifier.padding(end = 10.dp),
                        )
                        BasicTextField(
                            value = field, onValueChange = ::change, onTextLayout = { layout = it }, textStyle = style, cursorBrush = SolidColor(LocalAccent.current),
                            modifier = (if (wrap) Modifier.fillMaxWidth() else Modifier.horizontalScroll(rememberScrollState()).defaultMinSize(minWidth = 240.dp)).testTag("fm:editor"),
                        )
                    }
                }
                }
            }
        }
        AppBar(
            listOf(
                AppBarItem(Mark.Back, stringResource(R.string.fm_back)) { leave() },
                AppBarItem(Mark.Check, stringResource(R.string.fm_save)) { save() }.primary(),
            ),
            menu = if (!readable) emptyList() else listOf(
                AppBarItem(Mark.Undo, stringResource(R.string.fmx_undo)) { step(past, future) }.shortcut('Z'),
                AppBarItem(Mark.Redo, stringResource(R.string.fmp_redo)) { step(future, past) }.shortcut('Y'),
                AppBarItem(Mark.Search, stringResource(R.string.fmp_find_replace)) { finding = !finding },
                AppBarItem(Mark.Arrow, stringResource(R.string.fmp_goto_line)) { going = true },
                AppBarItem(Mark.Line, stringResource(R.string.fmx_editor_wrap)) { wrap = !wrap; prefs.editorWrap = wrap }.marked(wrap),
                AppBarItem("#", stringResource(R.string.fmx_editor_numbers)) { numbers = !numbers; prefs.editorNumbers = numbers }.marked(numbers),
                AppBarItem("A+", stringResource(R.string.fmx_editor_bigger)) { fontSize = (fontSize + 2).coerceAtMost(28); prefs.editorSize = fontSize },
                AppBarItem("A-", stringResource(R.string.fmx_editor_smaller)) { fontSize = (fontSize - 2).coerceAtLeast(10); prefs.editorSize = fontSize },
                AppBarItem(Mark.Swap, stringResource(R.string.fmx_editor_charset, charset.displayName())) {
                    if (dirty) MetroToast.show(context, R.string.fmx_editor_save_first)
                    else {
                        val next = TextFiles.CHARSETS[(TextFiles.CHARSETS.indexOf(charset) + 1) % TextFiles.CHARSETS.size]
                        runCatching { TextFiles.read(file, next) }.onSuccess { field = TextFieldValue(it.text); saved = it.text; crlf = it.crlf; savedCrlf = it.crlf; stamp = file.lastModified() to file.length(); past.clear(); future.clear(); charset = next }
                    }
                },
                AppBarItem("¶", stringResource(if (crlf) R.string.fmx_editor_eol_crlf else R.string.fmx_editor_eol_lf)) { crlf = !crlf },
            ),
        )
    }
    if (going) NameDialog(stringResource(R.string.fmp_goto_line), "", onOk = { typed ->
        going = false
        val line = typed.trim().toIntOrNull() ?: return@NameDialog
        var at = 0
        repeat((line - 1).coerceAtLeast(0)) { val n = field.text.indexOf('\n', at); if (n >= 0) at = n + 1 }
        show(at)
    }, onCancel = { going = false })
    if (overwrite) DialogFrame(onCancel = { overwrite = false }) {
        MetroText(stringResource(R.string.fmp_file_changed), size = 20.sp, weight = FontWeight.Normal, maxLines = 4)
        MetroButton(stringResource(R.string.fm_replace), Modifier.fillMaxWidth().testTag("fm:editor:overwrite")) { overwrite = false; save(force = true) }
        MetroButton(stringResource(R.string.fm_cancel), Modifier.fillMaxWidth()) { overwrite = false }
    }
    if (asking) DialogFrame(onCancel = { asking = false }) {
        MetroText(stringResource(R.string.fmx_unsaved), size = 20.sp, weight = FontWeight.Normal)
        MetroButton(stringResource(R.string.fm_save), Modifier.fillMaxWidth().testTag("fm:editor:save")) { if (save()) onClose() else asking = false }
        MetroButton(stringResource(R.string.fmx_discard), Modifier.fillMaxWidth().testTag("fm:editor:discard")) { onClose() }
        MetroButton(stringResource(R.string.fm_cancel), Modifier.fillMaxWidth()) { asking = false }
    }
}

private const val CHUNK = 64 * 1024

/** A text too big to be changed: read a piece at a time, without loading the rest. */
@Composable
private fun BigText(file: File, modifier: Modifier) {
    val colors = LocalMetroColors.current
    var page by remember(file) { mutableIntStateOf(0) }
    val pages = ((file.length() + CHUNK - 1) / CHUNK).toInt().coerceAtLeast(1)
    val text by androidx.compose.runtime.produceState("", file, page) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                java.io.RandomAccessFile(file, "r").use { f ->
                    f.seek(page.toLong() * CHUNK)
                    val bytes = ByteArray(CHUNK)
                    val n = f.read(bytes)
                    if (n <= 0) "" else TextFiles.decode(bytes.copyOf(n)).text
                }
            }.getOrDefault("")
        }
    }
    Column(modifier) {
        PageNote(stringResource(R.string.fmp_read_only_chunks))
        Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            MetroText(text, size = 13.sp, weight = FontWeight.Normal, color = colors.foreground, maxLines = Int.MAX_VALUE, minScale = 1f)
        }
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            LinkText("‹", "fm:big:prev", stringResource(R.string.fm_back)) { if (page > 0) page-- }
            MetroText("${page + 1} / $pages", size = 14.sp, weight = FontWeight.Normal, color = colors.subtle)
            LinkText("›", "fm:big:next", stringResource(R.string.fmp_next)) { if (page < pages - 1) page++ }
        }
    }
}
