package com.khangthuy.application.domain

import com.khangthuy.application.data.model.Flock

data class FlockAllocationShare(
    val flock: Flock,
    val allocatedQuantity: Long,
    val allocatedAmount: Long
)

/**
 * Splits a shared feed or medicine purchase proportionally across multiple active flocks
 * based on their current headcounts, guaranteeing exact integer conservation of both
 * total amount and total quantity.
 */
object CostAllocator {

    fun splitByHeadCount(
        flocks: List<Flock>,
        totalQuantity: Long,
        totalAmount: Long
    ): List<FlockAllocationShare> {
        val eligible = flocks.filter { it.currentQuantity > 0 }
        if (eligible.isEmpty() || totalAmount <= 0L) return emptyList()

        val totalHeads = eligible.sumOf { it.currentQuantity.toLong() }
        if (totalHeads <= 0L) return emptyList()

        val amounts = eligible.map { (totalAmount * it.currentQuantity.toLong()) / totalHeads }.toMutableList()
        val amountRemainder = totalAmount - amounts.sum()
        val largestIdx = eligible.indices.maxByOrNull { eligible[it].currentQuantity } ?: 0
        amounts[largestIdx] = amounts[largestIdx] + amountRemainder

        val quantities = eligible.map { (totalQuantity.coerceAtLeast(0L) * it.currentQuantity.toLong()) / totalHeads }.toMutableList()
        val qtyRemainder = totalQuantity.coerceAtLeast(0L) - quantities.sum()
        quantities[largestIdx] = quantities[largestIdx] + qtyRemainder

        return eligible.mapIndexed { idx, flock ->
            FlockAllocationShare(
                flock = flock,
                allocatedQuantity = quantities[idx],
                allocatedAmount = amounts[idx]
            )
        }.filter { it.allocatedAmount > 0L }
    }
}
