package com.khangthuy.application.ui.dashboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import androidx.core.content.ContextCompat
import com.khangthuy.application.R
import com.khangthuy.application.domain.ChartBucket
import com.khangthuy.application.ui.common.Formatters
import kotlin.math.abs
import kotlin.math.max

class FarmFinanceChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    enum class ChartMode {
        INCOME_EXPENSE,
        PROFIT
    }

    private var buckets: List<ChartBucket> = emptyList()
    private var selectedIndex: Int = -1
    private var chartMode: ChartMode = ChartMode.INCOME_EXPENSE
    var onBucketSelected: ((ChartBucket?) -> Unit)? = null

    private val density = resources.displayMetrics.density
    private fun sp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics)

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.chart_grid)
        strokeWidth = 1f * density
        pathEffect = DashPathEffect(floatArrayOf(5f * density, 4f * density), 0f)
    }

    private val baselinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.outline_subtle)
        strokeWidth = 1.4f * density
    }

    private val axisTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.text_muted)
        textSize = sp(10.5f)
        textAlign = Paint.Align.RIGHT
    }

    private val xLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.text_secondary)
        textSize = sp(11f)
        textAlign = Paint.Align.CENTER
    }

    private val barValuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.text_secondary)
        textSize = sp(9.5f)
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    private val emptyTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.text_muted)
        textSize = sp(13.5f)
        textAlign = Paint.Align.CENTER
    }

    private val incomePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.chart_income)
        style = Paint.Style.FILL
    }

    private val expensePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.chart_expense)
        style = Paint.Style.FILL
    }

    private val lossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.chart_loss)
        style = Paint.Style.FILL
    }

    private val profitNegPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.profit_negative)
        style = Paint.Style.FILL
    }

    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.surface_variant)
        style = Paint.Style.FILL
    }

    private val highlightBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.brand_primary)
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
        alpha = 90
    }

    private val barRect = RectF()
    private val highlightRect = RectF()
    private var chartLeft = 0f
    private var chartRight = 0f
    private var chartTop = 0f
    private var chartBottom = 0f

    fun setMode(mode: ChartMode) {
        if (chartMode != mode) {
            chartMode = mode
            invalidate()
        }
    }

    fun setData(newBuckets: List<ChartBucket>) {
        buckets = newBuckets
        if (selectedIndex !in buckets.indices) {
            selectedIndex = buckets.indexOfLast { it.income > 0L || it.expense > 0L || it.loss > 0L }
                .takeIf { it >= 0 } ?: if (buckets.isNotEmpty()) 0 else -1
        }
        onBucketSelected?.invoke(buckets.getOrNull(selectedIndex))
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val hasAnyData = buckets.any { it.income > 0L || it.expense > 0L || it.loss > 0L }
        if (buckets.isEmpty() || !hasAnyData) {
            canvas.drawText(
                "Chưa có dữ liệu trong kỳ này",
                w / 2f,
                h / 2f,
                emptyTextPaint
            )
            return
        }

        val yAxisWidth = 52f * density
        val topPad = 24f * density
        val bottomLabelHeight = 28f * density
        val rightPad = 8f * density

        chartLeft = yAxisWidth
        chartRight = w - rightPad
        chartTop = topPad
        chartBottom = h - bottomLabelHeight

        when (chartMode) {
            ChartMode.INCOME_EXPENSE -> drawIncomeExpenseMode(canvas, h)
            ChartMode.PROFIT -> drawProfitMode(canvas, h)
        }
    }

    private fun drawIncomeExpenseMode(canvas: Canvas, totalHeight: Float) {
        val chartHeight = (chartBottom - chartTop).coerceAtLeast(1f)
        val chartWidth = (chartRight - chartLeft).coerceAtLeast(1f)
        val maxValue = buckets.maxOfOrNull { max(it.income, max(it.expense, it.loss)) } ?: 0L
        val niceMax = computeNiceMax(maxValue)
        val gridSteps = 4

        for (i in 0..gridSteps) {
            val ratio = i.toFloat() / gridSteps
            val y = chartBottom - ratio * chartHeight
            canvas.drawLine(chartLeft, y, chartRight, y, if (i == 0) baselinePaint else gridPaint)
            val tickVal = (niceMax * ratio).toLong()
            val label = if (tickVal == 0L) "0" else Formatters.formatCompactVnd(tickVal)
            canvas.drawText(label, chartLeft - 7f * density, y + 3.5f * density, axisTextPaint)
        }

        val count = buckets.size
        val slotWidth = chartWidth / count
        val hasAnyLoss = buckets.any { it.loss > 0L }
        val barsPerGroup = if (hasAnyLoss) 3 else 2
        val innerPad = (slotWidth * 0.14f).coerceIn(2f * density, 10f * density)
        val barGap = (2.5f * density).coerceAtMost(slotWidth * 0.08f)
        val availableGroupWidth =
            (slotWidth - innerPad * 2f - barGap * (barsPerGroup - 1)).coerceAtLeast(4f * density)
        val barWidth = (availableGroupWidth / barsPerGroup).coerceAtMost(22f * density)
        val totalGroupWidth = barWidth * barsPerGroup + barGap * (barsPerGroup - 1)
        val cornerRadius = (barWidth * 0.3f).coerceAtMost(6f * density)
        val showInlineLabels = count <= 7

        buckets.forEachIndexed { index, bucket ->
            val slotLeft = chartLeft + index * slotWidth
            val slotCenter = slotLeft + slotWidth / 2f
            val isSelected = index == selectedIndex

            if (isSelected) {
                highlightRect.set(
                    slotLeft + 2f * density,
                    chartTop - 6f * density,
                    slotLeft + slotWidth - 2f * density,
                    chartBottom
                )
                canvas.drawRoundRect(highlightRect, 10f * density, 10f * density, highlightPaint)
                canvas.drawRoundRect(highlightRect, 10f * density, 10f * density, highlightBorderPaint)
            }

            var currentX = slotCenter - totalGroupWidth / 2f
            var topMostY = chartBottom

            // Income bar
            val incTop = drawUpBar(canvas, currentX, barWidth, bucket.income, niceMax, chartHeight, cornerRadius, incomePaint)
            if (incTop != null) topMostY = minOf(topMostY, incTop)
            currentX += barWidth + barGap

            // Expense bar
            val expTop = drawUpBar(canvas, currentX, barWidth, bucket.expense, niceMax, chartHeight, cornerRadius, expensePaint)
            if (expTop != null) topMostY = minOf(topMostY, expTop)
            currentX += barWidth + barGap

            // Loss bar
            if (hasAnyLoss) {
                val lossTop = drawUpBar(canvas, currentX, barWidth, bucket.loss, niceMax, chartHeight, cornerRadius, lossPaint)
                if (lossTop != null) topMostY = minOf(topMostY, lossTop)
            }

            // Show peak value above selected slot (or all non-zero slots when <= 7 buckets)
            val peakValue = max(bucket.income, max(bucket.expense, bucket.loss))
            if (peakValue > 0L && (isSelected || showInlineLabels)) {
                barValuePaint.color = ContextCompat.getColor(
                    context,
                    if (isSelected) R.color.brand_primary else R.color.text_muted
                )
                canvas.drawText(
                    Formatters.formatCompactVnd(peakValue),
                    slotCenter,
                    (topMostY - 5f * density).coerceAtLeast(11f * density),
                    barValuePaint
                )
            }

            drawXLabel(canvas, bucket.label, slotCenter, totalHeight - 7f * density, isSelected)
        }
    }

    private fun drawProfitMode(canvas: Canvas, totalHeight: Float) {
        val chartHeight = (chartBottom - chartTop).coerceAtLeast(1f)
        val chartWidth = (chartRight - chartLeft).coerceAtLeast(1f)

        val maxAbsProfit = buckets.maxOfOrNull { abs(it.profit) } ?: 0L
        val niceMax = computeNiceMax(maxAbsProfit)
        val hasPositive = buckets.any { it.profit > 0L }
        val hasNegative = buckets.any { it.profit < 0L }

        val zeroY = when {
            hasPositive && hasNegative -> chartTop + chartHeight * 0.5f
            hasNegative -> chartTop + 12f * density
            else -> chartBottom
        }
        val upSpan = (zeroY - chartTop).coerceAtLeast(1f)
        val downSpan = (chartBottom - zeroY).coerceAtLeast(1f)

        // Draw symmetric gridlines
        if (hasPositive) {
            canvas.drawLine(chartLeft, chartTop, chartRight, chartTop, gridPaint)
            canvas.drawText("+${Formatters.formatCompactVnd(niceMax)}", chartLeft - 7f * density, chartTop + 3.5f * density, axisTextPaint)
            val midUp = zeroY - upSpan * 0.5f
            canvas.drawLine(chartLeft, midUp, chartRight, midUp, gridPaint)
            canvas.drawText("+${Formatters.formatCompactVnd(niceMax / 2)}", chartLeft - 7f * density, midUp + 3.5f * density, axisTextPaint)
        }
        canvas.drawLine(chartLeft, zeroY, chartRight, zeroY, baselinePaint)
        canvas.drawText("0", chartLeft - 7f * density, zeroY + 3.5f * density, axisTextPaint)
        if (hasNegative) {
            val midDown = zeroY + downSpan * 0.5f
            canvas.drawLine(chartLeft, midDown, chartRight, midDown, gridPaint)
            canvas.drawText("-${Formatters.formatCompactVnd(niceMax / 2)}", chartLeft - 7f * density, midDown + 3.5f * density, axisTextPaint)
            canvas.drawLine(chartLeft, chartBottom, chartRight, chartBottom, gridPaint)
            canvas.drawText("-${Formatters.formatCompactVnd(niceMax)}", chartLeft - 7f * density, chartBottom + 3.5f * density, axisTextPaint)
        }

        val count = buckets.size
        val slotWidth = chartWidth / count
        val barWidth = (slotWidth * 0.46f).coerceIn(8f * density, 28f * density)
        val cornerRadius = (barWidth * 0.25f).coerceAtMost(7f * density)
        val showInlineLabels = count <= 7

        buckets.forEachIndexed { index, bucket ->
            val slotLeft = chartLeft + index * slotWidth
            val slotCenter = slotLeft + slotWidth / 2f
            val isSelected = index == selectedIndex

            if (isSelected) {
                highlightRect.set(
                    slotLeft + 2f * density,
                    chartTop - 6f * density,
                    slotLeft + slotWidth - 2f * density,
                    chartBottom
                )
                canvas.drawRoundRect(highlightRect, 10f * density, 10f * density, highlightPaint)
                canvas.drawRoundRect(highlightRect, 10f * density, 10f * density, highlightBorderPaint)
            }

            val profit = bucket.profit
            if (profit != 0L && niceMax > 0L) {
                val ratio = (abs(profit).toFloat() / niceMax.toFloat()).coerceIn(0f, 1f)
                if (profit > 0L) {
                    val hBar = (ratio * upSpan).coerceAtLeast(4f * density)
                    barRect.set(slotCenter - barWidth / 2f, zeroY - hBar, slotCenter + barWidth / 2f, zeroY)
                    canvas.drawRoundRect(barRect, cornerRadius, cornerRadius, incomePaint)
                    if (isSelected || showInlineLabels) {
                        barValuePaint.color = ContextCompat.getColor(context, R.color.income_main)
                        canvas.drawText(
                            "+${Formatters.formatCompactVnd(profit)}",
                            slotCenter,
                            (barRect.top - 4f * density).coerceAtLeast(11f * density),
                            barValuePaint
                        )
                    }
                } else {
                    val hBar = (ratio * downSpan).coerceAtLeast(4f * density)
                    barRect.set(slotCenter - barWidth / 2f, zeroY, slotCenter + barWidth / 2f, zeroY + hBar)
                    canvas.drawRoundRect(barRect, cornerRadius, cornerRadius, profitNegPaint)
                    if (isSelected || showInlineLabels) {
                        barValuePaint.color = ContextCompat.getColor(context, R.color.profit_negative)
                        canvas.drawText(
                            "-${Formatters.formatCompactVnd(abs(profit))}",
                            slotCenter,
                            (barRect.bottom + 11f * density).coerceAtMost(chartBottom + 10f * density),
                            barValuePaint
                        )
                    }
                }
            }

            drawXLabel(canvas, bucket.label, slotCenter, totalHeight - 7f * density, isSelected)
        }
    }

    private fun drawUpBar(
        canvas: Canvas,
        left: Float,
        width: Float,
        value: Long,
        maxVal: Long,
        chartHeight: Float,
        radius: Float,
        paint: Paint
    ): Float? {
        if (value <= 0L || maxVal <= 0L) return null
        val barH = ((value.toFloat() / maxVal.toFloat()) * chartHeight).coerceAtLeast(4f * density)
        val top = chartBottom - barH
        barRect.set(left, top, left + width, chartBottom)
        canvas.drawRoundRect(barRect, radius, radius, paint)
        return top
    }

    private fun drawXLabel(canvas: Canvas, label: String, centerX: Float, y: Float, isSelected: Boolean) {
        xLabelPaint.isFakeBoldText = isSelected
        xLabelPaint.color = ContextCompat.getColor(
            context,
            if (isSelected) R.color.brand_primary else R.color.text_secondary
        )
        canvas.drawText(label, centerX, y, xLabelPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (buckets.isEmpty()) return super.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> return true
            MotionEvent.ACTION_UP -> {
                val x = event.x
                if (x in chartLeft..chartRight) {
                    val slotWidth = (chartRight - chartLeft) / buckets.size
                    val tapped = ((x - chartLeft) / slotWidth).toInt().coerceIn(0, buckets.lastIndex)
                    selectedIndex = tapped
                    onBucketSelected?.invoke(buckets[tapped])
                    invalidate()
                    performClick()
                    return true
                }
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean = super.performClick()

    private fun computeNiceMax(rawMax: Long): Long {
        if (rawMax <= 0L) return 100_000L
        var magnitude = 1L
        while (magnitude * 10L <= rawMax) {
            magnitude *= 10L
        }
        val normalized = rawMax.toDouble() / magnitude.toDouble()
        val niceFactor = when {
            normalized <= 1.2 -> 1.2
            normalized <= 1.5 -> 1.5
            normalized <= 2.0 -> 2.0
            normalized <= 2.5 -> 2.5
            normalized <= 3.0 -> 3.0
            normalized <= 4.0 -> 4.0
            normalized <= 5.0 -> 5.0
            normalized <= 6.0 -> 6.0
            normalized <= 8.0 -> 8.0
            else -> 10.0
        }
        return (niceFactor * magnitude).toLong().coerceAtLeast(rawMax)
    }
}
