package com.metrowin.launcher.photos

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.data.AtomicEncryptedFile
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** The labels a person put on pictures by hand ("Anna", "recipes"), kept in a file of the app: [Photo.key] to the labels. The search of the hub finds them. Pure functions, tested. */
object PhotoTags {
    /** A label as it is kept: trimmed, one line, at most 30 letters; empty when there is nothing to keep. */
    fun clean(text: String): String = text.replace(Regex("\\s+"), " ").trim().take(30)

    fun encode(tags: Map<Long, List<String>>): String = JSONObject().also { o -> tags.filterValues { it.isNotEmpty() }.forEach { (k, v) -> o.put(k.toString(), JSONArray(v)) } }.toString()

    fun decode(text: String): Map<Long, List<String>> = runCatching {
        val o = JSONObject(text)
        o.keys().asSequence().mapNotNull { k -> k.toLongOrNull()?.let { key -> key to (0 until o.getJSONArray(k).length()).map { o.getJSONArray(k).getString(it) } } }.toMap()
    }.getOrDefault(emptyMap())

    /** Every label in use, the most used first and then alphabetical. */
    fun all(tags: Map<Long, List<String>>): List<String> =
        tags.values.flatten().groupingBy { it.lowercase() }.eachCount().entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).map { it.key }

    /** [tags] with [label] put on [keys] (not twice), or taken off them. */
    fun with(tags: Map<Long, List<String>>, keys: Collection<Long>, label: String, on: Boolean): Map<Long, List<String>> {
        val l = clean(label).lowercase()
        if (l.isEmpty()) return tags
        val out = HashMap(tags)
        for (k in keys) {
            val now = out[k].orEmpty().filter { it != l }
            if (on) out[k] = now + l else if (now.isEmpty()) out.remove(k) else out[k] = now
        }
        return out
    }

    /** [from] renamed to [to] on every picture; a name already in use merges the two. */
    fun rename(tags: Map<Long, List<String>>, from: String, to: String): Map<Long, List<String>> {
        val l = clean(to).lowercase()
        if (l.isEmpty()) return tags
        return tags.mapValues { (_, v) -> v.map { if (it == from) l else it }.distinct() }
    }

    /** The words the search matches for each labelled picture. */
    fun words(tags: Map<Long, List<String>>): Map<Long, String> = tags.mapValues { it.value.joinToString(" ") }

    fun file(context: Context) = AtomicEncryptedFile(File(context.filesDir, "photo_tags.json"), PlainText)
}

/**
 * The labels of the picked pictures: a label that all of them have is on (a touch takes it off), the others are off (a touch puts it on all of them); a new label is typed and added. A label
 * stays on the phone, in the app.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TagBox(picked: List<Photo>, hub: PhotoHub, onClose: () -> Unit) {
    var text by remember { mutableStateOf("") }
    var renaming by remember { mutableStateOf<String?>(null) }
    renaming?.let { old -> return NameBox(stringResource(R.string.hf_rename), old, { hub.renameTag(old, it); renaming = null }, { renaming = null }) }
    val keys = picked.map { it.key }
    val known = PhotoTags.all(hub.tags)
    HubDialog(onClose, "photos:tags") {
        MetroText(stringResource(R.string.hf_tags_title), size = 22.sp)
        MetroTextField(text, { text = it }, stringResource(R.string.hf_tags_new), Modifier.fillMaxWidth().testTag("photos:tags:field"))
        MetroButton(stringResource(R.string.hf_tags_add), Modifier.fillMaxWidth().testTag("photos:tags:add")) { if (PhotoTags.clean(text).isNotEmpty()) { hub.tag(keys, text, true); text = "" } }
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            known.forEach { label ->
                val every = keys.all { label in hub.tags[it].orEmpty() }
                MetroText(
                    label, size = 18.sp, weight = FontWeight.SemiBold, color = if (every) LocalAccent.current else LocalMetroColors.current.foreground,
                    modifier = Modifier.metroPress(onClick = { hub.tag(keys, label, !every) }, onLongClick = { renaming = label }).padding(horizontal = 8.dp, vertical = 8.dp).testTag("photos:tag:$label"),
                )
            }
        }
        MetroButton(stringResource(R.string.ph_done), Modifier.fillMaxWidth(), onClick = onClose)
    }
}
