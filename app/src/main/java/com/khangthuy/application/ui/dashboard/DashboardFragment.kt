package com.khangthuy.application.ui.dashboard

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.chip.Chip
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.khangthuy.application.MainActivity
import com.khangthuy.application.R
import com.khangthuy.application.data.model.AnimalType
import com.khangthuy.application.data.model.DefaultCategories
import com.khangthuy.application.data.model.Flock
import com.khangthuy.application.data.model.TransactionType
import com.khangthuy.application.databinding.FragmentDashboardBinding
import com.khangthuy.application.domain.ChartBucket
import com.khangthuy.application.domain.DashboardAggregator
import com.khangthuy.application.domain.DashboardPeriod
import com.khangthuy.application.ui.SyncStatus
import com.khangthuy.application.ui.common.Formatters
import com.khangthuy.application.ui.transactions.AddEditTransactionBottomSheet
import com.khangthuy.application.ui.transactions.TransactionRowAdapter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.util.Calendar

class DashboardFragment : Fragment() {

    private var _binding: FragmentDashboardBinding? = null
    private val binding get() = _binding!!

    private val appViewModel get() = (requireActivity() as MainActivity).appViewModel

    private val selectedPeriod = MutableStateFlow(DashboardPeriod.MONTH)
    private val periodOffset = MutableStateFlow(0)
    private val selectedFlockId = MutableStateFlow<String?>(null)

    private lateinit var recentAdapter: TransactionRowAdapter
    private var isRebuildingFlockChips = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentDashboardBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        recentAdapter = TransactionRowAdapter { tx ->
            AddEditTransactionBottomSheet.newInstance(transactionId = tx.id)
                .show(parentFragmentManager, "edit_tx")
        }
        binding.rvRecentTransactions.layoutManager = LinearLayoutManager(requireContext())
        binding.rvRecentTransactions.adapter = recentAdapter

        binding.togglePeriod.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            val newPeriod = when (checkedId) {
                R.id.btnPeriodWeek -> DashboardPeriod.WEEK
                R.id.btnPeriodYear -> DashboardPeriod.YEAR
                else -> DashboardPeriod.MONTH
            }
            if (newPeriod != selectedPeriod.value) {
                selectedPeriod.value = newPeriod
                periodOffset.value = 0
            }
        }

        binding.btnPrevPeriod.setOnClickListener {
            periodOffset.value = periodOffset.value - 1
        }
        binding.btnNextPeriod.setOnClickListener {
            if (periodOffset.value < 0) {
                periodOffset.value = periodOffset.value + 1
            }
        }
        binding.btnJumpCurrent.setOnClickListener {
            periodOffset.value = 0
        }
        binding.btnPeriodPicker.setOnClickListener {
            showQuickPeriodJumpDialog()
        }

        binding.toggleChartMode.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            val isProfitMode = checkedId == R.id.btnChartProfit
            binding.financeChart.setMode(
                if (isProfitMode) FarmFinanceChartView.ChartMode.PROFIT
                else FarmFinanceChartView.ChartMode.INCOME_EXPENSE
            )
            binding.layoutLegendIncomeExpense.visibility = if (isProfitMode) View.GONE else View.VISIBLE
            binding.layoutLegendProfit.visibility = if (isProfitMode) View.VISIBLE else View.GONE
        }

        binding.financeChart.onBucketSelected = { bucket -> renderSelectedBucket(bucket) }

        binding.pillSyncStatus.setOnClickListener {
            appViewModel.syncNow { ok ->
                val msg = if (ok) "Đã đồng bộ dữ liệu lên Firebase" else "Đang lưu cục bộ, sẽ tự đồng bộ khi có mạng"
                Snackbar.make(view, msg, Snackbar.LENGTH_SHORT).show()
            }
        }

        binding.fabQuickAdd.setOnClickListener {
            AddEditTransactionBottomSheet.newInstance(presetFlockId = selectedFlockId.value)
                .show(parentFragmentManager, "add_tx")
        }

        // C2: 4 Quick Action Buttons on Dashboard
        fun openQuickAction(type: TransactionType, chickenCatId: String, pigCatId: String) {
            val activeFlock = selectedFlockId.value?.let { id ->
                appViewModel.flocks.value.firstOrNull { it.id == id }
            }
            val catId = if (activeFlock?.animalType == AnimalType.PIG_MEAT) pigCatId else chickenCatId
            AddEditTransactionBottomSheet.newInstance(
                presetType = type,
                presetFlockId = activeFlock?.id,
                presetCategoryId = catId
            ).show(parentFragmentManager, "dash_quick_action")
        }

        binding.btnDashQuickFeed.setOnClickListener {
            openQuickAction(TransactionType.EXPENSE, DefaultCategories.ID_FEED_CHICKEN, DefaultCategories.ID_FEED_PIG)
        }
        binding.btnDashQuickMed.setOnClickListener {
            openQuickAction(TransactionType.EXPENSE, DefaultCategories.ID_MED_CHICKEN, DefaultCategories.ID_MED_PIG)
        }
        binding.btnDashQuickSale.setOnClickListener {
            openQuickAction(TransactionType.INCOME, DefaultCategories.ID_SELL_EGG, DefaultCategories.ID_SELL_PORK)
        }
        binding.btnDashQuickLoss.setOnClickListener {
            openQuickAction(TransactionType.LOSS, DefaultCategories.ID_LOSS_CHICKEN, DefaultCategories.ID_LOSS_PIG)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    appViewModel.authState.collect { auth ->
                        binding.tvFarmName.text = auth.farmName
                        binding.tvWelcomeSub.text = if (auth.ownerName.isNotBlank()) {
                            "Chủ hộ: ${auth.ownerName}"
                        } else {
                            "Tổng quan tài chính chăn nuôi"
                        }
                    }
                }

                launch {
                    appViewModel.syncStatus.collect { status -> renderSyncStatus(status) }
                }

                launch {
                    appViewModel.flocks.collect { flocks ->
                        rebuildFlockScopeChips(flocks)
                        recentAdapter.updateFlockNames(flocks.associate { it.id to it.name })
                    }
                }

                launch {
                    combine(
                        appViewModel.transactions,
                        selectedPeriod,
                        periodOffset,
                        selectedFlockId
                    ) { txs, period, offset, flockId ->
                        Triple(
                            offset,
                            DashboardAggregator.aggregate(
                                transactions = txs,
                                period = period,
                                periodOffset = offset,
                                flockId = flockId
                            ),
                            period
                        )
                    }.collect { (offset, summary, _) ->
                        val ctx = requireContext()
                        binding.tvPeriodLabel.text = summary.periodLabel

                        val canGoNext = offset < 0
                        binding.btnNextPeriod.isEnabled = canGoNext
                        binding.btnNextPeriod.alpha = if (canGoNext) 1f else 0.35f
                        binding.btnJumpCurrent.visibility = if (offset < 0) View.VISIBLE else View.GONE

                        binding.tvKpiIncome.text = Formatters.formatVnd(summary.totalIncome)
                        binding.tvKpiExpense.text = Formatters.formatVnd(summary.totalExpense)
                        binding.tvKpiProfit.text = Formatters.formatSignedVnd(summary.netProfit)
                        binding.tvKpiLoss.text = Formatters.formatVnd(summary.totalLoss)
                        binding.tvKpiDeadCount.text = "${Formatters.formatInt(summary.totalDeadCount)} con chết"

                        val profitPositive = summary.netProfit >= 0L
                        val profitColor = ContextCompat.getColor(
                            ctx,
                            if (profitPositive) R.color.profit_positive else R.color.profit_negative
                        )
                        val profitBg = ContextCompat.getColor(
                            ctx,
                            if (profitPositive) R.color.profit_positive_bg else R.color.profit_negative_bg
                        )
                        binding.cardKpiProfit.setCardBackgroundColor(profitBg)
                        binding.tvKpiProfitLabel.setTextColor(profitColor)
                        binding.tvKpiProfit.setTextColor(profitColor)

                        binding.financeChart.setData(summary.buckets)

                        val bd = summary.costBreakdown
                        if (bd.total == 0L) {
                            binding.tvCostBreakdownEmpty.visibility = View.VISIBLE
                            binding.layoutCostBars.visibility = View.GONE
                        } else {
                            binding.tvCostBreakdownEmpty.visibility = View.GONE
                            binding.layoutCostBars.visibility = View.VISIBLE
                            fun pct(part: Long): Int = ((part * 100.0) / bd.total).toInt().coerceIn(0, 100)

                            val feedPct = pct(bd.feedAmount)
                            val medPct = pct(bd.medicineAmount)
                            val seedPct = pct(bd.seedAmount)
                            val otherPct = pct(bd.otherAmount)

                            binding.tvCostFeedVal.text = "${Formatters.formatVnd(bd.feedAmount)} · $feedPct%"
                            binding.barCostFeed.progress = feedPct

                            binding.tvCostMedVal.text = "${Formatters.formatVnd(bd.medicineAmount)} · $medPct%"
                            binding.barCostMed.progress = medPct

                            binding.tvCostSeedVal.text = "${Formatters.formatVnd(bd.seedAmount)} · $seedPct%"
                            binding.barCostSeed.progress = seedPct

                            binding.tvCostOtherVal.text = "${Formatters.formatVnd(bd.otherAmount)} · $otherPct%"
                            binding.barCostOther.progress = otherPct
                        }

                        recentAdapter.submitList(summary.recentTransactions)
                        binding.tvNoRecent.visibility =
                            if (summary.recentTransactions.isEmpty()) View.VISIBLE else View.GONE
                    }
                }
            }
        }
    }

    private fun rebuildFlockScopeChips(flocks: List<Flock>) {
        val ctx = requireContext()
        isRebuildingFlockChips = true
        binding.chipGroupFlockScope.removeAllViews()

        val validSelected = selectedFlockId.value?.takeIf { id -> flocks.any { it.id == id } }
        if (validSelected != selectedFlockId.value) {
            selectedFlockId.value = validSelected
        }

        val allChip = Chip(ctx).apply {
            id = View.generateViewId()
            text = getString(R.string.all_flocks)
            isCheckable = true
            isChecked = validSelected == null
            tag = null
        }
        binding.chipGroupFlockScope.addView(allChip)

        flocks.forEach { flock ->
            val chip = Chip(ctx).apply {
                id = View.generateViewId()
                text = flock.name
                isCheckable = true
                isChecked = validSelected == flock.id
                tag = flock.id
            }
            binding.chipGroupFlockScope.addView(chip)
        }

        binding.chipGroupFlockScope.setOnCheckedStateChangeListener { group, checkedIds ->
            if (isRebuildingFlockChips) return@setOnCheckedStateChangeListener
            val checkedView = checkedIds.firstOrNull()?.let { group.findViewById<Chip>(it) }
            selectedFlockId.value = checkedView?.tag as? String
        }
        isRebuildingFlockChips = false
    }

    private fun showQuickPeriodJumpDialog() {
        val period = selectedPeriod.value
        val cal = Calendar.getInstance()
        val options = mutableListOf<Pair<String, Int>>()

        when (period) {
            DashboardPeriod.WEEK -> {
                for (i in 0 downTo -7) {
                    val label = DashboardAggregator.aggregate(emptyList(), DashboardPeriod.WEEK, i).periodLabel
                    val prefix = if (i == 0) "Tuần này · " else ""
                    options.add("$prefix$label" to i)
                }
            }
            DashboardPeriod.MONTH -> {
                for (i in 0 downTo -11) {
                    val c = (cal.clone() as Calendar).apply {
                        set(Calendar.DAY_OF_MONTH, 1)
                        add(Calendar.MONTH, i)
                    }
                    val label = "Tháng %02d/%d".format(c.get(Calendar.MONTH) + 1, c.get(Calendar.YEAR))
                    val prefix = if (i == 0) "Tháng này · " else ""
                    options.add("$prefix$label" to i)
                }
            }
            DashboardPeriod.YEAR -> {
                val thisYear = cal.get(Calendar.YEAR)
                for (i in 0 downTo -4) {
                    val y = thisYear + i
                    val prefix = if (i == 0) "Năm nay · " else ""
                    options.add("${prefix}Năm $y" to i)
                }
            }
        }

        val labels = options.map { it.first }.toTypedArray()
        val selectedIdx = options.indexOfFirst { it.second == periodOffset.value }.coerceAtLeast(0)

        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Chọn nhanh ${period.displayName.lowercase()}")
            .setSingleChoiceItems(labels, selectedIdx) { dialog, which ->
                periodOffset.value = options[which].second
                dialog.dismiss()
            }
            .setNegativeButton(R.string.close, null)
            .show()
    }

    private fun renderSelectedBucket(bucket: ChartBucket?) {
        if (bucket == null) {
            binding.tvBucketTitle.text = "Chạm vào cột biểu đồ để xem chi tiết"
            binding.layoutBucketMetrics.visibility = View.GONE
            return
        }
        val ctx = requireContext()
        binding.tvBucketTitle.text = bucket.fullLabel
        binding.layoutBucketMetrics.visibility = View.VISIBLE
        binding.tvBucketIncome.text = Formatters.formatVnd(bucket.income)
        binding.tvBucketExpense.text = Formatters.formatVnd(bucket.expense)
        binding.tvBucketProfit.text = Formatters.formatSignedVnd(bucket.profit)
        binding.tvBucketProfit.setTextColor(
            ContextCompat.getColor(
                ctx,
                if (bucket.profit >= 0L) R.color.profit_positive else R.color.profit_negative
            )
        )
        binding.tvBucketLoss.text = if (bucket.deadCount > 0) {
            "${Formatters.formatVnd(bucket.loss)} · ${Formatters.formatInt(bucket.deadCount)} con"
        } else {
            Formatters.formatVnd(bucket.loss)
        }
    }

    private fun renderSyncStatus(status: SyncStatus) {
        val ctx = requireContext()
        val (iconRes, colorRes, label) = when (status) {
            is SyncStatus.Synced -> Triple(R.drawable.ic_sync_ok, R.color.sync_ok, getString(R.string.sync_synced))
            is SyncStatus.Pending -> Triple(
                R.drawable.ic_sync_pending,
                R.color.sync_pending,
                getString(R.string.sync_pending, status.count)
            )
            is SyncStatus.Offline -> Triple(
                R.drawable.ic_sync_offline,
                R.color.sync_offline,
                if (status.pendingCount > 0) "Offline · ${status.pendingCount} chờ" else getString(R.string.sync_offline)
            )
            is SyncStatus.LocalOnly -> Triple(
                R.drawable.ic_sync_offline,
                R.color.sync_offline,
                "Cục bộ"
            )
        }
        val tint = ContextCompat.getColor(ctx, colorRes)
        binding.ivSyncIcon.setImageResource(iconRes)
        binding.ivSyncIcon.imageTintList = ColorStateList.valueOf(tint)
        binding.tvSyncLabel.text = label
        binding.tvSyncLabel.setTextColor(tint)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
