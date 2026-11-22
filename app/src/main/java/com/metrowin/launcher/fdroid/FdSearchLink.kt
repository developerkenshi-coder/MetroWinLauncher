package com.metrowin.launcher.fdroid

import android.content.Context
import com.metrowin.launcher.data.FdroidMatch

/** What the search box of the launcher asks of the catalog on the phone (F364): the best apps for some words, without any request to the network. */
object FdSearchLink {
    fun find(context: Context, query: String, limit: Int = 3): List<FdroidMatch> {
        if (query.trim().length < FdQuery.MIN) return emptyList()
        val db = FdDb.of(context)
        if (!db.hasCatalog()) return emptyList()
        val ignored = FdStore(context).ignored()
        return db.list(FdDb.Request(query = FdQuery.parse(query, emptyMap()), sort = FdSort.Relevance)).filter { it.id !in ignored }.take(limit).map { FdroidMatch(it.id, it.name, it.summary) }
    }
}
