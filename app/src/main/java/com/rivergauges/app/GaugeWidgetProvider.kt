package com.rivergauges.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.text.format.DateFormat
import android.widget.RemoteViews
import java.util.Date

/** The Home screen widget: both gauges, refreshed in the background every 30 minutes. */
class GaugeWidgetProvider : AppWidgetProvider() {

    override fun onEnabled(context: Context) {
        RefreshWorker.schedule(context)
        RefreshWorker.runNow(context)
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        render(context, manager, ids)
        RefreshWorker.schedule(context)
        val snap = Store.load(context)
        if (snap == null || System.currentTimeMillis() - snap.fetchedAt > 30 * 60_000L) RefreshWorker.runNow(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH) RefreshWorker.runNow(context)
    }

    companion object {
        const val ACTION_REFRESH = "com.rivergauges.app.REFRESH"

        private const val SOFT = 0xFFC5D5EA.toInt()
        private const val OK = 0xFFC4DCFF.toInt()
        private const val ALERT = 0xFFFFE08A.toInt()

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, GaugeWidgetProvider::class.java))
            if (ids.isNotEmpty()) render(context, manager, ids)
        }

        private class RowIds(val name: Int, val flow: Int, val level: Int, val health: Int, val temp: Int, val fnu: Int)

        private val ROWS = listOf(
            RowIds(R.id.r0_name, R.id.r0_flow, R.id.r0_level, R.id.r0_health, R.id.r0_temp, R.id.r0_fnu),
            RowIds(R.id.r1_name, R.id.r1_flow, R.id.r1_level, R.id.r1_health, R.id.r1_temp, R.id.r1_fnu),
        )

        fun render(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val snap = Store.load(context)
            val fahrenheit = Store.fahrenheit(context)
            val now = System.currentTimeMillis()
            val v = RemoteViews(context.packageName, R.layout.widget)

            v.setTextViewText(
                R.id.updated,
                when {
                    snap != null -> "Updated " + DateFormat.getTimeFormat(context).format(Date(snap.fetchedAt))
                    Store.error(context) != null -> "Can't reach USGS"
                    else -> "Loading…"
                },
            )

            SITES.forEachIndexed { i, site ->
                val row = ROWS[i]
                val r = snap?.reading(site)
                v.setTextViewText(row.name, site.shortName)
                v.setTextViewText(row.flow, if (r?.flow != null) flowText(r.flow) + " cfs" else "–")
                val level = levelOf(r?.flow, r?.percentiles)
                v.setTextViewText(row.level, level?.word ?: if (snap == null) "" else "No record")
                v.setTextColor(row.level, if (level?.alert == true) ALERT else SOFT)
                if (snap != null) {
                    val h = healthOf(r, site, snap.fetchedAt, now)
                    v.setTextViewText(row.health, (if (h.ok) "● " else "▲ ") + h.word)
                    v.setTextColor(row.health, if (h.ok) OK else ALERT)
                    v.setContentDescription(row.health, h.detail)
                } else {
                    v.setTextViewText(row.health, "")
                }
                v.setTextViewText(row.temp, if (snap == null) "" else tempText(r?.temp, fahrenheit))
                val fnu = r?.fnu
                v.setTextViewText(
                    row.fnu,
                    when {
                        snap == null -> ""
                        !site.hasFnu -> "No FNU sensor"
                        fnu == null -> "No FNU"
                        else -> fnuText(fnu) + " · vis " + visibilityText(fnu)
                    },
                )
            }

            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            v.setOnClickPendingIntent(R.id.root, PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), flags))
            v.setOnClickPendingIntent(
                R.id.refresh,
                PendingIntent.getBroadcast(context, 1, Intent(context, GaugeWidgetProvider::class.java).setAction(ACTION_REFRESH), flags),
            )
            ids.forEach { manager.updateAppWidget(it, v) }
        }
    }
}
