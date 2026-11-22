package com.metrowin.launcher.fdroid

import java.text.Normalizer

/** Text as the search sees it: lower case and without accents, letter by letter so a position in the folded text is the same in the shown one. */
object FdText {
    fun fold(text: String): String {
        val out = StringBuilder(text.length)
        for (c in text) {
            val lower = c.lowercaseChar()
            if (lower.code < 128) { out.append(lower); continue }
            val base = Normalizer.normalize(lower.toString(), Normalizer.Form.NFD)[0]
            out.append(if (Character.isLetterOrDigit(base)) base else lower)
        }
        return out.toString()
    }

    /** The words of a text, folded: runs of letters and digits. */
    fun words(text: String): List<String> = WORD.findAll(fold(text)).map { it.value }.toList()

    private val WORD = Regex("[\\p{L}\\p{N}]+")
}

/**
 * What was typed in the search box, taken apart: the words (in any order), the words to leave out (`-word`), the exact phrases
 * (`"two words"`), the package (`pkg:org.x`), the author (`by:name`) and the categories named in the text (`retro games`).
 */
class FdQuery(
    val terms: List<String>,
    val exclude: List<String> = emptyList(),
    val phrases: List<String> = emptyList(),
    val pkg: String = "",
    val author: String = "",
    val categories: Set<String> = emptySet(),
) {
    /** Nothing to look for (a category alone still lists that category). */
    val empty get() = terms.isEmpty() && phrases.isEmpty() && pkg.isEmpty() && author.isEmpty()

    /** All the words that count for ranking and highlighting. */
    val shown get() = terms + phrases.flatMap { FdText.words(it) }

    companion object {
        /** Two letters at least: one letter finds everything. */
        const val MIN = 2

        /** [categoryNames] maps the id of a category to its name in the language of the phone. */
        fun parse(raw: String, categoryNames: Map<String, String> = emptyMap()): FdQuery {
            var rest = raw
            val phrases = ArrayList<String>()
            rest = PHRASE.replace(rest) { m -> FdText.fold(m.groupValues[1]).trim().takeIf { it.length >= MIN }?.let(phrases::add); " " }
            val terms = ArrayList<String>()
            val exclude = ArrayList<String>()
            var pkg = ""
            var author = ""
            for (part in rest.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }) {
                val low = part.lowercase()
                when {
                    low.startsWith("pkg:") -> pkg = low.removePrefix("pkg:").filter { it.isLetterOrDigit() || it in "._-" }
                    low.startsWith("by:") -> author = FdText.fold(low.removePrefix("by:"))
                    low.startsWith("-") && low.length > 1 -> FdText.words(low).forEach { if (it.length >= MIN) exclude += it }
                    else -> FdText.words(low).forEach { if (it.length >= 1) terms += it }
                }
            }
            // "retro games" with a category called Games: the category is applied and its words are not looked for.
            val cats = LinkedHashSet<String>()
            if (categoryNames.isNotEmpty() && terms.isNotEmpty()) {
                val byName = categoryNames.entries.associate { (id, name) -> FdText.words(name).joinToString(" ") to id } +
                    categoryNames.keys.associate { FdText.words(it).joinToString(" ") to it }
                var i = 0
                val left = ArrayList<String>()
                while (i < terms.size) {
                    // The longest name first: "giochi d azione" is one category, not "giochi" and two words.
                    val n = (minOf(4, terms.size - i) downTo 1).firstOrNull { byName.containsKey(terms.subList(i, i + it).joinToString(" ")) }
                    // A lone short word is a word, not a category.
                    if (n != null && (n > 1 || terms.size > 1 || terms[i].length >= 4)) { cats += byName.getValue(terms.subList(i, i + n).joinToString(" ")); i += n } else { left += terms[i]; i++ }
                }
                terms.clear(); terms += left
            }
            return FdQuery(terms, exclude, phrases, pkg, author, cats)
        }

        private val PHRASE = Regex("\"([^\"]*)\"")
    }
}

/** Words that mean the same in the six languages of the launcher, so "calendario" finds an app that says "calendar" (F81). */
object FdSynonyms {
    private val groups: List<Set<String>> = listOf(
        "calendar calendario kalender calendrier agenda",
        "note notes appunti notas notizen notiz memo bloc",
        "mail email posta correo courrier korrespondenz",
        "music musica música musik musique player lettore reproductor reprodutor",
        "video filmati vídeo vidéo film",
        "photo photos foto fotos galleria gallery galería galerie galeria bilder",
        "camera fotocamera cámara kamera caméra câmara",
        "map maps mappa mappe mapa karte carte navigation navigazione navegación navigation",
        "keyboard tastiera teclado tastatur clavier",
        "calculator calcolatrice calculadora rechner calculatrice",
        "clock orologio sveglia alarm reloj uhr horloge relógio despertador wecker",
        "weather meteo wetter clima météo tempo",
        "files file archivio gestore dateien archivos fichiers arquivos manager",
        "pdf reader lettore lector leser lecteur leitor ebook",
        "torch flashlight torcia linterna taschenlampe lampe lanterna",
        "vpn proxy tunnel",
        "password parole contraseña passwort mot passe palavra",
        "chat messaging messaggi mensajes nachrichten messages mensagens sms messenger",
        "phone telefono teléfono telefon téléphone dialer chiamate",
        "contacts contatti contactos kontakte rubrica",
        "todo tasks attività tareas aufgaben tâches tarefas",
        "translate traduttore traductor übersetzer traducteur tradutor translator",
        "game games giochi gioco juegos spiele jeux jogos",
        "news notizie noticias nachrichten actualités notícias rss feed",
        "browser navigatore navegador webbrowser navigateur",
        "launcher schermata home",
        "battery batteria batería batterie bateria akku",
        "radio podcast",
        "wallpaper sfondo fondo hintergrund fond",
    ).map { line -> line.split(" ").map { FdText.fold(it) }.toSet() }

    /** [term] and what means the same. */
    fun expand(term: String): Set<String> = groups.filter { term in it }.flatMapTo(LinkedHashSet<String>().apply { add(term) }) { it }
}

/** Ranking, typing mistakes and the marking of the words found. Pure, so the tests need no phone. */
object FdRank {
    /** The weight of what an app says about [q]: the name counts most, then the package, the summary, the author; a hit only in the long text is 1. */
    fun score(app: FdApp, q: FdQuery): Int {
        val name = FdText.fold(app.name)
        val summary = FdText.fold(app.summary)
        val id = app.id.lowercase()
        val author = FdText.fold(app.author)
        var total = 0
        for (term in q.terms + q.phrases) {
            val alts = FdSynonyms.expand(FdText.fold(term))
            total += alts.maxOf { t ->
                when {
                    name == t -> 14
                    name.startsWith(t) -> 11
                    name.split(' ', '-').any { it.startsWith(t) } -> 9
                    name.contains(t) -> 8
                    id.contains(t) -> 5
                    summary.contains(t) -> 4
                    author.contains(t) -> 2
                    else -> 1
                }
            }
        }
        return total
    }

    /** Distance between two words counting a swap of neighbours as one mistake; more than [max] gives [max] + 1. */
    fun distance(a: String, b: String, max: Int): Int {
        if (kotlin.math.abs(a.length - b.length) > max) return max + 1
        var prev2 = IntArray(b.length + 1)
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            var best = cur[0]
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var d = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) d = minOf(d, prev2[j - 2] + 1)
                cur[j] = d
                if (d < best) best = d
            }
            if (best > max) return max + 1
            prev2 = prev
            prev = cur
        }
        return prev[b.length]
    }

    /** How many mistakes a word of this length may have: none under four letters. */
    fun allowed(length: Int): Int = when { length < 4 -> 0; length < 8 -> 1; else -> 2 }

    /** The ids whose name has, for each word of [terms], a word at most a few mistakes away. [names] pairs an id with its folded name. */
    fun fuzzy(terms: List<String>, names: List<Pair<String, String>>): List<String> {
        if (terms.isEmpty()) return emptyList()
        val out = ArrayList<String>()
        for ((id, name) in names) {
            val words = FdText.words(name) + id.lowercase().split('.', '_', '-')
            if (terms.all { t -> words.any { w -> distance(t, w, allowed(t.length)) <= allowed(t.length) } }) out += id
        }
        return out
    }

    /** The ranges of [text] that hold one of [words] (folded), merged, to mark them. */
    fun marks(text: String, words: Collection<String>): List<IntRange> {
        if (words.isEmpty()) return emptyList()
        val folded = FdText.fold(text)
        val found = ArrayList<IntRange>()
        for (w in words.filter { it.isNotEmpty() }.distinct()) {
            var from = 0
            while (true) {
                val at = folded.indexOf(w, from)
                if (at < 0) break
                found += at until at + w.length
                from = at + w.length
            }
        }
        return found.sortedBy { it.first }.fold(ArrayList<IntRange>()) { acc, r ->
            if (acc.isNotEmpty() && r.first <= acc.last().last + 1) acc[acc.lastIndex] = acc.last().first..maxOf(acc.last().last, r.last) else acc += r
            acc
        }
    }
}
