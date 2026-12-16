package com.rivergauges.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** The two USGS gauges this app follows. */
data class Site(val id: String, val name: String, val shortName: String, val hasFnu: Boolean) {
    val pageUrl get() = "https://waterdata.usgs.gov/monitoring-location/$id/"
}

val SITES = listOf(
    Site("04213500", "Cattaraugus Creek at Gowanda", "Cattaraugus Creek", hasFnu = true),
    Site("04250200", "Salmon River at Pineville", "Salmon River", hasFnu = false),
)

/** The latest readings of one gauge. Times are epoch ms; null means USGS sent no value. */
data class Reading(
    val id: String,
    val flow: Double?, val flowAt: Long?, val qualifiers: String,
    val temp: Double?, val tempAt: Long?,
    val fnu: Double?, val fnuAt: Long?,
    val history: List<Double>,          // about one flow value per hour over the last day
    val percentiles: List<Double>?,     // today's p10, p25, p50, p75, p90 of daily flow (NaN where missing)
)

data class Snapshot(val fetchedAt: Long, val readings: List<Reading>) {
    fun reading(site: Site) = readings.firstOrNull { it.id == site.id }
}

object Usgs {
    private const val IDS = "04213500,04250200"
    private const val IV_URL =
        "https://waterservices.usgs.gov/nwis/iv/?format=json&sites=$IDS&parameterCd=00010,00060,63680&period=P1D&siteStatus=all"
    private const val STAT_URL =
        "https://waterservices.usgs.gov/nwis/stat/?format=rdb&sites=$IDS&statReportType=daily&statTypeCd=p10,p25,p50,p75,p90&parameterCd=00060"

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 30_000
        c.setRequestProperty("User-Agent", "RiverGauges/1.0 (Android)")
        try {
            if (c.responseCode !in 200..299) throw IOException("USGS answered HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    private fun time(s: String?): Long? =
        try { OffsetDateTime.parse(s).toInstant().toEpochMilli() } catch (e: Exception) { null }

    private class Series(val points: List<Pair<Long, Double>>, val qualifiers: String)

    /** Instantaneous values: site id -> parameter code -> series. */
    private fun parseIv(text: String): Map<String, Map<String, Series>> {
        val out = HashMap<String, HashMap<String, Series>>()
        val list = JSONObject(text).optJSONObject("value")?.optJSONArray("timeSeries") ?: return out
        for (i in 0 until list.length()) {
            val s = list.optJSONObject(i) ?: continue
            val site = s.optJSONObject("sourceInfo")?.optJSONArray("siteCode")?.optJSONObject(0)?.optString("value") ?: continue
            val variable = s.optJSONObject("variable") ?: continue
            val code = variable.optJSONArray("variableCode")?.optJSONObject(0)?.optString("value") ?: continue
            val noData = variable.optDouble("noDataValue", -999999.0)
            val blocks = s.optJSONArray("values") ?: continue
            // A gauge can report one parameter by several methods: take the block with the newest value.
            var best: JSONArray? = null
            var bestAt = Long.MIN_VALUE
            for (b in 0 until blocks.length()) {
                val arr = blocks.optJSONObject(b)?.optJSONArray("value") ?: continue
                if (arr.length() == 0) continue
                val at = time(arr.optJSONObject(arr.length() - 1)?.optString("dateTime")) ?: continue
                if (at > bestAt) { bestAt = at; best = arr }
            }
            val arr = best ?: continue
            val points = ArrayList<Pair<Long, Double>>()
            for (k in 0 until arr.length()) {
                val v = arr.optJSONObject(k) ?: continue
                val at = time(v.optString("dateTime")) ?: continue
                val x = v.optString("value").toDoubleOrNull() ?: continue
                if (x == noData || x <= -9999.0) continue
                points.add(at to x)
            }
            // Qualifiers of the newest entry, such as Ice or Eqp, tell whether the gauge works.
            val q = arr.optJSONObject(arr.length() - 1)?.optJSONArray("qualifiers")
            val flags = buildList {
                if (q != null) for (k in 0 until q.length()) q.optString(k).let { if (it !in setOf("P", "A", "e", "<", ">", "")) add(it) }
            }.joinToString(",")
            out.getOrPut(site) { HashMap() }[code] = Series(points, flags)
        }
        return out
    }

    /** Daily statistics (tab-separated RDB): site id -> today's [p10, p25, p50, p75, p90]. */
    private fun parseStats(text: String, month: Int, day: Int): Map<String, List<Double>> {
        val lines = text.lineSequence().filter { it.isNotBlank() && !it.startsWith("#") }.toList()
        if (lines.size < 3) return emptyMap()
        val head = lines[0].split("\t")
        val out = HashMap<String, List<Double>>()
        for (line in lines.drop(2)) {
            val cells = line.split("\t")
            fun cell(name: String): String { val i = head.indexOf(name); return if (i < 0 || i >= cells.size) "" else cells[i].trim() }
            if (cell("month_nu").toIntOrNull() == month && cell("day_nu").toIntOrNull() == day) {
                out[cell("site_no")] = listOf("p10_va", "p25_va", "p50_va", "p75_va", "p90_va").map { cell(it).toDoubleOrNull() ?: Double.NaN }
            }
        }
        return out
    }

    /** Fetches both gauges. Statistics are fetched once a day and kept. */
    fun fetch(context: Context): Snapshot {
        val series = parseIv(get(IV_URL))
        if (series.isEmpty()) throw IOException("USGS sent no readings")

        val today = ZonedDateTime.now(ZoneId.of("America/New_York"))
        val key = "${today.monthValue}-${today.dayOfMonth}"
        var stats = Store.loadStats(context, key)
        if (stats == null) {
            stats = try { parseStats(get(STAT_URL), today.monthValue, today.dayOfMonth) } catch (e: Exception) { null }
            if (!stats.isNullOrEmpty()) Store.saveStats(context, key, stats)
        }

        val readings = SITES.map { site ->
            val g = series[site.id] ?: emptyMap()
            val q = g["00060"]
            val flowPts = q?.points ?: emptyList()
            val t = g["00010"]?.points?.lastOrNull()
            val f = g["63680"]?.points?.lastOrNull()
            Reading(
                id = site.id,
                flow = flowPts.lastOrNull()?.second, flowAt = flowPts.lastOrNull()?.first, qualifiers = q?.qualifiers ?: "",
                temp = t?.second, tempAt = t?.first,
                fnu = f?.second, fnuAt = f?.first,
                history = flowPts.filterIndexed { i, _ -> (flowPts.size - 1 - i) % 4 == 0 }.takeLast(25).map { it.second },
                percentiles = stats?.get(site.id),
            )
        }
        return Snapshot(System.currentTimeMillis(), readings)
    }
}
