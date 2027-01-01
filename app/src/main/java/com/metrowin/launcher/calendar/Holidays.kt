package com.metrowin.launcher.calendar

import androidx.annotation.StringRes
import com.metrowin.launcher.R
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.TemporalAdjusters

/** The public holidays that [Holidays] knows, each with its name (in the six languages of the launcher). */
enum class Holiday(@param:StringRes val label: Int) {
    NewYear(R.string.hol_new_year), Epiphany(R.string.hol_epiphany), GoodFriday(R.string.hol_good_friday), Easter(R.string.hol_easter), EasterMonday(R.string.hol_easter_monday),
    LabourDay(R.string.hol_labour), Ascension(R.string.hol_ascension), WhitMonday(R.string.hol_whit_monday), CorpusChristi(R.string.hol_corpus_christi), Assumption(R.string.hol_assumption),
    AllSaints(R.string.hol_all_saints), Immaculate(R.string.hol_immaculate), Christmas(R.string.hol_christmas), BoxingDay(R.string.hol_boxing_day),
    LiberationIt(R.string.hol_liberation_it), RepublicIt(R.string.hol_republic_it), UnityDe(R.string.hol_unity_de), NationalEs(R.string.hol_national_es), ConstitutionEs(R.string.hol_constitution_es),
    VictoryFr(R.string.hol_victory_fr), BastilleFr(R.string.hol_bastille_fr), ArmisticeFr(R.string.hol_armistice_fr), FreedomPt(R.string.hol_freedom_pt), PortugalDay(R.string.hol_portugal_day),
    RepublicPt(R.string.hol_republic_pt), RestorationPt(R.string.hol_restoration_pt), EarlyMayGb(R.string.hol_early_may_gb), SpringGb(R.string.hol_spring_gb), SummerGb(R.string.hol_summer_gb),
    MlkUs(R.string.hol_mlk_us), PresidentsUs(R.string.hol_presidents_us), MemorialUs(R.string.hol_memorial_us), JuneteenthUs(R.string.hol_juneteenth_us), IndependenceUs(R.string.hol_independence_us),
    LaborUs(R.string.hol_labor_us), ColumbusUs(R.string.hol_columbus_us), VeteransUs(R.string.hol_veterans_us), ThanksgivingUs(R.string.hol_thanksgiving_us),
}

/** The days of public holiday of a few countries, worked out on the phone (Easter by the usual rule, fixed dates, "the third Monday"): no network, no account. Only the holidays of the whole country. */
object Holidays {
    /** The countries that have a list: the two-letter code of each. */
    val COUNTRIES = listOf("IT", "DE", "ES", "FR", "PT", "GB", "US")

    /** The Sunday of Easter of [year] (Gregorian calendar). */
    fun easter(year: Int): LocalDate {
        val a = year % 19; val b = year / 100; val c = year % 100
        val d = b / 4; val e = b % 4; val f = (b + 8) / 25; val g = (b - f + 1) / 3
        val h = (19 * a + b - d - g + 15) % 30
        val i = c / 4; val k = c % 4
        val l = (32 + 2 * e + 2 * i - h - k) % 7
        val m = (a + 11 * h + 22 * l) / 451
        val month = (h + l - 7 * m + 114) / 31
        val day = (h + l - 7 * m + 114) % 31 + 1
        return LocalDate.of(year, month, day)
    }

    private fun nth(year: Int, month: Int, dow: DayOfWeek, n: Int) = LocalDate.of(year, month, 1).with(TemporalAdjusters.dayOfWeekInMonth(n, dow))
    private fun last(year: Int, month: Int, dow: DayOfWeek) = LocalDate.of(year, month, 1).with(TemporalAdjusters.lastInMonth(dow))

    /** The holidays of [country] in [year], by date. An unknown country has none. */
    fun of(country: String, year: Int): List<Pair<LocalDate, Holiday>> {
        val easter = easter(year)
        fun d(m: Int, day: Int) = LocalDate.of(year, m, day)
        val list: List<Pair<LocalDate, Holiday>> = when (country.uppercase()) {
            "IT" -> listOf(d(1, 1) to Holiday.NewYear, d(1, 6) to Holiday.Epiphany, easter to Holiday.Easter, easter.plusDays(1) to Holiday.EasterMonday, d(4, 25) to Holiday.LiberationIt, d(5, 1) to Holiday.LabourDay,
                d(6, 2) to Holiday.RepublicIt, d(8, 15) to Holiday.Assumption, d(11, 1) to Holiday.AllSaints, d(12, 8) to Holiday.Immaculate, d(12, 25) to Holiday.Christmas, d(12, 26) to Holiday.BoxingDay)
            "DE" -> listOf(d(1, 1) to Holiday.NewYear, easter.minusDays(2) to Holiday.GoodFriday, easter to Holiday.Easter, easter.plusDays(1) to Holiday.EasterMonday, d(5, 1) to Holiday.LabourDay,
                easter.plusDays(39) to Holiday.Ascension, easter.plusDays(50) to Holiday.WhitMonday, d(10, 3) to Holiday.UnityDe, d(12, 25) to Holiday.Christmas, d(12, 26) to Holiday.BoxingDay)
            "ES" -> listOf(d(1, 1) to Holiday.NewYear, d(1, 6) to Holiday.Epiphany, easter.minusDays(2) to Holiday.GoodFriday, d(5, 1) to Holiday.LabourDay, d(8, 15) to Holiday.Assumption,
                d(10, 12) to Holiday.NationalEs, d(11, 1) to Holiday.AllSaints, d(12, 6) to Holiday.ConstitutionEs, d(12, 8) to Holiday.Immaculate, d(12, 25) to Holiday.Christmas)
            "FR" -> listOf(d(1, 1) to Holiday.NewYear, easter to Holiday.Easter, easter.plusDays(1) to Holiday.EasterMonday, d(5, 1) to Holiday.LabourDay, d(5, 8) to Holiday.VictoryFr,
                easter.plusDays(39) to Holiday.Ascension, easter.plusDays(50) to Holiday.WhitMonday, d(7, 14) to Holiday.BastilleFr, d(8, 15) to Holiday.Assumption, d(11, 1) to Holiday.AllSaints,
                d(11, 11) to Holiday.ArmisticeFr, d(12, 25) to Holiday.Christmas)
            "PT" -> listOf(d(1, 1) to Holiday.NewYear, easter.minusDays(2) to Holiday.GoodFriday, easter to Holiday.Easter, d(4, 25) to Holiday.FreedomPt, d(5, 1) to Holiday.LabourDay,
                easter.plusDays(60) to Holiday.CorpusChristi, d(6, 10) to Holiday.PortugalDay, d(8, 15) to Holiday.Assumption, d(10, 5) to Holiday.RepublicPt, d(11, 1) to Holiday.AllSaints,
                d(12, 1) to Holiday.RestorationPt, d(12, 8) to Holiday.Immaculate, d(12, 25) to Holiday.Christmas)
            "GB" -> listOf(d(1, 1) to Holiday.NewYear, easter.minusDays(2) to Holiday.GoodFriday, easter.plusDays(1) to Holiday.EasterMonday, nth(year, 5, DayOfWeek.MONDAY, 1) to Holiday.EarlyMayGb,
                last(year, 5, DayOfWeek.MONDAY) to Holiday.SpringGb, last(year, 8, DayOfWeek.MONDAY) to Holiday.SummerGb, d(12, 25) to Holiday.Christmas, d(12, 26) to Holiday.BoxingDay)
            "US" -> listOf(d(1, 1) to Holiday.NewYear, nth(year, 1, DayOfWeek.MONDAY, 3) to Holiday.MlkUs, nth(year, 2, DayOfWeek.MONDAY, 3) to Holiday.PresidentsUs, last(year, 5, DayOfWeek.MONDAY) to Holiday.MemorialUs,
                d(6, 19) to Holiday.JuneteenthUs, d(7, 4) to Holiday.IndependenceUs, nth(year, 9, DayOfWeek.MONDAY, 1) to Holiday.LaborUs, nth(year, 10, DayOfWeek.MONDAY, 2) to Holiday.ColumbusUs,
                d(11, 11) to Holiday.VeteransUs, nth(year, 11, DayOfWeek.THURSDAY, 4) to Holiday.ThanksgivingUs, d(12, 25) to Holiday.Christmas)
            else -> emptyList()
        }
        return list.sortedBy { it.first }
    }

    /** The countries to start with: the one of the phone's region if there is a list for it, else none. */
    fun defaultCountries(region: String): Set<String> = region.uppercase().takeIf { it in COUNTRIES }?.let { setOf(it) } ?: emptySet()

    /** The read-only all-day entries for the holidays of [countries] that fall in [range]; a holiday that two countries share on one day is shown once. */
    fun entries(countries: Set<String>, range: ClosedRange<LocalDate>, label: (Holiday) -> String, calendarName: String): List<CalEvent> {
        val seen = HashSet<Long>()
        val out = ArrayList<CalEvent>()
        for (year in range.start.year..range.endInclusive.year) for (code in countries) for ((day, h) in of(code, year)) {
            if (day < range.start || day > range.endInclusive) continue
            val id = -(9_000_000_000_000L + year * 100_000L + day.dayOfYear * 100L + h.ordinal)
            if (!seen.add(id)) continue
            val start = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            out += CalEvent(id, 0, label(h), start, start + 86_400_000L, true, calendarName = calendarName, readOnly = true, holiday = true)
        }
        return out
    }
}
