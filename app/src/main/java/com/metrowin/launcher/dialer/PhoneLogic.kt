package com.metrowin.launcher.dialer

import com.metrowin.launcher.data.PhoneCalls
import com.metrowin.launcher.data.RecentCall
import java.time.Instant
import java.time.ZoneId

/** What the screening of a call coming in does with it. */
enum class ScreenVerdict { Allow, Silence, Block }

/** The choices of the screening of calls, pure so they are tried without a phone. */
object CallScreen {
    const val MAX_PREFIXES = 30

    /** Whether [hour] is inside the window that starts at [from] and ends at [to] (it may cross midnight); the same two hours mean all day. */
    fun inWindow(hour: Int, from: Int, to: Int): Boolean = when {
        from == to -> true
        from < to -> hour in from until to
        else -> hour >= from || hour < to
    }

    /**
     * What to do with a call from [number] (null or empty when it is hidden). A contact and an emergency number always ring. A number that starts
     * like one of [prefixes] is refused; the other unknown ones ring without sound in the window, when [silenceUnknown] is on. Nothing else is touched.
     */
    fun verdict(number: String?, known: Boolean, emergency: Boolean, silenceUnknown: Boolean, hour: Int, from: Int, to: Int, prefixes: List<String>): ScreenVerdict {
        if (known || emergency) return ScreenVerdict.Allow
        val clean = number?.let(PhoneCalls::clean).orEmpty()
        if (clean.isNotEmpty() && prefixes.any { it.isNotEmpty() && clean.startsWith(it) }) return ScreenVerdict.Block
        return if (silenceUnknown && inWindow(hour, from, to)) ScreenVerdict.Silence else ScreenVerdict.Allow
    }

    /** The prefixes written in [text] (separated by commas, semicolons or lines), cleaned to digits and signs, without repeats. */
    fun parsePrefixes(text: String): List<String> = text.split(',', ';', '\n').map(PhoneCalls::clean).filter { it.isNotEmpty() }.distinct().take(MAX_PREFIXES)
}

/** The code that hides the number of the caller for one call, by the country of the SIM. The table is small on purpose: operators decide, and a code may not work. */
object HiddenNumber {
    private val CODES = mapOf(
        "it" to "#31#", "fr" to "#31#", "es" to "#31#", "pt" to "#31#", "de" to "*31#", "gb" to "141", "us" to "*67", "ca" to "*67", "au" to "1831",
    )

    fun codeFor(country: String?): String? = CODES[country?.trim()?.lowercase()]

    /** [number] with [code] in front; a number that is already a code (starts with * or #) is left alone. */
    fun apply(code: String, number: String): String = if (number.isEmpty() || number[0] == '*' || number[0] == '#') number else code + number
}

/** When the buzz that counts the minutes of a call comes: 50 seconds into each minute. */
object MinuteBuzz {
    const val AT_MS = 50_000L
    private const val MINUTE = 60_000L

    /** Milliseconds from [now] to the next buzz of a call answered at [connectedAt]; never zero. */
    fun delay(connectedAt: Long, now: Long): Long {
        val into = ((now - connectedAt) % MINUTE + MINUTE) % MINUTE
        return if (into < AT_MS) AT_MS - into else MINUTE - into + AT_MS
    }
}

/** The phone turned face down: the gravity on the axis out of the screen is below the threshold for a few readings in a row (a tilt in passing does not count). */
class FlipDetector(private val threshold: Float = 7.5f, private val needed: Int = 3) {
    private var run = 0

    /** Feeds one reading of the axis z (m/s²); true when the phone has been face down for long enough. */
    fun feed(z: Float): Boolean {
        run = if (z < -threshold) run + 1 else 0
        return run >= needed
    }

    fun reset() {
        run = 0
    }
}

/** The times offered in the texts "I will call you back at ...". */
object DeclineTimes {
    val OFFSETS = listOf(15, 30, 60)

    /** The moments (epoch milliseconds) 15, 30 and 60 minutes after [now], each rounded up to the next five minutes so the text reads like a promise. */
    fun times(now: Long, zone: ZoneId = ZoneId.systemDefault()): List<Long> = OFFSETS.map { plus ->
        val at = Instant.ofEpochMilli(now).atZone(zone).plusMinutes(plus.toLong()).withSecond(0).withNano(0)
        at.plusMinutes(((5 - at.minute % 5) % 5).toLong()).toInstant().toEpochMilli()
    }
}

/** The minutes of talk of the billing period, and when the alert for them is due. */
object MinutesAlert {
    /** Whole minutes of talk of the calls that are not older than [since]. */
    fun minutes(calls: List<RecentCall>, since: Long): Long = CallHistory.stats(calls, since).talkSeconds / 60

    /** True once for each period: the limit is set, reached, and no alert was given since [cycleStart]. */
    fun due(minutes: Long, limit: Int, alertedCycle: Long, cycleStart: Long): Boolean = limit > 0 && minutes >= limit && alertedCycle != cycleStart
}

/** The calls older than a number of days that the daily cleanup takes out of the log. */
object CallCleanup {
    val CHOICES = listOf(30, 90, 180, 365)

    fun cutoff(now: Long, days: Int): Long = now - days * 86_400_000L
}

/** The country the formatting of numbers follows: the SIM, else the network, else the language of the phone, else the US (the framework needs one). */
object PhoneCountry {
    @Volatile
    var sim: String = ""

    @Volatile
    var network: String = ""

    fun pick(sim: String, network: String, locale: String): String = listOf(sim, network, locale).firstOrNull { it.isNotBlank() }?.uppercase() ?: "US"

    val iso: String get() = pick(sim, network, java.util.Locale.getDefault().country)

    fun read(context: android.content.Context) {
        val telephony = context.getSystemService(android.telephony.TelephonyManager::class.java) ?: return
        sim = telephony.simCountryIso.orEmpty()
        network = telephony.networkCountryIso.orEmpty()
    }
}

/** A number read digit by digit, as TalkBack should say it ("3 3 3 1 2 3"): a block of digits would be read as one big number. */
fun spokenNumber(number: String): String = number.filter { !it.isWhitespace() }.toList().joinToString(" ")

/** What the keypad says about a key: its digit and the letters on it ("2, ABC"); a sign has a word ([sign], from the strings). */
fun keyDescription(key: Char, letters: String, sign: String?): String = (sign ?: key.toString()).let { if (letters.isEmpty()) it else "$it, $letters" }
