package com.khangthuy.application.domain

import com.khangthuy.application.data.model.AnimalType
import com.khangthuy.application.data.model.Flock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CostAllocatorTest {

    @Test
    fun splitByHeadCount_conservesExactAmountAndQuantity() {
        val flocks = listOf(
            Flock(id = "f1", name = "Chuồng A", animalType = AnimalType.CHICKEN_LAYER, currentQuantity = 100),
            Flock(id = "f2", name = "Chuồng B", animalType = AnimalType.CHICKEN_LAYER, currentQuantity = 200)
        )

        val shares = CostAllocator.splitByHeadCount(flocks, totalQuantity = 10, totalAmount = 1_000_000L)

        assertEquals(2, shares.size)
        assertEquals(1_000_000L, shares.sumOf { it.allocatedAmount })
        assertEquals(10L, shares.sumOf { it.allocatedQuantity })
        assertEquals(333_333L, shares[0].allocatedAmount)
        assertEquals(666_667L, shares[1].allocatedAmount)
    }

    @Test
    fun safeAmountMultiply_preventsOverflowAndRulesCeilingBreach() {
        assertEquals(2_800_000L, ValidationLimits.safeAmountMultiply(10L, 280_000L))
        assertNull(ValidationLimits.safeAmountMultiply(1_000_000L, 500_000_000L))
        assertNull(ValidationLimits.safeAmountMultiply(Long.MAX_VALUE, 2L))
    }
}
