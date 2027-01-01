package com.metrowin.launcher.systemsettings

import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

/** The pages of the app, in the order the pivot shows them. */
internal enum class Page { Wifi, Cellular, Bluetooth, DateTime, Sounds, Display, System, Scenes, Defaults, Info, Dev }

/** Plain rules of the screens, apart from Android so they can be tested. */
internal object SettingsLogic {
    /** The pages for the options in use: the reduced set (no Shizuku) only has what public APIs can read or change (the system settings the user allowed this app to write). */
    fun pages(reduced: Boolean, more: Boolean, dev: Boolean = false): List<Page> = when {
        reduced -> listOf(Page.Sounds, Page.Display, Page.Info)
        more -> listOf(Page.Wifi, Page.Cellular, Page.Bluetooth, Page.DateTime, Page.Sounds, Page.Display, Page.System, Page.Scenes, Page.Defaults, Page.Info)
        else -> listOf(Page.Wifi, Page.Cellular, Page.Bluetooth, Page.DateTime, Page.Sounds)
    } + listOfNotNull(Page.Dev.takeIf { dev && !reduced })

    /** 0..4 bars, the way WifiManager counts them between -100 and -55 dBm. */
    fun signalBars(dbm: Int): Int = (dbm.coerceIn(-100, -55) + 100) * 4 / 45

    /** A secured network needs a passphrase of 8 characters or more; an open one needs none. */
    fun passwordOk(secured: Boolean, password: String): Boolean = !secured || password.length >= 8

    /** The name of the network the phone is on, from `cmd wifi status`; null when it is on none. */
    fun connectedSsid(status: String): String? = Regex("Wifi is connected to \"(.*)\"").find(status)?.groupValues?.get(1)

    /** The city of a zone id ("Europe/Rome" is "Rome", "America/Argentina/Buenos_Aires" is "Buenos Aires"). */
    fun city(id: String): String = id.substringAfterLast('/').replace('_', ' ')

    /** "Rome (UTC+1)", "Kolkata (UTC+5:30)": the offset the zone has at [at]. */
    fun zoneLabel(id: String, at: Long): String {
        val minutes = TimeZone.getTimeZone(id).getOffset(at) / 60_000
        val abs = abs(minutes)
        val offset = "UTC" + (if (minutes < 0) "-" else "+") + abs / 60 + (if (abs % 60 != 0) String.format(Locale.ROOT, ":%02d", abs % 60) else "")
        return "${city(id)} ($offset)"
    }

    /** The ids whose city or id has [query] in it, by city, at most [limit]; nothing for a query of one letter. */
    fun zoneMatches(ids: Collection<String>, query: String, limit: Int = 40): List<String> {
        val q = query.trim()
        if (q.length < 2) return emptyList()
        return ids.filter { it.contains('/') && (it.contains(q, true) || city(it).contains(q, true)) }.sortedBy { city(it) }.take(limit)
    }

    /** [raw] is the value of the roaming key, [Int.MIN_VALUE] when it could not be read: then [phone] says, and a refusal of it means off. */
    fun roamingOn(raw: Int, phone: () -> Boolean): Boolean =
        if (raw == Int.MIN_VALUE) runCatching(phone).getOrDefault(false) else raw == 1

    /** AOSP keeps roaming per subscription as `data_roaming<id>` when the maker uses that; otherwise the plain key. */
    fun roamingKey(subId: Int, perSubscription: Boolean): String = if (subId > 0 && perSubscription) "data_roaming$subId" else "data_roaming"

    /** What goes into the log for a command: never the password of a network. */
    fun describe(args: Array<String>): String {
        val line = if ("connect-network" in args) args.take(4).joinToString(" ") else args.joinToString(" ")
        return line.replace('\n', ' ')
    }

    fun appendHistory(old: List<String>, line: String, max: Int = 50): List<String> = (listOf(line) + old).take(max)

    /** A `settings put <namespace> <key> <value>` as (namespace, key, value); null for any other command. */
    fun settingsPut(args: Array<String>): Triple<String, String, String>? =
        if (args.size == 5 && args[0] == "settings" && args[1] == "put" && args[2] in setOf("system", "secure", "global")) Triple(args[2], args[3], args[4]) else null

    /** The command that brings a key back to [old] (what `settings get` printed): a key that had no value is deleted. */
    fun undoArgs(ns: String, key: String, old: String): Array<String> =
        if (old.isEmpty() || old == "null") arrayOf("settings", "delete", ns, key) else arrayOf("settings", "put", ns, key, old)

    /** A line of the log with what is needed to undo it, after a tab; the text of the line is [lineText]. */
    fun withUndo(line: String, ns: String, key: String, old: String): String = "$line\t$ns\t$key\t${old.replace(Regex("[\t\n\r]"), " ")}"

    fun lineText(line: String): String = line.substringBefore('\t')

    /** The command that undoes the change a line of the log recorded; null for a line that recorded none. */
    fun undoOf(line: String): Array<String>? = line.split('\t').let { p -> if (p.size == 4 && p[1] in setOf("system", "secure", "global") && p[2].isNotBlank()) undoArgs(p[1], p[2], p[3]) else null }
}
