package com.metrowin.launcher.data

import android.Manifest
import android.annotation.SuppressLint
import android.location.LocationManager
import android.content.Context
import android.provider.CallLog
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.edit
import com.metrowin.launcher.R
import com.metrowin.launcher.messages.SmsRepository
import com.metrowin.launcher.model.AppItem
import com.metrowin.launcher.notes.Note
import com.metrowin.launcher.notes.NoteStore
import com.metrowin.launcher.notifications.LiveCard
import com.metrowin.launcher.mail.MailSync
import com.metrowin.launcher.wallet.Card
import com.metrowin.launcher.wallet.WalletPrefs
import com.metrowin.launcher.wallet.WalletVault

/** The words of the faces, so the builders of [MiniTiles] stay plain functions (a test gives its own). */
class MiniWords(
    val unreadMail: (Int) -> String,
    val unreadTexts: (Int) -> String,
    val missedCalls: (Int) -> String,
    val lockedNote: String,
    val lastRecording: String,
    val mostUsedCard: String,
    val parkedCar: String = "",
    val homeAway: (String) -> String = { it },
    val updates: (Int) -> String = { it.toString() },
    val fdNewest: String = "",
    val fdWeek: String = "",
    val mapView: String = "",
    /** One call of the history as a line of a face: its direction and its time (see [MiniTiles.calls]). */
    val callLine: (type: Int, at: Long) -> String = { _, _ -> "" },
    /** "3 missed calls" without the number (the face shows it big), the minutes of talk of the day, how often the most called one was called. */
    val callsMissed: (Int) -> String = { "" },
    val callsTalk: (Int) -> String = { "" },
    val callsTop: (Int) -> String = { "" },
    /** The face that asks for the permission to read the call log: its title and its line. */
    val callsAllow: String = "",
    val callsAllowText: String = "",
    /** "2 cards ending soon": only the number of the cards that end within 30 days, never their names. */
    val expiringCards: (Int) -> String = { "" },
) {
    companion object {
        fun of(context: Context): MiniWords {
            val r = context.resources
            return MiniWords(
                { r.getQuantityString(R.plurals.minilive_mail, it, it) },
                { r.getQuantityString(R.plurals.minilive_texts, it, it) },
                { r.getQuantityString(R.plurals.minilive_missed, it, it) },
                r.getString(R.string.minilive_note_locked), r.getString(R.string.minilive_recording), r.getString(R.string.minilive_card),
                r.getString(R.string.minilive_parked), { r.getString(R.string.minilive_home, it) },
                { r.getQuantityString(R.plurals.minilive_updates, it, it) },
                r.getString(R.string.minilive_fd_newest), r.getString(R.string.minilive_fd_week), r.getString(R.string.minilive_map),
                { type, at ->
                    val time = android.text.format.DateUtils.formatDateTime(
                        context, at, android.text.format.DateUtils.FORMAT_SHOW_TIME or if (android.text.format.DateUtils.isToday(at)) 0 else android.text.format.DateUtils.FORMAT_SHOW_DATE or android.text.format.DateUtils.FORMAT_ABBREV_ALL,
                    )
                    r.getString(
                        when (type) {
                            CallLog.Calls.OUTGOING_TYPE -> R.string.minilive_call_out
                            CallLog.Calls.MISSED_TYPE, CallLog.Calls.REJECTED_TYPE -> R.string.minilive_call_missed
                            else -> R.string.minilive_call_in
                        },
                        time,
                    )
                },
                { r.getQuantityString(R.plurals.minilive_calls_missed, it) },
                { r.getQuantityString(R.plurals.minilive_calls_talk, it) },
                { r.getQuantityString(R.plurals.calls3_n_calls, it, it) },
                r.getString(R.string.minilive_calls_allow), r.getString(R.string.minilive_calls_allow_text),
                { r.getQuantityString(R.plurals.minilive_cards_expiring, it, it) },
            )
        }
    }
}

/**
 * The live tile of a mini app of the launcher: its faces say what is waiting in the app (unread mail, the last note, a missed call).
 * The apps that already have a tile of their own (Calendar, To-do, Photos, People, Music, Storage) are not here. What is personal
 * (Mail, Messages, Notes, Wallet, Recorder) is off until the user turns the switch on; nothing is read for an app that has no tile on
 * Start, without its permission, or whose content is locked. The faces go to the tile as [LiveCard.Digest], under the id of the stock app.
 */
object MiniTiles {
    /** The apps that get a face, in the order of the settings. */
    val apps = listOf("mail", "messaging", "phone", "notes", "voicerecorder", "wallet", "nowplaying", "maps", "fdroid", "callhistory")

    /** The apps whose face says something personal: their switch starts off. */
    val personal = setOf("mail", "messaging", "notes", "voicerecorder", "wallet", "maps", "fdroid")

    private fun key(app: String) = "mini_live:$app"

    fun on(context: Context, app: String): Boolean = Prefs.main(context).getBoolean(key(app), app !in personal)

    fun set(context: Context, app: String, value: Boolean) = Prefs.main(context).edit { putBoolean(key(app), value) }

    /** The faces of the apps among [apps]: the id of a stock app, as the tile has it ("stock:notes"). */
    fun tileId(app: String) = "stock:$app"

    /** The mini apps with a switch that is on and a tile among the [pinned] ones of Start. */
    fun wanted(context: Context, pinned: Set<String>, items: List<AppItem>): Set<String> =
        items.filter { it.id in pinned }.mapNotNullTo(HashSet()) { item -> apps.firstOrNull { tileId(it) == item.id }?.takeIf { on(context, it) } }

    // --- the faces, from plain data

    private fun digest(title: String, text: String = "") = listOf<LiveCard>(LiveCard.Digest(title, text))

    fun mail(w: MiniWords, unread: Int, last: Pair<String, String>?): List<LiveCard> =
        if (unread <= 0) emptyList() else digest(w.unreadMail(unread), last?.let { (from, subject) -> listOf(from, subject).filter { it.isNotBlank() }.joinToString(": ") }.orEmpty())

    /** Unread texts and who wrote the last. The words of the text are left out when [hideText] (the setting of the live tiles). */
    fun texts(w: MiniWords, unread: Int, sender: String?, text: String?, hideText: Boolean): List<LiveCard> =
        if (unread <= 0) emptyList() else digest(w.unreadTexts(unread), listOfNotNull(sender, text?.takeIf { !hideText && it.isNotBlank() }).joinToString(": "))

    fun missed(w: MiniWords, count: Int, who: String?): List<LiveCard> = if (count <= 0) emptyList() else digest(w.missedCalls(count), who.orEmpty())

    /**
     * The faces of the call history, from the latest [calls] (newest first): how many calls were missed since [missedSince] (the ones not yet seen), the last
     * [MAX_CALL_FACES] calls (who, how and when, with the picture of the contact from [avatar] and a dot for a missed one), the minutes of talk of today and the
     * contact called most. A call with neither name nor number is left out. At most five faces, as many as a tile turns over.
     */
    fun calls(
        w: MiniWords, calls: List<com.metrowin.launcher.data.RecentCall>, missedSince: Long = 0L, now: Long = System.currentTimeMillis(),
        avatar: (com.metrowin.launcher.data.RecentCall) -> androidx.compose.ui.graphics.ImageBitmap? = { null },
    ): List<LiveCard> {
        val missed = calls.filter { it.missed && it.date > missedSince }
        val last = calls.mapNotNull { c -> c.name.ifBlank { c.number }.takeIf { it.isNotBlank() }?.let { c to it } }.take(MAX_CALL_FACES)
        val minutes = ((com.metrowin.launcher.dialer.CallHistory.talkSecondsToday(calls, now) + 59) / 60).toInt()
        val top = com.metrowin.launcher.dialer.CallHistory.stats(calls, top = 1).top.firstOrNull()?.takeIf { it.second >= 2 && it.first.isNotBlank() }
        return buildList {
            if (missed.isNotEmpty()) add(LiveCard.Count(missed.size, w.callsMissed(missed.size), missed.first().name.ifBlank { missed.first().number }, alert = true))
            last.forEach { (c, who) -> add(LiveCard.Digest(who, w.callLine(c.type, c.date), avatar(c), live = c.missed)) }
            if (minutes > 0) add(LiveCard.Count(minutes, w.callsTalk(minutes)))
            if (top != null) add(LiveCard.Digest(top.first, w.callsTop(top.second)))
        }
    }

    /** What the tile says while the call log cannot be read: that it needs the permission (a touch on the tile opens the history, which asks for it). */
    fun callsAllow(w: MiniWords): List<LiveCard> = digest(w.callsAllow, w.callsAllowText)

    private const val MAX_CALL_FACES = 2
    private const val CALL_SCAN = 100

    /** The note changed last, not in the bin. A locked one says only that it is locked: not its title, not a word of it. */
    fun note(w: MiniWords, notes: List<Note>): List<LiveCard> {
        val note = notes.filter { it.deleted == 0L && !it.isBlank }.maxByOrNull { it.updated } ?: return emptyList()
        if (note.locked) return digest(w.lockedNote)
        val lines = note.text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val title = note.title.ifBlank { lines.firstOrNull().orEmpty() }
        val rest = (if (note.title.isBlank()) lines.drop(1) else lines).firstOrNull().orEmpty()
        return if (title.isBlank()) emptyList() else digest(title, rest)
    }

    fun recording(w: MiniWords, fileName: String?): List<LiveCard> = if (fileName == null) emptyList() else digest(w.lastRecording, Recordings.title(fileName))

    /** The card used most (or, without a history, the first favourite): only its name, never its code or its notes. A locked wallet says nothing. */
    fun wallet(w: MiniWords, cards: List<Card>, locked: Boolean, today: Long = java.time.LocalDate.now().toEpochDay()): List<LiveCard> {
        if (locked) return emptyList()
        val card = cards.filter { it.uses > 0 }.maxByOrNull { it.uses } ?: cards.firstOrNull { it.favorite }
        val ending = com.metrowin.launcher.wallet.Wallet.expiringCount(cards, today)
        return (if (card == null) emptyList() else digest(w.mostUsedCard, card.name)) + (if (ending > 0 && w.expiringCards(ending).isNotEmpty()) digest(w.expiringCards(ending)) else emptyList())
    }

    /**
     * Where the car is and how far home is, from what the map already keeps: no request is made, and nothing is said without a place saved. With [crop], a piece of the map as it was last
     * looked at (MG99) is one more face: the tile turns over to it as it does between the others.
     */
    fun maps(w: MiniWords, parked: ParkedCar?, homeMeters: Double?, crop: androidx.compose.ui.graphics.ImageBitmap? = null, text: (Double) -> String): List<LiveCard> {
        val home = homeMeters?.let { w.homeAway(text(it)) }.orEmpty()
        val faces = if (parked != null) digest(w.parkedCar, home) else if (home.isNotEmpty()) digest(home) else emptyList()
        return faces + (crop?.let { listOf(LiveCard.Picture(it, w.mapView)) } ?: emptyList())
    }

    /** The piece of map the screen of the map leaves here when it is closed, only while the switch of the face is on (it is a picture of where you were): in the cache, never in a backup. */
    fun cropFile(context: Context) = java.io.File(context.cacheDir, "maps_start_crop.png")

    /** How many updates wait in F-Droid and the first names: counted on the phone at the last look, nothing is asked of the network (F256, F257). */
    fun fdroid(w: MiniWords, count: Int, names: List<String>, newest: String? = null, week: String? = null, icons: androidx.compose.ui.graphics.ImageBitmap? = null): List<LiveCard> =
        (if (count <= 0) emptyList() else digest(w.updates(count), names.take(3).joinToString(", ")) + (icons?.let { listOf(LiveCard.Picture(it, w.updates(count))) } ?: emptyList())) +
            (if (newest.isNullOrBlank()) emptyList() else digest(w.fdNewest, newest)) + (if (week.isNullOrBlank()) emptyList() else digest(w.fdWeek, week))

    // --- the reading

    /** Blocking, call it off the main thread. The faces of the [ids] whose switch is on, by tile id; an app with nothing to say is not in the map. */
    fun read(context: Context, ids: Set<String>, hideText: Boolean): Map<String, List<LiveCard>> {
        val w = MiniWords.of(context)
        val out = LinkedHashMap<String, List<LiveCard>>()
        for (app in ids) {
            if (!on(context, app)) continue
            val faces = runCatching {
                when (app) {
                    "mail" -> mail(w, MailSync.unread(context), MailSync.last(context))
                    "messaging" -> texts(context, w, hideText)
                    "phone" -> missed(context, w)
                    "callhistory" ->
                        if (!LivePermissions.isGranted(context, LivePermissions.calls)) callsAllow(w)
                        else calls(w, PeopleReader(context.applicationContext).recentCalls(CALL_SCAN), MissedCalls.seenAt(context)) { c ->
                            com.metrowin.launcher.dialer.Avatars.uriOf(context, c.number)?.let { com.metrowin.launcher.dialer.Avatars.load(context, it) }
                        }
                    "notes" -> note(w, NoteStore(context).load())
                    "voicerecorder" -> recording(w, Recordings(context).list().firstOrNull()?.name)
                    "maps" -> mapsFace(context, w)
                    "fdroid" -> com.metrowin.launcher.fdroid.FdStore(context).let { st ->
                        // The newest app of the catalog and a favourite of the week come from the catalog on the phone (F361, F362); not in private mode.
                        val extra = st.on(com.metrowin.launcher.fdroid.FdOption.TileExtra) && !st.on(com.metrowin.launcher.fdroid.FdOption.PrivateMode)
                        val db = com.metrowin.launcher.fdroid.FdDb.of(context)
                        // The colours of the first three apps with an update, as squares that the tile turns over to (FG94).
                        val art = st.updateIds.take(3).mapNotNull { id -> db.get(id) }.takeIf { st.updateCount > 0 && it.isNotEmpty() }?.let { apps ->
                            com.metrowin.launcher.fdroid.FdTileArt.draw(apps.map { it.name }, apps.map { com.metrowin.launcher.fdroid.FdStyle.tint(com.metrowin.launcher.fdroid.FdImages.toneOf(context, it.iconUrl), it.id).toArgb() }).asImageBitmap()
                        }
                        fdroid(w, st.updateCount, st.updateNames, if (extra) db.newest() else null, if (extra) com.metrowin.launcher.fdroid.FdLists.weekPick(st.favorites(), System.currentTimeMillis() / 86_400_000L)?.let { db.get(it)?.name } else null, art)
                    }
                    "wallet" -> WalletPrefs(context).lock.on.let { locked -> wallet(w, if (locked) emptyList() else WalletVault(context).load(), locked) }
                    else -> emptyList()
                }
            }.getOrDefault(emptyList())
            if (faces.isNotEmpty()) out[tileId(app)] = faces
        }
        return out
    }

    /** The last known position is the one Android already has: asking for it starts nothing. Without the permission only the car is shown. */
    @SuppressLint("MissingPermission")
    private fun mapsFace(context: Context, w: MiniWords): List<LiveCard> {
        val store = com.metrowin.launcher.maps.MapsStore(context)
        val home = store.special("home")
        val last = if (home != null && LivePermissions.isGranted(context, Manifest.permission.ACCESS_FINE_LOCATION)) {
            context.getSystemService(LocationManager::class.java)?.let { m -> listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).mapNotNull { m.getLastKnownLocation(it) }.maxByOrNull { it.time } }
        } else null
        val meters = if (home != null && last != null) com.metrowin.launcher.maps.Geo.distance(last.latitude, last.longitude, home.lat, home.lon) else null
        val crop = cropFile(context).takeIf { it.exists() }?.let { android.graphics.BitmapFactory.decodeFile(it.path) }?.asImageBitmap()
        return maps(w, ParkedCarStore(context).load(), meters, crop) { com.metrowin.launcher.maps.distanceText(it, miles = store.on(com.metrowin.launcher.maps.MapsOption.Miles)) }
    }

    private fun texts(context: Context, w: MiniWords, hideText: Boolean): List<LiveCard> {
        if (!LivePermissions.isGranted(context, Manifest.permission.READ_SMS)) return emptyList()
        val all = SmsRepository(context).conversations()
        val last = all.firstOrNull { it.unread > 0 }
        return texts(w, all.sumOf { it.unread }, last?.title, last?.snippet, hideText)
    }

    private fun missed(context: Context, w: MiniWords): List<LiveCard> {
        if (!LivePermissions.isGranted(context, LivePermissions.calls)) return emptyList()
        var count = 0
        var who: String? = null
        context.contentResolver.query(
            CallLog.Calls.CONTENT_URI, arrayOf(CallLog.Calls.CACHED_NAME, CallLog.Calls.NUMBER),
            "${CallLog.Calls.TYPE}=? AND ${CallLog.Calls.NEW}=1 AND ${CallLog.Calls.DATE}>?",
            arrayOf(CallLog.Calls.MISSED_TYPE.toString(), MissedCalls.seenAt(context).toString()), "${CallLog.Calls.DATE} DESC",
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                if (count++ == 0) who = cursor.getString(0)?.takeIf { it.isNotBlank() } ?: cursor.getString(1)
            }
        }
        return missed(w, count, who)
    }

    /** What changes the faces from outside the launcher: the permissions and the places the observers watch. */
    fun sources(ids: Set<String>): Set<DataChanges.Source> =
        buildSet { if ("phone" in ids || "callhistory" in ids) add(DataChanges.Source.Calls); if ("messaging" in ids) add(DataChanges.Source.Messages) }

    /** How many of the permissions behind the faces are given: a change shows at the next return to Start. */
    fun grants(context: Context): Int =
        listOf(LivePermissions.calls, Manifest.permission.READ_SMS).count { LivePermissions.isGranted(context, it) }
}
