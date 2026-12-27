package com.khangthuy.application.ui.farm

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.khangthuy.application.R
import com.khangthuy.application.data.model.AnimalType
import com.khangthuy.application.data.model.FlockStatus
import com.khangthuy.application.databinding.ItemFlockBinding
import com.khangthuy.application.domain.FlockFinancialSummary
import com.khangthuy.application.ui.common.Formatters

class FlockAdapter(
    private val onClick: (FlockFinancialSummary) -> Unit
) : ListAdapter<FlockFinancialSummary, FlockAdapter.FlockViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): FlockViewHolder {
        val binding = ItemFlockBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return FlockViewHolder(binding)
    }

    override fun onBindViewHolder(holder: FlockViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class FlockViewHolder(private val binding: ItemFlockBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(summary: FlockFinancialSummary) {
            val ctx = binding.root.context
            val flock = summary.flock

            binding.tvFlockName.text = flock.name
            binding.tvFlockMeta.text =
                "Nuôi ${Formatters.formatNumber(summary.ageDays)} ngày · Nhập ${Formatters.formatDate(flock.startDate)} · Giống ${Formatters.formatVnd(flock.seedPricePerHead)}/con"

            binding.tvAnimalBadge.text = flock.animalType.displayName
            val (badgeTextColor, badgeBgColor) = when (flock.animalType) {
                AnimalType.CHICKEN_LAYER -> R.color.chicken_accent to R.color.chicken_bg
                AnimalType.PIG_MEAT -> R.color.pig_accent to R.color.pig_bg
                AnimalType.OTHER -> R.color.other_animal_accent to R.color.other_animal_bg
            }
            binding.tvAnimalBadge.setTextColor(ContextCompat.getColor(ctx, badgeTextColor))
            binding.tvAnimalBadge.backgroundTintList =
                ColorStateList.valueOf(ContextCompat.getColor(ctx, badgeBgColor))

            binding.tvStatusBadge.text = flock.status.displayName
            val statusColor = if (flock.status == FlockStatus.ACTIVE) {
                R.color.income_main
            } else {
                R.color.text_muted
            }
            binding.tvStatusBadge.setTextColor(ContextCompat.getColor(ctx, statusColor))

            binding.ivPendingSync.visibility = if (flock.hasPendingWrites) View.VISIBLE else View.GONE

            binding.tvHeadCount.text =
                "Hiện tại: ${Formatters.formatInt(flock.currentQuantity)} / ${Formatters.formatInt(flock.initialQuantity)} con"
            binding.tvSurvivalRate.text = "Còn ${flock.survivalRatePercent}%"
            binding.progressSurvival.progress = flock.survivalRatePercent

            binding.tvFlockIncome.text = Formatters.formatVnd(summary.totalIncome)
            binding.tvFlockExpense.text = Formatters.formatVnd(summary.totalExpense)
            binding.tvUnitLoss.text = Formatters.formatVnd(summary.currentUnitLoss)

            binding.root.setOnClickListener { onClick(summary) }
        }
    }

    companion object {
        private val DiffCallback = object : DiffUtil.ItemCallback<FlockFinancialSummary>() {
            override fun areItemsTheSame(
                oldItem: FlockFinancialSummary,
                newItem: FlockFinancialSummary
            ): Boolean = oldItem.flock.id == newItem.flock.id

            override fun areContentsTheSame(
                oldItem: FlockFinancialSummary,
                newItem: FlockFinancialSummary
            ): Boolean = oldItem == newItem
        }
    }
}
