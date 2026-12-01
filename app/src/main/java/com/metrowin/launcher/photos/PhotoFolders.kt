package com.metrowin.launcher.photos

/** What made a folder of pictures: [app] is the name of the app when it can be told (a brand, never translated), else the [kind] says what the folder is. */
data class SourceInfo(val kind: Kind, val app: String? = null) {
    enum class Kind { Camera, Screenshots, Downloads, App, Other }
}

/**
 * Names the app behind a folder of MediaStore. Android has no list of "albums of the gallery app": the albums of Google Photos, Samsung
 * Gallery and the others are folders, and all that is known about one is its path, its name and (Android 10 and later, when the app that
 * wrote the files lets it be seen) the package that wrote them. The answer is a guess from those three, best first: a package in the path
 * (`Android/media/com.whatsapp/...`), the package that owns the files, then the words of the folder.
 */
object SourceApps {
    private val packages = mapOf(
        "com.whatsapp" to "WhatsApp", "com.whatsapp.w4b" to "WhatsApp Business", "org.telegram.messenger" to "Telegram", "org.thunderdog.challegram" to "Telegram X",
        "com.instagram.android" to "Instagram", "com.facebook.katana" to "Facebook", "com.facebook.orca" to "Messenger", "com.snapchat.android" to "Snapchat",
        "com.zhiliaoapp.musically" to "TikTok", "com.ss.android.ugc.trill" to "TikTok", "com.twitter.android" to "X", "com.pinterest" to "Pinterest",
        "org.thoughtcrime.securesms" to "Signal", "com.viber.voip" to "Viber", "jp.naver.line.android" to "LINE", "com.reddit.frontpage" to "Reddit",
        "com.google.android.apps.photos" to "Google Photos", "com.google.android.apps.nbu.files" to "Files by Google", "com.google.android.GoogleCamera" to "Pixel Camera",
        "com.sec.android.gallery3d" to "Samsung Gallery", "com.samsung.android.gallery" to "Samsung Gallery", "com.sec.android.app.camera" to "Samsung Camera",
        "com.miui.gallery" to "Xiaomi Gallery", "com.android.camera" to "Xiaomi Camera", "com.oneplus.gallery" to "OnePlus Gallery", "com.oplus.gallery" to "OnePlus Gallery",
        "com.coloros.gallery3d" to "OPPO Gallery", "com.huawei.photos" to "Huawei Gallery", "com.android.gallery3d" to "Gallery", "com.motorola.cn.gallery" to "Motorola Gallery",
        "com.niksoftware.snapseed" to "Snapseed", "com.adobe.lrmobile" to "Lightroom", "com.google.android.apps.camera" to "Camera",
    )

    private val cameraPackages = setOf("com.google.android.GoogleCamera", "com.sec.android.app.camera", "com.android.camera", "com.google.android.apps.camera")

    /** Folder words (lowercase) and the app they stand for, the first that is part of a segment of the path wins. */
    private val words = listOf(
        "whatsapp" to "WhatsApp", "instagram" to "Instagram", "telegram" to "Telegram", "messenger" to "Messenger", "facebook" to "Facebook", "snapchat" to "Snapchat",
        "tiktok" to "TikTok", "twitter" to "X", "pinterest" to "Pinterest", "signal" to "Signal", "viber" to "Viber", "reddit" to "Reddit",
        "google photos" to "Google Photos", "snapseed" to "Snapseed", "lightroom" to "Lightroom",
    )

    private val androidMedia = Regex("^Android/(?:media|data)/([^/]+)/", RegexOption.IGNORE_CASE)

    fun of(path: String, bucketName: String, owner: String): SourceInfo {
        val clean = path.trim('/')
        androidMedia.find("$clean/")?.groupValues?.get(1)?.let { pkg -> packages[pkg]?.let { return SourceInfo(SourceInfo.Kind.App, it) } }
        if (owner.isNotEmpty() && owner in cameraPackages) return SourceInfo(SourceInfo.Kind.Camera, packages[owner])
        val low = clean.lowercase()
        val segments = low.split('/').filter { it.isNotEmpty() } + bucketName.lowercase()
        words.firstOrNull { (word, _) -> segments.any { word in it } }?.let { return SourceInfo(SourceInfo.Kind.App, it.second) }
        // The generic folders (the camera, the screenshots) are named by what they are; a package that owns them only adds its name.
        val kind = when {
            low == "dcim" || segments.any { it == "camera" || it == "camera roll" || it == "100andro" || it.startsWith("100media") } -> SourceInfo.Kind.Camera
            segments.any { it.startsWith("screenshot") || it.startsWith("screen record") || it == "screenrecorder" } -> SourceInfo.Kind.Screenshots
            segments.any { it == "download" || it == "downloads" } -> SourceInfo.Kind.Downloads
            else -> null
        }
        val app = owner.takeIf { it.isNotEmpty() }?.let { packages[it] }
        if (kind != null) return SourceInfo(kind, app)
        return if (app != null) SourceInfo(SourceInfo.Kind.App, app) else SourceInfo(SourceInfo.Kind.Other)
    }

}

/** One folder of pictures and videos of the phone, the unit of the import of albums. [key] is the same for the same folder whatever its photos do. */
data class Folder(
    val key: String,
    val name: String,
    val path: String,
    val volume: String,
    val images: Int,
    val videos: Int,
    val bytes: Long,
    val newest: Long,
    val cover: Photo,
    val source: SourceInfo,
) {
    val count get() = images + videos
}

object Folders {
    /** The folder of [photo]: its storage and path (lowercase), or on a phone that does not tell the path (before Android 10) MediaStore's number for the folder. */
    fun key(photo: Photo): String = photo.folder

    internal fun compute(photo: Photo): String {
        val where = if (photo.path.isNotEmpty()) photo.path.trim('/').lowercase() else "#" + (photo.bucketId.takeIf { it != 0L }?.toString() ?: photo.album.lowercase())
        return "${photo.volume}:$where"
    }

    /** True when [photo] is in a folder in [excluded], or in a folder inside one. */
    fun excluded(photo: Photo, excluded: Set<String>): Boolean {
        if (excluded.isEmpty()) return false
        val key = key(photo)
        return excluded.any { key == it || key.startsWith("$it/") }
    }

    fun visible(photos: List<Photo>, excluded: Set<String>): List<Photo> = if (excluded.isEmpty()) photos else photos.filterNot { excluded(it, excluded) }

    /** The folders of [photos], the camera first, then by name. */
    fun list(photos: List<Photo>): List<Folder> =
        photos.groupBy(::key).map { (key, list) ->
            val first = list.first()
            val cover = list.maxByOrNull { it.takenAt } ?: first
            val name = first.album.ifEmpty { first.path.trim('/').substringAfterLast('/') }
            Folder(
                key, name, first.path.trim('/'), first.volume, list.count { !it.video }, list.count { it.video }, list.sumOf { it.bytes }, cover.takenAt, cover,
                SourceApps.of(first.path, first.album, list.firstNotNullOfOrNull { it.owner.takeIf(String::isNotEmpty) }.orEmpty()),
            )
        }.sortedWith(compareBy<Folder>({ it.source.kind != SourceInfo.Kind.Camera }, { it.name.lowercase() }, { it.key }))
}
