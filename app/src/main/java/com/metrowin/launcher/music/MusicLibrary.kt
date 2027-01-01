package com.metrowin.launcher.music

import java.text.Normalizer
import java.util.Locale

/** One song of the phone, as MediaStore lists it. [albumArtist] is empty when the file has none (then the artist stands for it). */
data class Track(
    val id: Long,
    val title: String,
    val artist: String = "",
    val albumArtist: String = "",
    val album: String = "",
    val albumId: Long = 0L,
    val durationMs: Long = 0L,
    /** The track number as stored: 1005 is the fifth track of disc 1 (see [number]). */
    val trackNo: Int = 0,
    val year: Int = 0,
    val addedAt: Long = 0L,
    /** The genre, empty when there is none (MediaStore gives it from Android 11). */
    val genre: String = "",
    /** The name of the file and the folder it is in, relative to the storage ("Music/Album/"), empty when the phone does not say; [size] in bytes. */
    val fileName: String = "",
    val folder: String = "",
    val size: Long = 0L,
) {
    /** The track number inside its disc. */
    val number: Int get() = trackNo % 1000

    /** The artist an album is filed under: the album artist when there is one (a compilation is "Various Artists", not forty names). */
    val owner: String get() = albumArtist.ifBlank { artist }
}

/** An album: the songs that share a name and an owner, in disc and track order. */
class MusicAlbum(val name: String, val artist: String, val albumId: Long, val tracks: List<Track>) {
    val key: String get() = "$name\u0000$artist"
    val year: Int get() = tracks.maxOfOrNull { it.year } ?: 0
    val durationMs: Long get() = tracks.sumOf { it.durationMs }
}

class MusicArtist(val name: String, val albums: Int, val tracks: Int)

/** What the Music hub shows from the list of songs: pure, so it is tested without a phone. A name that is empty is shown as "Unknown" by the screen. */
object MusicLibrary {
    private fun fold(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT)

    /** Names sort without case or accents, and the empty (unknown) one goes last. */
    private val byName = Comparator<String> { a, b ->
        when {
            a.isEmpty() && b.isEmpty() -> 0
            a.isEmpty() -> 1
            b.isEmpty() -> -1
            else -> fold(a).compareTo(fold(b))
        }
    }

    private val inAlbumOrder = compareBy<Track>({ it.trackNo / 1000 }, { it.number == 0 }, { it.number }, { fold(it.title) })

    fun albums(tracks: List<Track>): List<MusicAlbum> = tracks.groupBy { it.album to it.owner }
        .map { (key, list) -> MusicAlbum(key.first, key.second, list.firstOrNull { it.albumId != 0L }?.albumId ?: 0L, list.sortedWith(inAlbumOrder)) }
        .sortedWith(compareBy(byName) { a: MusicAlbum -> a.artist }.thenComparing(compareBy(byName) { a: MusicAlbum -> a.name }))

    fun artists(tracks: List<Track>): List<MusicArtist> = albums(tracks).groupBy { it.artist }
        .map { (name, albums) -> MusicArtist(name, albums.size, albums.sumOf { it.tracks.size }) }
        .sortedWith(compareBy(byName) { a: MusicArtist -> a.name })

    fun albumsOf(tracks: List<Track>, artist: String): List<MusicAlbum> = albums(tracks).filter { it.artist == artist }

    fun songs(tracks: List<Track>): List<Track> = tracks.sortedWith(compareBy(byName) { t: Track -> t.title })

    /** The songs in the order [sort] says: the newest, the year, the longest first; the name breaks a tie. */
    fun songs(tracks: List<Track>, sort: SortBy): List<Track> = when (sort) {
        SortBy.Name -> songs(tracks)
        SortBy.Added -> tracks.sortedWith(compareByDescending<Track> { it.addedAt }.thenComparing(compareBy(byName) { t: Track -> t.title }))
        SortBy.Year -> tracks.sortedWith(compareByDescending<Track> { it.year }.thenComparing(compareBy(byName) { t: Track -> t.title }))
        SortBy.Length -> tracks.sortedWith(compareByDescending<Track> { it.durationMs }.thenComparing(compareBy(byName) { t: Track -> t.title }))
    }

    /** The albums in the order [sort] says (by artist and name, the album added last, the newest year, the longest). */
    fun albums(tracks: List<Track>, sort: SortBy): List<MusicAlbum> {
        val all = albums(tracks)
        return when (sort) {
            SortBy.Name -> all
            SortBy.Added -> all.sortedByDescending { a -> a.tracks.maxOf { it.addedAt } }
            SortBy.Year -> all.sortedByDescending { it.year }
            SortBy.Length -> all.sortedByDescending { it.durationMs }
        }
    }

    /** The genres with how many songs each has, the biggest first; songs with no genre are not listed. */
    fun genres(tracks: List<Track>): List<Pair<String, Int>> = tracks.filter { it.genre.isNotBlank() }.groupBy { it.genre.trim() }
        .map { (name, list) -> name to list.size }.sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenComparing(compareBy(byName) { p: Pair<String, Int> -> p.first }))

    fun songsOfGenre(tracks: List<Track>, genre: String): List<Track> = songs(tracks.filter { it.genre.trim() == genre })

    /** The songs heard most, those never heard are left out; a tie goes to the one heard last. */
    fun mostPlayed(tracks: List<Track>, counts: com.metrowin.launcher.player.PlayCounts, max: Int = 50): List<Track> =
        tracks.filter { counts.count(it.id.toString()) > 0 }
            .sortedWith(compareByDescending<Track> { counts.count(it.id.toString()) }.thenByDescending { counts.last(it.id.toString()) }).take(max)

    /** The songs never heard (with the counter on), by name. */
    fun neverPlayed(tracks: List<Track>, counts: com.metrowin.launcher.player.PlayCounts): List<Track> = songs(tracks.filter { counts.count(it.id.toString()) == 0 })

    /**
     * Songs that look like the same one: the same title, artist and length to the second (no case, no accents). Each group has at least two, the biggest groups
     * first; a song with no title is never a copy of another one.
     */
    fun duplicates(tracks: List<Track>): List<List<Track>> = tracks.filter { it.title.isNotBlank() }
        .groupBy { Triple(fold(it.title), fold(it.artist), it.durationMs / 1000) }.values.filter { it.size > 1 }
        .map { list -> list.sortedBy { it.addedAt } }.sortedWith(compareByDescending<List<Track>> { it.size }.thenComparing(compareBy(byName) { l: List<Track> -> l.first().title }))

    /** The albums with the songs added last, newest first (the "new" page of the hub). */
    fun newAlbums(tracks: List<Track>, count: Int = 12): List<MusicAlbum> =
        albums(tracks).sortedByDescending { a -> a.tracks.maxOf { it.addedAt } }.take(count)

    /** The letter a name is listed under in the lists with a jump list: its first letter without accent, in capitals; "#" for a number, a sign or no name. */
    fun letterOf(name: String): String {
        val first = fold(name.trim()).firstOrNull() ?: return "#"
        return if (first.isLetter()) first.uppercaseChar().toString() else "#"
    }

    /** The songs added last, newest first. */
    fun recent(tracks: List<Track>, count: Int = 50): List<Track> = tracks.sortedByDescending { it.addedAt }.take(count)

    /** The songs whose title, artist or album holds every word of [query] (no case, no accents); an empty query is everything. */
    fun search(tracks: List<Track>, query: String): List<Track> {
        val words = fold(query).split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return tracks
        return tracks.filter { t ->
            val hay = fold("${t.title} ${t.artist} ${t.albumArtist} ${t.album}")
            words.all { it in hay }
        }
    }

    /** "3:07", or "1:02:09" for an hour or more; nothing for an unknown length. */
    fun duration(ms: Long): String {
        if (ms <= 0) return ""
        val total = ms / 1000
        val h = total / 3600
        val m = total % 3600 / 60
        val s = total % 60
        return if (h > 0) "%d:%02d:%02d".format(Locale.ROOT, h, m, s) else "%d:%02d".format(Locale.ROOT, m, s)
    }
}

/** What the songs and the albums are ordered by. */
enum class SortBy { Name, Added, Year, Length }
