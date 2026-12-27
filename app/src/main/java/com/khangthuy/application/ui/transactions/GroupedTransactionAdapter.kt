package com.khangthuy.application.ui.transactions

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.khangthuy.application.R
import com.khangthuy.application.data.model.FarmTransaction
import com.khangthuy.application.data.model.TransactionType
import com.khangthuy.application.databinding.ItemTransactionBinding
import com.khangthuy.application.databinding.ItemTransactionDayHeaderBinding
import com.khangthuy.application.domain.ValidationLimits
import com.khangthuy.application.ui.common.Formatters
import kotlin.math.abs

sealed class TransactionListItem {
    data class DayHeader(
        val dayStartMillis: Long,
        val label: String,
        val totalIncome: Long,
        val totalExpense: Long
    ) : TransactionListItem()

    data class Entry(
        val transaction: FarmTransaction,
        val resolvedFlockName: String?
    ) : TransactionListItem()
}

class GroupedTransactionAdapter(
    private val onClick: (FarmTransaction) -> Unit
) : ListAdapter<TransactionListItem, RecyclerView.ViewHolder>(DiffCallback) {

    override fun getItemViewType(position: Int): Int = when (getItem(position)) {
        is TransactionListItem.DayHeader -> VIEW_TYPE_HEADER
        is TransactionListItem.Entry -> VIEW_TYPE_ENTRY
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == VIEW_TYPE_HEADER) {
            HeaderViewHolder(ItemTransactionDayHeaderBinding.inflate(inflater, parent, false))
        } else {
            EntryViewHolder(ItemTransactionBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = getItem(position)) {
            is TransactionListItem.DayHeader -> (holder as HeaderViewHolder).bind(item)
            is TransactionListItem.Entry -> (holder as EntryViewHolder).bind(item)
        }
    }

    fun getEntryAt(position: Int): FarmTransaction? {
        if (position !in 0 until itemCount) return null
        return (getItem(position) as? TransactionListItem.Entry)?.transaction
    }

    class HeaderViewHolder(private val binding: ItemTransactionDayHeaderBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(header: TransactionListItem.DayHeader) {
            binding.tvDayHeaderTitle.text = header.label
            val parts = mutableListOf<String>()
            if (header.totalIncome > 0L) parts.add("Thu +${Formatters.formatCompactVnd(header.totalIncome)}")
            if (header.totalExpense > 0L) parts.add("Chi -${Formatters.formatCompactVnd(header.totalExpense)}")
            binding.tvDayHeaderSummary.text = parts.joinToString("  ·  ")
        }
    }

    inner class EntryViewHolder(private val binding: ItemTransactionBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(entry: TransactionListItem.Entry) {
            val tx = entry.transaction
            val ctx = binding.root.context
            binding.tvCategoryName.text = tx.categoryName
            binding.ivPendingSync.visibility = if (tx.hasPendingWrites) View.VISIBLE else View.GONE

            val (iconRes, mainColorRes, bgColorRes, prefix) = when (tx.type) {
                TransactionType.INCOME -> Quad(R.drawable.ic_income, R.color.income_main, R.color.income_bg, "+")
                TransactionType.EXPENSE -> Quad(R.drawable.ic_expense, R.color.expense_main, R.color.expense_bg, "-")
                TransactionType.LOSS -> Quad(R.drawable.ic_loss, R.color.loss_main, R.color.loss_bg, "-")
            }

            val mainColor = ContextCompat.getColor(ctx, mainColorRes)
            val bgColor = ContextCompat.getColor(ctx, bgColorRes)
            binding.ivTypeIcon.setImageResource(iconRes)
            binding.ivTypeIcon.imageTintList = ColorStateList.valueOf(mainColor)
            binding.iconContainer.backgroundTintList = ColorStateList.valueOf(bgColor)

            binding.tvAmount.text = "$prefix${Formatters.formatVnd(tx.amount)}"
            binding.tvAmount.setTextColor(mainColor)
            binding.tvDate.text = Formatters.formatDate(tx.date)

            val subtitleParts = mutableListOf<String>()
            val displayFlock = entry.resolvedFlockName?.takeIf { it.isNotBlank() }
            subtitleParts.add(displayFlock ?: "Chung toàn trại")

            when (tx.type) {
                TransactionType.LOSS -> {
                    val dead = if (tx.headCountDelta < 0) abs(tx.headCountDelta) else tx.quantity.toInt()
                    subtitleParts.add("Chết ${Formatters.formatInt(dead)} con · ${Formatters.formatVnd(tx.unitPrice)}/con")
                }
                else -> {
                    if (tx.quantity > 0.0 && tx.unitPrice > 0L) {
                        subtitleParts.add(
                            "${Formatters.formatQuantity(tx.quantity)} ${tx.unit} × ${Formatters.formatVnd(tx.unitPrice)}"
                        )
                    } else if (tx.quantity > 0.0 && tx.unit.isNotBlank()) {
                        subtitleParts.add("${Formatters.formatQuantity(tx.quantity)} ${tx.unit}")
                    }
                    if (tx.type == TransactionType.INCOME && tx.headCountDelta < 0) {
                        subtitleParts.add("Xuất ${Formatters.formatInt(abs(tx.headCountDelta))} con")
                    }
                }
            }
            binding.tvSubtitle.text = subtitleParts.joinToString(" · ")

            if (tx.note.isNotBlank()) {
                binding.tvNote.visibility = View.VISIBLE
                binding.tvNote.text = tx.note
            } else {
                binding.tvNote.visibility = View.GONE
            }

            binding.root.setOnClickListener { onClick(tx) }
        }
    }

    private data class Quad(val a: Int, val b: Int, val c: Int, val d: String)

    companion object {
        const val VIEW_TYPE_HEADER = 0
        const val VIEW_TYPE_ENTRY = 1

        fun buildListItems(
            transactions: List<FarmTransaction>,
            flockNamesById: Map<String, String>,
            groupByDay: Boolean,
            nowMillis: Long = System.currentTimeMillis()
        ): List<TransactionListItem> {
            if (!groupByDay) {
                return transactions.map { tx ->
                    TransactionListItem.Entry(
                        transaction = tx,
                        resolvedFlockName = tx.flockId?.let { flockNamesById[it] } ?: tx.flockName
                    )
                }
            }

            val todayStart = ValidationLimits.startOfDayMillis(nowMillis)
            val yesterdayStart = todayStart - 86_400_000L

            val result = mutableListOf<TransactionListItem>()
            var currentDay: Long? = null
            var buffer = mutableListOf<FarmTransaction>()

            fun flushDay(dayStart: Long, items: List<FarmTransaction>) {
                val label = when (dayStart) {
                    todayStart -> "Hôm nay · ${Formatters.formatDate(dayStart)}"
                    yesterdayStart -> "Hôm qua · ${Formatters.formatDate(dayStart)}"
                    else -> Formatters.formatDate(dayStart)
                }
                val dayIncome = items.filter { it.type == TransactionType.INCOME }.sumOf { it.amount }
                val dayExpense = items.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amount }
                result.add(TransactionListItem.DayHeader(dayStart, label, dayIncome, dayExpense))
                items.forEach { tx ->
                    result.add(
                        TransactionListItem.Entry(
                            transaction = tx,
                            resolvedFlockName = tx.flockId?.let { flockNamesById[it] } ?: tx.flockName
                        )
                    )
                }
            }

            transactions.forEach { tx ->
                val dayStart = ValidationLimits.startOfDayMillis(tx.date)
                if (currentDay != null && currentDay != dayStart) {
                    flushDay(currentDay!!, buffer)
                    buffer = mutableListOf()
                }
                currentDay = dayStart
                buffer.add(tx)
            }
            if (currentDay != null && buffer.isNotEmpty()) {
                flushDay(currentDay!!, buffer)
            }
            return result
        }

        private val DiffCallback = object : DiffUtil.ItemCallback<TransactionListItem>() {
            override fun areItemsTheSame(
                oldItem: TransactionListItem,
                newItem: TransactionListItem
            ): Boolean = when {
                oldItem is TransactionListItem.DayHeader && newItem is TransactionListItem.DayHeader ->
                    oldItem.dayStartMillis == newItem.dayStartMillis
                oldItem is TransactionListItem.Entry && newItem is TransactionListItem.Entry ->
                    oldItem.transaction.id == newItem.transaction.id
                else -> false
            }

            override fun areContentsTheSame(
                oldItem: TransactionListItem,
                newItem: TransactionListItem
            ): Boolean = oldItem == newItem
        }
    }
}
