package com.metrowin.launcher.photos

/** An album of the hub is a real folder of the phone, so that every gallery and every file picker shows it. This says what has to move for that to be true. */
object AlbumFolders {
    /** [photo] goes into [dir]; [copy] when another album already holds the file where it is. */
    data class Shift(val albumId: String, val photo: Photo, val dir: String, val copy: Boolean)

    /** Where a picture taken out of an album goes. */
    const val CAMERA = "DCIM/Camera/"

    /** Smart albums and categories stay lists of the hub. */
    fun real(album: HubAlbum) = album.kind == AlbumKind.Album && album.smart == null

    private fun safe(name: String) = name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().trim('.').ifEmpty { "Album" }

    fun dirOf(name: String) = "Pictures/${safe(name)}/"

    fun keyOf(volume: String, dir: String) = "$volume:${dir.trim('/').lowercase()}"

    /** The folders the hub made for the album, not the ones of other apps it was imported from: only their files may be moved out or renamed. */
    fun own(album: HubAlbum): Set<String> {
        val name = safe(album.name).lowercase()
        val mine = setOf("pictures/$name", "pictures/metrowin/$name", "movies/metrowin/$name")
        return album.follows.filterTo(HashSet()) { it.substringAfter(':') in mine }
    }

    /** The members of the albums that are not yet inside a folder of their album. */
    fun plan(albums: List<HubAlbum>, all: List<Photo>): List<Shift> {
        val index = PhotoIndex(all)
        val real = albums.filter(::real)
        val taken = HashSet<Long>()
        return real.flatMap { album ->
            // A folder the album follows already, when pictures may be written there; else one with its name.
            val followed = all.firstOrNull { Folders.key(it) in album.follows && writable(it.path) }?.path
            HubAlbums.photos(album.copy(follows = emptySet()), index).filter { Folders.key(it) !in album.follows }.map { photo ->
                val held = !taken.add(photo.key) || real.any { it.id != album.id && Folders.key(photo) in it.follows }
                Shift(album.id, photo, followed ?: dirOf(album.name), held)
            }
        }
    }

    /** MediaStore takes pictures and videos under DCIM and Pictures, not anywhere. */
    private fun writable(path: String) = path.startsWith("DCIM/", true) || path.startsWith("Pictures/", true)
}
