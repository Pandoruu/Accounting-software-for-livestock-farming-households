package com.khangthuy.application.domain

import com.khangthuy.application.data.model.CostGroup
import com.khangthuy.application.data.model.FarmTransaction
import com.khangthuy.application.data.model.TransactionType
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.abs

enum class DashboardPeriod(val displayName: String) {
    WEEK("Tuần"),
    MONTH("Tháng"),
    YEAR("Năm")
}

data class ChartBucket(
    val label: String,
    val fullLabel: String,
    val income: Long,
    val expense: Long,
    val loss: Long,
    val deadCount: Int
) {
    val profit: Long get() = income - expense
}

data class CostBreakdown(
    val feedAmount: Long,
    val medicineAmount: Long,
    val seedAmount: Long,
    val otherAmount: Long
) {
    val total: Long get() = feedAmount + medicineAmount + seedAmount + otherAmount
}

data class DashboardSummary(
    val period: DashboardPeriod,
    val periodLabel: String,
    val startMillis: Long,
    val endMillis: Long,
    val totalIncome: Long,
    val totalExpense: Long,
    val netProfit: Long,
    val totalLoss: Long,
    val totalDeadCount: Int,
    val buckets: List<ChartBucket>,
    val costBreakdown: CostBreakdown,
    val recentTransactions: List<FarmTransaction>
)

object DashboardAggregator {

    fun aggregate(
        transactions: List<FarmTransaction>,
        period: DashboardPeriod,
        periodOffset: Int = 0,
        flockId: String? = null,
        referenceTimeMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): DashboardSummary {
        val scoped = if (flockId.isNullOrBlank()) {
            transactions
        } else {
            transactions.filter { it.flockId == flockId }
        }

        val range = resolveRange(period, periodOffset, referenceTimeMillis, timeZone)
        val inRange = scoped.filter { it.date >= range.startMillis && it.date < range.endMillis }

        val totalIncome = inRange.filter { it.type == TransactionType.INCOME }.sumOf { it.amount }
        val totalExpense = inRange.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amount }
        val totalLoss = inRange.filter { it.type == TransactionType.LOSS }.sumOf { it.amount }
        val totalDead = inRange.filter { it.type == TransactionType.LOSS }.sumOf { tx ->
            if (tx.headCountDelta < 0) abs(tx.headCountDelta) else tx.quantity.toInt().coerceAtLeast(0)
        }

        val expenses = inRange.filter { it.type == TransactionType.EXPENSE }
        val breakdown = CostBreakdown(
            feedAmount = expenses.filter { it.costGroup == CostGroup.FEED }.sumOf { it.amount },
            medicineAmount = expenses.filter { it.costGroup == CostGroup.MEDICINE }.sumOf { it.amount },
            seedAmount = expenses.filter { it.costGroup == CostGroup.SEED }.sumOf { it.amount },
            otherAmount = expenses.filter {
                it.costGroup != CostGroup.FEED &&
                    it.costGroup != CostGroup.MEDICINE &&
                    it.costGroup != CostGroup.SEED
            }.sumOf { it.amount }
        )

        val buckets = buildBuckets(inRange, period, range.startMillis, timeZone)
        val recent = inRange.sortedWith(
            compareByDescending<FarmTransaction> { it.date }.thenByDescending { it.createdAt }
        ).take(5)

        return DashboardSummary(
            period = period,
            periodLabel = range.label,
            startMillis = range.startMillis,
            endMillis = range.endMillis,
            totalIncome = totalIncome,
            totalExpense = totalExpense,
            netProfit = totalIncome - totalExpense,
            totalLoss = totalLoss,
            totalDeadCount = totalDead,
            buckets = buckets,
            costBreakdown = breakdown,
            recentTransactions = recent
        )
    }

    private data class PeriodRange(
        val startMillis: Long,
        val endMillis: Long,
        val label: String
    )

    private fun resolveRange(
        period: DashboardPeriod,
        offset: Int,
        referenceTimeMillis: Long,
        timeZone: TimeZone
    ): PeriodRange {
        val cal = Calendar.getInstance(timeZone).apply {
            firstDayOfWeek = Calendar.MONDAY
            timeInMillis = referenceTimeMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        return when (period) {
            DashboardPeriod.WEEK -> {
                val dayOfWeek = cal.get(Calendar.DAY_OF_WEEK)
                val diffFromMonday = if (dayOfWeek == Calendar.SUNDAY) 6 else dayOfWeek - Calendar.MONDAY
                cal.add(Calendar.DAY_OF_YEAR, -diffFromMonday + offset * 7)
                val start = cal.timeInMillis
                val startDay = cal.get(Calendar.DAY_OF_MONTH)
                val startMonth = cal.get(Calendar.MONTH) + 1

                val endCal = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 6) }
                val endDay = endCal.get(Calendar.DAY_OF_MONTH)
                val endMonth = endCal.get(Calendar.MONTH) + 1
                val endYear = endCal.get(Calendar.YEAR)

                val exclusiveEnd = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 7) }.timeInMillis
                val label = "%02d/%02d – %02d/%02d/%d".format(
                    startDay, startMonth, endDay, endMonth, endYear
                )
                PeriodRange(start, exclusiveEnd, label)
            }

            DashboardPeriod.MONTH -> {
                cal.set(Calendar.DAY_OF_MONTH, 1)
                cal.add(Calendar.MONTH, offset)
                val start = cal.timeInMillis
                val month = cal.get(Calendar.MONTH) + 1
                val year = cal.get(Calendar.YEAR)
                val exclusiveEnd = (cal.clone() as Calendar).apply { add(Calendar.MONTH, 1) }.timeInMillis
                PeriodRange(start, exclusiveEnd, "Tháng %02d/%d".format(month, year))
            }

            DashboardPeriod.YEAR -> {
                cal.set(Calendar.MONTH, Calendar.JANUARY)
                cal.set(Calendar.DAY_OF_MONTH, 1)
                cal.add(Calendar.YEAR, offset)
                val start = cal.timeInMillis
                val year = cal.get(Calendar.YEAR)
                val exclusiveEnd = (cal.clone() as Calendar).apply { add(Calendar.YEAR, 1) }.timeInMillis
                PeriodRange(start, exclusiveEnd, "Năm $year")
            }
        }
    }

    private fun buildBuckets(
        transactions: List<FarmTransaction>,
        period: DashboardPeriod,
        startMillis: Long,
        timeZone: TimeZone
    ): List<ChartBucket> {
        return when (period) {
            DashboardPeriod.WEEK -> {
                val labels = listOf("T2", "T3", "T4", "T5", "T6", "T7", "CN")
                val cal = Calendar.getInstance(timeZone)
                labels.mapIndexed { idx, shortLabel ->
                    cal.timeInMillis = startMillis
                    cal.add(Calendar.DAY_OF_YEAR, idx)
                    val dayStart = cal.timeInMillis
                    val fullLabel = "%s · %02d/%02d".format(
                        shortLabel,
                        cal.get(Calendar.DAY_OF_MONTH),
                        cal.get(Calendar.MONTH) + 1
                    )
                    cal.add(Calendar.DAY_OF_YEAR, 1)
                    val dayEnd = cal.timeInMillis
                    summarizeBucket(shortLabel, fullLabel, transactions.filter { it.date in dayStart until dayEnd })
                }
            }

            DashboardPeriod.MONTH -> {
                val cal = Calendar.getInstance(timeZone).apply { timeInMillis = startMillis }
                val daysInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
                val month = cal.get(Calendar.MONTH) + 1
                val ranges = mutableListOf(1..7, 8..14, 15..21, 22..28)
                if (daysInMonth > 28) {
                    ranges.add(29..daysInMonth)
                }
                ranges.mapIndexed { index, dayRange ->
                    val bStart = (cal.clone() as Calendar).apply {
                        set(Calendar.DAY_OF_MONTH, dayRange.first)
                    }.timeInMillis
                    val bEnd = (cal.clone() as Calendar).apply {
                        set(Calendar.DAY_OF_MONTH, dayRange.last)
                        add(Calendar.DAY_OF_YEAR, 1)
                    }.timeInMillis
                    val shortLabel = "Tuần ${index + 1}"
                    val fullLabel = "Tuần ${index + 1} · %02d/%02d – %02d/%02d".format(
                        dayRange.first, month, dayRange.last, month
                    )
                    summarizeBucket(shortLabel, fullLabel, transactions.filter { it.date in bStart until bEnd })
                }
            }

            DashboardPeriod.YEAR -> {
                val cal = Calendar.getInstance(timeZone).apply { timeInMillis = startMillis }
                val year = cal.get(Calendar.YEAR)
                (0..11).map { monthIdx ->
                    val bStart = (cal.clone() as Calendar).apply {
                        set(Calendar.MONTH, monthIdx)
                        set(Calendar.DAY_OF_MONTH, 1)
                    }.timeInMillis
                    val bEnd = (cal.clone() as Calendar).apply {
                        set(Calendar.MONTH, monthIdx)
                        set(Calendar.DAY_OF_MONTH, 1)
                        add(Calendar.MONTH, 1)
                    }.timeInMillis
                    val shortLabel = "T${monthIdx + 1}"
                    val fullLabel = "Tháng %02d/$year".format(monthIdx + 1)
                    summarizeBucket(shortLabel, fullLabel, transactions.filter { it.date in bStart until bEnd })
                }
            }
        }
    }

    private fun summarizeBucket(
        shortLabel: String,
        fullLabel: String,
        items: List<FarmTransaction>
    ): ChartBucket {
        val income = items.filter { it.type == TransactionType.INCOME }.sumOf { it.amount }
        val expense = items.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amount }
        val loss = items.filter { it.type == TransactionType.LOSS }.sumOf { it.amount }
        val dead = items.filter { it.type == TransactionType.LOSS }.sumOf { tx ->
            if (tx.headCountDelta < 0) abs(tx.headCountDelta) else tx.quantity.toInt().coerceAtLeast(0)
        }
        return ChartBucket(shortLabel, fullLabel, income, expense, loss, dead)
    }
}
