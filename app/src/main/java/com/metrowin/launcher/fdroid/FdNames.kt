package com.metrowin.launcher.fdroid

import android.content.Context
import androidx.annotation.StringRes
import com.metrowin.launcher.R
import java.util.Locale

/**
 * The names the catalog leaves untranslated, in the six languages of the launcher: the index brings the names of the categories and of the
 * anti-features in many languages, and wins when it has the one of the phone; these are for when it does not (a repository of the user's, the
 * first start before the index is read) (F409, F410, F414).
 */
object FdNames {
    /** The order of the columns of [CATEGORIES]. */
    private val LANGUAGES = listOf("en", "it", "de", "es", "fr", "pt")

    /** The column for [language]: English when it is none of the six. */
    fun column(language: String): Int = LANGUAGES.indexOf(language).takeIf { it >= 0 } ?: 0

    private val CATEGORIES: Map<String, List<String>> = mapOf(
        "System" to listOf("System", "Sistema", "System", "Sistema", "Système", "Sistema"),
        "Internet" to listOf("Internet", "Internet", "Internet", "Internet", "Internet", "Internet"),
        "Multimedia" to listOf("Multimedia", "Multimedia", "Multimedia", "Multimedia", "Multimédia", "Multimédia"),
        "Science & Education" to listOf("Science & Education", "Scienza e istruzione", "Wissenschaft & Bildung", "Ciencia y educación", "Sciences et éducation", "Ciência e educação"),
        "Connectivity" to listOf("Connectivity", "Connettività", "Konnektivität", "Conectividad", "Connectivité", "Conectividade"),
        "Security" to listOf("Security", "Sicurezza", "Sicherheit", "Seguridad", "Sécurité", "Segurança"),
        "Sports & Health" to listOf("Sports & Health", "Sport e salute", "Sport & Gesundheit", "Deporte y salud", "Sports et santé", "Desporto e saúde"),
        "Reading" to listOf("Reading", "Lettura", "Lesen", "Lectura", "Lecture", "Leitura"),
        "Writing" to listOf("Writing", "Scrittura", "Schreiben", "Escritura", "Écriture", "Escrita"),
        "Navigation" to listOf("Navigation", "Navigazione", "Navigation", "Navegación", "Navigation", "Navegação"),
        "Keyboard & IME" to listOf("Keyboard & IME", "Tastiere", "Tastatur & IME", "Teclados", "Claviers", "Teclados"),
        "Note" to listOf("Note", "Note", "Notizen", "Notas", "Notes", "Notas"),
        "Development" to listOf("Development", "Sviluppo", "Entwicklung", "Desarrollo", "Développement", "Desenvolvimento"),
        "Puzzle Game" to listOf("Puzzle Game", "Giochi di logica", "Puzzlespiel", "Juego de puzles", "Jeu de réflexion", "Jogo de puzzles"),
        "Phone & SMS" to listOf("Phone & SMS", "Telefono e SMS", "Telefon & SMS", "Teléfono y SMS", "Téléphone et SMS", "Telefone e SMS"),
        "Task" to listOf("Task", "Attività", "Aufgaben", "Tareas", "Tâches", "Tarefas"),
        "Graphics" to listOf("Graphics", "Grafica", "Grafik", "Gráficos", "Graphisme", "Gráficos"),
        "Timer" to listOf("Timer", "Timer", "Timer", "Temporizador", "Minuteur", "Temporizador"),
        "Finance Manager" to listOf("Finance Manager", "Finanze", "Finanzverwaltung", "Finanzas", "Gestion financière", "Finanças"),
        "Messaging" to listOf("Messaging", "Messaggistica", "Nachrichten", "Mensajería", "Messagerie", "Mensagens"),
        "Games" to listOf("Games", "Giochi", "Spiele", "Juegos", "Jeux", "Jogos"),
        "Theming" to listOf("Theming", "Temi", "Themen", "Temas", "Thèmes", "Temas"),
        "Time" to listOf("Time", "Tempo", "Zeit", "Tiempo", "Temps", "Tempo"),
        "Money" to listOf("Money", "Denaro", "Geld", "Dinero", "Argent", "Dinheiro"),
    )

    /** The categories of the table by their name in the index, in the language given (an index in English calls them as the first column does). */
    fun categories(language: String = Locale.getDefault().language): Map<String, String> = column(language).let { c -> CATEGORIES.mapValues { it.value[c] } }

    val categoryIds: Set<String> get() = CATEGORIES.keys

    /** How many languages the table has for each category: tested to be all six. */
    fun categoryColumns(id: String): List<String> = CATEGORIES[id].orEmpty()

    private val ANTI: Map<String, Pair<Int, Int>> = mapOf(
        "Ads" to (R.string.fd_antif_ads to R.string.fd_antif_ads_d),
        "DisabledAlgorithm" to (R.string.fd_antif_disabledalgorithm to R.string.fd_antif_disabledalgorithm_d),
        "KnownVuln" to (R.string.fd_antif_knownvuln to R.string.fd_antif_knownvuln_d),
        "NoSourceSince" to (R.string.fd_antif_nosourcesince to R.string.fd_antif_nosourcesince_d),
        "NonFreeAdd" to (R.string.fd_antif_nonfreeadd to R.string.fd_antif_nonfreeadd_d),
        "NonFreeAssets" to (R.string.fd_antif_nonfreeassets to R.string.fd_antif_nonfreeassets_d),
        "NonFreeDep" to (R.string.fd_antif_nonfreedep to R.string.fd_antif_nonfreedep_d),
        "NonFreeNet" to (R.string.fd_antif_nonfreenet to R.string.fd_antif_nonfreenet_d),
        "Tracking" to (R.string.fd_antif_tracking to R.string.fd_antif_tracking_d),
        "TetheredNet" to (R.string.fd_antif_tetherednet to R.string.fd_antif_tetherednet_d),
        "UpstreamNonFree" to (R.string.fd_antif_upstreamnonfree to R.string.fd_antif_upstreamnonfree_d),
        "NSFW" to (R.string.fd_antif_nsfw to R.string.fd_antif_nsfw_d),
    )

    val antiIds: Set<String> get() = ANTI.keys

    @StringRes fun antiName(id: String): Int? = ANTI[id]?.first

    @StringRes fun antiText(id: String): Int? = ANTI[id]?.second

    /** The anti-features by their name in the index, in the language of the app. */
    fun anti(context: Context): Map<String, String> = ANTI.mapValues { context.getString(it.value.first) }

    /** What each anti-feature means, in the language of the app. */
    fun antiDescriptions(context: Context): Map<String, String> = ANTI.mapValues { context.getString(it.value.second) }
}
