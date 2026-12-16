package com.rivergauges.app

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.format.DateFormat
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Date
import java.util.concurrent.Executors

/** The app screen: one card per gauge with flow, level, temperature, turbidity, visibility, gauge health and the last day's curve. */
class MainActivity : Activity() {
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        findViewById<Button>(R.id.unit).setOnClickListener { toggleUnit() }
        findViewById<ImageButton>(R.id.refresh).setOnClickListener { refresh() }
        RefreshWorker.schedule(this)
        show()
        refresh()
    }

    override fun onDestroy() {
        io.shutdown()
        super.onDestroy()
    }

    private fun toggleUnit() {
        Store.toggleUnit(this)
        show()
        GaugeWidgetProvider.updateAll(this)
    }

    private fun refresh() {
        findViewById<TextView>(R.id.updated).text = getString(R.string.loading)
        val app = applicationContext
        io.execute {
            val error = try {
                Store.save(app, Usgs.fetch(app)); null
            } catch (e: Exception) {
                Store.setError(app, e.message); e.message ?: "no answer"
            }
            GaugeWidgetProvider.updateAll(app)
            main.post {
                if (isDestroyed) return@post
                show()
                if (error != null) findViewById<TextView>(R.id.updated).text = getString(R.string.cant_reach, error)
            }
        }
    }

    private fun show() {
        val snap = Store.load(this)
        val fahrenheit = Store.fahrenheit(this)
        val now = System.currentTimeMillis()
        findViewById<Button>(R.id.unit).text = if (fahrenheit) "°F" else "°C"
        findViewById<TextView>(R.id.updated).text =
            if (snap == null) getString(R.string.loading)
            else getString(R.string.updated_at, DateFormat.getTimeFormat(this).format(Date(snap.fetchedAt)))

        val cards = findViewById<LinearLayout>(R.id.cards)
        cards.removeAllViews()
        for (site in SITES) {
            val card = LayoutInflater.from(this).inflate(R.layout.item_river, cards, false)
            val r = snap?.reading(site)
            card.findViewById<TextView>(R.id.name).text = site.name
            card.findViewById<TextView>(R.id.flow).text = if (r?.flow != null) flowText(r.flow) + " cfs" else "–"

            val level = levelOf(r?.flow, r?.percentiles)
            card.findViewById<TextView>(R.id.level).apply {
                text = level?.word ?: if (snap == null) "" else getString(R.string.no_record)
                setTextColor(getColor(if (level?.alert == true) R.color.alert else R.color.soft))
            }

            val health = card.findViewById<TextView>(R.id.health)
            val detail = card.findViewById<TextView>(R.id.health_detail)
            if (snap != null) {
                val h = healthOf(r, site, snap.fetchedAt, now)
                health.text = (if (h.ok) "● " else "▲ ") + h.word
                health.setTextColor(getColor(if (h.ok) R.color.accent else R.color.alert))
                detail.text = h.detail
            } else {
                health.text = ""; detail.text = ""
            }

            card.findViewById<TextView>(R.id.temp).apply {
                text = tempText(r?.temp, fahrenheit)
                setOnClickListener { toggleUnit() }
            }
            card.findViewById<TextView>(R.id.fnu).text = if (site.hasFnu) fnuText(r?.fnu) else getString(R.string.no_fnu_sensor)
            card.findViewById<TextView>(R.id.vis).apply {
                val f = r?.fnu
                visibility = if (site.hasFnu && f != null) View.VISIBLE else View.GONE
                if (f != null) text = getString(R.string.visibility, visibilityText(f))
            }
            card.findViewById<SparkView>(R.id.spark).values = r?.history ?: emptyList()
            card.findViewById<TextView>(R.id.link).setOnClickListener {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(site.pageUrl)))
            }
            cards.addView(card)
        }
    }
}
