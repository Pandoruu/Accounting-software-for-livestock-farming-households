package com.khangthuy.application.domain

import com.khangthuy.application.data.model.CostGroup
import com.khangthuy.application.data.model.FarmTransaction
import com.khangthuy.application.data.model.Flock
import com.khangthuy.application.data.model.LossSnapshot
import com.khangthuy.application.data.model.TransactionType
import kotlin.math.abs
import kotlin.math.roundToLong

data class LossCalculationResult(
    val seedPricePerHead: Long,
    val totalFeedBefore: Long,
    val totalMedicineBefore: Long,
    val headCountBefore: Int,
    val deadCount: Int,
    val unitLoss: Long,
    val totalLoss: Long
) {
    fun toSnapshot(): LossSnapshot = LossSnapshot(
        seedPricePerHead = seedPricePerHead,
        totalFeedBefore = totalFeedBefore,
        totalMedicineBefore = totalMedicineBefore,
        headCountBefore = headCountBefore,
        unitLoss = unitLoss
    )
}

data class FlockFinancialSummary(
    val flock: Flock,
    val seedExpenseRecorded: Long,
    val totalFeedCost: Long,
    val totalMedicineCost: Long,
    val totalOtherExpense: Long,
    val totalExpense: Long,
    val totalIncome: Long,
    val netProfit: Long,
    val totalLossAmount: Long,
    val totalDeadCount: Int,
    val currentUnitLoss: Long,
    val ageDays: Long
)

object LossCalculator {

    /**
     * Formula:
     *   unitLoss = seedPricePerHead + (totalFeed + totalMedicine) / currentQuantity
     *   totalLoss = round(unitLoss * deadCount)
     *
     * Uses headCount BEFORE subtracting deadCount so division by zero never happens
     * when the remaining flock dies and reflects the true per-head cost at time of loss.
     */
    fun calculate(
        flock: Flock,
        transactions: List<FarmTransaction>,
        deadCount: Int
    ): LossCalculationResult {
        val flockExpenses = transactions.filter {
            it.flockId == flock.id && it.type == TransactionType.EXPENSE
        }
        val totalFeed = flockExpenses
            .filter { it.costGroup == CostGroup.FEED }
            .sumOf { it.amount }
        val totalMedicine = flockExpenses
            .filter { it.costGroup == CostGroup.MEDICINE }
            .sumOf { it.amount }

        val headCount = flock.currentQuantity.coerceAtLeast(0)
        val unitLossDouble = if (headCount > 0) {
            flock.seedPricePerHead.toDouble() +
                (totalFeed + totalMedicine).toDouble() / headCount.toDouble()
        } else {
            flock.seedPricePerHead.toDouble()
        }

        val safeDeadCount = deadCount.coerceAtLeast(0)
        val unitLoss = unitLossDouble.roundToLong().coerceAtLeast(0L)
        val totalLoss = (unitLossDouble * safeDeadCount).roundToLong().coerceAtLeast(0L)

        return LossCalculationResult(
            seedPricePerHead = flock.seedPricePerHead,
            totalFeedBefore = totalFeed,
            totalMedicineBefore = totalMedicine,
            headCountBefore = headCount,
            deadCount = safeDeadCount,
            unitLoss = unitLoss,
            totalLoss = totalLoss
        )
    }

    fun summarizeFlock(
        flock: Flock,
        transactions: List<FarmTransaction>,
        nowMillis: Long = System.currentTimeMillis()
    ): FlockFinancialSummary {
        val flockTxs = transactions.filter { it.flockId == flock.id }
        val expenses = flockTxs.filter { it.type == TransactionType.EXPENSE }
        val incomes = flockTxs.filter { it.type == TransactionType.INCOME }
        val losses = flockTxs.filter { it.type == TransactionType.LOSS }

        val seedRecorded = expenses.filter { it.costGroup == CostGroup.SEED }.sumOf { it.amount }
        val feedCost = expenses.filter { it.costGroup == CostGroup.FEED }.sumOf { it.amount }
        val medCost = expenses.filter { it.costGroup == CostGroup.MEDICINE }.sumOf { it.amount }
        val otherExpense = expenses.filter {
            it.costGroup != CostGroup.SEED &&
                it.costGroup != CostGroup.FEED &&
                it.costGroup != CostGroup.MEDICINE
        }.sumOf { it.amount }

        val totalExpense = seedRecorded + feedCost + medCost + otherExpense
        val totalIncome = incomes.sumOf { it.amount }
        val totalLoss = losses.sumOf { it.amount }
        val totalDead = losses.sumOf { tx ->
            if (tx.headCountDelta < 0) abs(tx.headCountDelta) else tx.quantity.toInt().coerceAtLeast(0)
        }
        val currentUnitLoss = calculate(flock, flockTxs, deadCount = 1).unitLoss
        val ageDays = ((nowMillis - flock.startDate) / 86_400_000L).coerceAtLeast(0L)

        return FlockFinancialSummary(
            flock = flock,
            seedExpenseRecorded = seedRecorded,
            totalFeedCost = feedCost,
            totalMedicineCost = medCost,
            totalOtherExpense = otherExpense,
            totalExpense = totalExpense,
            totalIncome = totalIncome,
            netProfit = totalIncome - totalExpense,
            totalLossAmount = totalLoss,
            totalDeadCount = totalDead,
            currentUnitLoss = currentUnitLoss,
            ageDays = ageDays
        )
    }
}
