package com.metrowin.launcher.news

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * Reads an article aloud with the speech engine of the phone, one paragraph at a time ([lines], see [NewsSpeech.lines]). It can pause, go
 * to the next paragraph and go on from where it was. The voices belong to Android: without the voice of the language the engine does not
 * speak (or fetches it itself), and [onMissing] says so. Call [shutdown] when the page closes.
 */
internal class NewsVoice(context: Context, private val onState: (playing: Boolean, at: Int) -> Unit, private val onMissing: () -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private var engine: TextToSpeech? = null
    private var ready = false
    private var lines: List<String> = emptyList()
    private var at = 0
    private var wanted = false

    init {
        engine = TextToSpeech(context.applicationContext) { status ->
            main.post {
                val e = engine ?: return@post
                val usable = status == TextToSpeech.SUCCESS && e.setLanguage(Locale.getDefault()) >= TextToSpeech.LANG_AVAILABLE
                if (!usable) { engine?.shutdown(); engine = null; wanted = false; onMissing(); onState(false, at); return@post }
                e.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) = Unit

                    override fun onDone(id: String?) { main.post { if (id == "n:$at" && wanted) go(at + 1) } }

                    @Deprecated("Deprecated in Java")
                    override fun onError(id: String?) { main.post { if (id == "n:$at") { wanted = false; onState(false, at) } } }
                })
                ready = true
                if (wanted) go(at)
            }
        }
    }

    /** Starts [lines] from paragraph [from]. */
    fun play(lines: List<String>, from: Int = at) {
        this.lines = lines
        wanted = true
        if (ready) go(from.coerceIn(0, (lines.size - 1).coerceAtLeast(0))) else at = from
    }

    /** Stops speaking; [play] goes on from the same paragraph. */
    fun pause() {
        wanted = false
        engine?.stop()
        onState(false, at)
    }

    /** The paragraph [by] places further (negative: back), while it is speaking or paused. */
    fun skip(by: Int) {
        if (lines.isEmpty()) return
        val to = (at + by).coerceIn(0, lines.lastIndex)
        wanted = true
        if (ready) go(to) else at = to
    }

    private fun go(index: Int) {
        val e = engine ?: return
        if (index !in lines.indices) { wanted = false; at = 0; e.stop(); onState(false, 0); return }
        at = index
        e.speak(lines[index], TextToSpeech.QUEUE_FLUSH, null, "n:$index")
        onState(true, index)
    }

    fun shutdown() {
        wanted = false
        engine?.stop()
        engine?.shutdown()
        engine = null
    }
}
