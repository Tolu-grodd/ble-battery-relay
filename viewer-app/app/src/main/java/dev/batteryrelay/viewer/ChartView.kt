package dev.batteryrelay.viewer

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.View

/** A simple line chart of battery percent over time (0-100 on the vertical axis). */
class ChartView(context: Context) : View(context) {
    private var points: List<Point> = emptyList()
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(56, 189, 248); strokeWidth = 5f; style = Paint.Style.STROKE }
    private val grid = Paint().apply { color = Color.argb(60, 255, 255, 255); strokeWidth = 2f }

    fun show(data: List<Point>) { points = data; invalidate() }

    override fun onDraw(canvas: Canvas) {
        listOf(0.25f, 0.5f, 0.75f).forEach { canvas.drawLine(0f, height * it, width.toFloat(), height * it, grid) }
        if (points.size < 2) return
        val start = points.first().t
        val span = (points.last().t - start).coerceAtLeast(1)
        val path = Path()
        points.forEachIndexed { i, p ->
            val x = (p.t - start).toFloat() / span * width
            val y = height - p.soc / 100f * height
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        canvas.drawPath(path, line)
    }
}
