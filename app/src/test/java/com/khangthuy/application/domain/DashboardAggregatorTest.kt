package com.khangthuy.application.domain

import com.khangthuy.application.data.model.CostGroup
import com.khangthuy.application.data.model.FarmTransaction
import com.khangthuy.application.data.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class DashboardAggregatorTest {

    private val tz = TimeZone.getTimeZone("Asia/Ho_Chi_Minh")

    private fun dateMillis(year: Int, month1Based: Int, day: Int, hour: Int = 10): Long {
        return Calendar.getInstance(tz).apply {
            set(year, month1Based - 1, day, hour, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    @Test
    fun aggregate_weeklyProduces7BucketsMondayToSunday() {
        // 2026-12-23 is Wednesday; week is Mon 21/12 .. Sun 27/12
        val ref = dateMillis(2026, 12, 23)
        val txs = listOf(
            FarmTransaction(id = "1", type = TransactionType.INCOME, costGroup = CostGroup.SALE, flockId = "f1", amount = 500_000L, date = dateMillis(2026, 12, 21)),
            FarmTransaction(id = "2", type = TransactionType.EXPENSE, costGroup = CostGroup.FEED, flockId = "f1", amount = 300_000L, date = dateMillis(2026, 12, 23)),
            FarmTransaction(id = "3", type = TransactionType.LOSS, costGroup = CostGroup.MORTALITY, flockId = "f1", amount = 60_000L, quantity = 1.0, headCountDelta = -1, date = dateMillis(2026, 12, 27)),
            // Outside week
            FarmTransaction(id = "4", type = TransactionType.INCOME, costGroup = CostGroup.SALE, flockId = "f1", amount = 9_000_000L, date = dateMillis(2026, 12, 28))
        )

        val summary = DashboardAggregator.aggregate(
            transactions = txs,
            period = DashboardPeriod.WEEK,
            periodOffset = 0,
            referenceTimeMillis = ref,
            timeZone = tz
        )

        assertEquals(7, summary.buckets.size)
        assertEquals("T2", summary.buckets[0].label)
        assertEquals("CN", summary.buckets[6].label)
        assertEquals(500_000L, summary.totalIncome)
        assertEquals(300_000L, summary.totalExpense)
        assertEquals(200_000L, summary.netProfit)
        assertEquals(60_000L, summary.totalLoss)
        assertEquals(1, summary.totalDeadCount)
        assertEquals(500_000L, summary.buckets[0].income)
        assertEquals(300_000L, summary.buckets[2].expense)
        assertEquals(60_000L, summary.buckets[6].loss)
    }

    @Test
    fun aggregate_yearlyProduces12BucketsAndFiltersByFlock() {
        val ref = dateMillis(2026, 6, 15)
        val txs = listOf(
            FarmTransaction(id = "1", type = TransactionType.INCOME, flockId = "f1", amount = 1_000_000L, date = dateMillis(2026, 1, 10)),
            FarmTransaction(id = "2", type = TransactionType.INCOME, flockId = "f2", amount = 2_000_000L, date = dateMillis(2026, 1, 12)),
            FarmTransaction(id = "3", type = TransactionType.EXPENSE, costGroup = CostGroup.MEDICINE, flockId = "f1", amount = 250_000L, date = dateMillis(2026, 12, 5))
        )

        val summary = DashboardAggregator.aggregate(
            transactions = txs,
            period = DashboardPeriod.YEAR,
            flockId = "f1",
            referenceTimeMillis = ref,
            timeZone = tz
        )

        assertEquals(12, summary.buckets.size)
        assertEquals(1_000_000L, summary.totalIncome)
        assertEquals(250_000L, summary.totalExpense)
        assertEquals(750_000L, summary.netProfit)
        assertEquals(250_000L, summary.costBreakdown.medicineAmount)
        assertEquals(1_000_000L, summary.buckets[0].income)
        assertEquals(250_000L, summary.buckets[11].expense)
    }
}
