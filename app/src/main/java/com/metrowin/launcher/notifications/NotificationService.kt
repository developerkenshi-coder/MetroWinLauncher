package com.metrowin.launcher.notifications

import com.metrowin.launcher.data.LauncherSettings
import com.metrowin.launcher.data.logged
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.graphics.drawable.toBitmap
import androidx.core.graphics.scale
import com.metrowin.launcher.data.SettingsStore
import com.metrowin.launcher.gestures.ChargeAnnounce
import com.metrowin.launcher.gestures.LockAccessibilityService

/**
 * Feeds [NotificationHub]. Android starts it once the user turns on notification access for the launcher, and keeps it
 * alive for good, so it does nothing while no screen of the launcher is looking (see [NotificationPacer]): a phone full of
 * apps posts notifications all day, and reading them all at each one is what this service must never do. The one exception is the
 * banner over other apps, which the user must turn on: it looks at the one notification that came, and nothing else.
 */
class NotificationService : NotificationListenerService() {
    private val pacer = NotificationPacer()
    private val handler = Handler(Looper.getMainLooper())
    private val readLater = Runnable { refresh() }
    private var plugReceiver: android.content.BroadcastReceiver? = null

    override fun onListenerConnected() {
        Log.i(TAG, "listener connected")
        NotificationHub.service = this
        NotificationHub.attach(this)
        plugReceiver = ChargeAnnounce.listen(this)
        // History, ListenBrainz and "open when the music starts" of Now Playing, when one is switched on.
        com.metrowin.launcher.music.NpWatch.sync(this)
        runCatching { registerReceiver(screenWatch, IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_USER_PRESENT); addAction(Intent.ACTION_SCREEN_OFF) }) }
        NotificationHub.clearOnOpen = SettingsStore.of(this).load().clearOnOpen
        NotificationHub.actionCenterOn = SettingsStore.of(this).actionCenterOn()
        syncHints()
        syncEdge()
        changed()
        // What is in the shade of Android already, when the setting asks for it to be moved away.
        handler.post { hideAllNow() }
    }

    override fun onListenerDisconnected() {
        Log.i(TAG, "listener disconnected")
        if (NotificationHub.service === this) NotificationHub.service = null
        runCatching { unregisterReceiver(screenWatch) }
        plugReceiver?.let { runCatching { unregisterReceiver(it) } }
        plugReceiver = null
        handler.removeCallbacks(readLater)
        pendingCancel.values.forEach(handler::removeCallbacks)
        pendingCancel.clear()
        overlay.hide()
        overlaySeen.clear()
        edge?.dispose()
        // What the register keeps stays: a listener that rebinds (or a process that dies) must not take notifications with it.
        pacer.away()
        NotificationHub.update(emptyList())
        NotificationHub.updateApps(emptyList())
        seen.clear()
        // What is read next time is read from scratch.
        pacer.changed(SystemClock.elapsedRealtime(), watched = false)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        // What the bug report shows of a notification that did not arrive: where it came from and how Android flagged it, never what it says.
        if (!sbn.isOngoing) Log.i(TAG, "posted ${sbn.packageName} channel=${sbn.notification.channelId} group=${sbn.notification.group != null} summary=${sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0} watched=${NotificationHub.watched}")
        if (dropFiltered(sbn)) {
            changed()
            return
        }
        keepAtOnce(sbn)
        if (holdForDigest(sbn)) {
            changed()
            return
        }
        // A banner that was due and could not be drawn leaves the notification of Android where it is: it is shown by one of the two, never by none.
        if (showOverBanner(sbn)) hideSystemCopy(sbn)
        changed(news = !sbn.isOngoing)
        clearIfSeen(sbn)
    }

    /**
     * Writes the notification down now (see [NotificationHub.keep]), before anything that can take it away: the pacer does not read
     * while no screen of the launcher is on, and an app can take a notification back a moment after it came. Only the words and the
     * intents are read; the pictures wait for a screen that shows them.
     */
    private fun keepAtOnce(sbn: StatusBarNotification) {
        if (!SettingsStore.of(this).actionCenterOn()) return
        // What is only live while it lasts (a call, an alarm, a navigation, a progress) is not kept after the app ends it.
        val notification = sbn.notification
        val keepable = NotificationHub.mayHide(
            ongoing = sbn.isOngoing, clearable = sbn.isClearable, fromUs = isOwn(sbn),
            category = notification.category, fullScreen = notification.fullScreenIntent != null, hiddenFromCenter = false,
        )
        if (!keepable) return
        val summary = notification.flags and Notification.FLAG_GROUP_SUMMARY != 0
        // The read that follows (and the banner over other apps) build this same entry: a post is decoded once. Not without the pictures, which the read needs.
        val entry = if (!summary && NotificationHub.watched) entryOf(sbn) else toEntry(sbn, withPictures = NotificationHub.watched, groupHeadings = true)
        NotificationHub.note("posted ${sbn.packageName} kept=${entry != null} summary=${sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0}")
        if (entry != null) NotificationHub.keep(entry)
    }

    /**
     * The notifications of the apps chosen for the scheduled summary (see [NotificationDigest]) are noted and taken out of the shade, with no banner. Only when the
     * Action Center is on (it keeps the copy, so nothing is lost) and for what the launcher may hide anyway: never a call, an alarm or an ongoing one. True when held.
     */
    private fun holdForDigest(sbn: StatusBarNotification): Boolean {
        if (!NotificationDigest.holds(this, sbn.packageName) || !SettingsStore.of(this).actionCenterOn()) return false
        val notification = sbn.notification
        val allowed = NotificationHub.mayHide(
            ongoing = sbn.isOngoing, clearable = sbn.isClearable, fromUs = isOwn(sbn),
            category = notification.category, fullScreen = notification.fullScreenIntent != null, hiddenFromCenter = false,
        ) && notification.flags and Notification.FLAG_GROUP_SUMMARY == 0
        if (!allowed) return false
        NotificationDigest.hold(this, Held(sbn.key, sbn.packageName))
        cancelNotification(sbn.key)
        return true
    }

    /**
     * A notification of the app you are in is read where it is: if that app is still in front a moment later, the notification (and the
     * number on its tile) goes, without a touch on it.
     */
    private fun clearIfSeen(sbn: StatusBarNotification) {
        val pkg = sbn.packageName
        // The app that was last in front is not "in front" with the screen off or the launcher showing: that is not reading it.
        if (pkg != NotificationHub.foregroundPackage || LockAccessibilityService.launcherInFront || awayFromScreen()) return
        handler.postDelayed({ if (NotificationHub.foregroundPackage == pkg && !LockAccessibilityService.launcherInFront && !awayFromScreen()) NotificationHub.appOpened(pkg) }, SEEN_MS)
    }

    /**
     * With "hide the notifications of Android" on, a notification goes from the shade of Android to the Action Center whether or not it
     * got a banner: a quiet one (a silent channel, a group summary). The banner decides what is shown, never what is taken away.
     * With the screen off or locked it stays where it is for now: Android stops the sound and the vibration of a notification the moment
     * it is cancelled, so the ones that came while you were away would be silent. [screenWatch] moves them when you look at the phone.
     * With the Metro sounds on too, while they are passed to the smartwatch (see [staysInAndroid]): a watch drops its copy as soon as
     * the phone cancels, and a watch that mutes the phone mutes the Metro sound with it, so nothing at all told the notification.
     */
    private fun hideSystemCopy(sbn: StatusBarNotification) {
        val store = SettingsStore.of(this)
        if (!store.actionCenterOn() || !store.hideSystemOn()) return
        val settings = store.load()
        // With the Metro sounds on and the smartwatch switch off the sound is Metro's, so the copy goes at once even with the screen off:
        // left in the shade, an app that updates it with "alert only once" (WhatsApp does) made no sound for every message after the first.
        if (staysInAndroid(settings)) return
        hideFromAndroid(sbn, settings)
    }

    private fun staysInAndroid(settings: LauncherSettings) =
        NotificationHub.staysInAndroid(awayFromScreen(), settings.metroSounds, NotifAlertOptions.toWatch(this), NotifAlertOptions.watchMode(this))

    private fun silenced() = NotifAlertOptions.watchMode(this)?.silences(awayFromScreen()) == true

    /**
     * Asks Android to keep the phone quiet for notifications (not for calls) when only the watch is to tell them: the notification is
     * posted as always, so the watch gets it. Android holds the request while the launcher sleeps.
     */
    internal fun syncHints() {
        runCatching { requestListenerHints(if (silenced()) HINT_HOST_DISABLE_NOTIFICATION_EFFECTS else 0) }.logged("notifications.hints")
    }

    private fun isOwn(sbn: StatusBarNotification) = NotificationHub.isOwn(sbn.packageName, packageName, sbn.notification.channelId)

    private fun awayFromScreen() = NotificationHub.keepForSound(
        interactive = getSystemService(PowerManager::class.java).isInteractive,
        locked = getSystemService(KeyguardManager::class.java).isKeyguardLocked,
    )

    /** When the screen comes on unlocked (or the phone is unlocked), what waited in the shade of Android for its sound is moved. */
    private val screenWatch = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            // The app that was in front when the screen went off is not in front now: nothing says which one is until a window changes.
            syncHints()
            if (intent.action == Intent.ACTION_SCREEN_OFF) NotificationHub.foregroundPackage = null
            else if (!awayFromScreen()) handler.post { hideAllNow() }
        }
    }

    /**
     * With the filter of words on, a notification that has one of them is taken away from Android altogether, and shows nowhere. The same
     * rules as for hiding keep what must stay (a call, an alarm, the player of the music). True when it was taken away.
     */
    private fun dropFiltered(sbn: StatusBarNotification, known: LauncherSettings? = null): Boolean {
        val store = SettingsStore.of(this)
        // With the Action Center off nothing is taken out of the shade of Android, whatever the filter says.
        if (!store.actionCenterOn()) return false
        if (known == null && !store.filterOn()) return false
        val settings = known ?: store.load()
        if (!settings.notifFilterOn) return false
        val entry = entryOf(sbn) ?: return false
        if (!NotificationControl.filtered(entry, settings)) return false
        val notification = sbn.notification
        val allowed = NotificationHub.mayHide(
            ongoing = sbn.isOngoing, clearable = sbn.isClearable, fromUs = isOwn(sbn),
            category = notification.category, fullScreen = notification.fullScreenIntent != null, hiddenFromCenter = false,
        )
        if (allowed) cancelNotification(sbn.key)
        return allowed
    }

    private val sweepLater = Runnable { hideAllNow() }

    /**
     * The same for everything in the shade now: when the listener connects, when the phone is looked at and when a setting that decides
     * it is changed. Not with the screen off or locked (the sound of what came is not cut), and a notification that came a moment ago is
     * left until its sound is over: the screen that a notification lights up is "on" before the sound has played.
     */
    internal fun hideAllNow() {
        val store = SettingsStore.of(this)
        if (!store.actionCenterOn() || !store.hideSystemOn() && !store.filterOn() || awayFromScreen()) return
        val settings = store.load()
        val now = System.currentTimeMillis()
        var waiting = false
        runCatching { activeNotifications }.logged("notifications.hideFiltered").getOrNull()?.forEach { sbn ->
            if (dropFiltered(sbn, settings) || !settings.hideSystemNotifications || staysInAndroid(settings)) return@forEach
            if (NotificationHub.soundMayPlay(sbn.postTime, now)) waiting = true else hideFromAndroid(sbn, settings)
        }
        handler.removeCallbacks(sweepLater)
        if (waiting) handler.postDelayed(sweepLater, NotificationHub.SOUND_GRACE_MS)
        changed()
    }

    private fun hideFromAndroid(sbn: StatusBarNotification, settings: LauncherSettings) {
        val notification = sbn.notification
        val allowed = NotificationHub.mayHide(
            ongoing = sbn.isOngoing, clearable = sbn.isClearable, fromUs = isOwn(sbn),
            category = notification.category, fullScreen = notification.fullScreenIntent != null,
            hiddenFromCenter = settings.notifControl && sbn.packageName in settings.notifHideCenter,
        )
        if (!allowed) return
        val entry = toEntry(sbn)
        when {
            entry != null -> {
                keepForLive(sbn)
                NotificationHub.hold(entry)
            }
            // A bundle ("5 new messages"): its notifications are moved one by one, so the heading has nothing left to head. A heading that
            // came alone, with words of its own, is kept like any notification.
            notification.flags and Notification.FLAG_GROUP_SUMMARY != 0 -> toEntry(sbn, groupHeadings = true)?.let(NotificationHub::hold) ?: cancelNotification(sbn.key)
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification, rankingMap: RankingMap?, reason: Int) {
        if (!sbn.isOngoing) Log.i(TAG, "removed ${sbn.packageName} reason=$reason")
        if (!sbn.isOngoing) NotificationHub.note("removed ${sbn.packageName} reason=$reason kept=${!NotificationHub.removedByUser(reason)}")
        // The launcher's own cancel (see NotificationHub.hold) keeps its copy and what the banner said, so a repost is not a new banner.
        // The copy goes only when the user took the notification away in Android's shade; the app taking it back or the system ending it
        // does not take it from the Action Center (see NotificationHub.removedByUser).
        if (reason != REASON_LISTENER_CANCEL && reason != REASON_LISTENER_CANCEL_ALL) {
            if (NotificationHub.removedByUser(reason)) NotificationHub.forget(sbn.key) else NotificationHub.withdraw(sbn.key, sbn.postTime)
            overlaySeen.remove(sbn.key)
        }
        entries.remove(sbn.key)
        changed()
    }

    private val overlay by lazy { OverlayBanner(this, LockAccessibilityService::host) }

    /** What each notification said when it got a banner over other apps: the same post is not shown twice, a new message in the chat is. */
    private val overlaySeen = HashMap<String, String>()

    /**
     * The Metro banner over other apps, for the notification that just came. It is the only work done for a notification while no
     * screen of the launcher is on, so every check that costs something comes after the cheap ones: users who did not allow
     * drawing over other apps, or did not turn the banner on, stop at the first lines.
     */
    private fun showOverBanner(sbn: StatusBarNotification): Boolean {
        // Only the launcher's own screen shows its banner itself. The Metro status bar over other apps and the lock screen also count as "watching" (they read the notifications), but they draw no banner: counting them here swallowed every banner while the bar was up.
        if (isOwn(sbn)) return true
        if (NotificationHub.launcherDrawsBanners()) return true
        if (silenced()) return true.also { skipped(sbn, "only the watch tells it") }
        if (NotificationHub.late(sbn.postTime, System.currentTimeMillis())) return true.also { skipped(sbn, "it came late, after the phone slept") }
        // A bank in front: no window of ours over it, but the notification of Android is no window of ours: it stays where it is, or it would show nowhere until the launcher is back.
        if (LockAccessibilityService.safe) return false.also { skipped(sbn, "a bank or a listed app is in front") }
        // The call of another app (and an alarm) has its own buttons, heads-up or full screen: a banner of ours over them would hide them.
        if (NotificationHub.takesScreen(sbn.notification.category, sbn.notification.fullScreenIntent != null)) return true.also { skipped(sbn, "a call or a full screen notification") }
        if (!Settings.canDrawOverlays(this)) return true.also { skipped(sbn, "no permission to draw over apps") }
        val store = SettingsStore.of(this)
        if (!store.actionCenterOn() || !store.overlayBannerOn()) return true.also { skipped(sbn, "the banner over apps is off") }
        val ranking = NotificationListenerService.Ranking()
        val known = runCatching { currentRanking.getRanking(sbn.key, ranking) }.getOrDefault(false)
        val entry = entryOf(sbn) ?: return true.also { skipped(sbn, "not worth showing (ongoing, group summary or empty)") }
        if (BannerGate.same(overlaySeen[sbn.key], entry)) return true.also { skipped(sbn, "the same post again") }
        val settings = store.load()
        val allowed = OverlayRules.shows(
            settings, sbn.packageName,
            canDraw = true, launcherOnScreen = false,
            interactive = getSystemService(PowerManager::class.java).isInteractive,
            locked = getSystemService(KeyguardManager::class.java).isKeyguardLocked,
            importance = if (known) ranking.importance else NotificationManager.IMPORTANCE_DEFAULT,
            passesDoNotDisturb = !known || ranking.matchesInterruptionFilter(),
        )
        if (!allowed) return true.also { skipped(sbn, "rules: importance=${if (known) ranking.importance else -1} interactive/locked/DnD") }
        if (!BannerGate.announce(entry, System.currentTimeMillis())) return true.also { skipped(sbn, "the same words were just announced") }
        if (!overlay.show(entry, settings)) return false.also { skipped(sbn, "the window of the banner could not be added") }
        if (overlaySeen.size >= MAX_OVERLAY_KEYS) overlaySeen.clear()
        overlaySeen[sbn.key] = BannerGate.signature(entry)
        if (settings.hideSystemNotifications) {
            keepForLive(sbn)
            NotificationHub.hold(entry)
        }
        return true
    }

    private val pendingCancel = HashMap<String, Runnable>()

    /**
     * Android stops the sound and the vibration of a notification the moment it is cancelled, and the launcher cancels its copy right
     * after the post. With the Metro sounds on, [NotifAlert] (the sound the user chose, and the vibration) stands for the sound of the app
     * and the copy goes at once. With them off, a notification that makes a sound is cancelled only when [NotificationHub.SOUND_GRACE_MS]
     * has passed since it came. A silent one (no sound, no vibration, low importance, Do Not Disturb) goes at once either way.
     */
    internal fun cancelAfterSound(key: String, postTime: Long, packageName: String, summary: Boolean = false, words: String = "") {
        val settings = SettingsStore.of(this).load()
        fun take() {
            // The screen may have gone off while the sound was waited for.
            if (staysInAndroid(settings)) return
            BannerGate.cancelled(key, words, System.currentTimeMillis())
            cancelNotification(key)
        }
        pendingCancel.remove(key)?.let(handler::removeCallbacks)
        // No Metro sound either: Android's own is playing on the notification that stays.
        if (staysInAndroid(settings)) return
        // The heading of a bundle ("3 new messages") makes no sound of its own: its messages do, and a second chime for it is noise.
        if (summary) return take()
        val ranking = Ranking()
        val known = runCatching { currentRanking.getRanking(key, ranking) }.getOrDefault(false)
        val sounds = !known || ranking.importance >= NotificationManager.IMPORTANCE_DEFAULT && ranking.matchesInterruptionFilter() &&
            ranking.channel.let { it.sound != null || it.shouldVibrate() }
        val wait = NotificationHub.SOUND_GRACE_MS - (System.currentTimeMillis() - postTime)
        if (!sounds || wait <= 0) {
            take()
            return
        }
        // "Never on the watch" takes the copy at once, whoever makes the sound: waiting for Android's would hand it to the watch.
        if (settings.metroSounds || NotifAlertOptions.watchMode(this) == WatchMode.NEVER) {
            NotifAlert.alert(this, key, postTime, packageName, settings)
            take()
            return
        }
        val later = Runnable { pendingCancel.remove(key); take() }
        pendingCancel[key] = later
        handler.postDelayed(later, wait)
    }

    private fun skipped(sbn: StatusBarNotification, why: String) {
        Log.i(TAG, "no banner for ${sbn.packageName}: $why")
    }

    private fun changed(news: Boolean = false) = act(pacer.changed(SystemClock.elapsedRealtime(), NotificationHub.watched, news))

    private fun act(step: NotificationPacer.Step) {
        when (step) {
            NotificationPacer.Step.Now -> {
                handler.removeCallbacks(readLater)
                refresh()
            }
            is NotificationPacer.Step.After -> handler.postDelayed(readLater, step.millis)
            NotificationPacer.Step.Idle -> Unit
        }
    }

    /** A screen of the launcher came on: whatever changed while none was looking is read now. */
    internal fun screenOn() = act(pacer.watched())

    /** The last screen of the launcher went off: nothing is read until one is on again. */
    internal fun screenOff() {
        handler.removeCallbacks(readLater)
        pacer.away()
    }

    private var edge: OverlayActionCenter? = null

    /** A bank is in front: the banner over other apps goes (the strip of the Action Center goes with [syncEdge]). */
    internal fun hideOverlays() {
        overlay.hide()
        overlaySeen.clear()
    }

    /**
     * The strip at the top edge that opens the Action Center over other apps: there when the user turned it on and the accessibility
     * service is on; not there otherwise. Run when one of the two changes and when the panel goes, never on a timer.
     */
    internal fun syncEdge() {
        // With a game in front the top edge belongs to the strip that calls the status bar back (see GameBars).
        val wanted = LockAccessibilityService.host() != null && !LockAccessibilityService.safe && !LockAccessibilityService.gameBarsAway && SettingsStore.of(this).let { it.actionCenterOn() && it.edgeActionCenterOn() }
        // Not wanted any more (or the accessibility service went, and the system took its windows with it): nothing of it is kept.
        if (wanted) (edge ?: OverlayActionCenter(this, LockAccessibilityService::host, ::syncEdge).also { edge = it }).showStrip() else edge?.dispose()
    }

    /** Opens the Action Center over the app in front, strip or no strip (the button of the navigation bar). */
    internal fun openActionCenter() {
        (edge ?: OverlayActionCenter(this, LockAccessibilityService::host, ::syncEdge).also { edge = it }).open()
    }

    private var failedReads = 0

    private fun refresh() = com.metrowin.launcher.data.PerfJournal.time("notif.refresh") { readAll() }

    private fun readAll() {
        pacer.read(SystemClock.elapsedRealtime())
        val active = runCatching { activeNotifications }.logged("notifications.refresh").getOrNull()
        if (active == null) {
            // Android refused (the listener is still connecting, or busy): try again a few times, so the list is not left out of date.
            if (failedReads++ < MAX_READ_RETRIES) act(pacer.changed(SystemClock.elapsedRealtime(), NotificationHub.watched))
            return
        }
        failedReads = 0
        NotificationHub.update(
            active.mapNotNull(::entryOf).sortedByDescending { it.postTime },
        )
        entries.keys.retainAll(active.mapTo(HashSet()) { it.key })
        refreshLive(active)
    }

    /**
     * The entry of a notification as last built, with the post time it was built for: a notification that is posted again has a new post
     * time, so only the ones that changed are rebuilt (their pictures and icons decoded) when the whole list is read again.
     */
    private val entries = HashMap<String, Pair<Long, NotificationEntry?>>()

    private fun entryOf(sbn: StatusBarNotification): NotificationEntry? {
        entries[sbn.key]?.takeIf { it.first == sbn.postTime }?.let { return it.second }
        return toEntry(sbn).also { entries[sbn.key] = sbn.postTime to it }
    }

    /** Reads the notifications again, after the settings changed what the live tiles use. */
    fun reload() {
        seen.clear()
        entries.clear()
        changed()
    }

    private val reader by lazy { NotificationReader(applicationContext) }

    /** What the notifications said when last read, so a picture is decoded once and not at every notification. */
    private val seen = HashMap<String, Read>()

    private class Read(val app: AppNotification, val at: Long)

    private fun readLive(sbn: StatusBarNotification) = Read(
        reader.read(
            key = sbn.key, packageName = sbn.packageName, postTime = sbn.postTime, notification = sbn.notification,
            ongoing = sbn.isOngoing || !sbn.isClearable,
            groupSummary = sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0,
            withPictures = NotificationHub.livePictures,
        ),
        SystemClock.elapsedRealtime(),
    )

    /**
     * A notification the launcher takes off the shade of Android is no longer in [getActiveNotifications], but its tile must still say what
     * it is about (the number on the tile comes from the copy the launcher keeps): it is read now, while it is in hand.
     */
    private fun keepForLive(sbn: StatusBarNotification) {
        if (NotificationHub.liveContent && sbn.packageName != packageName) seen[sbn.key] = readLive(sbn)
    }

    /** The copies the launcher keeps changed (one was dismissed or opened): the tiles are worked out again. */
    internal fun heldChanged() = changed()

    private fun refreshLive(active: Array<StatusBarNotification>) {
        if (!NotificationHub.liveContent) {
            seen.clear()
            return
        }
        val now = SystemClock.elapsedRealtime()
        val reads = active.filter { it.packageName != packageName }.map { sbn ->
            val before = seen[sbn.key]
            // A notification is read again when it is posted again, as a song's is at each song. The music is also read
            // again after a while without a new post (its picture can come late), but not at every change of the others.
            before?.takeIf { it.app.postTime == sbn.postTime && (it.app.playing == null || now - it.at < NotificationPacer.MEDIA_FRESH_MS) }
                ?: readLive(sbn)
        }
        val upKeys = reads.mapTo(HashSet()) { it.app.key }
        // What the launcher took off the shade is still news for its tile, until it is dismissed or opened.
        val heldKeys = NotificationHub.heldKeys()
        val taken = seen.values.filter { it.app.key !in upKeys && it.app.key in heldKeys }
        seen.keys.retainAll(upKeys + heldKeys)
        reads.forEach { seen[it.app.key] = it }
        NotificationHub.updateApps((reads + taken).map { it.app })
    }

    /** [groupHeadings]: a group's heading is read too (it is kept, and shown only when none of the group's own notifications is). */
    private fun toEntry(sbn: StatusBarNotification, withPictures: Boolean = true, groupHeadings: Boolean = false, stuck: Boolean = false): NotificationEntry? {
        val notification = sbn.notification
        val extras = notification.extras
        // Android's "shown over other apps" notice about the launcher's own windows.
        if (NotificationHub.isOverlayNotice(sbn.packageName, sbn.tag, notification.channelId)) return null
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)
        // A chat keeps one notification: its plain text can be an older message, the newest is in the messages.
        val text: CharSequence? = reader.latestMessage(notification)?.let { line ->
            if (line.sender.isNotBlank() && line.sender != title?.toString()) "${line.sender}: ${line.text}" else line.text
        } ?: extras.getCharSequence(Notification.EXTRA_TEXT) ?: extras.getCharSequence(Notification.EXTRA_SUB_TEXT)
        val summary = notification.flags and Notification.FLAG_GROUP_SUMMARY != 0
        val worthShowing = NotificationHub.isWorthShowing(
            ongoing = !stuck && (sbn.isOngoing || !sbn.isClearable),
            groupSummary = summary && !groupHeadings,
            fromUs = isOwn(sbn),
            title = title,
            text = text,
        )
        if (!worthShowing) return null
        // A chat keeps its last messages in one notification: all of them are kept, not only the newest.
        val chat = reader.messageLines(notification).takeIf { it.size > 1 }?.joinToString("\n")
        val longText = chat ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.takeIf { it.length > (text?.length ?: 0) }
        // The buttons that need no typing (the one that takes text is the reply), the way the shade of Android shows them.
        val actions = notification.actions.orEmpty()
            .filter { it.actionIntent != null && it.remoteInputs.isNullOrEmpty() && !it.title.isNullOrBlank() }
            .take(MAX_ACTIONS)
            .map { NotifAction(it.title.toString(), it.actionIntent) }
        return NotificationEntry(
            key = sbn.key,
            packageName = sbn.packageName,
            title = title?.toString().orEmpty(),
            text = text?.toString().orEmpty(),
            postTime = sbn.postTime,
            contentIntent = notification.contentIntent,
            autoCancel = notification.flags and Notification.FLAG_AUTO_CANCEL != 0,
            reply = replyOf(notification),
            longText = longText,
            actions = actions,
            picture = if (withPictures) pictureOf(extras) else null,
            urgent = notification.category == Notification.CATEGORY_MESSAGE || notification.category == Notification.CATEGORY_CALL || replyOf(notification) != null,
            icon = if (withPictures) runCatching { notification.smallIcon?.loadDrawable(this)?.toBitmap(ICON_PX, ICON_PX)?.let(::EntryIcon) }.getOrNull() else null,
            group = notification.group,
            summary = summary,
            appKey = NotificationHub.appKeyOf(sbn.packageName, packageName, notification.channelId),
            progress = progressOf(extras),
        )
    }

    private fun progressOf(extras: android.os.Bundle): Float? {
        val max = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
        return when {
            extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false) -> -1f
            max > 0 -> (extras.getInt(Notification.EXTRA_PROGRESS, 0).toFloat() / max).coerceIn(0f, 1f)
            else -> null
        }
    }

    /** The notifications of other apps that are going on now (the music has its own card). */
    internal fun ongoing(): List<NotificationEntry> = runCatching {
        activeNotifications.orEmpty()
            .filter { !isOwn(it) && (it.isOngoing || !it.isClearable) && it.notification.category != Notification.CATEGORY_TRANSPORT && it.notification.extras.get(Notification.EXTRA_MEDIA_SESSION) == null }
            .mapNotNull { toEntry(it, withPictures = false, stuck = true) }
    }.getOrDefault(emptyList())

    internal fun snoozed(): List<NotificationEntry> = runCatching {
        snoozedNotifications.orEmpty().mapNotNull { toEntry(it, withPictures = false, stuck = true) }
    }.getOrDefault(emptyList())

    /** The picture of a notification with one (a photo that came in a chat, a screenshot), or null. Kept at most [PICTURE_MAX_PX] wide: held entries keep it for good. */
    private fun pictureOf(extras: android.os.Bundle): android.graphics.Bitmap? = runCatching {
        val bitmap = if (Build.VERSION.SDK_INT >= 33) {
            extras.getParcelable(Notification.EXTRA_PICTURE, android.graphics.Bitmap::class.java)
        } else {
            @Suppress("DEPRECATION")
            extras.getParcelable<android.os.Parcelable>(Notification.EXTRA_PICTURE) as? android.graphics.Bitmap
        }
        val longest = maxOf(bitmap?.width ?: 0, bitmap?.height ?: 0)
        if (bitmap == null || longest <= PICTURE_MAX_PX) {
            bitmap
        } else {
            val scale = PICTURE_MAX_PX.toFloat() / longest
            bitmap.scale((bitmap.width * scale).toInt().coerceAtLeast(1), (bitmap.height * scale).toInt().coerceAtLeast(1))
        }
    }.getOrNull()

    /** The action that takes free text, if the notification has one: the semantic "reply" first, then any other. */
    private fun replyOf(notification: Notification): ReplyAction? {
        val actions = notification.actions?.toList().orEmpty()
        fun Notification.Action.freeText() = remoteInputs?.firstOrNull { it.allowFreeFormInput }
        // The semantic "reply" first (Android 9 and later says which action it is), then any action that takes text.
        val action = actions.firstOrNull { Build.VERSION.SDK_INT >= 28 && it.semanticAction == Notification.Action.SEMANTIC_ACTION_REPLY && it.freeText() != null }
            ?: actions.firstOrNull { it.freeText() != null }
            ?: return null
        val input = action.freeText() ?: return null
        val intent = action.actionIntent ?: return null
        return ReplyAction(intent, input, action.remoteInputs.toList())
    }

    private companion object {
        const val TAG = "MetroNotif"

        /** How long an app stays in front after a notification of it came, for the notification to count as seen. */
        const val SEEN_MS = 2_500L

        const val PICTURE_MAX_PX = 800

        /** The small icon is kept this big: it is drawn at 24dp or so on the lock screen. */
        const val ICON_PX = 64

        const val MAX_OVERLAY_KEYS = 64
        const val MAX_ACTIONS = 3
        const val MAX_READ_RETRIES = 3
    }
}
