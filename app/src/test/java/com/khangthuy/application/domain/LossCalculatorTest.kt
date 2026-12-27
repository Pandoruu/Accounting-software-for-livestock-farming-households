package com.khangthuy.application.domain

import com.khangthuy.application.data.model.AnimalType
import com.khangthuy.application.data.model.CostGroup
import com.khangthuy.application.data.model.FarmTransaction
import com.khangthuy.application.data.model.Flock
import com.khangthuy.application.data.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class LossCalculatorTest {

    private val tz = TimeZone.getTimeZone("Asia/Ho_Chi_Minh")

    private fun dayMillis(year: Int, month1Based: Int, day: Int): Long =
        Calendar.getInstance(tz).apply {
            set(year, month1Based - 1, day, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    @Test
    fun calculate_appliesExactFormulaAndExcludesFutureFeedPurchases() {
        val flock = Flock(
            id = "flock_1",
            name = "Gà đẻ Lứa 1",
            animalType = AnimalType.CHICKEN_LAYER,
            seedPricePerHead = 25_000L,
            initialQuantity = 120,
            currentQuantity = 100
        )

        val transactions = listOf(
            FarmTransaction(
                id = "t1",
                type = TransactionType.EXPENSE,
                costGroup = CostGroup.FEED,
                flockId = "flock_1",
                amount = 2_000_000L,
                date = dayMillis(2026, 12, 10)
            ),
            FarmTransaction(
                id = "t2",
                type = TransactionType.EXPENSE,
                costGroup = CostGroup.FEED,
                flockId = "flock_1",
                amount = 1_000_000L,
                date = dayMillis(2026, 12, 15)
            ),
            FarmTransaction(
                id = "t3",
                type = TransactionType.EXPENSE,
                costGroup = CostGroup.MEDICINE,
                flockId = "flock_1",
                amount = 500_000L,
                date = dayMillis(2026, 12, 15)
            ),
            // Bought AFTER the mortality date (2026-12-20) -> must be excluded when asOfDateMillis is 2026-12-15
            FarmTransaction(
                id = "t_future",
                type = TransactionType.EXPENSE,
                costGroup = CostGroup.FEED,
                flockId = "flock_1",
                amount = 5_000_000L,
                date = dayMillis(2026, 12, 20)
            ),
            // Different flock -> ignored
            FarmTransaction(
                id = "t4",
                type = TransactionType.EXPENSE,
                costGroup = CostGroup.FEED,
                flockId = "flock_other",
                amount = 9_999_999L,
                date = dayMillis(2026, 12, 10)
            )
        )

        val result = LossCalculator.calculate(
            flock = flock,
            transactions = transactions,
            deadCount = 3,
            asOfDateMillis = dayMillis(2026, 12, 15),
            timeZone = tz
        )

        assertEquals(25_000L, result.seedPricePerHead)
        assertEquals(3_000_000L, result.totalFeedBefore)
        assertEquals(500_000L, result.totalMedicineBefore)
        assertEquals(100, result.headCountBefore)
        assertEquals(60_000L, result.unitLoss)
        assertEquals(180_000L, result.totalLoss)
    }

    @Test
    fun calculate_supportsPartialSaleAdjustmentWhenRequested() {
        // Started with 10 pigs, fed 20,000,000, sold 8 pigs -> 2 left
        val flock = Flock(
            id = "f_pig",
            animalType = AnimalType.PIG_MEAT,
            seedPricePerHead = 1_500_000L,
            initialQuantity = 10,
            currentQuantity = 2
        )
        val txs = listOf(
            FarmTransaction(type = TransactionType.EXPENSE, costGroup = CostGroup.FEED, flockId = "f_pig", amount = 20_000_000L),
            FarmTransaction(type = TransactionType.INCOME, costGroup = CostGroup.SALE, flockId = "f_pig", amount = 40_000_000L, headCountDelta = -8)
        )

        val raw = LossCalculator.calculate(flock, txs, deadCount = 1, adjustForPartialSales = false)
        assertEquals(8, raw.priorSoldHeadCount)
        assertEquals(11_500_000L, raw.unitLoss)

        val adjusted = LossCalculator.calculate(flock, txs, deadCount = 1, adjustForPartialSales = true)
        assertEquals(10, adjusted.effectiveDenominator)
        assertEquals(3_500_000L, adjusted.unitLoss)
    }

    @Test
    fun calculate_guardsAgainstZeroHeadCount() {
        val emptyFlock = Flock(
            id = "flock_empty",
            seedPricePerHead = 1_200_000L,
            initialQuantity = 10,
            currentQuantity = 0
        )
        val transactions = listOf(
            FarmTransaction(
                type = TransactionType.EXPENSE,
                costGroup = CostGroup.FEED,
                flockId = "flock_empty",
                amount = 5_000_000L
            )
        )

        val result = LossCalculator.calculate(emptyFlock, transactions, deadCount = 1)
        assertEquals(1_200_000L, result.unitLoss)
        assertEquals(1_200_000L, result.totalLoss)
    }

    @Test
    fun summarizeFlock_computesBreakEvenAndMortalityMetrics() {
        val start = dayMillis(2026, 12, 1)
        val now = dayMillis(2026, 12, 11) // 10 days old
        val flock = Flock(
            id = "f_pig",
            name = "Lợn thịt Chuồng 1",
            animalType = AnimalType.PIG_MEAT,
            seedPricePerHead = 1_500_000L,
            initialQuantity = 10,
            currentQuantity = 9,
            startDate = start
        )
        val txs = listOf(
            FarmTransaction(type = TransactionType.EXPENSE, costGroup = CostGroup.SEED, flockId = "f_pig", amount = 15_000_000L),
            FarmTransaction(type = TransactionType.EXPENSE, costGroup = CostGroup.FEED, flockId = "f_pig", amount = 9_000_000L),
            FarmTransaction(type = TransactionType.EXPENSE, costGroup = CostGroup.MEDICINE, flockId = "f_pig", amount = 900_000L),
            FarmTransaction(type = TransactionType.INCOME, costGroup = CostGroup.SALE, flockId = "f_pig", amount = 10_000_000L),
            FarmTransaction(type = TransactionType.LOSS, costGroup = CostGroup.MORTALITY, flockId = "f_pig", amount = 2_600_000L, quantity = 1.0, headCountDelta = -1)
        )

        val summary = LossCalculator.summarizeFlock(flock, txs, nowMillis = now)

        assertEquals(24_900_000L, summary.totalExpense)
        assertEquals(10_000_000L, summary.totalIncome)
        assertEquals(-14_900_000L, summary.netProfit)
        assertEquals(14_900_000L, summary.breakEvenRemaining)
        assertEquals(10.0, summary.mortalityRatePercent, 0.01)
        assertEquals(10L, summary.ageDays)
    }
}
