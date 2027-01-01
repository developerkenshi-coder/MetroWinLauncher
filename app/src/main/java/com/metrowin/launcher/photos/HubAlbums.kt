package com.metrowin.launcher.photos

import org.json.JSONArray
import org.json.JSONObject

/**
 * Where a picture of an album is looked for again when MediaStore gives it another number (the storage was scanned anew, the picture was
 * restored from the trash): [key] is [Photo.key], [path] the storage, folder and file name in lowercase.
 */
data class PhotoRef(val key: Long, val path: String)

/**
 * An album the user made in the hub, or a category. The pictures stay where they are on the phone: an album only lists them. [follows] are folders
 * (see [Folders.key]) whose pictures belong to it, whatever they hold now (that is the import of an album of another app); [members] are pictures put in by
 * hand; [hidden] are pictures of a followed folder the user took out (they are not deleted). A category ([AlbumKind.Category]) is an album whose pictures
 * leave the date page and the albums by folder: they were moved there.
 */
data class HubAlbum(
    val id: String,
    val name: String,
    val kind: AlbumKind = AlbumKind.Album,
    val follows: Set<String> = emptySet(),
    val members: List<PhotoRef> = emptyList(),
    val hidden: Set<Long> = emptySet(),
    val created: Long = 0,
    /** The picture the user chose for the cover ([Photo.key]); 0 for none. */
    val cover: Long = 0,
    /** The rules of a smart album: it lists what they match, whatever else it holds (no members, no folders). */
    val smart: SmartRule? = null,
    /** Its tile takes a whole row. */
    val big: Boolean = false,
    /** A line the user wrote about it. */
    val note: String = "",
    val order: AlbumOrder = AlbumOrder.Newest,
)

/** How the pictures of one album are listed. */
enum class AlbumOrder {
    Newest, Oldest, Largest, Name;

    fun sort(photos: List<Photo>): List<Photo> = when (this) {
        Newest -> photos
        Oldest -> photos.sortedBy { it.takenAt }
        Largest -> photos.sortedByDescending { it.bytes }
        Name -> photos.sortedBy { it.name.lowercase() }
    }
}

enum class AlbumKind { Album, Category }

/**
 * What a smart album asks of a picture: the [category] (all, pictures, videos, GIFs), where it [source]s from (see [SmartRules.sourceKey]; empty for anywhere), how recent it is ([days], 0 for any
 * time) and how big ([minMb], 0 for any size).
 */
data class SmartRule(val category: PhotoCategory = PhotoCategory.All, val source: String = "", val days: Int = 0, val minMb: Int = 0)

object SmartRules {
    const val CAMERA = "camera"
    const val SCREENSHOTS = "screenshots"
    const val DOWNLOADS = "downloads"
    const val APPS = "apps"
    private const val DAY_MS = 86_400_000L

    /** The word a folder is known by in a rule. */
    fun sourceKey(info: SourceInfo): String = when (info.kind) {
        SourceInfo.Kind.Camera -> CAMERA
        SourceInfo.Kind.Screenshots -> SCREENSHOTS
        SourceInfo.Kind.Downloads -> DOWNLOADS
        SourceInfo.Kind.App -> APPS
        SourceInfo.Kind.Other -> "other"
    }

    fun matches(photo: Photo, rule: SmartRule, now: Long, sourceOf: (Photo) -> String): Boolean =
        rule.category.matches(photo) &&
            (rule.source.isEmpty() || sourceOf(photo) == rule.source) &&
            (rule.days <= 0 || photo.takenAt >= now - rule.days * DAY_MS) &&
            (rule.minMb <= 0 || photo.bytes >= rule.minMb * 1024L * 1024L)

    /** The pictures of [pool] that match [rule], newest first. The kind of each folder is told once ([sources] by folder key). */
    fun photos(rule: SmartRule, pool: List<Photo>, now: Long, sources: Map<String, String>): List<Photo> =
        pool.filter { matches(it, rule, now) { p -> sources[p.folder].orEmpty() } }.sortedByDescending { it.takenAt }

    /** The kind of every folder of [photos], by folder key. */
    fun sourcesOf(photos: List<Photo>): Map<String, String> = Folders.list(photos).associate { it.key to sourceKey(it.source) }
}

/** What an import did: [albums] is the new list, [created] the albums made, [skipped] the names of folders that an album followed already. */
data class ImportResult(val albums: List<HubAlbum>, val created: List<HubAlbum>, val skipped: List<String>)

/** The albums of the hub as plain functions, so that what is in an album, what an import makes and how an album follows its folder are tested without a phone. */
object HubAlbums {
    fun pathOf(photo: Photo): String = photo.pathKey

    fun refOf(photo: Photo) = PhotoRef(photo.key, pathOf(photo))

    /** The pictures of [album] among [all], newest first, each once: the ones of the folders it follows (less the hidden ones) and the members that are still on the phone. */
    fun photos(album: HubAlbum, all: List<Photo>): List<Photo> = photos(album, PhotoIndex(all))

    /** The same with the index of the pictures made once for every album of a page. */
    fun photos(album: HubAlbum, index: PhotoIndex): List<Photo> {
        val out = LinkedHashMap<Long, Photo>()
        if (album.follows.isNotEmpty()) index.all.forEach { if (it.key !in album.hidden && it.folder in album.follows) out[it.key] = it }
        album.members.forEach { ref -> resolve(ref, index.byKey, index.byPath)?.let { out[it.key] = it } }
        return out.values.sortedByDescending { it.takenAt }
    }

    private fun resolve(ref: PhotoRef, byKey: Map<Long, Photo>, byPath: Map<String, Photo>): Photo? {
        // The exact file first; then the same number when it is still the same file moved to another folder or renamed in its folder (the gallery apps do both). A picture of another folder and
        // another name under that number is not it: MediaStore numbers again after its database was wiped.
        ref.path.takeIf { it.isNotEmpty() }?.let(byPath::get)?.let { return it }
        val same = byKey[ref.key] ?: return null
        val now = pathOf(same)
        if (ref.path.isEmpty() || now.isEmpty() || now == ref.path) return same
        return same.takeIf { now.substringBeforeLast('/') == ref.path.substringBeforeLast('/') || now.substringAfterLast('/') == ref.path.substringAfterLast('/') }
    }

    /**
     * [album] with the references of its members brought up to date: a picture that came back under another number is written under it. A member that is not found stays
     * (the card may be out, the picture may be in the trash of the app and come back).
     */
    fun reconcile(album: HubAlbum, all: List<Photo>): HubAlbum {
        if (album.members.isEmpty()) return album
        val byKey = all.associateBy { it.key }
        val byPath = all.filter { pathOf(it).isNotEmpty() }.associateBy(::pathOf)
        val now = album.members.map { ref -> resolve(ref, byKey, byPath)?.let(::refOf) ?: ref }.distinctBy { it.key }
        return if (now == album.members) album else album.copy(members = now)
    }

    /** [album] with [photos] added (once each; a hidden one is shown again). */
    fun add(album: HubAlbum, photos: List<Photo>): HubAlbum {
        val keys = photos.map { it.key }.toSet()
        val known = album.members.map { it.key }.toSet()
        return album.copy(members = album.members + photos.filter { it.key !in known }.distinctBy { it.key }.map(::refOf), hidden = album.hidden - keys)
    }

    /** [album] without [photos]; one that comes through a followed folder is hidden, not deleted. */
    fun remove(album: HubAlbum, photos: List<Photo>): HubAlbum {
        val keys = photos.map { it.key }.toSet()
        val viaFolder = photos.filter { Folders.key(it) in album.follows }.map { it.key }.toSet()
        return album.copy(members = album.members.filter { it.key !in keys }, hidden = album.hidden + viaFolder)
    }

    /** A name not taken by any of [taken] (case ignored): "Trip", "Trip (2)", "Trip (3)". */
    fun uniqueName(name: String, taken: Collection<String>): String {
        val clean = name.trim().ifEmpty { "Album" }
        val used = taken.map { it.lowercase() }.toSet()
        if (clean.lowercase() !in used) return clean
        return generateSequence(2) { it + 1 }.map { "$clean ($it)" }.first { it.lowercase() !in used }
    }

    /**
     * The albums after importing [folders]: one new album for each, named as the folder and following it. A folder that an album follows already is not imported again
     * (and nothing is changed) however many times it is chosen. [idOf] makes the id of a new album.
     */
    fun import(existing: List<HubAlbum>, folders: List<Folder>, now: Long, idOf: () -> String): ImportResult {
        var albums = existing
        val created = ArrayList<HubAlbum>()
        val skipped = ArrayList<String>()
        for (folder in folders.distinctBy { it.key }) {
            if (albums.any { folder.key in it.follows }) { skipped += folder.name; continue }
            val album = HubAlbum(idOf(), uniqueName(folder.name, albums.map { it.name }), follows = setOf(folder.key), created = now)
            albums = albums + album
            created += album
        }
        return ImportResult(albums, created, skipped)
    }

    /** The pictures that are in a category, so that they leave the date page and the albums by folder. */
    fun moved(albums: List<HubAlbum>, all: List<Photo>): Set<Long> {
        val categories = albums.filter { it.kind == AlbumKind.Category }
        if (categories.isEmpty()) return emptySet()
        val index = PhotoIndex(all)
        return categories.flatMapTo(HashSet()) { a -> photos(a, index).map { it.key } }
    }
}

/** The pictures looked up by number and by place, made when first asked and then shared by every album of a page. */
class PhotoIndex(val all: List<Photo>) {
    val byKey: Map<Long, Photo> by lazy(LazyThreadSafetyMode.NONE) { all.associateBy { it.key } }
    val byPath: Map<String, Photo> by lazy(LazyThreadSafetyMode.NONE) { all.filter { it.pathKey.isNotEmpty() }.associateBy { it.pathKey } }
}

/** The albums and the excluded folders as text kept in a file of the app. */
object HubCodec {
    fun encode(albums: List<HubAlbum>, excluded: Set<String>): String = JSONObject()
        .put("v", 1)
        .put("excluded", JSONArray(excluded.sorted()))
        .put(
            "albums",
            JSONArray(
                albums.map { a ->
                    JSONObject().put("id", a.id).put("name", a.name).put("kind", a.kind.name).put("created", a.created).put("cover", a.cover).put("big", a.big).put("note", a.note).put("order", a.order.name)
                        .also { o -> a.smart?.let { r -> o.put("smart", JSONObject().put("cat", r.category.name).put("src", r.source).put("days", r.days).put("mb", r.minMb)) } }
                        .put("follows", JSONArray(a.follows.sorted()))
                        .put("hidden", JSONArray(a.hidden.sorted()))
                        .put("members", JSONArray(a.members.map { JSONObject().put("k", it.key).put("p", it.path) }))
                },
            ),
        ).toString()

    /** What [encode] wrote; text that is not valid gives nothing, and an album that is broken is left out. */
    fun decode(text: String): Pair<List<HubAlbum>, Set<String>> = runCatching {
        val root = JSONObject(text)
        val excluded = root.optJSONArray("excluded")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }.orEmpty()
        val list = root.optJSONArray("albums")
        val albums = (0 until (list?.length() ?: 0)).mapNotNull { i ->
            runCatching {
                val o = list!!.getJSONObject(i)
                HubAlbum(
                    o.getString("id"), o.getString("name"), runCatching { AlbumKind.valueOf(o.optString("kind")) }.getOrDefault(AlbumKind.Album),
                    o.optJSONArray("follows")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }.orEmpty(),
                    o.optJSONArray("members")?.let { a -> (0 until a.length()).map { PhotoRef(a.getJSONObject(it).getLong("k"), a.getJSONObject(it).optString("p")) } }.orEmpty(),
                    o.optJSONArray("hidden")?.let { a -> (0 until a.length()).map { a.getLong(it) }.toSet() }.orEmpty(),
                    o.optLong("created"), o.optLong("cover"),
                    o.optJSONObject("smart")?.let { r -> SmartRule(runCatching { PhotoCategory.valueOf(r.optString("cat")) }.getOrDefault(PhotoCategory.All), r.optString("src"), r.optInt("days"), r.optInt("mb")) },
                    o.optBoolean("big"), o.optString("note"), runCatching { AlbumOrder.valueOf(o.optString("order")) }.getOrDefault(AlbumOrder.Newest),
                )
            }.getOrNull()
        }
        albums to excluded
    }.getOrDefault(emptyList<HubAlbum>() to emptySet())
}
