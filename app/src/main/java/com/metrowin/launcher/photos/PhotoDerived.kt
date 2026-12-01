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
)

/**
 * The lists of every page: what is left out of the scan is never read further; what is in a category is on its own page only; the filter of kinds applies to what is left; the search
 * narrows what is shown. Pure and blocking: with many pictures it runs on another thread (see [PhotoPaging.SYNC_MAX]).
 */
internal fun derive(
    photos: List<Photo>, excluded: Set<String>, albums: List<HubAlbum>, category: PhotoCategory, query: String, today: LocalDate,
    memoriesOn: Boolean, duplicatesOn: Boolean, cameraFirst: Boolean, granularity: Granularity, albumSort: AlbumSort = AlbumSort.Name, monthName: (Int) -> String,
): Derived {
    val visible = Folders.visible(photos, excluded)
    val moved = HubAlbums.moved(albums, visible)
    val base = PhotoLibrary.only(if (moved.isEmpty()) visible else visible.filter { it.key !in moved }, category)
    val shown = PhotoLibrary.search(base, query.trim(), monthName)
    val index = PhotoIndex(PhotoLibrary.only(visible, category))
    return Derived(
        shown, AlbumSorts.folders(PhotoLibrary.albums(shown, cameraFirst), albumSort, cameraFirst), PhotoLibrary.favorites(shown), PhotoLibrary.sections(shown, granularity),
        if (memoriesOn) PhotoLibrary.memories(shown, today) else emptyList(),
        if (duplicatesOn) PhotoLibrary.duplicates(shown) else emptyList(),
        albums.associate { it.id to HubAlbums.photos(it, index) },
    )
}
