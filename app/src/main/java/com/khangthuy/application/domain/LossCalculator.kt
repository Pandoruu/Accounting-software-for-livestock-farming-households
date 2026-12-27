package com.khangthuy.application.domain

import com.khangthuy.application.data.model.CostGroup
import com.khangthuy.application.data.model.FarmTransaction
import com.khangthuy.application.data.model.Flock
import com.khangthuy.application.data.model.LossSnapshot
import com.khangthuy.application.data.model.TransactionType
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToLong

data class LossCalculationResult(
    val seedPricePerHead: Long,
    val totalFeedBefore: Long,
    val totalMedicineBefore: Long,
    val headCountBefore: Int,
    val deadCount: Int,
    val unitLoss: Long,
    val totalLoss: Long,
    val priorSoldHeadCount: Int = 0,
    val effectiveDenominator: Int = headCountBefore,
    val adjustedForPartialSales: Boolean = false
) {
    fun toSnapshot(): LossSnapshot = LossSnapshot(
        seedPricePerHead = seedPricePerHead,
        totalFeedBefore = totalFeedBefore,
        totalMedicineBefore = totalMedicineBefore,
        headCountBefore = effectiveDenominator,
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
    val totalSoldCount: Int,
    val currentUnitLoss: Long,
    val ageDays: Long,
    val mortalityRatePercent: Double,
    val avgDailyCareCostPerHead: Long,
    val breakEvenRemaining: Long,
    val breakEvenPerRemainingHead: Long
)

object LossCalculator {

    /**
     * Formula:
     *   unitLoss = seedPricePerHead + (totalFeed + totalMedicine) / denominator
     *   totalLoss = round(unitLoss * deadCount)
     *
     * Improvements (A2):
     * - When `asOfDateMillis` is provided, only includes feed/medicine logged on or before that calendar day
     *   so backdated mortality never pulls in future feed purchases.
     * - Detects prior partial livestock sales (`priorSoldHeadCount > 0`) and supports an optional
     *   `adjustForPartialSales` mode using `(headCount + priorSoldHeadCount)` as denominator so
     *   remaining heads are not distorted after selling most of a batch.
     */
    fun calculate(
        flock: Flock,
        transactions: List<FarmTransaction>,
        deadCount: Int,
        asOfDateMillis: Long? = null,
        adjustForPartialSales: Boolean = false,
        timeZone: TimeZone = TimeZone.getDefault()
    ): LossCalculationResult {
        val cutoffDayStart = asOfDateMillis?.let { ValidationLimits.startOfDayMillis(it, timeZone) }

        val scopedFlockTxs = transactions.filter { tx ->
            tx.flockId == flock.id &&
                (cutoffDayStart == null || ValidationLimits.startOfDayMillis(tx.date, timeZone) <= cutoffDayStart)
        }

        val flockExpenses = scopedFlockTxs.filter { it.type == TransactionType.EXPENSE }
        val totalFeed = flockExpenses
            .filter { it.costGroup == CostGroup.FEED }
            .sumOf { it.amount }
        val totalMedicine = flockExpenses
            .filter { it.costGroup == CostGroup.MEDICINE }
            .sumOf { it.amount }

        val priorSoldHeads = scopedFlockTxs
            .filter { it.type == TransactionType.INCOME && it.headCountDelta < 0 }
            .sumOf { abs(it.headCountDelta) }

        val headCount = flock.currentQuantity.coerceAtLeast(0)
        val denominator = if (adjustForPartialSales && priorSoldHeads > 0) {
            headCount + priorSoldHeads
        } else {
            headCount
        }

        val unitLossDouble = if (denominator > 0) {
            flock.seedPricePerHead.toDouble() +
                (totalFeed + totalMedicine).toDouble() / denominator.toDouble()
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
            totalLoss = totalLoss,
            priorSoldHeadCount = priorSoldHeads,
            effectiveDenominator = denominator,
            adjustedForPartialSales = adjustForPartialSales && priorSoldHeads > 0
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
        val totalSold = incomes
            .filter { it.headCountDelta < 0 }
            .sumOf { abs(it.headCountDelta) }

        val currentUnitLoss = calculate(flock, flockTxs, deadCount = 1).unitLoss
        val ageDays = ((nowMillis - flock.startDate) / 86_400_000L).coerceAtLeast(0L)

        val mortalityRate = if (flock.initialQuantity > 0) {
            ((totalDead * 1000.0) / flock.initialQuantity).roundToLong() / 10.0
        } else {
            0.0
        }

        val avgHeadCount = max(1, (flock.initialQuantity + flock.currentQuantity) / 2)
        val effectiveDays = max(1L, ageDays)
        val avgDailyCareCostPerHead = if (feedCost + medCost > 0L) {
            ((feedCost + medCost).toDouble() / (effectiveDays.toDouble() * avgHeadCount.toDouble())).roundToLong()
        } else {
            0L
        }

        val breakEvenRemaining = (totalExpense - totalIncome).coerceAtLeast(0L)
        val breakEvenPerHead = if (breakEvenRemaining > 0L && flock.currentQuantity > 0) {
            (breakEvenRemaining.toDouble() / flock.currentQuantity.toDouble()).roundToLong()
        } else {
            0L
        }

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
            totalSoldCount = totalSold,
            currentUnitLoss = currentUnitLoss,
            ageDays = ageDays,
            mortalityRatePercent = mortalityRate,
            avgDailyCareCostPerHead = avgDailyCareCostPerHead,
            breakEvenRemaining = breakEvenRemaining,
            breakEvenPerRemainingHead = breakEvenPerHead
        )
    }
}
