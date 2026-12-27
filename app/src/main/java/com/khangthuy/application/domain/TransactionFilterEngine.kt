package com.khangthuy.application.domain

import com.khangthuy.application.data.model.FarmTransaction
import com.khangthuy.application.data.model.TransactionType
import java.util.Calendar
import java.util.TimeZone

enum class TransactionSort(val displayName: String) {
    DATE_DESC("Ngày mới nhất"),
    DATE_ASC("Ngày cũ nhất"),
    AMOUNT_DESC("Số tiền cao → thấp"),
    AMOUNT_ASC("Số tiền thấp → cao"),
    CATEGORY_ASC("Danh mục A → Z")
}

data class TransactionFilter(
    val query: String = "",
    val type: TransactionType? = null,
    val categoryId: String? = null,
    val flockId: String? = null,
    val startDateMillis: Long? = null,
    val endDateMillis: Long? = null,
    val sort: TransactionSort = TransactionSort.DATE_DESC
) {
    val hasDateFilter: Boolean
        get() = startDateMillis != null || endDateMillis != null

    val activeFilterCount: Int
        get() {
            var count = 0
            if (type != null) count++
            if (!categoryId.isNullOrBlank()) count++
            if (!flockId.isNullOrBlank()) count++
            if (hasDateFilter) count++
            return count
        }
}

data class FilteredTransactionsResult(
    val items: List<FarmTransaction>,
    val totalIncome: Long,
    val totalExpense: Long,
    val totalLoss: Long
)

object TransactionFilterEngine {

    fun apply(
        transactions: List<FarmTransaction>,
        filter: TransactionFilter,
        timeZone: TimeZone = TimeZone.getDefault()
    ): FilteredTransactionsResult {
        val normalizedQuery = filter.query.trim().lowercase()
        val (minMillis, maxExclusiveMillis) = resolveDateBounds(filter, timeZone)

        val filtered = transactions.filter { tx ->
            val matchesType = filter.type == null || tx.type == filter.type
            val matchesCategory = filter.categoryId.isNullOrBlank() || tx.categoryId == filter.categoryId
            val matchesFlock = filter.flockId.isNullOrBlank() || tx.flockId == filter.flockId
            val matchesStart = minMillis == null || tx.date >= minMillis
            val matchesEnd = maxExclusiveMillis == null || tx.date < maxExclusiveMillis
            val matchesQuery = normalizedQuery.isEmpty() ||
                tx.categoryName.lowercase().contains(normalizedQuery) ||
                tx.flockName.orEmpty().lowercase().contains(normalizedQuery) ||
                tx.note.lowercase().contains(normalizedQuery)
            matchesType && matchesCategory && matchesFlock && matchesStart && matchesEnd && matchesQuery
        }

        val sorted = when (filter.sort) {
            TransactionSort.DATE_DESC -> filtered.sortedWith(
                compareByDescending<FarmTransaction> { it.date }.thenByDescending { it.createdAt }
            )
            TransactionSort.DATE_ASC -> filtered.sortedWith(
                compareBy<FarmTransaction> { it.date }.thenBy { it.createdAt }
            )
            TransactionSort.AMOUNT_DESC -> filtered.sortedWith(
                compareByDescending<FarmTransaction> { it.amount }.thenByDescending { it.date }
            )
            TransactionSort.AMOUNT_ASC -> filtered.sortedWith(
                compareBy<FarmTransaction> { it.amount }.thenByDescending { it.date }
            )
            TransactionSort.CATEGORY_ASC -> filtered.sortedWith(
                compareBy<FarmTransaction> { it.categoryName.lowercase() }.thenByDescending { it.date }
            )
        }

        return FilteredTransactionsResult(
            items = sorted,
            totalIncome = sorted.filter { it.type == TransactionType.INCOME }.sumOf { it.amount },
            totalExpense = sorted.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amount },
            totalLoss = sorted.filter { it.type == TransactionType.LOSS }.sumOf { it.amount }
        )
    }

    private fun resolveDateBounds(
        filter: TransactionFilter,
        timeZone: TimeZone
    ): Pair<Long?, Long?> {
        val rawStart = filter.startDateMillis
        val rawEnd = filter.endDateMillis
        if (rawStart == null && rawEnd == null) return null to null

        val orderedStart: Long?
        val orderedEnd: Long?
        if (rawStart != null && rawEnd != null && rawStart > rawEnd) {
            orderedStart = rawEnd
            orderedEnd = rawStart
        } else {
            orderedStart = rawStart
            orderedEnd = rawEnd
        }

        val startInclusive = orderedStart?.let { dayStart(it, timeZone) }
        val endExclusive = orderedEnd?.let { nextDayStart(it, timeZone) }
        return startInclusive to endExclusive
    }

    private fun dayStart(millis: Long, timeZone: TimeZone): Long =
        Calendar.getInstance(timeZone).apply {
            timeInMillis = millis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    private fun nextDayStart(millis: Long, timeZone: TimeZone): Long =
        Calendar.getInstance(timeZone).apply {
            timeInMillis = millis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, 1)
        }.timeInMillis
}
