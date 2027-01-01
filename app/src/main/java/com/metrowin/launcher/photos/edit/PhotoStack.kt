package com.metrowin.launcher.photos.edit

import org.json.JSONArray
import org.json.JSONObject

/** The tools of the studio; the number of a tool never changes (it is kept in the file of a stack). */
enum class Tool(val id: Int) {
    Crop(1), Tune(2), WhiteBalance(4), Curves(5), Hsl(6), Details(7), Tonality(8), Vignette(9), BlackWhite(10), Grain(11), Lens(12), Selective(13), Brush(14), Heal(15), Perspective(16), Frame(17), Text(18), Double(19), Portrait(20), Gradient(21), Denoise(22), LensFix(23), Hdr(24);

    /** The tools that change where the parts of the picture are: they go first, in the order of this number (the lens correction, which needs the middle of the lens, first), so that the places of the others are those of the picture as it is seen. */
    val geometryRank get() = when (this) { LensFix -> 0; Crop -> 1; Perspective -> 2; Frame -> 3; else -> -1 }
    val geometry get() = geometryRank >= 0

    companion object { fun of(id: Int) = entries.firstOrNull { it.id == id } }
}

/** One step of a stack: a tool and the numbers it was given (what they mean is the business of the tool). */
class Step(val tool: Tool, val values: FloatArray) {
    override fun equals(other: Any?) = other is Step && other.tool == tool && other.values.contentEquals(values)
    override fun hashCode() = tool.hashCode() * 31 + values.contentHashCode()
    override fun toString() = "$tool${values.toList()}"
}

/**
 * What was done to a picture, step by step, kept apart from the picture: the original is never changed, and a step can be changed or taken out later. A tool is used once in a stack: using
 * it again changes its step. Every change gives a new stack.
 */
class PhotoStack(val steps: List<Step> = emptyList()) {
    val neutral get() = steps.isEmpty()

    fun step(tool: Tool): Step? = steps.firstOrNull { it.tool == tool }

    /** The stack with [step] in it: it takes the place of the step of its tool, or goes last (a tool of [Tool.geometry] goes before every tool that is not, and after the geometry tools that come before it in the list; the text stays last, to be over the rest). A step that changes nothing ([neutral]) takes the tool out. */
    fun with(step: Step, neutral: Boolean = false): PhotoStack {
        val rest = steps.filter { it.tool != step.tool }
        if (neutral) return PhotoStack(rest)
        val at = steps.indexOfFirst { it.tool == step.tool }
        return PhotoStack(if (at >= 0) steps.toMutableList().also { it[at] = step } else if (step.tool.geometry) rest.toMutableList().also { l -> l.add(l.count { it.tool.geometry && it.tool.geometryRank < step.tool.geometryRank }, step) } else if (step.tool != Tool.Text && rest.lastOrNull()?.tool == Tool.Text) rest.dropLast(1) + step + rest.last() else rest + step)
    }

    fun without(tool: Tool) = PhotoStack(steps.filter { it.tool != tool })

    override fun equals(other: Any?) = other is PhotoStack && other.steps == steps
    override fun hashCode() = steps.hashCode()

    fun encode(): String = JSONObject().put("v", 1).put("steps", JSONArray(steps.map { s -> JSONObject().put("t", s.tool.id).put("v", JSONArray(s.values.map { it.toDouble() })) })).toString()

    companion object {
        /** The stack in [text] (what [encode] wrote); an empty one when it is not one. A step of a tool this version does not know is left out. */
        fun decode(text: String): PhotoStack = runCatching {
            val a = JSONObject(text).getJSONArray("steps")
            PhotoStack((0 until a.length()).mapNotNull { i ->
                val o = a.getJSONObject(i)
                val tool = Tool.of(o.getInt("t")) ?: return@mapNotNull null
                val v = o.getJSONArray("v")
                Step(tool, FloatArray(v.length()) { v.getDouble(it).toFloat() })
            })
        }.getOrDefault(PhotoStack())
    }
}
