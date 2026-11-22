package com.metrowin.launcher.maps

import android.content.Context
import android.icu.text.MessageFormat
import com.metrowin.launcher.R
import java.util.Locale
import kotlin.math.roundToInt

/**
 * What the voice says that has a number in it (MT65): the units and the ordinals are ICU messages in the string files (`{0, plural, one {# metro} other {# metri}}`), so each
 * language has its own plural rules ("1 kilomètre", "1,5 kilomètre" in French, "1.5 kilometers" in English) and nothing is glued together in the code.
 */
internal object Speech {
    private fun locale(context: Context): Locale = context.resources.configuration.locales[0]

    /** The message of [id] with [args]; the plain text of the string when it cannot be formatted. */
    fun icu(context: Context, id: Int, vararg args: Any): String {
        val pattern = context.getString(id)
        return runCatching { MessageFormat(pattern, locale(context)).format(arrayOf(*args)) }.getOrDefault(pattern)
    }

    /** A distance as the voice says it, in words with the right plural: meters under a kilometer (feet under 161 m in miles), kilometers or miles to a tenth above. */
    fun distance(context: Context, meters: Double, miles: Boolean): String = when {
        miles && meters < 161 -> icu(context, R.string.mt3_say_ft, (meters * 3.28084).roundToInt())
        miles -> icu(context, R.string.mt3_say_mi, (meters / 160.9344).roundToInt() / 10.0)
        meters < 1000 -> icu(context, R.string.mt3_say_m, meters.roundToInt())
        else -> icu(context, R.string.mt3_say_km, (meters / 100).roundToInt() / 10.0)
    }

    /** "In 200 meters: turn left", the whole sentence from one string. */
    fun instruction(context: Context, meters: Double, step: Step, miles: Boolean): String =
        context.getString(R.string.mp_nav_in, distance(context, if (miles) meters else NavMath.spoken(meters), miles), stepText(context, step, spoken = true))
}
