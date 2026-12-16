package com.rivergauges.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Keeps the last snapshot, the unit choice and today's statistics on the phone. */
object Store {
    private fun prefs(c: Context) = c.getSharedPreferences("gauges", Context.MODE_PRIVATE)

    private fun nums(a: JSONArray?) = if (a == null) emptyList() else List(a.length()) { a.optDouble(it, Double.NaN) }
    private fun arr(l: List<Double>) = JSONArray().apply { l.forEach { put(if (it.isNaN()) JSONObject.NULL else it) } }
    private fun JSONObject.num(k: String) = if (isNull(k) || !has(k)) null else optDouble(k).takeUnless { it.isNaN() }
    private fun JSONObject.time(k: String) = if (isNull(k) || !has(k)) null else optLong(k)

    fun save(c: Context, s: Snapshot) {
        val o = JSONObject().put("fetchedAt", s.fetchedAt).put("readings", JSONArray().apply {
            s.readings.forEach { r ->
                put(JSONObject()
                    .put("id", r.id).put("flow", r.flow ?: JSONObject.NULL).put("flowAt", r.flowAt ?: JSONObject.NULL)
                    .put("qualifiers", r.qualifiers)
                    .put("temp", r.temp ?: JSONObject.NULL).put("tempAt", r.tempAt ?: JSONObject.NULL)
                    .put("fnu", r.fnu ?: JSONObject.NULL).put("fnuAt", r.fnuAt ?: JSONObject.NULL)
                    .put("history", arr(r.history))
                    .put("percentiles", r.percentiles?.let { arr(it) } ?: JSONObject.NULL))
            }
        })
        prefs(c).edit().putString("snapshot", o.toString()).remove("error").apply()
    }

    fun load(c: Context): Snapshot? {
        val text = prefs(c).getString("snapshot", null) ?: return null
        return try { parse(JSONObject(text)) } catch (e: Exception) { null }
    }

    private fun parse(o: JSONObject): Snapshot {
        val list = o.getJSONArray("readings")
        return Snapshot(o.getLong("fetchedAt"), List(list.length()) { i ->
            val r = list.getJSONObject(i)
            Reading(
                id = r.getString("id"),
                flow = r.num("flow"), flowAt = r.time("flowAt"), qualifiers = r.optString("qualifiers"),
                temp = r.num("temp"), tempAt = r.time("tempAt"),
                fnu = r.num("fnu"), fnuAt = r.time("fnuAt"),
                history = nums(r.optJSONArray("history")).filter { !it.isNaN() },
                percentiles = if (r.isNull("percentiles")) null else nums(r.optJSONArray("percentiles")),
            )
        })
    }

    fun setError(c: Context, message: String?) = prefs(c).edit().putString("error", message ?: "Could not reach USGS").apply()
    fun error(c: Context): String? = prefs(c).getString("error", null)

    /** True: Fahrenheit. Defaults to Fahrenheit. */
    fun fahrenheit(c: Context) = prefs(c).getBoolean("fahrenheit", true)
    fun toggleUnit(c: Context) = prefs(c).edit().putBoolean("fahrenheit", !fahrenheit(c)).apply()

    fun loadStats(c: Context, day: String): Map<String, List<Double>>? {
        val text = prefs(c).getString("stats", null) ?: return null
        return try {
            val o = JSONObject(text)
            if (o.getString("day") != day) null
            else o.getJSONObject("sites").let { s -> s.keys().asSequence().associateWith { nums(s.getJSONArray(it)) } }
        } catch (e: Exception) { null }
    }

    fun saveStats(c: Context, day: String, stats: Map<String, List<Double>>) {
        val sites = JSONObject().apply { stats.forEach { (k, v) -> put(k, arr(v)) } }
        prefs(c).edit().putString("stats", JSONObject().put("day", day).put("sites", sites).toString()).apply()
    }
}
