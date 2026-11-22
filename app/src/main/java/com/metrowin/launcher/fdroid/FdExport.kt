package com.metrowin.launcher.fdroid

import android.content.Context
import com.metrowin.launcher.R
import com.metrowin.launcher.data.SettingsStore
import com.metrowin.launcher.news.NewsHub
import com.metrowin.launcher.news.NewsSourceList
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The list on the screen as a table for a spreadsheet (F497). Only what the lists already know; nothing about the user. */
object FdCsv {
    val HEADER = listOf("id", "name", "version", "version_code", "size_bytes", "categories", "license", "updated", "anti_features", "internet")

    /** One cell: quoted when it holds a comma, a quote or a line break; a cell that a spreadsheet would run as a formula starts with an apostrophe. */
    fun cell(text: String): String {
        val safe = if (text.isNotEmpty() && text[0] in "=+-@\t\r") "'$text" else text
        return if (safe.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
    }

    fun of(apps: List<FdApp>): String {
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return buildString {
            append(HEADER.joinToString(",")).append("\r\n")
            apps.forEach { a ->
                listOf(
                    a.id, a.name, a.versionName, a.versionCode.toString(), a.size.toString(), a.categories.joinToString(";"), a.license, if (a.updated > 0) day.format(Date(a.updated)) else "",
                    a.anti.joinToString(";"), if (a.permissions.isEmpty()) "" else if (a.permissions.any { it in FdPermissions.network }) "yes" else "no",
                ).joinTo(this, ",") { cell(it) }
                append("\r\n")
            }
        }
    }
}

/** The blog of F-Droid as one more source of the News app, on request (F498). */
object FdBlog {
    const val URL = "https://f-droid.org/feed.xml"

    /** Blocking. Adds the feed to the sources of News when it is not there; false when the list is full or the address is refused. */
    fun add(context: Context): Boolean {
        val hub = NewsHub(context)
        val legacy = SettingsStore.of(context).load()
        // A list that was never made starts as News makes it; the name of a topic is left as it is (it only matters before News was ever opened).
        val list = hub.sources(legacy.newsSource, legacy.newsUrl) { it }
        if (list.any { it.url.equals(URL, ignoreCase = true) }) return true
        val next = NewsSourceList.addFeed(list, context.getString(R.string.fd_blog_name), URL) ?: return false
        hub.saveSources(next)
        return true
    }
}
