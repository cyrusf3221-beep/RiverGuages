package com.rivergauges.app

import java.text.NumberFormat
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

const val HOUR = 3_600_000L

/** High or low water: today's flow against the long-term percentiles USGS keeps for this calendar day. */
data class Level(val word: String, val alert: Boolean)

fun levelOf(flow: Double?, p: List<Double>?): Level? {
    if (flow == null || p == null || p.size < 5) return null
    val (p10, p25, _, p75, p90) = p
    return when {
        !p90.isNaN() && flow > p90 -> Level("High water", true)
        !p75.isNaN() && flow > p75 -> Level("Above normal", false)
        !p10.isNaN() && flow < p10 -> Level("Low water", true)
        !p25.isNaN() && flow < p25 -> Level("Below normal", false)
        !p25.isNaN() || !p75.isNaN() -> Level("Normal", false)
        else -> null
    }
}

/**
 * Rough visibility from turbidity: about 10 ft at 1 FNU, about 3 ft at 5 FNU, under a foot past 25 FNU.
 * A rule of thumb, not a measurement: color, sun and depth change what you actually see.
 */
fun visibilityInches(fnu: Double) = min(120.0, max(1.0, 120.0 * max(fnu, 0.5).pow(-0.75)))

fun visibilityText(fnu: Double): String {
    val inches = visibilityInches(fnu)
    return if (inches < 12) "~${inches.roundToInt()} in" else "~${(inches / 6).roundToInt() / 2.0} ft".replace(".0 ft", " ft")
}

/** Is the gauge reporting? Judged at the last successful load, so a phone that could not load does not blame the gauge. */
data class Health(val word: String, val ok: Boolean, val detail: String)

fun healthOf(r: Reading?, site: Site, fetchedAt: Long, now: Long): Health {
    val sinceLoad = now - fetchedAt
    if (sinceLoad > 2 * HOUR) return Health("${sinceLoad / HOUR}h old", false, "This phone has not updated for ${sinceLoad / HOUR} hours")
    if (r == null) return Health("Offline", false, "No data from this gauge")
    val q = r.qualifiers
    if (q.contains("Ice", ignoreCase = true)) return Health("Ice", false, "Readings are ice affected")
    if (Regex("Eqp|Mnt|Bkw|Dis|Ssn|Fld").containsMatchIn(q)) return Health("Fault", false, "USGS marks an equipment or site problem ($q)")
    val age = r.flowAt?.let { fetchedAt - it }
    if (r.flow == null || age == null || age > 8 * HOUR) return Health("Offline", false, "No flow reading in the last 8 hours")
    if (age > 3 * HOUR) return Health("${age / HOUR}h late", false, "Last flow reading is ${age / HOUR} hours old")
    val tempMissing = r.temp == null || r.tempAt == null || fetchedAt - r.tempAt > 8 * HOUR
    val fnuMissing = site.hasFnu && (r.fnu == null || r.fnuAt == null || fetchedAt - r.fnuAt > 8 * HOUR)
    if (tempMissing || fnuMissing) return Health("Partial", false, if (tempMissing) "Temperature sensor not reporting" else "Turbidity sensor not reporting")
    return Health("Live", true, "Gauge reporting normally")
}

fun flowText(v: Double?) = if (v == null) "–" else NumberFormat.getIntegerInstance().format(v.roundToInt())

fun tempText(c: Double?, fahrenheit: Boolean) =
    if (c == null) "No temp" else String.format("%.1f°%s", if (fahrenheit) c * 1.8 + 32 else c, if (fahrenheit) "F" else "C")

fun fnuText(v: Double?) = when {
    v == null -> "No FNU"
    v >= 100 -> "${v.roundToInt()} FNU"
    else -> String.format("%.1f FNU", v)
}
