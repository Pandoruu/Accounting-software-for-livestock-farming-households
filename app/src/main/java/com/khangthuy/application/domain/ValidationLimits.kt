package com.khangthuy.application.domain

import java.util.Calendar
import java.util.TimeZone

/**
 * Client-side validation ceilings aligned 1:1 with `firestore.rules`
 * so offline writes never fail silently when syncing back online.
 */
object ValidationLimits {
    const val MAX_AMOUNT: Long = 100_000_000_000L
    const val MAX_UNIT_PRICE: Long = 10_000_000_000L
    const val MAX_SEED_PRICE: Long = 1_000_000_000L
    const val MAX_QUANTITY: Long = 10_000_000L
    const val MAX_HEAD_COUNT: Int = 1_000_000

    /**
     * Overflow-safe multiplication returning null if the product overflows Long
     * or exceeds `MAX_AMOUNT`.
     */
    fun safeAmountMultiply(quantity: Long, unitPrice: Long): Long? {
        if (quantity < 0L || unitPrice < 0L) return null
        if (quantity == 0L || unitPrice == 0L) return 0L
        if (quantity > MAX_AMOUNT / unitPrice) return null
        val result = quantity * unitPrice
        return if (result <= MAX_AMOUNT) result else null
    }

    fun startOfDayMillis(
        epochMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long = Calendar.getInstance(timeZone).apply {
        timeInMillis = epochMillis
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    fun endOfTodayMillis(
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long = Calendar.getInstance(timeZone).apply {
        timeInMillis = nowMillis
        set(Calendar.HOUR_OF_DAY, 23)
        set(Calendar.MINUTE, 59)
        set(Calendar.SECOND, 59)
        set(Calendar.MILLISECOND, 999)
    }.timeInMillis

    fun isFutureDate(
        epochMillis: Long,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): Boolean = startOfDayMillis(epochMillis, timeZone) > startOfDayMillis(nowMillis, timeZone)

    fun isBeforeCalendarDay(
        dateMillis: Long,
        referenceMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Boolean = startOfDayMillis(dateMillis, timeZone) < startOfDayMillis(referenceMillis, timeZone)
}
