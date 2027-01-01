package com.metrowin.launcher.photos

import java.time.LocalDate

/** What the pages of the hub show, made from the library in one pass so no page sorts or groups it again. */
internal class Derived(
    val shown: List<Photo>,
    val folders: List<Album>,
    val favorites: List<Photo>,
    val sections: List<Section>,
    val memories: List<Pair<Int, List<Photo>>>,
    val duplicates: List<List<Photo>>,
    /** The pictures of each album of the hub, by its id. */
    val albumPhotos: Map<String, List<Photo>>,
    /** Runs of three or more pictures taken within a moment of each other. */
    val bursts: List<List<Photo>> = emptyList(),
)

/**
 * The lists of every page: what is left out of the scan is never read further; what is in a category is on its own page only; the filter of kinds applies to what is left; the search
 * narrows what is shown. Pure and blocking: with many pictures it runs on another thread (see [PhotoPaging.SYNC_MAX]).
 */
internal fun derive(
    photos: List<Photo>, excluded: Set<String>, albums: List<HubAlbum>, category: PhotoCategory, query: String, today: LocalDate,
    memoriesOn: Boolean, duplicatesOn: Boolean, cameraFirst: Boolean, granularity: Granularity, albumSort: AlbumSort = AlbumSort.Name, colors: Map<Long, String> = emptyMap(), burstsOn: Boolean = false, burstGap: Long = 1500, weekMemories: Boolean = false, monthName: (Int) -> String,
): Derived {
    val visible = Folders.visible(photos, excluded)
    val moved = HubAlbums.moved(albums, visible)
    val base = PhotoLibrary.only(if (moved.isEmpty()) visible else visible.filter { it.key !in moved }, category)
    val shown = PhotoLibrary.search(base, query.trim(), monthName, colors = colors)
    val index = PhotoIndex(PhotoLibrary.only(visible, category))
    val nowMs = today.plusDays(1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    val sources = if (albums.any { it.smart != null }) SmartRules.sourcesOf(visible) else emptyMap()
    return Derived(
        shown, AlbumSorts.folders(PhotoLibrary.albums(shown, cameraFirst), albumSort, cameraFirst), PhotoLibrary.favorites(shown), PhotoLibrary.sections(shown, granularity),
        if (memoriesOn) PhotoLibrary.memories(shown, today, around = if (weekMemories) 3 else 0) else emptyList(),
        if (duplicatesOn) PhotoLibrary.duplicates(shown) else emptyList(),
        // A smart album lists what its rules match; the others what was put in them or what their folders hold.
        albums.associate { it.id to (it.smart?.let { rule -> SmartRules.photos(rule, PhotoLibrary.only(visible, category), nowMs, sources) } ?: HubAlbums.photos(it, index)) },
        if (burstsOn) PhotoLibrary.bursts(shown, burstGap) else emptyList(),
    )
}
