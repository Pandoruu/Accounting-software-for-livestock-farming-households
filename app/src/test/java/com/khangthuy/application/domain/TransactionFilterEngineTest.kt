package com.khangthuy.application.domain

import com.khangthuy.application.data.model.FarmTransaction
import com.khangthuy.application.data.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class TransactionFilterEngineTest {

    private val tz = TimeZone.getTimeZone("Asia/Ho_Chi_Minh")

    private fun dayMillis(year: Int, month1Based: Int, day: Int, hour: Int = 10): Long =
        Calendar.getInstance(tz).apply {
            set(year, month1Based - 1, day, hour, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    private val sample = listOf(
        FarmTransaction(
            id = "1",
            type = TransactionType.EXPENSE,
            categoryId = "sys_feed_chicken",
            categoryName = "Nhập cám gà",
            flockId = "f1",
            flockName = "Gà đẻ Chuồng A",
            amount = 1_200_000L,
            date = dayMillis(2026, 12, 10),
            note = "10 bao cám CP"
        ),
        FarmTransaction(
            id = "2",
            type = TransactionType.INCOME,
            categoryId = "sys_sell_egg",
            categoryName = "Bán trứng gà",
            flockId = "f1",
            flockName = "Gà đẻ Chuồng A",
            amount = 2_500_000L,
            date = dayMillis(2026, 12, 15),
            note = "Thương lái thu mua"
        ),
        FarmTransaction(
            id = "3",
            type = TransactionType.LOSS,
            categoryId = "sys_loss_pig",
            categoryName = "Chết lợn",
            flockId = "f2",
            flockName = "Lợn thịt Chuồng 1",
            amount = 3_100_000L,
            date = dayMillis(2026, 12, 22),
            note = "Dịch tả"
        )
    )

    @Test
    fun apply_filtersByQueryTypeAndFlock() {
        val res = TransactionFilterEngine.apply(
            transactions = sample,
            filter = TransactionFilter(
                query = "trứng",
                type = TransactionType.INCOME,
                flockId = "f1"
            ),
            timeZone = tz
        )
        assertEquals(1, res.items.size)
        assertEquals("2", res.items.first().id)
        assertEquals(2_500_000L, res.totalIncome)
        assertEquals(0L, res.totalExpense)
    }

    @Test
    fun apply_filtersByStartAndEndDateEndpointsInclusively() {
        val res = TransactionFilterEngine.apply(
            transactions = sample,
            filter = TransactionFilter(
                startDateMillis = dayMillis(2026, 12, 10, 0),
                endDateMillis = dayMillis(2026, 12, 15, 0)
            ),
            timeZone = tz
        )
        assertEquals(listOf("2", "1"), res.items.map { it.id })
        assertEquals(2_500_000L, res.totalIncome)
        assertEquals(1_200_000L, res.totalExpense)
        assertEquals(0L, res.totalLoss)
    }

    @Test
    fun apply_sortsByAmountDescendingAndAscending() {
        val desc = TransactionFilterEngine.apply(
            transactions = sample,
            filter = TransactionFilter(sort = TransactionSort.AMOUNT_DESC),
            timeZone = tz
        )
        assertEquals(listOf("3", "2", "1"), desc.items.map { it.id })

        val asc = TransactionFilterEngine.apply(
            transactions = sample,
            filter = TransactionFilter(sort = TransactionSort.AMOUNT_ASC),
            timeZone = tz
        )
        assertEquals(listOf("1", "2", "3"), asc.items.map { it.id })
    }
}
