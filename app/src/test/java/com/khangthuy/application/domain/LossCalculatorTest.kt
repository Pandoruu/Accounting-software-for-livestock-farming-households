package com.khangthuy.application.domain

import com.khangthuy.application.data.model.AnimalType
import com.khangthuy.application.data.model.CostGroup
import com.khangthuy.application.data.model.FarmTransaction
import com.khangthuy.application.data.model.Flock
import com.khangthuy.application.data.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Test

class LossCalculatorTest {

    @Test
    fun calculate_appliesExactFormulaForChickenMortality() {
        // Seed = 25,000/head, current = 100 heads
        // Feed = 3,000,000, Medicine = 500,000 -> (3,500,000 / 100) = 35,000/head
        // Unit loss = 25,000 + 35,000 = 60,000
        // 3 dead chickens -> Total loss = 180,000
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
                amount = 2_000_000L
            ),
            FarmTransaction(
                id = "t2",
                type = TransactionType.EXPENSE,
                costGroup = CostGroup.FEED,
                flockId = "flock_1",
                amount = 1_000_000L
            ),
            FarmTransaction(
                id = "t3",
                type = TransactionType.EXPENSE,
                costGroup = CostGroup.MEDICINE,
                flockId = "flock_1",
                amount = 500_000L
            ),
            // Should be ignored: different flock
            FarmTransaction(
                id = "t4",
                type = TransactionType.EXPENSE,
                costGroup = CostGroup.FEED,
                flockId = "flock_other",
                amount = 9_999_999L
            ),
            // Should be ignored: OTHER expense (not feed or medicine)
            FarmTransaction(
                id = "t5",
                type = TransactionType.EXPENSE,
                costGroup = CostGroup.OTHER,
                flockId = "flock_1",
                amount = 800_000L
            ),
            // Should be ignored: INCOME
            FarmTransaction(
                id = "t6",
                type = TransactionType.INCOME,
                costGroup = CostGroup.SALE,
                flockId = "flock_1",
                amount = 4_000_000L
            )
        )

        val result = LossCalculator.calculate(flock, transactions, deadCount = 3)

        assertEquals(25_000L, result.seedPricePerHead)
        assertEquals(3_000_000L, result.totalFeedBefore)
        assertEquals(500_000L, result.totalMedicineBefore)
        assertEquals(100, result.headCountBefore)
        assertEquals(60_000L, result.unitLoss)
        assertEquals(180_000L, result.totalLoss)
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
    fun summarizeFlock_separatesLossFromExpensesAndComputesNetProfit() {
        val flock = Flock(
            id = "f_pig",
            name = "Lợn thịt Chuồng 1",
            animalType = AnimalType.PIG_MEAT,
            seedPricePerHead = 1_500_000L,
            initialQuantity = 10,
            currentQuantity = 9
        )
        val txs = listOf(
            FarmTransaction(type = TransactionType.EXPENSE, costGroup = CostGroup.SEED, flockId = "f_pig", amount = 15_000_000L),
            FarmTransaction(type = TransactionType.EXPENSE, costGroup = CostGroup.FEED, flockId = "f_pig", amount = 9_000_000L),
            FarmTransaction(type = TransactionType.EXPENSE, costGroup = CostGroup.MEDICINE, flockId = "f_pig", amount = 900_000L),
            FarmTransaction(type = TransactionType.INCOME, costGroup = CostGroup.SALE, flockId = "f_pig", amount = 30_000_000L),
            FarmTransaction(type = TransactionType.LOSS, costGroup = CostGroup.MORTALITY, flockId = "f_pig", amount = 2_600_000L, quantity = 1.0, headCountDelta = -1)
        )

        val summary = LossCalculator.summarizeFlock(flock, txs)

        assertEquals(24_900_000L, summary.totalExpense)
        assertEquals(30_000_000L, summary.totalIncome)
        assertEquals(5_100_000L, summary.netProfit)
        assertEquals(2_600_000L, summary.totalLossAmount)
        assertEquals(1, summary.totalDeadCount)
        // Current unit loss = 1,500,000 + (9,000,000 + 900,000) / 9 = 2,600,000
        assertEquals(2_600_000L, summary.currentUnitLoss)
    }
}
