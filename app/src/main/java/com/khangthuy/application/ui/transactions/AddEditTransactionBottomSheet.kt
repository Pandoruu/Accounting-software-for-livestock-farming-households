package com.khangthuy.application.ui.transactions

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.khangthuy.application.MainActivity
import com.khangthuy.application.R
import com.khangthuy.application.data.model.AnimalScope
import com.khangthuy.application.data.model.Category
import com.khangthuy.application.data.model.CostGroup
import com.khangthuy.application.data.model.DefaultCategories
import com.khangthuy.application.data.model.FarmTransaction
import com.khangthuy.application.data.model.Flock
import com.khangthuy.application.data.model.LossSnapshot
import com.khangthuy.application.data.model.TransactionType
import com.khangthuy.application.databinding.BottomSheetAddEditTransactionBinding
import com.khangthuy.application.databinding.DialogAddEditCategoryBinding
import com.khangthuy.application.domain.LossCalculator
import com.khangthuy.application.ui.common.Formatters
import com.khangthuy.application.ui.common.attachCommaNumberFormatter
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToLong

class AddEditTransactionBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetAddEditTransactionBinding? = null
    private val binding get() = _binding!!

    private val appViewModel get() = (requireActivity() as MainActivity).appViewModel

    private var editingTx: FarmTransaction? = null
    private var selectedType: TransactionType = TransactionType.EXPENSE
    private var selectedCategory: Category? = null
    private var selectedFlock: Flock? = null
    private var selectedDate: Long = System.currentTimeMillis()
    private var latestLossSnapshot: LossSnapshot? = null
    private var latestLossUnitPrice: Long = 0L

    private var visibleCategories: List<Category> = emptyList()
    private var allFlocks: List<Flock> = emptyList()
    private var isProgrammaticUpdate = false
    private var userManuallyEditedSoldHeads = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetAddEditTransactionBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val txId = arguments?.getString(ARG_TX_ID)
        editingTx = txId?.let { id -> appViewModel.transactions.value.firstOrNull { it.id == id } }

        val presetTypeStr = arguments?.getString(ARG_PRESET_TYPE)
        val presetFlockId = arguments?.getString(ARG_PRESET_FLOCK_ID)
        val presetCategoryId = arguments?.getString(ARG_PRESET_CATEGORY_ID)
        val presetExportFull = arguments?.getBoolean(ARG_PRESET_EXPORT_FULL, false) ?: false

        allFlocks = appViewModel.flocks.value

        val existing = editingTx
        if (existing != null) {
            binding.tvTitle.setText(R.string.tx_edit_title)
            binding.btnDeleteTx.visibility = View.VISIBLE
            selectedType = existing.type
            selectedDate = existing.date
            selectedFlock = existing.flockId?.let { fid -> allFlocks.firstOrNull { it.id == fid } }
            latestLossSnapshot = existing.lossSnapshot
            latestLossUnitPrice = existing.unitPrice
        } else {
            binding.tvTitle.setText(R.string.tx_add_title)
            binding.btnDeleteTx.visibility = View.GONE
            selectedType = presetTypeStr?.let { TransactionType.fromFirestore(it) } ?: TransactionType.EXPENSE
            selectedDate = System.currentTimeMillis()
            selectedFlock = presetFlockId?.let { fid -> allFlocks.firstOrNull { it.id == fid } }
        }

        // Attach live comma formatting to all integer/currency inputs
        binding.etQuantity.attachCommaNumberFormatter { qty ->
            if (!isProgrammaticUpdate) {
                recalculateStandardTotal()
                syncSoldHeadCountFromQuantityIfUnitIsHead(qty.toInt())
            }
        }
        binding.etUnitPrice.attachCommaNumberFormatter {
            if (!isProgrammaticUpdate) recalculateStandardTotal()
        }
        binding.etTotalAmount.attachCommaNumberFormatter()
        binding.etDeadCount.attachCommaNumberFormatter {
            if (!isProgrammaticUpdate && selectedType == TransactionType.LOSS) {
                recalculateLossPreview(overwriteAmount = true)
            }
        }
        binding.etSoldHeadCount.attachCommaNumberFormatter { sold ->
            if (!isProgrammaticUpdate) {
                userManuallyEditedSoldHeads = true
                val flock = selectedFlock
                if (flock != null) {
                    val available = getAvailableHeadCount(flock)
                    isProgrammaticUpdate = true
                    binding.switchExportFullFlock.isChecked = available > 0 && sold.toInt() >= available
                    isProgrammaticUpdate = false
                }
            }
        }

        when (selectedType) {
            TransactionType.EXPENSE -> binding.chipTypeExpense.isChecked = true
            TransactionType.INCOME -> binding.chipTypeIncome.isChecked = true
            TransactionType.LOSS -> binding.chipTypeLoss.isChecked = true
        }

        setupFlockDropdown()
        refreshCategoryDropdown(preferredCategoryId = existing?.categoryId ?: presetCategoryId)
        updateSectionVisibility()
        updateDateLabel()

        // Populate initial/edit values
        if (existing != null) {
            isProgrammaticUpdate = true
            if (existing.type == TransactionType.LOSS) {
                val dead = if (existing.headCountDelta < 0) abs(existing.headCountDelta) else existing.quantity.toInt()
                binding.etDeadCount.setText(Formatters.formatInt(dead.coerceAtLeast(1)))
            } else {
                binding.etQuantity.setText(Formatters.formatQuantity(existing.quantity))
                binding.etUnit.setText(existing.unit)
                binding.etUnitPrice.setText(
                    if (existing.unitPrice > 0L) Formatters.formatNumber(existing.unitPrice) else ""
                )
                if (existing.type == TransactionType.INCOME && existing.headCountDelta < 0) {
                    val sold = abs(existing.headCountDelta)
                    binding.etSoldHeadCount.setText(Formatters.formatInt(sold))
                    val avail = selectedFlock?.let { getAvailableHeadCount(it) } ?: 0
                    binding.switchExportFullFlock.isChecked = avail > 0 && sold >= avail
                    userManuallyEditedSoldHeads = true
                }
            }
            binding.etTotalAmount.setText(Formatters.formatNumber(existing.amount))
            binding.etNote.setText(existing.note)
            isProgrammaticUpdate = false
            if (existing.type == TransactionType.LOSS) {
                recalculateLossPreview(overwriteAmount = false)
            }
        } else {
            if (selectedType == TransactionType.LOSS) {
                recalculateLossPreview(overwriteAmount = true)
            } else if (presetExportFull && selectedFlock != null) {
                val available = getAvailableHeadCount(selectedFlock!!)
                isProgrammaticUpdate = true
                binding.switchExportFullFlock.isChecked = true
                binding.etSoldHeadCount.setText(Formatters.formatInt(available))
                if (isUnitHead()) {
                    binding.etQuantity.setText(Formatters.formatInt(available))
                }
                isProgrammaticUpdate = false
            }
        }

        // Listeners
        binding.chipGroupTxType.setOnCheckedStateChangeListener { _, checkedIds ->
            val newType = when (checkedIds.firstOrNull()) {
                R.id.chipTypeIncome -> TransactionType.INCOME
                R.id.chipTypeLoss -> TransactionType.LOSS
                else -> TransactionType.EXPENSE
            }
            if (newType != selectedType) {
                selectedType = newType
                userManuallyEditedSoldHeads = false
                refreshCategoryDropdown(preferredCategoryId = null)
                updateSectionVisibility()
                if (selectedType == TransactionType.LOSS) {
                    recalculateLossPreview(overwriteAmount = true)
                }
            }
        }

        binding.actvCategory.setOnItemClickListener { _, _, position, _ ->
            selectedCategory = visibleCategories.getOrNull(position)
            selectedCategory?.let { cat ->
                if (selectedType != TransactionType.LOSS) {
                    binding.etUnit.setText(cat.defaultUnit)
                }
            }
            userManuallyEditedSoldHeads = false
            updateSectionVisibility()
            syncSoldHeadCountFromQuantityIfUnitIsHead(Formatters.parseIntInput(binding.etQuantity.text?.toString()))
        }

        binding.actvFlock.setOnItemClickListener { _, _, position, _ ->
            selectedFlock = if (position == 0) null else allFlocks.getOrNull(position - 1)
            updateSectionVisibility()
            if (selectedType == TransactionType.LOSS) {
                recalculateLossPreview(overwriteAmount = true)
            } else if (binding.switchExportFullFlock.isChecked && selectedFlock != null) {
                val available = getAvailableHeadCount(selectedFlock!!)
                isProgrammaticUpdate = true
                binding.etSoldHeadCount.setText(Formatters.formatInt(available))
                isProgrammaticUpdate = false
            }
        }

        binding.switchExportFullFlock.setOnCheckedChangeListener { _, isChecked ->
            if (isProgrammaticUpdate) return@setOnCheckedChangeListener
            val flock = selectedFlock ?: return@setOnCheckedChangeListener
            if (isChecked) {
                val available = getAvailableHeadCount(flock)
                isProgrammaticUpdate = true
                binding.etSoldHeadCount.setText(Formatters.formatInt(available))
                if (isUnitHead()) {
                    binding.etQuantity.setText(Formatters.formatInt(available))
                    recalculateStandardTotal()
                }
                isProgrammaticUpdate = false
            }
        }

        binding.btnQuickAddCategory.setOnClickListener { showQuickAddCategoryDialog() }

        binding.btnPickDate.setOnClickListener {
            val picker = MaterialDatePicker.Builder.datePicker()
                .setTheme(R.style.ThemeOverlay_KhangThuy_DatePicker)
                .setTitleText("Chọn ngày giao dịch")
                .setSelection(Formatters.localMillisToUtcPickerMillis(selectedDate))
                .build()
            picker.addOnPositiveButtonClickListener { utcMillis ->
                selectedDate = Formatters.utcPickerMillisToLocalDayStart(utcMillis)
                updateDateLabel()
            }
            picker.show(parentFragmentManager, "tx_date_picker")
        }

        binding.btnDeleteTx.setOnClickListener {
            editingTx?.let { confirmDelete(it) }
        }

        binding.btnCancel.setOnClickListener { dismiss() }
        binding.btnSave.setOnClickListener { saveTransaction() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                appViewModel.categories.collect {
                    refreshCategoryDropdown(preferredCategoryId = selectedCategory?.id)
                }
            }
        }
    }

    private fun isUnitHead(): Boolean {
        val unit = binding.etUnit.text?.toString().orEmpty().trim().lowercase()
        return unit == "con" || selectedCategory?.id == DefaultCategories.ID_SELL_CHICKEN
    }

    private fun syncSoldHeadCountFromQuantityIfUnitIsHead(qty: Int) {
        if (selectedType != TransactionType.INCOME || selectedFlock == null) return
        if (selectedCategory?.id == DefaultCategories.ID_SELL_EGG) return
        if (!isUnitHead() || userManuallyEditedSoldHeads) return
        val available = getAvailableHeadCount(selectedFlock!!)
        val clamped = qty.coerceIn(0, available)
        isProgrammaticUpdate = true
        binding.etSoldHeadCount.setText(Formatters.formatInt(clamped))
        binding.switchExportFullFlock.isChecked = available > 0 && clamped >= available
        isProgrammaticUpdate = false
    }

    private fun setupFlockDropdown() {
        val labels = mutableListOf("Chung toàn trang trại")
        allFlocks.forEach { flock ->
            labels.add("${flock.name} · ${Formatters.formatInt(flock.currentQuantity)} con")
        }
        val adapter = ArrayAdapter(requireContext(), android.R.layout.simple_dropdown_item_1line, labels)
        binding.actvFlock.setAdapter(adapter)

        val selectedIdx = selectedFlock?.let { sf -> allFlocks.indexOfFirst { it.id == sf.id } } ?: -1
        if (selectedIdx >= 0) {
            binding.actvFlock.setText(labels[selectedIdx + 1], false)
        } else {
            binding.actvFlock.setText(labels[0], false)
        }
    }

    private fun refreshCategoryDropdown(preferredCategoryId: String?) {
        val activeCategories = appViewModel.categories.value.filter {
            it.type == selectedType && (it.isActive || it.id == preferredCategoryId)
        }
        visibleCategories = activeCategories
        val labels = activeCategories.map { it.name }
        val adapter = ArrayAdapter(requireContext(), android.R.layout.simple_dropdown_item_1line, labels)
        binding.actvCategory.setAdapter(adapter)

        val chosen = activeCategories.firstOrNull { it.id == preferredCategoryId }
            ?: activeCategories.firstOrNull()
        selectedCategory = chosen
        binding.actvCategory.setText(chosen?.name.orEmpty(), false)
        if (editingTx == null && chosen != null && selectedType != TransactionType.LOSS) {
            binding.etUnit.setText(chosen.defaultUnit)
        }
    }

    private fun updateSectionVisibility() {
        val isLoss = selectedType == TransactionType.LOSS
        binding.layoutStandardInputs.visibility = if (isLoss) View.GONE else View.VISIBLE
        binding.layoutLossInputs.visibility = if (isLoss) View.VISIBLE else View.GONE
        binding.btnQuickAddCategory.visibility = if (isLoss) View.GONE else View.VISIBLE

        val flock = selectedFlock
        val showFlockExport = selectedType == TransactionType.INCOME &&
            flock != null &&
            selectedCategory?.id != DefaultCategories.ID_SELL_EGG
        binding.cardFlockExport.visibility = if (showFlockExport) View.VISIBLE else View.GONE
        if (showFlockExport && flock != null) {
            val available = getAvailableHeadCount(flock)
            binding.tvExportFlockStatus.text =
                "Xuất chuồng · Tồn đàn hiện tại: ${Formatters.formatInt(available)} con"
        }
    }

    private fun updateDateLabel() {
        binding.btnPickDate.text = "Ngày ghi: ${Formatters.formatDate(selectedDate)}"
    }

    private fun recalculateStandardTotal() {
        if (selectedType == TransactionType.LOSS) return
        val qty = Formatters.parseLongInput(binding.etQuantity.text?.toString())
        val unitPrice = Formatters.parseLongInput(binding.etUnitPrice.text?.toString())
        if (qty > 0L && unitPrice > 0L) {
            val total = qty * unitPrice
            isProgrammaticUpdate = true
            binding.etTotalAmount.setText(Formatters.formatNumber(total))
            isProgrammaticUpdate = false
        }
    }

    private fun getAvailableHeadCount(flock: Flock): Int {
        val existing = editingTx
        val restored = if (existing != null && existing.flockId == flock.id && existing.headCountDelta < 0) {
            abs(existing.headCountDelta)
        } else {
            0
        }
        return (flock.currentQuantity + restored).coerceAtLeast(0)
    }

    private fun recalculateLossPreview(overwriteAmount: Boolean) {
        val flock = selectedFlock
        if (flock == null) {
            binding.tvLossFormulaPreview.text =
                "Vui lòng chọn đàn vật nuôi để tự tính thiệt hại theo công thức."
            latestLossSnapshot = null
            latestLossUnitPrice = 0L
            return
        }

        val availableHeads = getAvailableHeadCount(flock)
        val effectiveFlock = flock.copy(currentQuantity = availableHeads)
        val deadCount = Formatters.parseIntInput(binding.etDeadCount.text?.toString())
        val result = LossCalculator.calculate(
            flock = effectiveFlock,
            transactions = appViewModel.transactions.value,
            deadCount = deadCount
        )

        latestLossSnapshot = result.toSnapshot()
        latestLossUnitPrice = result.unitLoss

        val remainingAfter = (availableHeads - deadCount).coerceAtLeast(0)
        binding.tvLossFormulaPreview.text = buildString {
            appendLine("Đàn: ${flock.name}")
            appendLine("• Giá giống / con: ${Formatters.formatVnd(result.seedPricePerHead)}")
            appendLine("• Tổng tiền cám: ${Formatters.formatVnd(result.totalFeedBefore)}")
            appendLine("• Tổng tiền thuốc: ${Formatters.formatVnd(result.totalMedicineBefore)}")
            appendLine("• Số con hiện tại: ${Formatters.formatInt(result.headCountBefore)} con")
            appendLine("→ Thiệt hại 1 con: ${Formatters.formatVnd(result.unitLoss)}")
            appendLine("→ Tổng thiệt hại · ${Formatters.formatInt(deadCount)} con: ${Formatters.formatVnd(result.totalLoss)}")
            append("→ Còn lại sau khi lưu: ${Formatters.formatInt(remainingAfter)} con")
        }

        if (overwriteAmount) {
            isProgrammaticUpdate = true
            binding.etTotalAmount.setText(Formatters.formatNumber(result.totalLoss))
            isProgrammaticUpdate = false
        }
    }

    private fun saveTransaction() {
        val category = selectedCategory
        if (category == null) {
            showError("Vui lòng chọn danh mục.")
            return
        }

        val flock = selectedFlock
        val amount = Formatters.parseLongInput(binding.etTotalAmount.text?.toString())
        val note = binding.etNote.text?.toString().orEmpty().trim()
        var markFlockCompleted = false

        val txToSave = if (selectedType == TransactionType.LOSS) {
            if (flock == null) {
                showError("Báo thiệt hại bắt buộc phải chọn đàn.")
                return
            }
            val deadCount = Formatters.parseIntInput(binding.etDeadCount.text?.toString())
            if (deadCount <= 0) {
                showError("Số con chết phải lớn hơn 0.")
                return
            }
            val available = getAvailableHeadCount(flock)
            if (deadCount > available) {
                showError("Số con chết vượt quá tồn đàn hiện tại: ${Formatters.formatInt(available)} con.")
                return
            }
            if (latestLossSnapshot == null) {
                recalculateLossPreview(overwriteAmount = false)
            }
            FarmTransaction(
                id = editingTx?.id.orEmpty(),
                type = TransactionType.LOSS,
                categoryId = category.id,
                categoryName = category.name,
                costGroup = CostGroup.MORTALITY,
                flockId = flock.id,
                flockName = flock.name,
                quantity = deadCount.toDouble(),
                unit = "Con",
                unitPrice = latestLossUnitPrice,
                amount = amount.coerceAtLeast(0L),
                headCountDelta = -deadCount,
                lossSnapshot = latestLossSnapshot,
                date = selectedDate,
                note = note,
                createdAt = editingTx?.createdAt ?: System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis()
            )
        } else {
            if (amount <= 0L) {
                showError("Vui lòng nhập tổng thành tiền lớn hơn 0.")
                return
            }
            if ((category.costGroup == CostGroup.FEED || category.costGroup == CostGroup.MEDICINE) &&
                flock == null && allFlocks.isNotEmpty()
            ) {
                showError("Khoản nhập cám/thuốc cần gắn với một đàn để công thức thiệt hại chính xác.")
                return
            }
            val qty = Formatters.parseLongInput(binding.etQuantity.text?.toString()).coerceAtLeast(0L)
            val unit = binding.etUnit.text?.toString().orEmpty().trim().ifBlank { category.defaultUnit }
            val unitPriceInput = Formatters.parseLongInput(binding.etUnitPrice.text?.toString())
            val effectiveUnitPrice = if (unitPriceInput > 0L) {
                unitPriceInput
            } else if (qty > 0L) {
                (amount.toDouble() / qty.toDouble()).roundToLong()
            } else {
                amount
            }

            var headCountDelta = 0
            if (selectedType == TransactionType.INCOME &&
                flock != null &&
                binding.cardFlockExport.visibility == View.VISIBLE
            ) {
                val available = getAvailableHeadCount(flock)
                val fullExport = binding.switchExportFullFlock.isChecked
                val rawSold = Formatters.parseIntInput(binding.etSoldHeadCount.text?.toString())
                val soldHeads = when {
                    fullExport -> available
                    rawSold > 0 -> rawSold
                    isUnitHead() && qty > 0L -> qty.toInt()
                    else -> 0
                }
                if (soldHeads > available) {
                    showError("Số con xuất chuồng vượt quá tồn đàn hiện tại: ${Formatters.formatInt(available)} con.")
                    return
                }
                headCountDelta = -soldHeads
                markFlockCompleted = fullExport || (available > 0 && soldHeads == available)
            }

            FarmTransaction(
                id = editingTx?.id.orEmpty(),
                type = selectedType,
                categoryId = category.id,
                categoryName = category.name,
                costGroup = category.costGroup,
                flockId = flock?.id,
                flockName = flock?.name,
                quantity = qty.toDouble(),
                unit = unit,
                unitPrice = effectiveUnitPrice,
                amount = amount,
                headCountDelta = headCountDelta,
                lossSnapshot = null,
                date = selectedDate,
                note = note,
                createdAt = editingTx?.createdAt ?: System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis()
            )
        }

        val existing = editingTx
        if (existing != null) {
            appViewModel.updateTransaction(existing, txToSave, markFlockCompleted)
        } else {
            appViewModel.addTransaction(txToSave, markFlockCompleted)
        }
        dismiss()
    }

    private fun confirmDelete(tx: FarmTransaction) {
        val restoreMsg = if (tx.headCountDelta < 0 && !tx.flockName.isNullOrBlank()) {
            "\n\nHệ thống sẽ tự động cộng lại ${Formatters.formatInt(abs(tx.headCountDelta))} con về đàn \"${tx.flockName}\"."
        } else {
            ""
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Xóa khoản \"${tx.categoryName}\"?")
            .setMessage("Số tiền: ${Formatters.formatVnd(tx.amount)}$restoreMsg")
            .setPositiveButton(R.string.delete) { _, _ ->
                appViewModel.deleteTransaction(tx)
                dismiss()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showQuickAddCategoryDialog() {
        val dialogBinding = DialogAddEditCategoryBinding.inflate(layoutInflater)
        if (selectedType == TransactionType.INCOME) {
            dialogBinding.chipIncome.isChecked = true
            dialogBinding.layoutCostGroup.visibility = View.GONE
        } else {
            dialogBinding.chipExpense.isChecked = true
            dialogBinding.layoutCostGroup.visibility = View.VISIBLE
        }
        dialogBinding.chipGroupType.setOnCheckedStateChangeListener { _, checkedIds ->
            val isExpense = checkedIds.firstOrNull() != R.id.chipIncome
            dialogBinding.layoutCostGroup.visibility = if (isExpense) View.VISIBLE else View.GONE
        }

        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Thêm danh mục phát sinh")
            .setView(dialogBinding.root)
            .setPositiveButton(R.string.save) { _, _ ->
                val name = dialogBinding.etCategoryName.text?.toString().orEmpty().trim()
                if (name.isBlank()) return@setPositiveButton
                val type = if (dialogBinding.chipIncome.isChecked) {
                    TransactionType.INCOME
                } else {
                    TransactionType.EXPENSE
                }
                val costGroup = if (type == TransactionType.INCOME) {
                    CostGroup.OTHER
                } else {
                    when (dialogBinding.chipGroupCost.checkedChipId) {
                        R.id.chipCostFeed -> CostGroup.FEED
                        R.id.chipCostMed -> CostGroup.MEDICINE
                        else -> CostGroup.OTHER
                    }
                }
                val unit = dialogBinding.etDefaultUnit.text?.toString().orEmpty().trim().ifBlank { "Lần" }
                appViewModel.addCustomCategory(name, type, costGroup, AnimalScope.ALL, unit)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showError(msg: String) {
        binding.tvError.text = msg
        binding.tvError.visibility = View.VISIBLE
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ARG_TX_ID = "tx_id"
        private const val ARG_PRESET_TYPE = "preset_type"
        private const val ARG_PRESET_FLOCK_ID = "preset_flock_id"
        private const val ARG_PRESET_CATEGORY_ID = "preset_category_id"
        private const val ARG_PRESET_EXPORT_FULL = "preset_export_full"

        fun newInstance(
            transactionId: String? = null,
            presetType: TransactionType? = null,
            presetFlockId: String? = null,
            presetCategoryId: String? = null,
            presetExportFullFlock: Boolean = false
        ): AddEditTransactionBottomSheet {
            return AddEditTransactionBottomSheet().apply {
                arguments = Bundle().apply {
                    putString(ARG_TX_ID, transactionId)
                    putString(ARG_PRESET_TYPE, presetType?.firestoreValue)
                    putString(ARG_PRESET_FLOCK_ID, presetFlockId)
                    putString(ARG_PRESET_CATEGORY_ID, presetCategoryId)
                    putBoolean(ARG_PRESET_EXPORT_FULL, presetExportFullFlock)
                }
            }
        }
    }
}
