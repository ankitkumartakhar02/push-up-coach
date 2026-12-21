package com.ankit.pushupcoach

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

/** Simple rounded bar chart for daily/weekly rep totals. */
class ChartView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    var values: List<Int> = emptyList()
        set(v) { field = v; invalidate() }
    var labels: List<String> = emptyList()
    var target: Int = 0

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#00E676")
    }
    private val barDimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#2E4A3A")
    }
    private val targetPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFD740")
        strokeWidth = 3f
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#9FB3C8")
        textSize = 30f
        textAlign = Paint.Align.CENTER
    }
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 30f
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (values.isEmpty()) {
            canvas.drawText("No data yet", width / 2f, height / 2f, textPaint)
            return
        }
        val maxV = maxOf(values.maxOrNull() ?: 0, target, 1).toFloat()
        val chartH = height - 90f
        val slot = width.toFloat() / values.size
        val barW = slot * 0.58f
        values.forEachIndexed { i, v ->
            val x = slot * i + (slot - barW) / 2f
            val h = (v / maxV) * (chartH - 40f)
            val rect = RectF(x, chartH - h, x + barW, chartH)
            canvas.drawRoundRect(rect, 10f, 10f, if (v > 0) barPaint else barDimPaint)
            if (v > 0) canvas.drawText(v.toString(), x + barW / 2f, chartH - h - 10f, valuePaint)
            if (i < labels.size && labels[i].isNotEmpty()) {
                canvas.drawText(labels[i], x + barW / 2f, height - 18f, textPaint)
            }
        }
        if (target > 0) {
            val ty = chartH - (target / maxV) * (chartH - 40f)
            canvas.drawLine(0f, ty, width.toFloat(), ty, targetPaint)
        }
    }
}
