package com.metrowin.launcher.photos

import androidx.compose.runtime.key
import com.metrowin.launcher.ui.actioncenter.MetroToast
import android.Manifest
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.IntentSender
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.lifecycle.lifecycleScope
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.components.windowClass
import com.metrowin.launcher.ui.mini.MiniActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The Photo hub: the pictures and videos of the phone by album, by day, the favourites (and the memories and the duplicates), with a viewer
 * (zoom, swipe, share, delete, mark, info, slideshow), albums and categories of the user, albums imported from other apps, a trash that keeps what is deleted for a month and a
 * vault sealed behind the lock screen of the phone. Reading is from MediaStore; a video starts in the player of the launcher; deleting asks Android to delete after the picture
 * is safe in the trash of the hub (see [PhotoTrash]); marking goes through the dialog of Android, which asks the user first.
 */
/** The part of a wide window the viewer takes when it sits beside the hub. */
private const val SIDE_PANE = 0.6f

class PhotosActivity : MiniActivity() {
    private val hub by lazy { PhotoHub(applicationContext) }

    /** The vault shuts when the screen turns off, wherever the hub is. */
    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) { handler.removeCallbacks(shutLater); hub.lock(); PhotoVaultProvider.clear() }
    }

    /** A picture another app asked for (when the user turned that on, see [PhotoOpenWith]); shown once the list is read, then forgotten. */
    private var incoming by mutableStateOf<Uri?>(null)

    private var incomingType: String? = null

    /** The hub was started only to show one picture: closing it leaves the hub too. */
    private var viewOnly = false

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        incoming = PhotoOpenWith.viewed(intent)
        incomingType = intent.type
        viewOnly = incoming != null
    }

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        incoming = PhotoOpenWith.viewed(intent)
        incomingType = intent.type
        viewOnly = incoming != null
        hub.scope = lifecycleScope
        ContextCompat.registerReceiver(this, screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val shutLater = Runnable { hub.lock() }

    override fun onStart() {
        super.onStart()
        handler.removeCallbacks(shutLater)
        // Back from the player: a video of the vault that was playing stops being readable.
        PhotoVaultProvider.clear()
    }

    override fun onStop() {
        super.onStop()
        // Leaving the screen (the home button, another app, the recents) shuts the vault: at once, after the time the user chose, or only when the screen turns off.
        val grace = getSharedPreferences(PhotoPrefs.FILE, MODE_PRIVATE).getInt("vault_grace", 0)
        when {
            grace == 0 -> hub.lock()
            grace > 0 -> handler.postDelayed(shutLater, grace * 1000L)
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(shutLater)
        runCatching { unregisterReceiver(screenOff) }
        hub.lock()
        super.onDestroy()
    }

    @Composable
    override fun Content() {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val prefs = rememberPhotoPrefs()
        var access by remember { mutableStateOf(accessOf(context)) }
        val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { access = accessOf(context) }
        var photos by remember { mutableStateOf<List<Photo>?>(null) }
        // How many pictures the hub may hold (by the memory of the phone, or what the user chose), what the user asked for beyond that, and whether the cap was reached (so there may be more).
        val memory = remember { context.getSystemService(android.app.ActivityManager::class.java) }
        val base = PhotoPaging.cap(prefs.maxItems, memory?.memoryClass ?: 128, memory?.isLowRamDevice == true)
        var extra by remember { mutableIntStateOf(0) }
        val cap = base + extra
        var more by remember { mutableStateOf(false) }
        var lastCap by remember { mutableIntStateOf(0) }
        var reload by remember { mutableIntStateOf(0) }
        // The picture on show in the viewer (by number: the list changes under it when a picture is deleted).
        var viewing by remember { mutableStateOf<Long?>(null) }
        // Where the small picture of it was, so the viewer grows out of that place.
        var viewingFrom by remember { mutableStateOf<Rect?>(null) }
        var pickInto by remember { mutableStateOf<String?>(null) }
        var external by remember { mutableStateOf<Uri?>(null) }
        var editing by remember { mutableStateOf<Photo?>(null) }

        // The dialogs of Android: the answer goes to whoever asked.
        var answer by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }
        val system = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            val to = answer
            answer = null
            to?.invoke(result.resultCode == Activity.RESULT_OK)
        }
        // The lock screen, on a phone before Android 10 (later ones have the dialog of the platform).
        val keyguard = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { VaultAuth.legacyResult(it.resultCode == Activity.RESULT_OK) }
        // The passphrase waits here while the person picks the file of the backup (the system screen that picks it comes back with the address only).
        var passphrase by remember { mutableStateOf("") }
        val saveBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
            val pass = passphrase
            passphrase = ""
            if (uri != null) hub.backup(uri, pass)
        }
        val openBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            val pass = passphrase
            passphrase = ""
            if (uri != null) hub.restoreBackup(uri, pass)
        }
        // The camera writes into a file of the cache of the app, never into the gallery; the file is sealed into the vault and deleted.
        var shot by remember { mutableStateOf<Pair<java.io.File, Boolean>?>(null) }
        var afterCamera by remember { mutableStateOf<(() -> Unit)?>(null) }
        val shotDone = { ok: Boolean ->
            val taken = shot
            shot = null
            if (taken != null) if (ok) hub.sealShot(taken.first, taken.second) else taken.first.delete()
        }
        val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { shotDone(it) }
        val captureVideo = rememberLauncherForActivityResult(ActivityResultContracts.CaptureVideo()) { shotDone(it) }
        val cameraAccess = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val go = afterCamera
            afterCamera = null
            if (granted) go?.invoke() else MetroToast.show(context, R.string.hf_shoot_no_camera)
        }
        fun shoot(video: Boolean) {
            val folder = java.io.File(context.cacheDir, "shared").apply { mkdirs() }
            val file = java.io.File(folder, "vault-shot-${System.currentTimeMillis()}.${if (video) "mp4" else "jpg"}")
            val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", file)
            shot = file to video
            runCatching { if (video) captureVideo.launch(uri) else takePicture.launch(uri) }.onFailure { shot = null; file.delete(); MetroToast.show(context, R.string.hf_shoot_failed) }
        }
        // The place of a picture is hidden by Android unless the app may see it; the scan runs after the question either way (without the answer it only finds the looks).
        var toScan by remember { mutableStateOf<List<Photo>?>(null) }
        val locationAccess = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            val list = toScan
            toScan = null
            if (list != null) hub.scan(list)
        }
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
            val into = pickInto
            pickInto = null
            if (into != null && uris.isNotEmpty()) hub.addPicked(into, uris)
        }
        DisposableEffect(hub) {
            hub.system = { sender: IntentSender, to: (Boolean) -> Unit ->
                answer = to
                system.launch(IntentSenderRequest.Builder(sender).build())
            }
            hub.authenticate = { to ->
                VaultAuth.authenticate(this@PhotosActivity, context.getString(R.string.hf_vault_auth_title), context.getString(R.string.hf_vault_auth_subtitle), { keyguard.launch(it) }, to)
            }
            hub.onChanged = { reload++ }
            onDispose { hub.system = { _, to -> to(false) }; hub.authenticate = { it(false) }; hub.onChanged = {} }
        }
        // Nothing of the vault is shown in the recents or in a screenshot while it is open.
        LaunchedEffect(hub.vault.open) {
            if (hub.vault.open) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        LaunchedEffect(Unit) {
            hub.startTrash()
            PhotoTrash.schedule(context.applicationContext)
        }

        // A picture that is taken or removed while the hub is open shows up: the observer asks for a new reading, a moment after the last change.
        DisposableEffect(Unit) {
            val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) { reload++ }
            }
            context.contentResolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, observer)
            context.contentResolver.registerContentObserver(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, observer)
            onDispose { context.contentResolver.unregisterContentObserver(observer) }
        }
        // The first piece (a few hundred) is shown as soon as it is read; the rest follows in growing pieces while the page is already in use. A change of the gallery reads again what is held.
        LaunchedEffect(access.any, reload, cap) {
            if (!access.any) return@LaunchedEffect
            if (reload > 0) delay(400)
            val held = photos?.size ?: 0
            val target = PhotoPaging.target(held, cap, capGrew = cap != lastCap)
            lastCap = cap
            val strings = HashMap<String, String>()
            val seen = HashSet<Long>()
            val got = ArrayList<Photo>(target)
            var images = 0
            var videos = 0
            var shownAt = 0L
            while (got.size < target) {
                val size = PhotoPaging.nextPage(got.size, target)
                if (size <= 0) break
                val page = withContext(Dispatchers.IO) { PhotoReader.readPage(context, images, videos, size, strings) }
                images += page.images
                videos += page.videos
                // A picture added while the pieces were read moves the next one: it is not taken twice.
                page.photos.forEach { if (seen.add(it.key)) got += it }
                // Nothing is shown that is smaller than what is already on screen, and the list is not rebuilt more than four times a second.
                val now = android.os.SystemClock.uptimeMillis()
                if (got.size > held && now - shownAt >= 250) { photos = ArrayList(got); shownAt = now }
                if (page.images < size && page.videos < size) break
                kotlinx.coroutines.yield()
            }
            photos = got
            more = got.size >= cap
        }

        val actions = PhotoActions(
            share = { list -> scope.launch { share(context, list, prefs[PhotoOption.StripMetadata], prefs.shareQuality) } },
            delete = { list -> hub.delete(list) },
            favorite = { list, on -> favorite(context, list, on) { sender -> answer = {}; system.launch(IntentSenderRequest.Builder(sender).build()) } },
            loadMore = if (more) ({ extra += base }) else null,
            partial = access.partial,
            selectMore = { ask.launch(permissions()) },
            backup = { pass -> passphrase = pass; saveBackup.launch("metrowin-photos-${java.time.LocalDate.now()}.zip") },
            restoreBackup = { pass -> passphrase = pass; openBackup.launch(arrayOf("application/zip", "application/octet-stream")) },
            scan = { list ->
                if (Build.VERSION.SDK_INT >= 29 && ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_MEDIA_LOCATION) != PackageManager.PERMISSION_GRANTED) { toScan = list; locationAccess.launch(Manifest.permission.ACCESS_MEDIA_LOCATION) }
                else hub.scan(list)
            },
            allowLocation = { if (Build.VERSION.SDK_INT >= 29) locationAccess.launch(Manifest.permission.ACCESS_MEDIA_LOCATION) },
            shootToVault = { video ->
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) shoot(video)
                else { afterCamera = { shoot(video) }; cameraAccess.launch(Manifest.permission.CAMERA) }
            },
            pickInto = { id ->
                pickInto = id
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
            },
        )
        val all = remember(photos) { photos.orEmpty().sortedByDescending { it.takenAt } }
        LaunchedEffect(incoming, photos, access.any) {
            val uri = incoming ?: return@LaunchedEffect
            val video = PhotoOpenWith.isVideo(uri.toString(), incomingType)
            val id = if (video) PhotoOpenWith.videoId(uri.toString()) else PhotoOpenWith.mediaId(uri.toString())
            // A picture of the gallery opens in the viewer, among the others, as soon as the list is read; any other address is shown as it is.
            if (id != null && access.any && photos == null) return@LaunchedEffect
            incoming = null
            if (video) {
                // A video starts in the player, with the videos of the hub as its queue when it is one of them, alone when it is not.
                val videos = Folders.visible(all, hub.excluded).filter { it.video }
                val at = videos.indexOfFirst { it.id == id }
                if (id != null && at >= 0) PhotoVideo.play(context, videos, at)
                else {
                    val item = withContext(Dispatchers.IO) { com.metrowin.launcher.player.PlayItems.of(context, uri, null, true) }
                    com.metrowin.launcher.player.PlayItems.open(context, listOf(item), 0)
                }
                if (viewOnly) finish()
            } else if (id != null && all.any { it.id == id && !it.video }) { viewing = id; viewingFrom = null } else external = uri
        }
        var picks by remember { mutableIntStateOf(0) }
        Box(Modifier.fillMaxSize()) {
            val paned = viewing != null && prefs[PhotoOption.SidePane] && windowClass().isWide
            Box(if (paned) Modifier.fillMaxHeight().fillMaxWidth(1f - SIDE_PANE) else Modifier.fillMaxSize()) {
            PhotosScreen(
                photos, needsPermission = !access.any, onAllow = { ask.launch(permissions()) }, prefs = prefs, actions = actions, hub = hub,
                onOpen = { photo, from ->
                    if (photo.video) {
                        // One place starts a video: the player of the launcher, with the videos of the hub as its queue.
                        val videos = Folders.visible(all, hub.excluded).filter { it.video }
                        PhotoVideo.play(context, videos, videos.indexOfFirst { it.key == photo.key })
                    } else { viewing = photo.id; viewingFrom = from; picks++ }
                },
            )
            }
            // The viewer pages through pictures only; the folders left out are not part of it.
            val list = remember(all, hub.excluded) { Folders.visible(all, hub.excluded).filter { !it.video } }
            if (viewing != null && list.isNotEmpty()) {
                // On a wide screen the viewer takes the right part and the hub stays at its side (the hub is squeezed by the same width, below).
                val side = prefs[PhotoOption.SidePane] && windowClass().isWide
                Box(if (side) Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(SIDE_PANE) else Modifier.fillMaxSize()) {
                // The viewer keeps its own page: a picture touched in the hub beside it makes a new one, on that picture.
                key(picks) { PhotoViewer(
                    list, start = list.indexOfFirst { it.id == viewing }.coerceAtLeast(0), onClose = { viewing = null; if (viewOnly) finish() }, from = viewingFrom, prefs = prefs,
                    onShare = { actions.share(listOf(it)) },
                    onDelete = { actions.delete(listOf(it)) },
                    onFavorite = { photo, on -> actions.favorite(listOf(photo), on) },
                    onWallpaper = { wallpaper(context, it) },
                    onEdit = { editing = it },
                    onRename = hub::renameFile,
                    onStartBackground = { com.metrowin.launcher.data.StartBackgroundRequest.uri.value = PhotoReader.uriOf(it); MetroToast.show(context, R.string.hf_start_bg_done) },
                ) }
                }
            }
            editing?.let { photo -> PhotoEditor(photo) { editing = null } }
            external?.let { uri -> ExternalImage(uri) { external = null; if (viewOnly) finish() } }
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        PhotoThumbs.trim(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) FullCache.clear()
    }

    /** What the user let the hub read: [any] is access to at least some pictures or videos; [partial] is the Android 14 choice "only the ones I pick". */
    private class Access(val any: Boolean, val partial: Boolean)

    private companion object {
        fun permissions(): Array<String> = when {
            // From Android 14 the user may share only some pictures and videos: that is access too.
            Build.VERSION.SDK_INT >= 34 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
            Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
            // Before Android 10 deleting a picture of another app takes the permission to write the storage as well.
            Build.VERSION.SDK_INT <= 28 -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)
            else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }

        private fun granted(context: Context, permission: String) = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

        fun accessOf(context: Context): Access {
            val any = permissions().any { granted(context, it) }
            val full = Build.VERSION.SDK_INT < 34 || granted(context, Manifest.permission.READ_MEDIA_IMAGES) || granted(context, Manifest.permission.READ_MEDIA_VIDEO)
            val partial = Build.VERSION.SDK_INT >= 34 && !full && granted(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
            return Access(any, partial)
        }

        fun uris(list: List<Photo>) = list.map { PhotoReader.uriOf(it) }

        /** The system share sheet; with [strip] the pictures go as copies without metadata (made away from the screen); videos go as they are. */
        suspend fun share(context: Context, list: List<Photo>, strip: Boolean, quality: ShareQuality = ShareQuality.Original) {
            val streams: List<Uri> = if ((strip || quality != ShareQuality.Original) && list.any { !it.video }) {
                val copies = withContext(Dispatchers.IO) { runCatching { strippedCopies(context, list.filter { !it.video }, quality.maxSide, quality.jpeg) }.getOrNull() }
                    ?: return MetroToast.show(context, R.string.ph_strip_failed)
                copies + uris(list.filter { it.video })
            } else uris(list)
            val type = when {
                list.all { it.video } -> "video/*"
                list.none { it.video } -> "image/*"
                else -> "*/*"
            }
            val send = (if (streams.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, streams.first())
            else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(streams)))
                .setType(type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            runCatching { context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }

        fun wallpaper(context: Context, photo: Photo) {
            val attach = Intent(Intent.ACTION_ATTACH_DATA).setDataAndType(PhotoReader.uriOf(photo), "image/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            runCatching { context.startActivity(Intent.createChooser(attach, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }

        fun favorite(context: Context, list: List<Photo>, on: Boolean, ask: (IntentSender) -> Unit) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) runCatching { ask(MediaStore.createFavoriteRequest(context.contentResolver, uris(list), on).intentSender) }
        }
    }
}
