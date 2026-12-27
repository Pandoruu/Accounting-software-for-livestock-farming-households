package com.khangthuy.application.ui.farm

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
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.khangthuy.application.MainActivity
import com.khangthuy.application.R
import com.khangthuy.application.data.model.AnimalType
import com.khangthuy.application.data.model.DefaultCategories
import com.khangthuy.application.data.model.FarmTransaction
import com.khangthuy.application.data.model.Flock
import com.khangthuy.application.data.model.FlockStatus
import com.khangthuy.application.data.model.TransactionType
import com.khangthuy.application.databinding.FragmentFlockDetailBinding
import com.khangthuy.application.domain.LossCalculator
import com.khangthuy.application.ui.common.Formatters
import com.khangthuy.application.ui.transactions.AddEditTransactionBottomSheet
import com.khangthuy.application.ui.transactions.TransactionRowAdapter
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class FlockDetailFragment : Fragment() {

    private var _binding: FragmentFlockDetailBinding? = null
    private val binding get() = _binding!!

    private val appViewModel get() = (requireActivity() as MainActivity).appViewModel
    private lateinit var txAdapter: TransactionRowAdapter
    private var currentFlock: Flock? = null
    private var currentFlockTxCount: Int = 0

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentFlockDetailBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val flockId = arguments?.getString("flockId").orEmpty()
        if (flockId.isBlank()) {
            findNavController().popBackStack()
            return
        }

        binding.toolbar.setNavigationOnClickListener { findNavController().popBackStack() }

        txAdapter = TransactionRowAdapter { tx ->
            AddEditTransactionBottomSheet.newInstance(transactionId = tx.id)
                .show(parentFragmentManager, "edit_tx")
        }
        binding.rvFlockTransactions.layoutManager = LinearLayoutManager(requireContext())
        binding.rvFlockTransactions.adapter = txAdapter

        binding.btnEditFlock.setOnClickListener {
            currentFlock?.let {
                AddEditFlockBottomSheet.newInstance(it.id).show(parentFragmentManager, "edit_flock")
            }
        }

        binding.btnDeleteFlock.setOnClickListener {
            currentFlock?.let { confirmDeleteFlock(it) }
        }

        binding.btnExportFlock.setOnClickListener {
            currentFlock?.let { showExportFlockDialog(it) }
        }

        binding.btnQuickFeed.setOnClickListener {
            val flock = currentFlock ?: return@setOnClickListener
            val catId = if (flock.animalType == AnimalType.PIG_MEAT) {
                DefaultCategories.ID_FEED_PIG
            } else {
                DefaultCategories.ID_FEED_CHICKEN
            }
            AddEditTransactionBottomSheet.newInstance(
                presetType = TransactionType.EXPENSE,
                presetFlockId = flock.id,
                presetCategoryId = catId
            ).show(parentFragmentManager, "quick_feed")
        }

        binding.btnQuickMedicine.setOnClickListener {
            val flock = currentFlock ?: return@setOnClickListener
            val catId = if (flock.animalType == AnimalType.PIG_MEAT) {
                DefaultCategories.ID_MED_PIG
            } else {
                DefaultCategories.ID_MED_CHICKEN
            }
            AddEditTransactionBottomSheet.newInstance(
                presetType = TransactionType.EXPENSE,
                presetFlockId = flock.id,
                presetCategoryId = catId
            ).show(parentFragmentManager, "quick_med")
        }

        binding.btnQuickSale.setOnClickListener {
            val flock = currentFlock ?: return@setOnClickListener
            val catId = if (flock.animalType == AnimalType.PIG_MEAT) {
                DefaultCategories.ID_SELL_PORK
            } else {
                DefaultCategories.ID_SELL_EGG
            }
            AddEditTransactionBottomSheet.newInstance(
                presetType = TransactionType.INCOME,
                presetFlockId = flock.id,
                presetCategoryId = catId
            ).show(parentFragmentManager, "quick_sale")
        }

        binding.btnQuickLoss.setOnClickListener {
            val flock = currentFlock ?: return@setOnClickListener
            val catId = if (flock.animalType == AnimalType.PIG_MEAT) {
                DefaultCategories.ID_LOSS_PIG
            } else {
                DefaultCategories.ID_LOSS_CHICKEN
            }
            AddEditTransactionBottomSheet.newInstance(
                presetType = TransactionType.LOSS,
                presetFlockId = flock.id,
                presetCategoryId = catId
            ).show(parentFragmentManager, "quick_loss")
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(appViewModel.flocks, appViewModel.transactions) { flocks, txs ->
                    val flock = flocks.firstOrNull { it.id == flockId }
                    Triple(flocks.associate { it.id to it.name }, flock, txs.filter { it.flockId == flockId })
                }.collect { (flockNames, flock, flockTxs) ->
                    if (flock == null) return@collect
                    txAdapter.updateFlockNames(flockNames)
                    currentFlock = flock
                    currentFlockTxCount = flockTxs.size
                    bindFlock(flock, flockTxs)
                }
            }
        }
    }

    private fun bindFlock(flock: Flock, flockTxs: List<FarmTransaction>) {
        val ctx = requireContext()
        val summary = LossCalculator.summarizeFlock(flock, flockTxs)

        binding.toolbar.title = flock.name
        binding.tvFlockName.text = flock.name
        binding.tvFlockInfo.text = buildString {
            append("Ngày nhập: ${Formatters.formatDate(flock.startDate)} · ${Formatters.formatNumber(summary.ageDays)} ngày tuổi")
            append(" · Giá giống: ${Formatters.formatVnd(flock.seedPricePerHead)}/con")
            if (flock.note.isNotBlank()) {
                append("\nGhi chú: ${flock.note}")
            }
        }

        binding.tvAnimalType.text = flock.animalType.displayName
        val (badgeTextColor, badgeBgColor) = when (flock.animalType) {
            AnimalType.CHICKEN_LAYER -> R.color.chicken_accent to R.color.chicken_bg
            AnimalType.PIG_MEAT -> R.color.pig_accent to R.color.pig_bg
            AnimalType.OTHER -> R.color.other_animal_accent to R.color.other_animal_bg
        }
        binding.tvAnimalType.setTextColor(ContextCompat.getColor(ctx, badgeTextColor))
        binding.tvAnimalType.backgroundTintList =
            ColorStateList.valueOf(ContextCompat.getColor(ctx, badgeBgColor))

        binding.tvStatus.text = flock.status.displayName
        binding.tvStatus.setTextColor(
            ContextCompat.getColor(
                ctx,
                if (flock.status == FlockStatus.ACTIVE) R.color.income_main else R.color.text_muted
            )
        )

        binding.tvHeadCountBig.text =
            "Hiện tại: ${Formatters.formatInt(flock.currentQuantity)} / ${Formatters.formatInt(flock.initialQuantity)} con · ${flock.survivalRatePercent}%"
        binding.progressSurvival.progress = flock.survivalRatePercent

        binding.btnExportFlock.visibility =
            if (flock.status == FlockStatus.ACTIVE) View.VISIBLE else View.GONE

        binding.tvFinancialBreakdown.text = buildString {
            appendLine("• Tổng thu: ${Formatters.formatVnd(summary.totalIncome)}")
            appendLine("• Tổng chi: ${Formatters.formatVnd(summary.totalExpense)}")
            appendLine("    - Nhập giống: ${Formatters.formatVnd(summary.seedExpenseRecorded)}")
            appendLine("    - Tiền cám: ${Formatters.formatVnd(summary.totalFeedCost)}")
            appendLine("    - Tiền thuốc: ${Formatters.formatVnd(summary.totalMedicineCost)}")
            if (summary.totalOtherExpense > 0L) {
                appendLine("    - Chi khác: ${Formatters.formatVnd(summary.totalOtherExpense)}")
            }
            appendLine("• Lợi nhuận: ${Formatters.formatSignedVnd(summary.netProfit)}")
            append("• Tổng thiệt hại: ${Formatters.formatVnd(summary.totalLossAmount)} · ${Formatters.formatInt(summary.totalDeadCount)} con chết")
        }

        binding.tvFlockKpiMetrics.text = buildString {
            appendLine("Chỉ số hiệu quả chăn nuôi:")
            appendLine("• Tỷ lệ hao hụt: ${summary.mortalityRatePercent}% · Đã xuất bán: ${Formatters.formatInt(summary.totalSoldCount)} con")
            appendLine("• Chi cám & thuốc TB: ${Formatters.formatVnd(summary.avgDailyCareCostPerHead)} / con / ngày")
            if (summary.breakEvenRemaining <= 0L) {
                append("• Hòa vốn: Đã hoàn vốn · Lãi ròng ${Formatters.formatVnd(summary.netProfit)}")
            } else {
                append("• Cần thu thêm để hòa vốn: ${Formatters.formatVnd(summary.breakEvenRemaining)}")
                if (summary.breakEvenPerRemainingHead > 0L) {
                    append(" · TB ${Formatters.formatVnd(summary.breakEvenPerRemainingHead)}/con")
                }
            }
        }

        binding.tvUnitLossFormula.text = buildString {
            appendLine("Định mức thiệt hại / 1 con: ${Formatters.formatVnd(summary.currentUnitLoss)}")
            append(
                "Giống ${Formatters.formatVnd(flock.seedPricePerHead)} + " +
                    "Cám ${Formatters.formatVnd(summary.totalFeedCost)} & " +
                    "Thuốc ${Formatters.formatVnd(summary.totalMedicineCost)} ÷ " +
                    "${Formatters.formatInt(flock.currentQuantity)} con"
            )
        }

        txAdapter.submitList(flockTxs)
        binding.tvNoTransactions.visibility = if (flockTxs.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun showExportFlockDialog(flock: Flock) {
        val options = arrayOf(
            "Ghi khoản bán & xuất chuồng",
            "Đánh dấu đã xuất chuồng hoàn toàn"
        )
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Xuất chuồng \"${flock.name}\"")
            .setItems(options) { _, which ->
                if (which == 0) {
                    val saleCatId = when (flock.animalType) {
                        AnimalType.PIG_MEAT -> DefaultCategories.ID_SELL_PORK
                        AnimalType.CHICKEN_LAYER -> DefaultCategories.ID_SELL_CHICKEN
                        AnimalType.OTHER -> DefaultCategories.ID_OTHER_INCOME
                    }
                    AddEditTransactionBottomSheet.newInstance(
                        presetType = TransactionType.INCOME,
                        presetFlockId = flock.id,
                        presetCategoryId = saleCatId,
                        presetExportFullFlock = true
                    ).show(parentFragmentManager, "export_sale")
                } else {
                    MaterialAlertDialogBuilder(requireContext())
                        .setTitle("Xác nhận xuất chuồng")
                        .setMessage("Đàn \"${flock.name}\" sẽ được cập nhật về 0 con và chuyển sang trạng thái Đã xuất chuồng.")
                        .setPositiveButton(R.string.confirm) { _, _ ->
                            appViewModel.markFlockExported(flock)
                        }
                        .setNegativeButton(R.string.cancel, null)
                        .show()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun confirmDeleteFlock(flock: Flock) {
        val builder = MaterialAlertDialogBuilder(requireContext())
            .setTitle("Xóa đàn \"${flock.name}\"?")
            .setNegativeButton(R.string.cancel, null)

        if (currentFlockTxCount > 0) {
            builder.setMessage(
                "Đàn này đang có ${Formatters.formatInt(currentFlockTxCount)} giao dịch trong sổ thu chi. " +
                    "Bạn nên chuyển sang Đã xuất chuồng để giữ đủ báo cáo đối chiếu."
            )
            if (flock.status == FlockStatus.ACTIVE) {
                builder.setPositiveButton("Đánh dấu xuất chuồng") { _, _ ->
                    appViewModel.markFlockExported(flock)
                }
                builder.setNeutralButton("Vẫn xóa đàn") { _, _ ->
                    appViewModel.deleteFlock(flock.id)
                    findNavController().popBackStack()
                }
            } else {
                builder.setPositiveButton("Vẫn xóa đàn") { _, _ ->
                    appViewModel.deleteFlock(flock.id)
                    findNavController().popBackStack()
                }
            }
        } else {
            builder.setMessage("Thao tác này sẽ xóa đàn khỏi danh sách trang trại.")
            builder.setPositiveButton(R.string.delete) { _, _ ->
                appViewModel.deleteFlock(flock.id)
                findNavController().popBackStack()
            }
        }
        builder.show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
