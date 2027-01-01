package com.metrowin.launcher.wallet

import android.graphics.Bitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.MultiFormatWriter
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.BitMatrix
import com.google.zxing.common.HybridBinarizer
import org.json.JSONArray
import org.json.JSONObject

/** The kinds of code a card of the wallet can be drawn as. The first six are the oldest: cards saved with them keep their names. */
enum class CodeFormat(val zxing: BarcodeFormat, val twoDimensional: Boolean) {
    Code128(BarcodeFormat.CODE_128, false), Ean13(BarcodeFormat.EAN_13, false), Code39(BarcodeFormat.CODE_39, false),
    Qr(BarcodeFormat.QR_CODE, true), Aztec(BarcodeFormat.AZTEC, true), Pdf417(BarcodeFormat.PDF_417, true),
    Ean8(BarcodeFormat.EAN_8, false), UpcA(BarcodeFormat.UPC_A, false), UpcE(BarcodeFormat.UPC_E, false),
    Itf(BarcodeFormat.ITF, false), Codabar(BarcodeFormat.CODABAR, false), DataMatrix(BarcodeFormat.DATA_MATRIX, true);

    companion object {
        fun of(format: BarcodeFormat): CodeFormat? = entries.firstOrNull { it.zxing == format }
    }
}

enum class CardKind { Loyalty, Ticket, Other }

enum class SortMode { Name, Expiry, LastUsed, MostUsed, Manual }

enum class ExpiryState { None, Valid, Soon, Expired }

/**
 * A card of the wallet: a loyalty card, a ticket, anything with a code. [expiry] is the last day it is good, as an epoch day (0 for
 * no date); [color] is a number of the accent colours (0 for the accent of the phone). [lastUsed] (epoch milliseconds, 0 for never) and [uses]
 * are kept only when the user asks the wallet to remember.
 */
data class Card(
    val id: String,
    val name: String,
    val code: String,
    val format: CodeFormat = CodeFormat.Code128,
    val kind: CardKind = CardKind.Loyalty,
    val expiry: Long = 0L,
    val note: String = "",
    val color: Int = 0,
    val created: Long = 0L,
    val favorite: Boolean = false,
    val lastUsed: Long = 0L,
    val uses: Int = 0,
    /** Facts of a pass (seat, platform, passenger...) as label and value, shown on the card; never the code. */
    val details: List<Pair<String, String>> = emptyList(),
    /** When the event of a pass takes place (epoch milliseconds, 0 for none) and where, for "add to the calendar". */
    val eventAt: Long = 0L,
    val place: String = "",
    /** Private data the card carries; each is hidden on the card until the user asks to see it. */
    val pin: String = "",
    val holder: String = "",
    val number: String = "",
    val phone: String = "",
    /** A label of the user's own ("" for none) used to group the cards. */
    val label: String = "",
    /** The place the user dragged the card to (1, 2, 3...; 0 while it was never moved, which puts it after the moved ones). */
    val order: Long = 0L,
    /** Names of the encrypted pictures of the front and the back ("" for none), see [WalletPhotos]. */
    val front: String = "",
    val back: String = "",
    /** The reminder that warns of the end date ([WalletAlerts]); 0 for none. */
    val reminderId: Long = 0L,
)

/** What the wallet does with cards. Pure but for the pictures, which need the bitmap classes of Android only to be read. */
object Wallet {
    const val MAX_CARDS = 200
    const val MAX_CODE = 512
    const val MAX_NAME = 60
    const val MAX_NOTE = 500
    const val MAX_ACCENT = 15
    const val MAX_FIELD = 60
    const val MAX_LABEL = 24
    const val MAX_LABELS = 30
    const val MAX_DETAILS = 12

    /** The biggest file taken for a backup of the wallet. */
    const val MAX_IMPORT_BYTES = 4_000_000

    /** A card that is good for this many days or fewer is "soon" to be no good. */
    const val SOON_DAYS = 30L

    /** The matrix of [code] drawn as [format], or null when the code cannot be written in that format (a letter in an EAN, a wrong length). */
    fun matrix(code: String, format: CodeFormat): BitMatrix? = runCatching {
        val hints = mapOf(EncodeHintType.MARGIN to 0, EncodeHintType.CHARACTER_SET to "UTF-8")
        val width = if (format.twoDimensional) 0 else 600
        val height = if (format.twoDimensional) 0 else 1
        MultiFormatWriter().encode(code, format.zxing, width, height, hints)
    }.getOrNull()

    fun valid(code: String, format: CodeFormat): Boolean = code.isNotBlank() && code.length <= MAX_CODE && matrix(code, format) != null

    /**
     * [code] with the check digit a shorter EAN or UPC leaves out added (12 digits for an EAN-13, 7 for an EAN-8, 11 for a UPC-A), so the
     * card shows the whole number under the bars. Anything else comes back as it is; a number with a wrong check digit is left to [valid].
     */
    fun completed(code: String, format: CodeFormat): String {
        val missing = when (format) {
            CodeFormat.Ean13 -> 12
            CodeFormat.Ean8 -> 7
            CodeFormat.UpcA -> 11
            else -> return code
        }
        return if (code.length == missing && code.all { it in '0'..'9' }) code + checkDigit(code) else code
    }

    /** The GS1 check digit of [digits] (the number without it): the digits from the right count 3, 1, 3, 1... */
    fun checkDigit(digits: String): Char {
        val sum = digits.reversed().withIndex().sumOf { (i, c) -> (c - '0') * if (i % 2 == 0) 3 else 1 }
        return '0' + (10 - sum % 10) % 10
    }

    /** The code in a picture, and its format; null when there is none that can be read. */
    fun read(bitmap: Bitmap): Pair<String, CodeFormat>? = runCatching {
        val pixels = IntArray(bitmap.width * bitmap.height).also { bitmap.getPixels(it, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height) }
        val source = RGBLuminanceSource(bitmap.width, bitmap.height, pixels)
        val result = MultiFormatReader().apply { setHints(readHints()) }.decode(BinaryBitmap(HybridBinarizer(source)))
        CodeFormat.of(result.barcodeFormat)?.let { result.text to it }
    }.getOrNull()

    /** Light codes on a dark ground are read too (ALSO_INVERTED), which a QR code on a dark screen needs. */
    internal fun readHints(): Map<DecodeHintType, Any> =
        mapOf(DecodeHintType.TRY_HARDER to true, DecodeHintType.ALSO_INVERTED to true, DecodeHintType.POSSIBLE_FORMATS to CodeFormat.entries.map { it.zxing })

    /** Days until the card is no good (negative when it is not), or null for a card with no date. */
    fun daysLeft(card: Card, today: Long): Long? = card.expiry.takeIf { it != 0L }?.minus(today)

    fun expiryState(card: Card, today: Long): ExpiryState {
        val left = daysLeft(card, today) ?: return ExpiryState.None
        return when {
            left < 0 -> ExpiryState.Expired
            left <= SOON_DAYS -> ExpiryState.Soon
            else -> ExpiryState.Valid
        }
    }

    /** Whether [card] answers a search: the name, and with [inNote] the note as well. A blank [query] matches all. */
    fun matches(card: Card, query: String, inNote: Boolean = true): Boolean {
        val q = query.trim()
        return q.isEmpty() || card.name.contains(q, true) || card.label.contains(q, true) || (inNote && card.note.contains(q, true))
    }

    /** [cards] in the order asked; the favourites come first, and cards that tie keep the order of the name. */
    fun sorted(cards: List<Card>, mode: SortMode): List<Card> {
        val byName = compareBy<Card> { it.name.lowercase() }
        val order = when (mode) {
            SortMode.Name -> byName
            // No date goes last, the nearest date first.
            SortMode.Expiry -> compareBy<Card> { if (it.expiry == 0L) Long.MAX_VALUE else it.expiry }.then(byName)
            SortMode.LastUsed -> compareByDescending<Card> { it.lastUsed }.then(byName)
            SortMode.MostUsed -> compareByDescending<Card> { it.uses }.then(byName)
            // Never dragged goes last, in the order of the name.
            SortMode.Manual -> compareBy<Card> { if (it.order == 0L) Long.MAX_VALUE else it.order }.then(byName)
        }
        return cards.sortedWith(compareByDescending<Card> { it.favorite }.then(order))
    }

    /** [cards] as JSON; with [local] false (a backup) the names of pictures and of reminders, which mean nothing on another phone, are left out. */
    fun encode(cards: List<Card>, local: Boolean = true): String = JSONArray().also { array ->
        cards.forEach {
            val o = JSONObject().put("id", it.id).put("name", it.name).put("code", it.code).put("format", it.format.name).put("kind", it.kind.name)
                .put("expiry", it.expiry).put("note", it.note).put("color", it.color).put("created", it.created)
                .put("favorite", it.favorite).put("lastUsed", it.lastUsed).put("uses", it.uses)
            if (it.details.isNotEmpty()) o.put("details", JSONArray().also { a -> it.details.forEach { (k, v) -> a.put(JSONArray().put(k).put(v)) } })
            if (it.eventAt != 0L) o.put("eventAt", it.eventAt)
            listOf("place" to it.place, "pin" to it.pin, "holder" to it.holder, "number" to it.number, "phone" to it.phone, "label" to it.label).forEach { (k, v) -> if (v.isNotEmpty()) o.put(k, v) }
            if (it.order != 0L) o.put("order", it.order)
            if (local) {
                if (it.front.isNotEmpty()) o.put("front", it.front)
                if (it.back.isNotEmpty()) o.put("back", it.back)
                if (it.reminderId != 0L) o.put("reminderId", it.reminderId)
            }
            array.put(o)
        }
    }.toString()

    fun decode(json: String?): List<Card> = runCatching {
        val array = JSONArray(json ?: return emptyList())
        (0 until minOf(array.length(), MAX_CARDS)).mapNotNull { i ->
            runCatching {
                val o = array.getJSONObject(i)
                val format = runCatching { CodeFormat.valueOf(o.optString("format", "Code128")) }.getOrDefault(CodeFormat.Code128)
                Card(
                    id = o.getString("id").take(64), name = o.getString("name").take(MAX_NAME), code = o.getString("code").take(MAX_CODE), format = format,
                    kind = runCatching { CardKind.valueOf(o.optString("kind", "Loyalty")) }.getOrDefault(CardKind.Loyalty),
                    expiry = o.optLong("expiry"), note = o.optString("note").take(MAX_NOTE), color = o.optInt("color").coerceIn(0, MAX_ACCENT), created = o.optLong("created"),
                    favorite = o.optBoolean("favorite"), lastUsed = o.optLong("lastUsed"), uses = o.optInt("uses").coerceAtLeast(0),
                    details = o.optJSONArray("details")?.let { a -> (0 until minOf(a.length(), MAX_DETAILS)).mapNotNull { j -> a.optJSONArray(j)?.let { p -> p.optString(0).take(MAX_FIELD) to p.optString(1).take(MAX_DETAIL_VALUE) } } }.orEmpty(),
                    eventAt = o.optLong("eventAt"), place = o.optString("place").take(MAX_NAME),
                    pin = o.optString("pin").take(MAX_FIELD), holder = o.optString("holder").take(MAX_FIELD), number = o.optString("number").take(MAX_FIELD), phone = o.optString("phone").take(MAX_FIELD),
                    label = o.optString("label").take(MAX_LABEL), order = o.optLong("order"),
                    front = o.optString("front").takeIf { WalletPhotos.valid(it) }.orEmpty(), back = o.optString("back").takeIf { WalletPhotos.valid(it) }.orEmpty(),
                    reminderId = o.optLong("reminderId"),
                )
            }.getOrNull()
        }
    }.getOrDefault(emptyList())

    /** [incoming] joined to [existing]: a card with the same id is replaced by the incoming one (which keeps the pictures and the reminder of this phone), the others are added. */
    fun merge(existing: List<Card>, incoming: List<Card>): List<Card> {
        val byId = LinkedHashMap<String, Card>()
        existing.forEach { byId[it.id] = it }
        incoming.forEach { new -> byId[new.id] = byId[new.id]?.let { old -> new.copy(front = old.front, back = old.back, reminderId = old.reminderId) } ?: new }
        return byId.values.take(MAX_CARDS)
    }

    const val MAX_DETAIL_VALUE = 120

    /** A card other than [exceptId] with the same code and format: what a new card would duplicate. */
    fun duplicate(cards: List<Card>, code: String, format: CodeFormat, exceptId: String): Card? =
        cards.firstOrNull { it.id != exceptId && it.format == format && it.code == code }

    /** [cards] with the places of [ids] (as the list shows them after a drag) written in `order`. */
    fun reordered(cards: List<Card>, ids: List<String>): List<Card> {
        val place = ids.withIndex().associate { (i, id) -> id to i + 1L }
        return cards.map { c -> place[c.id]?.let { c.copy(order = it) } ?: c }
    }

    /** [ids] with [id] moved by [delta] places (the step of the actions for a screen reader); as they are at the end already. */
    fun moved(ids: List<String>, id: String, delta: Int): List<String> {
        val from = ids.indexOf(id)
        val to = from + delta
        if (from < 0 || to !in ids.indices) return ids
        return ids.toMutableList().apply { add(to, removeAt(from)) }
    }

    /** [label] as it may be kept: one line, at most [MAX_LABEL] characters, and "" when a new one would be the [MAX_LABELS]+1st. */
    fun cleanLabel(label: String, cards: List<Card>): String {
        val clean = label.trim().replace(Regex("\\s+"), " ").take(MAX_LABEL)
        val known = labels(cards)
        known.firstOrNull { it.equals(clean, true) }?.let { return it }
        return if (clean.isEmpty() || known.size >= MAX_LABELS) "" else clean
    }

    /** The labels in use, in the order of the alphabet. */
    fun labels(cards: List<Card>): List<String> = cards.map { it.label }.filter { it.isNotEmpty() }.distinct().sortedBy { it.lowercase() }

    /** [rows] (already in the order asked) in the groups of their labels: the labels in the order of the alphabet, the cards with none last under "". */
    fun byLabel(rows: List<Card>): List<Pair<String, List<Card>>> {
        val named = labels(rows).map { l -> l to rows.filter { it.label == l } }
        val none = rows.filter { it.label.isEmpty() }
        return if (none.isEmpty()) named else named + ("" to none)
    }

    /** The tickets that ended more than [days] days ago (0 or less: none), the ones the wallet may drop. */
    fun expiredTickets(cards: List<Card>, today: Long, days: Int): List<Card> =
        if (days <= 0) emptyList() else cards.filter { it.kind == CardKind.Ticket && it.expiry != 0L && today - it.expiry > days }

    /** How many cards end within [SOON_DAYS] days (today included) and have not ended. */
    fun expiringCount(cards: List<Card>, today: Long): Int = cards.count { expiryState(it, today) == ExpiryState.Soon }

    /** The digits of [code] in groups of four ("1234 5678 90") for a number to be read aloud; anything with a letter or a sign is left as it is. */
    fun grouped(code: String): String = if (code.isNotEmpty() && code.all { it in '0'..'9' }) code.chunked(4).joinToString(" ") else code

    /** Whether the wallet should say that a backup is due: it holds cards, and 90 days passed since the last one (or since the wallet was first seen) or 5 cards were added since. */
    fun backupDue(count: Int, lastExport: Long, base: Long, added: Int, now: Long): Boolean {
        if (count == 0) return false
        val since = maxOf(lastExport, base)
        return added >= BACKUP_CARDS || (since != 0L && now - since >= BACKUP_DAYS * 86_400_000L)
    }

    const val BACKUP_DAYS = 90L
    const val BACKUP_CARDS = 5

    /** How many of [incoming] are in [merged]: the number to tell the user, which is smaller than the file when the wallet is full. */
    fun accepted(merged: List<Card>, incoming: List<Card>): Int = merged.map { it.id }.toSet().let { ids -> incoming.map { it.id }.distinct().count { it in ids } }
}
