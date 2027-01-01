package com.metrowin.launcher.data

/** The gallery apps of the phone: their tiles on Start turn the pictures of the phone, like the Photos tile. */
object GalleryApps {
    /** Galleries that do not always announce themselves with the gallery category. */
    private val known = listOf(
        "com.google.android.apps.photos", "com.sec.android.gallery3d", "com.miui.gallery", "com.vivo.gallery", "com.android.bbkgallery", "com.vivo.album", "com.android.gallery3d",
        "com.coloros.gallery3d", "com.oplus.gallery", "com.oneplus.gallery", "com.huawei.photos", "com.motorola.gallery", "com.nothing.gallery",
        "org.fossify.gallery", "com.simplemobiletools.gallery.pro",
    )

    /** True for the package of a gallery app (Google Photos, Samsung Gallery, the album of vivo, Xiaomi, OnePlus...): the ones listed, and any whose name says gallery or photos. */
    fun matches(packageName: String): Boolean {
        val name = packageName.lowercase(java.util.Locale.ROOT)
        return name in known || name.contains("gallery") || name.endsWith(".photos") || name.endsWith(".album")
    }
}
