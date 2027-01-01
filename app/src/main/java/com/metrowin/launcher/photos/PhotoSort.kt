package com.metrowin.launcher.photos

/** The order of the albums on the first page. */
enum class AlbumSort { Name, Recent, Size }

/** How big the pictures are when they are shared: [maxSide] is the longest side in pixels (0: as they are), [jpeg] the quality of the copy. */
enum class ShareQuality(val maxSide: Int, val jpeg: Int) { Original(0, 95), Medium(2048, 85), Small(1024, 80) }

/** The order of the albums as plain functions, so they are tested without a phone. */
object AlbumSorts {
    /** The folders of the phone in the order of [sort]; with [cameraFirst] the camera folder leads whatever the order. [Name] is the order [PhotoLibrary.albums] already gives. */
    fun folders(list: List<Album>, sort: AlbumSort, cameraFirst: Boolean): List<Album> = when (sort) {
        AlbumSort.Name -> list
        AlbumSort.Recent -> list.sortedWith(compareBy<Album>({ cameraFirst && !PhotoLibrary.isCamera(it.name) }, { -(it.photos.maxOfOrNull { p -> p.takenAt } ?: 0L) }))
        AlbumSort.Size -> list.sortedWith(compareBy<Album>({ cameraFirst && !PhotoLibrary.isCamera(it.name) }, { -it.photos.size }, { it.name.lowercase() }))
    }

    /** The albums of the hub in the order of [sort]; [photos] has the pictures of each, newest first. */
    fun hub(albums: List<HubAlbum>, photos: Map<String, List<Photo>>, sort: AlbumSort): List<HubAlbum> = when (sort) {
        AlbumSort.Name -> albums.sortedBy { it.name.lowercase() }
        AlbumSort.Recent -> albums.sortedByDescending { photos[it.id]?.firstOrNull()?.takenAt ?: it.created }
        AlbumSort.Size -> albums.sortedWith(compareBy<HubAlbum>({ -(photos[it.id]?.size ?: 0) }, { it.name.lowercase() }))
    }

    /** [list] with the picture the user chose as the cover ([cover] is its [Photo.key], 0 for none) first; the list as it is when that picture is not in it. */
    fun coverFirst(list: List<Photo>, cover: Long): List<Photo> {
        if (cover == 0L) return list
        val chosen = list.firstOrNull { it.key == cover } ?: return list
        return listOf(chosen) + list.filter { it !== chosen }
    }
}
