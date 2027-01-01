package com.metrowin.launcher.data

import java.math.BigDecimal
import java.math.BigInteger
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.pow

/** nCr, nPr, gcd and lcm of the calculator engine. Whole numbers only: null is a domain error, infinity an overflow. */
object Combinatorics {
    private const val MAX_STEPS = 100_000.0
    private const val MAX_EXACT = 9.0e15

    fun apply(name: String, a: Double, b: Double): Double? {
        if (a != floor(a) || b != floor(b) || !a.isFinite() || !b.isFinite()) return null
        return when (name) {
            "ncr" -> choose(a, b)
            "npr" -> arrange(a, b)
            "gcd" -> if (abs(a) > MAX_EXACT || abs(b) > MAX_EXACT) null else gcd(abs(a).toLong(), abs(b).toLong()).toDouble()
            "lcm" -> lcm(a, b)
            else -> null
        }
    }

    private fun choose(n: Double, k: Double): Double? {
        if (n < 0 || k < 0 || k > n) return null
        val m = minOf(k, n - k)
        if (m > MAX_STEPS) return Double.POSITIVE_INFINITY
        var result = 1.0
        for (i in 1..m.toLong()) result = result * (n - m + i) / i
        return Math.rint(result)
    }

    private fun arrange(n: Double, r: Double): Double? {
        if (n < 0 || r < 0 || r > n) return null
        if (r > MAX_STEPS) return Double.POSITIVE_INFINITY
        var result = 1.0
        for (i in 0 until r.toLong()) result *= n - i
        return result
    }

    private tailrec fun gcd(a: Long, b: Long): Long = if (b == 0L) a else gcd(b, a % b)

    private fun lcm(a: Double, b: Double): Double? {
        if (abs(a) > MAX_EXACT || abs(b) > MAX_EXACT) return null
        if (a == 0.0 || b == 0.0) return 0.0
        val g = gcd(abs(a).toLong(), abs(b).toLong())
        return abs(a) / g * abs(b)
    }
}

/** The small tools added to the calculator app: tax and discount, loans, hours, wide whole numbers, the crossing of two graphs, the history rules. Pure. */
object CalcMore {
    // --- tax and discount

    class Vat(val net: Double, val vat: Double, val gross: Double)

    /** From the net price to the gross one. */
    fun vatAdd(net: Double, ratePercent: Double): Vat? {
        if (!net.isFinite() || !ratePercent.isFinite() || ratePercent < 0) return null
        val vat = net * ratePercent / 100.0
        return Vat(net, vat, net + vat)
    }

    /** From the gross price to the net one (the tax is split out of it). */
    fun vatSplit(gross: Double, ratePercent: Double): Vat? {
        if (!gross.isFinite() || !ratePercent.isFinite() || ratePercent < 0) return null
        val net = gross / (1 + ratePercent / 100.0)
        return Vat(net, gross - net, gross)
    }

    /** The price after a discount and what is saved. Null for a discount outside 0..100 %. */
    fun discount(price: Double, percent: Double): Pair<Double, Double>? {
        if (!price.isFinite() || !percent.isFinite() || percent < 0 || percent > 100) return null
        val saved = price * percent / 100.0
        return (price - saved) to saved
    }

    // --- loans

    class Instalment(val number: Int, val payment: Double, val interest: Double, val principal: Double, val balance: Double)

    class Loan(val payment: Double, val totalInterest: Double, val schedule: List<Instalment>)

    const val MAX_MONTHS = 600

    /** A loan paid in equal monthly instalments: [annualPercent] is the yearly rate. Null for an amount or a term that makes no sense. */
    fun loan(amount: Double, annualPercent: Double, months: Int): Loan? {
        if (!amount.isFinite() || amount <= 0 || !annualPercent.isFinite() || annualPercent < 0 || months !in 1..MAX_MONTHS) return null
        val r = annualPercent / 1200.0
        val payment = if (r == 0.0) amount / months else amount * r / (1 - (1 + r).pow(-months))
        var balance = amount
        val rows = ArrayList<Instalment>(months)
        var interestSum = 0.0
        for (n in 1..months) {
            val interest = balance * r
            val principal = if (n == months) balance else payment - interest
            balance = if (n == months) 0.0 else balance - principal
            interestSum += interest
            rows += Instalment(n, principal + interest, interest, principal, balance)
        }
        return Loan(payment, interestSum, rows)
    }

    // --- hours and durations

    /** "1:30", "01:30:15" or "90" (minutes are not guessed: a single number is hours) as seconds; null if it is not that. Hours may pass 24. */
    fun parseTime(text: String): Long? {
        val parts = text.trim().split(':')
        if (parts.size !in 1..3 || parts.any { it.isEmpty() || it.length > 6 || !it.all(Char::isDigit) }) return null
        val n = parts.map { it.toLong() }
        if (n.drop(1).any { it > 59 }) return null
        return n[0] * 3600 + (n.getOrNull(1) ?: 0) * 60 + (n.getOrNull(2) ?: 0)
    }

    /** [seconds] as "h:mm:ss" (a minus sign for a negative one). */
    fun formatTime(seconds: Long): String {
        val s = abs(seconds)
        return (if (seconds < 0) "-" else "") + "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60)
    }

    /** The time from [from] to [to] on the clock: across midnight when [to] is earlier (22:00 to 06:00 is 8 hours). Both are seconds in a day. */
    fun clockSpan(from: Long, to: Long): Long = Math.floorMod(to - from, 86_400L)

    // --- wide whole numbers (programmer)

    /** [value] cut to [bits] (8, 16, 32 or 64) as a signed number: 255 in 8 bits is -1. */
    fun wrap(value: Long, bits: Int): Long = if (bits >= 64) value else (value shl (64 - bits)) shr (64 - bits)

    /** [text] in [base] as a number of [bits]: a sign is allowed, and so is the unsigned form of the same width ("FF" is -1 in 8 bits). Null when it does not fit. */
    fun parseWide(text: String, base: Int, bits: Int): Long? {
        val clean = text.trim().replace("_", "")
        if (clean.isEmpty()) return null
        val n = runCatching { BigInteger(clean, base) }.getOrNull() ?: return null
        val min = BigInteger.ONE.shiftLeft(bits - 1).negate()
        val max = BigInteger.ONE.shiftLeft(bits).subtract(BigInteger.ONE)
        if (n < min || n > max) return null
        return wrap(n.toLong(), bits)
    }

    /** [value] in [base]: the decimal form is signed, the others show the bits of the width (two's complement: -1 in 8 bits is FF). */
    fun formatWide(value: Long, base: Int, bits: Int): String {
        val w = wrap(value, bits)
        if (base == 10) return w.toString()
        val unsigned = if (bits >= 64) w else w and ((1L shl bits) - 1)
        return java.lang.Long.toUnsignedString(unsigned, base).uppercase()
    }

    fun applyWide(a: Long, op: CalcTools.Op, b: Long, bits: Int): Long? {
        if ((op == CalcTools.Op.Shl || op == CalcTools.Op.Shr) && b !in 0 until bits) return null
        return CalcTools.apply(wrap(a, bits), op, wrap(b, bits))?.let { wrap(it, bits) }
    }

    /** The bit [index] of [value] flipped. */
    fun flipBit(value: Long, index: Int, bits: Int): Long = wrap(value xor (1L shl index), bits)

    // --- two graphs

    /** The value of [expression] at [x], or null where it has none. */
    fun valueAt(expression: String, x: Double, angle: CalcEngine.Angle): Double? =
        (CalcEngine.evaluate(expression, angle, 0.0, x) as? CalcEngine.Result.Value)?.number

    /** The first x in [from]..[to] where [f] and [g] meet (the sign of the difference changes), found on [steps] points and then refined; null if they do not. */
    fun crossing(f: String, g: String, from: Double, to: Double, angle: CalcEngine.Angle, steps: Int = 400): Double? {
        fun d(x: Double): Double? {
            val a = valueAt(f, x, angle) ?: return null
            val b = valueAt(g, x, angle) ?: return null
            return a - b
        }
        var lx = from
        var ld = d(lx)
        for (i in 1..steps) {
            val x = from + (to - from) * i / steps
            val dx = d(x)
            if (ld != null && dx != null && (ld == 0.0 || ld * dx < 0.0)) {
                // The two ends differ in sign: the bisection narrows the crossing down. A jump over an asymptote would also change sign, so the ends must be close in value.
                var lo = lx; var hi = x; var dlo: Double = ld
                repeat(60) {
                    val mid = (lo + hi) / 2
                    val dm = d(mid) ?: return@repeat
                    if (dlo * dm <= 0) hi = mid else { lo = mid; dlo = dm }
                }
                val at = (lo + hi) / 2
                val residual = d(at)
                if (residual != null && abs(residual) < 1e-6 * maxOf(1.0, abs(valueAt(f, at, angle) ?: 0.0))) return at
            }
            lx = x; ld = dx
        }
        return null
    }

    // --- amounts and history rules

    /** [text] (a number as the calculator writes it, maybe 1.5E+3) as a plain amount for the converter, or null when it is not a short number. */
    fun amountOf(text: String): String? {
        val v = text.replace('−', '-').toDoubleOrNull()?.takeIf { it.isFinite() } ?: return null
        return BigDecimal(v).round(java.math.MathContext(15)).stripTrailingZeros().toPlainString().takeIf { it.length <= CalcLimits.AMOUNT_CHARS }
    }

    /** What the history keeps after [days] days (0 is for ever): the lines pinned stay, and so do those with no date. */
    fun expire(lines: List<CalcSession.Entry>, days: Int, now: Long): List<CalcSession.Entry> {
        if (days <= 0) return lines
        val limit = now - days * 86_400_000L
        return lines.filter { it.pinned || it.at <= 0L || it.at >= limit }
    }

    /** One line of the history as text to share: "2+3 = 5". */
    fun share(entry: CalcSession.Entry): String = entry.expression + " = " + entry.result
}
