package com.rivergauges.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import kotlin.math.max

/** The last day's flow as a filled curve, with a dot at the newest reading. */
class SparkView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    var values: List<Double> = emptyList()
        set(v) { field = v; invalidate() }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.band); style = Paint.Style.FILL }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.alert) }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (values.size < 2) return
        val w = width.toFloat()
        val h = height.toFloat()
        val lo = values.min()
        val hi = values.max()
        val span = max(max(hi - lo, hi * 0.25), 1.0)
        val top = hi + span * 0.35
        val bottom = max(0.0, lo - span * 0.9)
        val r = 5 * resources.displayMetrics.density
        val right = w - 4 * r
        fun y(v: Double) = (h - (v - bottom) / (top - bottom) * h).toFloat()

        val path = Path().apply {
            moveTo(0f, h)
            values.forEachIndexed { i, v -> lineTo(i / (values.size - 1f) * right, y(v)) }
            lineTo(w, y(values.last()))
            lineTo(w, h)
            close()
        }
        canvas.drawPath(path, fill)
        canvas.drawCircle(right, y(values.last()), r, dot)
    }
}
