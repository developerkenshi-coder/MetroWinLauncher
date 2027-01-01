package com.metrowin.launcher.photos.video

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min

/** The eight regulations of the picture, each from -1 to 1 with 0 for no change. */
data class Adjust(
    val brightness: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 0f,
    /** Lifts the middle tones without burning the whites. */
    val brilliance: Float = 0f,
    val shadows: Float = 0f,
    val whites: Float = 0f,
    val blacks: Float = 0f,
    /** Negative is cooler (bluer), positive warmer. */
    val temperature: Float = 0f,
) {
    val neutral get() = this == Adjust()
}

/** The part of the picture that stays, as fractions of its width and height. */
data class Crop(val left: Float = 0f, val top: Float = 0f, val right: Float = 1f, val bottom: Float = 1f) {
    val full get() = this == Crop()
    val width get() = right - left
    val height get() = bottom - top

    /** The same with every side kept inside the picture and at least [MIN] wide and tall. */
    fun clamped(): Crop {
        val l = left.coerceIn(0f, 1f - MIN)
        val t = top.coerceIn(0f, 1f - MIN)
        return Crop(l, t, right.coerceIn(l + MIN, 1f), bottom.coerceIn(t + MIN, 1f))
    }

    companion object { const val MIN = 0.05f }
}

/** One piece of the video as it goes in the timeline: the part [startUs] to [endUs] of the source, played at [speed], with its own volume, picture and crop. */
data class Piece(
    val startUs: Long,
    val endUs: Long,
    val speed: Float = 1f,
    /** The volume of the sound of the video as it is (when the voice and the ambient sound are not split). */
    val volume: Float = 1f,
    val voice: Float = 1f,
    val ambient: Float = 1f,
    val adjust: Adjust = Adjust(),
    val crop: Crop = Crop(),
) {
    /** How long it lasts in the timeline. */
    val durationUs: Long get() = ((endUs - startUs) / speed).toLong()
}

/** A line of text over the video, from [startUs] for [durationUs] of the timeline; [x] and [y] are where its middle is, [size] its height as a fraction of the height of the picture. */
data class TextItem(val id: Long, val text: String, val startUs: Long, val durationUs: Long, val x: Float = 0.5f, val y: Float = 0.82f, val size: Float = 0.07f, val color: Int = 0xFFFFFFFF.toInt())

/** A sound from the phone put in the timeline at [startUs]: [uriText] is its address, [sourceUs] the length of it that is used from its start. */
data class AudioItem(val id: Long, val uriText: String, val name: String, val startUs: Long, val sourceUs: Long, val volume: Float = 1f, /** The whole length of the file (the player wants it); [sourceUs] is what is used. */ val totalUs: Long = sourceUs) {
    val endUs get() = startUs + sourceUs
}

/**
 * The editing of one video, all of it plain data and plain functions (nothing here needs a phone, so it is tested): the pieces in the order they play, the texts and the sounds placed
 * on the timeline. Every change returns a new project; the editor keeps the old ones to undo. [sourceUs] is the length of the video that was opened.
 */
data class VideoProject(
    val sourceUs: Long,
    val pieces: List<Piece> = listOf(Piece(0, sourceUs)),
    val texts: List<TextItem> = emptyList(),
    val audios: List<AudioItem> = emptyList(),
    /** Whether the sound of the video was split into voice and ambient (the pieces then use [Piece.voice] and [Piece.ambient]). */
    val split: Boolean = false,
    val nextId: Long = 1,
) {
    /** How long the finished video lasts. */
    val durationUs: Long get() = pieces.sumOf { it.durationUs }

    /** Where piece [index] begins in the timeline. */
    fun pieceStart(index: Int): Long = pieces.take(index).sumOf { it.durationUs }

    /** The piece that plays at [timeUs] of the timeline and how far into it (in the timeline's time) that is; the last piece for a time past the end, the first for a time before it. */
    fun locate(timeUs: Long): Pair<Int, Long> {
        var at = 0L
        for ((i, p) in pieces.withIndex()) {
            if (timeUs < at + p.durationUs || i == pieces.lastIndex) return i to (timeUs - at).coerceIn(0L, p.durationUs)
            at += p.durationUs
        }
        return 0 to 0L
    }

    /** Cuts the piece at [timeUs] in two; the project as it is when either part would be shorter than [MIN_US] (or nothing is there). */
    fun splitAt(timeUs: Long): VideoProject {
        val (i, offset) = locate(timeUs)
        val p = pieces[i]
        val cut = (p.startUs + offset * p.speed).toLong()
        if (cut - p.startUs < MIN_US || p.endUs - cut < MIN_US) return this
        return copy(pieces = pieces.take(i) + p.copy(endUs = cut) + p.copy(startUs = cut) + pieces.drop(i + 1))
    }

    /** Takes piece [index] out; the others close up. The last piece cannot be taken out. */
    fun delete(index: Int): VideoProject {
        if (pieces.size < 2 || index !in pieces.indices) return this
        val from = pieceStart(index)
        val length = pieces[index].durationUs
        return copy(pieces = pieces.filterIndexed { i, _ -> i != index }).moved(from + length, -length).fitted()
    }

    /** Puts a copy of piece [index] after it. */
    fun duplicate(index: Int): VideoProject {
        if (index !in pieces.indices) return this
        val p = pieces[index]
        return copy(pieces = pieces.take(index + 1) + p + pieces.drop(index + 1)).moved(pieceStart(index) + p.durationUs, p.durationUs)
    }

    /** Changes piece [index]; if that makes it longer or shorter (speed), what is after it moves along. */
    fun update(index: Int, change: (Piece) -> Piece): VideoProject {
        if (index !in pieces.indices) return this
        val old = pieces[index]
        val new = change(old).let { it.copy(speed = it.speed.coerceIn(MIN_SPEED, MAX_SPEED), crop = it.crop.clamped()) }
        val after = pieceStart(index) + old.durationUs
        return copy(pieces = pieces.mapIndexed { i, p -> if (i == index) new else p }).moved(after, new.durationUs - old.durationUs).fitted()
    }

    /** Texts and sounds that start at or after [from] move by [by]; what would start before zero starts at zero. */
    private fun moved(from: Long, by: Long): VideoProject =
        copy(texts = texts.map { if (it.startUs >= from) it.copy(startUs = max(0L, it.startUs + by)) else it }, audios = audios.map { if (it.startUs >= from) it.copy(startUs = max(0L, it.startUs + by)) else it })

    /** Texts and sounds cut off at the end of the video; one that is left with nothing is dropped. */
    fun fitted(): VideoProject {
        val end = durationUs
        return copy(
            texts = texts.mapNotNull { t -> val s = min(t.startUs, end); val d = min(t.durationUs, end - s); if (d < MIN_US) null else t.copy(startUs = s, durationUs = d) },
            audios = audios.mapNotNull { a -> val s = min(a.startUs, end); val d = min(a.sourceUs, end - s); if (d < MIN_US) null else a.copy(startUs = s, sourceUs = d) },
        )
    }

    fun addText(text: String, startUs: Long, durationUs: Long = 3_000_000): VideoProject {
        val s = startUs.coerceIn(0L, max(0L, this.durationUs - MIN_US))
        return copy(texts = texts + TextItem(nextId, text, s, durationUs), nextId = nextId + 1).fitted()
    }

    fun updateText(id: Long, change: (TextItem) -> TextItem): VideoProject = copy(texts = texts.map { if (it.id == id) change(it) else it }).fitted()
    fun removeText(id: Long): VideoProject = copy(texts = texts.filter { it.id != id })

    fun addAudio(uriText: String, name: String, lengthUs: Long, startUs: Long): VideoProject {
        val s = startUs.coerceIn(0L, max(0L, durationUs - MIN_US))
        return copy(audios = audios + AudioItem(nextId, uriText, name, s, lengthUs, 1f, lengthUs), nextId = nextId + 1).fitted()
    }

    fun updateAudio(id: Long, change: (AudioItem) -> AudioItem): VideoProject = copy(audios = audios.map { if (it.id == id) change(it) else it }).fitted()
    fun removeAudio(id: Long): VideoProject = copy(audios = audios.filter { it.id != id })

    /** True when nothing was changed from the video as it was opened. */
    val untouched get() = this == VideoProject(sourceUs)

    fun encode(): String = JSONObject().put("v", 1).put("source", sourceUs).put("split", split).put("next", nextId)
        .put("pieces", JSONArray(pieces.map { p ->
            JSONObject().put("s", p.startUs).put("e", p.endUs).put("speed", p.speed.toDouble()).put("vol", p.volume.toDouble()).put("voice", p.voice.toDouble()).put("amb", p.ambient.toDouble())
                .put("adj", JSONArray(listOf(p.adjust.brightness, p.adjust.contrast, p.adjust.saturation, p.adjust.brilliance, p.adjust.shadows, p.adjust.whites, p.adjust.blacks, p.adjust.temperature).map { it.toDouble() }))
                .put("crop", JSONArray(listOf(p.crop.left, p.crop.top, p.crop.right, p.crop.bottom).map { it.toDouble() }))
        }))
        .put("texts", JSONArray(texts.map { JSONObject().put("id", it.id).put("t", it.text).put("s", it.startUs).put("d", it.durationUs).put("x", it.x.toDouble()).put("y", it.y.toDouble()).put("size", it.size.toDouble()).put("c", it.color) }))
        .put("audios", JSONArray(audios.map { JSONObject().put("id", it.id).put("u", it.uriText).put("n", it.name).put("s", it.startUs).put("l", it.sourceUs).put("vol", it.volume.toDouble()).put("tot", it.totalUs) }))
        .toString()

    companion object {
        /** No piece, text or sound is shorter than this. */
        const val MIN_US = 100_000L
        const val MIN_SPEED = 0.25f
        const val MAX_SPEED = 4f

        /** The project in [text] (what [encode] wrote); null when it is not one or its numbers cannot be used. */
        fun decode(text: String): VideoProject? = runCatching {
            val o = JSONObject(text)
            fun floats(a: JSONArray) = (0 until a.length()).map { a.getDouble(it).toFloat() }
            val pieces = o.getJSONArray("pieces").let { a ->
                (0 until a.length()).map { i ->
                    val p = a.getJSONObject(i)
                    val adj = floats(p.getJSONArray("adj"))
                    val crop = floats(p.getJSONArray("crop"))
                    Piece(
                        p.getLong("s"), p.getLong("e"), p.getDouble("speed").toFloat().coerceIn(MIN_SPEED, MAX_SPEED), p.getDouble("vol").toFloat(), p.getDouble("voice").toFloat(), p.getDouble("amb").toFloat(),
                        Adjust(adj[0], adj[1], adj[2], adj[3], adj[4], adj[5], adj[6], adj[7]), Crop(crop[0], crop[1], crop[2], crop[3]).clamped(),
                    )
                }
            }
            val source = o.getLong("source")
            if (pieces.isEmpty() || pieces.any { it.endUs - it.startUs < 1 || it.startUs < 0 || it.endUs > source + 1_000 }) return null
            VideoProject(
                source, pieces,
                o.getJSONArray("texts").let { a -> (0 until a.length()).map { i -> a.getJSONObject(i).let { t -> TextItem(t.getLong("id"), t.getString("t"), t.getLong("s"), t.getLong("d"), t.getDouble("x").toFloat(), t.getDouble("y").toFloat(), t.getDouble("size").toFloat(), t.getInt("c")) } } },
                o.getJSONArray("audios").let { a -> (0 until a.length()).map { i -> a.getJSONObject(i).let { t -> AudioItem(t.getLong("id"), t.getString("u"), t.getString("n"), t.getLong("s"), t.getLong("l"), t.getDouble("vol").toFloat(), t.optLong("tot", t.getLong("l"))) } } },
                o.getBoolean("split"), o.getLong("next"),
            )
        }.getOrNull()
    }
}
