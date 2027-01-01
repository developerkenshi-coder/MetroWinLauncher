package com.metrowin.launcher.files

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import com.metrowin.launcher.ui.components.MetroDotsProgress
import com.metrowin.launcher.ui.components.MetroProgressBar
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.data.StorageInfo
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.pages.PageChip
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.components.DialogFrame
import com.metrowin.launcher.ui.components.ButtonRole
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Date
import java.util.Locale

/** What is open over the file manager; a [page] takes the whole screen. */
sealed interface FilesDialog {
    val page: Boolean get() = false

    data object New : FilesDialog
    data object View : FilesDialog
    data object Options : FilesDialog
    data object GoTo : FilesDialog
    data object Pattern : FilesDialog
    data class Conflicts(val files: List<File>, val then: (Conflict, Map<String, Conflict>) -> Unit) : FilesDialog
    data class Delete(val count: Int, val then: (Boolean) -> Unit) : FilesDialog
    data class Rename(val file: File) : FilesDialog
    data class Compress(val files: List<File>) : FilesDialog
    data class Zip(val file: File) : FilesDialog
    data class BulkRename(val files: List<File>) : FilesDialog
    data class Failures(val failures: List<Failure>, val retry: ((List<File>) -> Unit)?) : FilesDialog
    data class Password(val file: File, val then: (CharArray) -> Unit) : FilesDialog
    data class Tag(val files: List<File>) : FilesDialog
    data class OpenAs(val file: File) : FilesDialog
    data class Split(val file: File) : FilesDialog
    /** The actions that are not used every day, kept out of the menus. */
    data class More(val actions: List<MenuAction>) : FilesDialog

    sealed interface Page : FilesDialog { override val page: Boolean get() = true }
    data object Home : Page
    data object Categories : Page
    data object Analyzer : Page
    data object Trash : Page
    data class Properties(val file: File) : Page
    data class Editor(val file: File) : Page
    data class Viewer(val file: File) : Page
    data class Pdf(val file: File) : Page
    data class Csv(val file: File) : Page
    data class ArchiveList(val file: File) : Page
    data class Compare(val left: File, val right: File) : Page
    data class Cleanup(val root: File) : Page
}

private fun size(bytes: Long) = StorageInfo.format(bytes, Locale.getDefault())

@Composable
fun NameDialog(title: String, initial: String, onOk: (String) -> Unit, onCancel: () -> Unit) {
    var name by remember { mutableStateOf(initial) }
    DialogFrame(onCancel = onCancel) {
        MetroText(title, size = 20.sp, weight = FontWeight.Normal)
        MetroTextField(name, { name = it.take(200) }, stringResource(R.string.fm_name), Modifier.testTag("fm:name"), onSearch = { onOk(name) })
        MetroButton(stringResource(R.string.todo_save), Modifier.fillMaxWidth().testTag("fm:name:ok")) { onOk(name) }
    }
}

private val TEMPLATES = listOf("txt" to "", "md" to "# \n", "csv" to ",\n", "json" to "{\n}\n")

@Composable
fun NewDialog(onFolder: (String) -> Unit, onFile: (String, String) -> Unit, onCancel: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var template by remember { mutableStateOf<String?>(null) }
    DialogFrame(onCancel = onCancel) {
        MetroTextField(name, { name = it.take(200) }, stringResource(R.string.fm_name), Modifier.testTag("fm:new:name"))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TEMPLATES.forEach { (ext, _) -> PageChip(".$ext", template == ext, "fm:new:$ext") { template = ext.takeIf { template != ext } } }
        }
        MetroButton(stringResource(R.string.fm_new_folder), Modifier.fillMaxWidth().testTag("fm:new:folder")) { onFolder(name) }
        MetroButton(stringResource(R.string.fm_new_file), Modifier.fillMaxWidth().testTag("fm:new:file")) {
            val ext = template
            onFile(if (ext != null && name.isNotBlank() && !name.endsWith(".$ext", true)) "$name.$ext" else name, TEMPLATES.firstOrNull { it.first == ext }?.second.orEmpty())
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ViewDialog(
    sort: Sort, hidden: Boolean, tiles: Boolean, details: Boolean, tileSide: Int, perFolder: Boolean,
    onSort: (Sort) -> Unit, onHidden: (Boolean) -> Unit, onTiles: (Boolean, Boolean) -> Unit, onTileSide: (Int) -> Unit, onClose: () -> Unit,
) {
    DialogFrame(onCancel = onClose) {
        MetroText(stringResource(R.string.fm_sort), size = 16.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle)
        if (perFolder) PageNote(stringResource(R.string.fmx_sort_folder_note))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SortKey.entries.forEach { key ->
                PageChip(
                    stringResource(when (key) { SortKey.Name -> R.string.fm_sort_name; SortKey.Date -> R.string.fm_sort_date; SortKey.Size -> R.string.fm_sort_size; SortKey.Type -> R.string.fm_sort_type; SortKey.Opened -> R.string.fm_sort_opened }),
                    sort.key == key, "fm:sort:${key.name}",
                ) { onSort(sort.copy(key = key)) }
            }
        }
        PageChip(stringResource(R.string.fm_descending), sort.descending, "fm:sort:desc") { onSort(sort.copy(descending = !sort.descending)) }
        MetroText(stringResource(R.string.fm_view), size = 16.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PageChip(stringResource(R.string.fm_view_list), !tiles && !details, "fm:view:list") { onTiles(false, false) }
            PageChip(stringResource(R.string.fmp_view_details), !tiles && details, "fm:view:details") { onTiles(false, true) }
            PageChip(stringResource(R.string.fm_view_tiles), tiles, "fm:view:tiles") { onTiles(true, details) }
        }
        if (tiles) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PageChip(stringResource(R.string.fmx_tile_small), tileSide == 80, "fm:tile:80") { onTileSide(80) }
            PageChip(stringResource(R.string.fmx_tile_medium), tileSide == 104, "fm:tile:104") { onTileSide(104) }
            PageChip(stringResource(R.string.fmx_tile_large), tileSide == 140, "fm:tile:140") { onTileSide(140) }
        }
        PageChip(stringResource(R.string.fm_hidden), hidden, "fm:hidden") { onHidden(!hidden) }
    }
}

/** A line of a menu: its text (with its drawn [icon] when it has one) on a row at least 52 dp high, with a tick when [checked] is true. */
@Composable
fun MenuRow(text: String, tag: String, checked: Boolean? = null, icon: FilesIcon? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp).testTag(tag).metroPress(onClick = onClick)
            .then(if (checked != null) Modifier.semantics { role = Role.Checkbox; toggleableState = if (checked) ToggleableState.On else ToggleableState.Off } else Modifier),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        if (icon != null) FilesGlyph(icon, 20.dp, Modifier.padding(end = 12.dp))
        MetroText(text, size = 20.sp, weight = FontWeight.Normal, modifier = Modifier.weight(1f))
        if (checked == true) FilesGlyph(FilesIcon.Check, 20.dp, color = LocalAccent.current)
    }
}

fun categoryName(c: Category): Int = when (c) {
    Category.Documents -> R.string.fm_cat_documents; Category.Photos -> R.string.fm_cat_photos; Category.Videos -> R.string.fm_cat_videos
    Category.Audio -> R.string.fm_cat_audio; Category.Apk -> R.string.fm_cat_apk; Category.Other -> R.string.fm_cat_other
}

fun docName(d: DocKind?): Int = when (d) {
    null -> R.string.fm_doc_all; DocKind.Pdf -> R.string.fm_doc_pdf; DocKind.Word -> R.string.fm_doc_word; DocKind.Excel -> R.string.fm_doc_excel
    DocKind.PowerPoint -> R.string.fm_doc_powerpoint; DocKind.Text -> R.string.fm_doc_text; DocKind.Ebook -> R.string.fm_doc_ebook; DocKind.Other -> R.string.fm_doc_other
}

/** The name and the format of a new archive, how hard it is squeezed and, for a 7z, a password. RAR is not offered: it is a closed format that nobody can make for free. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun CompressDialog(initial: String, onOk: (String, ArchiveFormat, Int, CharArray?) -> Unit, onCancel: () -> Unit) {
    var name by remember { mutableStateOf(initial) }
    var format by remember { mutableStateOf(ArchiveFormat.Zip) }
    var level by remember { mutableStateOf(-1) }
    var password by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    // Typed twice: a slip would lock the archive for good.
    fun ok() { if (format != ArchiveFormat.SevenZ || password == again) onOk(name, format, level, password.takeIf { it.isNotEmpty() && format == ArchiveFormat.SevenZ }?.toCharArray()) }
    DialogFrame(onCancel = onCancel) {
        MetroText(stringResource(R.string.fm_zip_name), size = 20.sp, weight = FontWeight.Normal)
        MetroTextField(name, { name = it.take(200) }, stringResource(R.string.fm_name), Modifier.testTag("fm:name"), onSearch = { ok() })
        MetroText(stringResource(R.string.fm_format), size = 16.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ArchiveFormat.entries.forEach { f -> PageChip(".${f.extension}", format == f, "fm:format:${f.extension}") { format = f } }
        }
        if (format != ArchiveFormat.TarGz) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(1 to R.string.fmp_level_fast, -1 to R.string.fmp_level_normal, 9 to R.string.fmp_level_max).forEach { (n, label) -> PageChip(stringResource(label), level == n, "fm:level:$n") { level = n } }
        }
        if (format == ArchiveFormat.SevenZ) MetroTextField(password, { password = it.take(100) }, stringResource(R.string.fmp_password_optional), Modifier.testTag("fm:password"), password = true)
        if (format == ArchiveFormat.SevenZ && password.isNotEmpty()) {
            MetroTextField(again, { again = it.take(100) }, stringResource(R.string.fmp_password_again), Modifier.testTag("fm:password:again"), password = true)
            if (again != password) PageNote(stringResource(R.string.fmp_password_mismatch))
        }
        PageNote(stringResource(R.string.fm_rar_note))
        MetroButton(stringResource(R.string.fm_compress), Modifier.fillMaxWidth().testTag("fm:name:ok")) { ok() }
    }
}

@Composable
fun PasswordDialog(onOk: (CharArray) -> Unit, onCancel: () -> Unit) {
    var password by remember { mutableStateOf("") }
    DialogFrame(onCancel = onCancel) {
        MetroTextField(password, { password = it.take(100) }, stringResource(R.string.fmp_password), Modifier.testTag("fm:password"), password = true, onSearch = { if (password.isNotEmpty()) onOk(password.toCharArray()) })
        MetroButton(stringResource(R.string.fm_extract_here), Modifier.fillMaxWidth().testTag("fm:password:ok")) { if (password.isNotEmpty()) onOk(password.toCharArray()) }
    }
}

/** The five colours and "no tag"; each colour can be given a name. */
@Composable
fun TagDialog(tag: Int, prefs: FilesPrefs, onTag: (Int) -> Unit, onCancel: () -> Unit) {
    var naming by remember { mutableStateOf(0) }
    var name by remember { mutableStateOf("") }
    DialogFrame(onCancel = onCancel) {
        (1..TAG_COLORS.size).forEach { n ->
            Row(Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                val label = prefs.tagName(n).ifEmpty { stringResource(R.string.fmx_tag_n, n) }
                Row(
                    Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).testTag("fm:tag:$n").semantics { role = Role.Button; selected = tag == n }.metroPress(onClick = { onTag(n) }),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                ) {
                    Box(Modifier.padding(end = 12.dp).size(32.dp).background(TAG_COLORS[n - 1]), contentAlignment = androidx.compose.ui.Alignment.Center) { if (tag == n) FilesGlyph(FilesIcon.Check, 20.dp, color = Color.White) }
                    MetroText(label, size = 18.sp, weight = FontWeight.Normal)
                }
                LinkText("✎", "fm:tag:name:$n", stringResource(R.string.fm_rename)) { naming = n; name = prefs.tagName(n) }
            }
            if (naming == n) MetroTextField(name, { name = it.take(30) }, stringResource(R.string.fm_name), Modifier.testTag("fm:tag:field"), onSearch = { prefs.setTagName(n, name.trim()); naming = 0 })
        }
        MetroButton(stringResource(R.string.fmx_tag_none), Modifier.fillMaxWidth().testTag("fm:tag:0")) { onTag(0) }
    }
}

@Composable
fun OpenAsDialog(onText: () -> Unit, onImage: () -> Unit, onArchive: () -> Unit, onMime: (String) -> Unit, onCancel: () -> Unit) {
    DialogFrame(onCancel = onCancel) {
        MenuRow(stringResource(R.string.fm_doc_text), "fm:as:text", onClick = onText)
        MenuRow(stringResource(R.string.fm_cat_photos), "fm:as:image", onClick = onImage)
        MenuRow(stringResource(R.string.fm_cat_audio), "fm:as:audio") { onMime("audio/*") }
        MenuRow(stringResource(R.string.fm_cat_videos), "fm:as:video") { onMime("video/*") }
        MenuRow(stringResource(R.string.fmp_archive), "fm:as:archive", onClick = onArchive)
    }
}

/** The size of the pieces a file is cut into. */
@Composable
fun SplitDialog(length: Long, onOk: (Long) -> Unit, onCancel: () -> Unit) {
    DialogFrame(onCancel = onCancel) {
        MetroText(stringResource(R.string.fmp_split), size = 20.sp, weight = FontWeight.Normal)
        listOf(10L, 100L, 700L, 2000L, 4000L).map { it shl 20 }.filter { it < length && length / it < 999 }.forEach { bytes ->
            MetroButton(size(bytes), Modifier.fillMaxWidth().testTag("fm:split:$bytes")) { onOk(bytes) }
        }
        if (length <= 10L shl 20) MetroButton(size((length + 1) / 2), Modifier.fillMaxWidth().testTag("fm:split:half")) { onOk((length + 1) / 2) }
    }
}

/** The files that are already there, one at a time, or all at once while "for all" is ticked. */
@Composable
fun ConflictDialog(files: List<File>, onChoose: (Conflict, Map<String, Conflict>) -> Unit, onCancel: () -> Unit) {
    var at by remember { mutableStateOf(0) }
    var all by remember { mutableStateOf(true) }
    val each = remember { HashMap<String, Conflict>() }
    fun choose(c: Conflict) {
        // "For all": the ones already answered keep their answer, the rest take this one.
        if (all || at == files.lastIndex) {
            // After answers one by one, "for all" covers what is left, also below a folder already answered.
            if (at > 0) files.drop(at).forEach { each[it.path] = c }
            return onChoose(c, each.toMap())
        }
        each[files[at].path] = c
        var next = at + 1
        // Nothing to ask about what is in a folder that will not be merged.
        if (c != Conflict.Replace) while (next < files.size && files[next].path.startsWith(files[at].path + File.separator)) next++
        if (next > files.lastIndex) onChoose(c, each.toMap()) else at = next
    }
    DialogFrame(onCancel = onCancel) {
        MetroText(pluralStringResource(R.plurals.fm_conflict_title, files.size, files.size), size = 20.sp, weight = FontWeight.Normal)
        MetroText(files[at].name + if (files.size > 1) "  (${at + 1}/${files.size})" else "", size = 16.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, maxLines = 2)
        if (files.size > 1) MenuRow(stringResource(R.string.fmp_apply_all), "fm:conflict:all", checked = all) { all = !all }
        MetroButton(stringResource(R.string.fm_replace), Modifier.fillMaxWidth().testTag("fm:conflict:replace")) { choose(Conflict.Replace) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetroButton(stringResource(R.string.fm_keep_both), Modifier.weight(1f).testTag("fm:conflict:both")) { choose(Conflict.KeepBoth) }
            MetroButton(stringResource(R.string.fm_skip), Modifier.weight(1f).testTag("fm:conflict:skip")) { choose(Conflict.Skip) }
        }
    }
}

@Composable
fun DeleteDialog(count: Int, onChoose: (Boolean) -> Unit, onCancel: () -> Unit) {
    DialogFrame(onCancel = onCancel) {
        MetroText(pluralStringResource(R.plurals.fm_delete_ask, count, count), size = 20.sp, weight = FontWeight.Normal)
        MetroButton(stringResource(R.string.fm_to_trash), Modifier.fillMaxWidth().testTag("fm:delete:trash"), role = ButtonRole.Primary) { onChoose(false) }
        MetroButton(stringResource(R.string.fm_delete_forever), Modifier.fillMaxWidth().testTag("fm:delete:forever"), role = ButtonRole.Danger) { onChoose(true) }
    }
}

/** The five colours a file can be tagged with. */
val TAG_COLORS = listOf(Color(0xFFE51400), Color(0xFFFA6800), Color(0xFFF0A30A), Color(0xFF60A917), Color(0xFF0050EF))

@Composable
fun ZipChoice(file: File, list: Boolean, onHere: () -> Unit, onFolder: () -> Unit, onList: () -> Unit, onOpen: () -> Unit, onCancel: () -> Unit) {
    DialogFrame(onCancel = onCancel) {
        MetroText(file.name, size = 20.sp, weight = FontWeight.Normal)
        if (list) MetroButton(stringResource(R.string.fmx_archive_content), Modifier.fillMaxWidth().testTag("fm:zip:list"), onClick = onList)
        MetroButton(stringResource(R.string.fm_extract_here), Modifier.fillMaxWidth().testTag("fm:zip:here"), onClick = onHere)
        MetroButton(stringResource(R.string.fm_extract_to), Modifier.fillMaxWidth().testTag("fm:zip:folder"), onClick = onFolder)
        MetroButton(stringResource(R.string.fm_open_with), Modifier.fillMaxWidth(), onClick = onOpen)
    }
}

@Composable
internal fun Row2(key: String, value: String, small: Boolean = false) {
    Column {
        MetroText(key, size = 13.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle)
        MetroText(value, size = if (small) 12.sp else 17.sp, weight = FontWeight.Normal, minScale = 1f, maxLines = Int.MAX_VALUE)
    }
}

/** The time left as the clock shows it: 3:05, or 1:02:09. */
private fun clock(seconds: Long): String = android.text.format.DateUtils.formatElapsedTime(seconds.coerceAtLeast(0L))

@Composable
fun ProgressDialog(job: FileJob, onHide: () -> Unit) {
    val progress = job.progress
    var done by remember { mutableLongStateOf(0L) }
    var name by remember { mutableStateOf("") }
    var elapsed by remember { mutableLongStateOf(0L) }
    LaunchedEffect(progress) {
        while (true) { done = progress.doneBytes; name = progress.current; elapsed = System.currentTimeMillis() - job.startedAt; delay(200) }
    }
    val share = if (progress.totalBytes <= 0) 0f else (done.toFloat() / progress.totalBytes).coerceIn(0f, 1f)
    val speed = if (elapsed > 1500 && !progress.byCount) done * 1000 / elapsed else 0L
    DialogFrame(onCancel = onHide) {
        MetroText(job.title, size = 22.sp)
        MetroText(name, size = 15.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, maxLines = 1)
        if (progress.totalBytes <= 0) MetroProgressBar(Modifier.padding(vertical = 3.dp))
        else MetroDotsProgress(share, Modifier.padding(vertical = 3.dp).testTag("fm:progress"))
        MetroText(
            if (progress.byCount) stringResource(R.string.fmx_count_of, done, progress.totalBytes)
            else size(done) + " / " + size(progress.totalBytes) + if (speed > 0) "  ·  " + stringResource(R.string.fmx_speed, size(speed), clock((progress.totalBytes - done) / speed)) else "",
            size = 14.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, maxLines = 2,
        )
        MetroButton(stringResource(if (job.paused) R.string.fmp_resume else R.string.fmp_pause), Modifier.fillMaxWidth().testTag("fm:pause")) { job.pause(!job.paused) }
        MetroButton(stringResource(R.string.fmx_background), Modifier.fillMaxWidth().testTag("fm:hide"), onClick = onHide)
        MetroButton(stringResource(R.string.fm_cancel), Modifier.fillMaxWidth().testTag("fm:cancel")) { progress.cancel() }
    }
}

/** The line that stays above the bar while a work that was put in the background goes on; a touch brings its window back. */
@Composable
fun ProgressStrip(job: FileJob, onShow: () -> Unit) {
    val progress = job.progress
    var done by remember { mutableLongStateOf(0L) }
    LaunchedEffect(progress) { while (true) { done = progress.doneBytes; delay(300) } }
    val share = if (progress.totalBytes <= 0) 0f else (done.toFloat() / progress.totalBytes).coerceIn(0f, 1f)
    val label = job.title + if (progress.totalBytes > 0) " · " + (share * 100).toInt() + "%" else ""
    Column(Modifier.fillMaxWidth().testTag("fm:strip").semantics { contentDescription = label; role = Role.Button }.metroPress(onClick = onShow).padding(horizontal = 24.dp, vertical = 6.dp)) {
        MetroText(label, size = 14.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, maxLines = 1)
        MetroDotsProgress(share, Modifier.padding(top = 4.dp))
    }
}

/** What did not work, and why, one line each. */
@Composable
fun FailuresDialog(failures: List<Failure>, onClose: () -> Unit, onRetry: (() -> Unit)? = null) {
    DialogFrame(onCancel = onClose) {
        MetroText(pluralStringResource(R.plurals.fm_failed, failures.size, failures.size), size = 20.sp, weight = FontWeight.Normal)
        Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()).testTag("fm:failures"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            failures.forEach { f ->
                Column {
                    MetroText(f.name, size = 17.sp, maxLines = 2)
                    MetroText(
                        stringResource(when (f.why) { Why.Denied -> R.string.fmx_why_denied; Why.Missing -> R.string.fmx_why_missing; Why.NoSpace -> R.string.fmx_why_space; Why.Outside -> R.string.fmx_why_outside; Why.Other -> R.string.fmx_why_other; Why.BadName -> R.string.fmp_why_name; Why.TooBig -> R.string.fmp_why_big }),
                        size = 13.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle,
                    )
                }
            }
        }
        if (onRetry != null) MetroButton(stringResource(R.string.fmp_retry), Modifier.fillMaxWidth().testTag("fm:retry"), onClick = onRetry)
        MetroButton(stringResource(R.string.fmx_close), Modifier.fillMaxWidth(), onClick = onClose)
    }
}
