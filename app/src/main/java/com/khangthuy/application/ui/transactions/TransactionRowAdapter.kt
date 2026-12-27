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
import com.khangthuy.application.ui.common.Formatters
import kotlin.math.abs

class TransactionRowAdapter(
    private val onClick: (FarmTransaction) -> Unit
) : ListAdapter<FarmTransaction, TransactionRowAdapter.TxViewHolder>(DiffCallback) {

    private var flockNamesById: Map<String, String> = emptyMap()

    fun updateFlockNames(map: Map<String, String>) {
        if (flockNamesById != map) {
            flockNamesById = map
            notifyDataSetChanged()
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TxViewHolder {
        val binding = ItemTransactionBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return TxViewHolder(binding)
    }

    override fun onBindViewHolder(holder: TxViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class TxViewHolder(private val binding: ItemTransactionBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(tx: FarmTransaction) {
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
            val displayFlock = tx.flockId?.let { flockNamesById[it] } ?: tx.flockName
            if (!displayFlock.isNullOrBlank()) {
                subtitleParts.add(displayFlock)
            } else {
                subtitleParts.add("Chung toàn trại")
            }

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
        private val DiffCallback = object : DiffUtil.ItemCallback<FarmTransaction>() {
            override fun areItemsTheSame(oldItem: FarmTransaction, newItem: FarmTransaction): Boolean =
                oldItem.id == newItem.id

            override fun areContentsTheSame(oldItem: FarmTransaction, newItem: FarmTransaction): Boolean =
                oldItem == newItem
        }
    }
}
