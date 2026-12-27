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
import com.google.android.material.datepicker.CalendarConstraints
import com.google.android.material.datepicker.DateValidatorPointBackward
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.khangthuy.application.MainActivity
import com.khangthuy.application.R
import com.khangthuy.application.data.model.AnimalScope
import com.khangthuy.application.data.model.AnimalType
import com.khangthuy.application.data.model.Category
import com.khangthuy.application.data.model.CostGroup
import com.khangthuy.application.data.model.DefaultCategories
import com.khangthuy.application.data.model.FarmTransaction
import com.khangthuy.application.data.model.Flock
import com.khangthuy.application.data.model.FlockStatus
import com.khangthuy.application.data.model.LossSnapshot
import com.khangthuy.application.data.model.TransactionType
import com.khangthuy.application.databinding.BottomSheetAddEditTransactionBinding
import com.khangthuy.application.databinding.DialogAddEditCategoryBinding
import com.khangthuy.application.domain.CostAllocator
import com.khangthuy.application.domain.LossCalculator
import com.khangthuy.application.domain.ValidationLimits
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
    private var eligibleFlocks: List<Flock> = emptyList()
    private var isProgrammaticUpdate = false
    private var userManuallyEditedSoldHeads = false
    private var userManuallyEditedUnitPrice = false
    private var userManuallyEditedTotal = false
    private var isSaving = false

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

        val allFlocks = appViewModel.flocks.value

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
                userManuallyEditedTotal = false
                recalculateStandardTotal()
                syncSoldHeadCountFromQuantityIfUnitIsHead(qty.toInt())
                updateEggConversionHint()
                updateExportMetricsHint()
                updateSplitFlocksPreview()
            }
        }
        binding.etUnitPrice.attachCommaNumberFormatter {
            if (!isProgrammaticUpdate) {
                userManuallyEditedUnitPrice = true
                userManuallyEditedTotal = false
                recalculateStandardTotal()
                updateExportMetricsHint()
                updateSplitFlocksPreview()
            }
        }
        binding.etTotalAmount.attachCommaNumberFormatter {
            if (!isProgrammaticUpdate) {
                userManuallyEditedTotal = true
                updateExportMetricsHint()
                updateSplitFlocksPreview()
            }
        }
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
                updateExportMetricsHint()
            }
        }

        // C2: Quick +000 multiplier buttons
        binding.btnUnitPriceThousand.setOnClickListener {
            val current = Formatters.parseLongInput(binding.etUnitPrice.text?.toString())
            if (current > 0L && current <= ValidationLimits.MAX_UNIT_PRICE / 1_000L) {
                userManuallyEditedUnitPrice = true
                userManuallyEditedTotal = false
                binding.etUnitPrice.setText(Formatters.formatNumber(current * 1_000L))
                binding.etUnitPrice.setSelection(binding.etUnitPrice.text?.length ?: 0)
            }
        }
        binding.btnTotalThousand.setOnClickListener {
            val current = Formatters.parseLongInput(binding.etTotalAmount.text?.toString())
            if (current > 0L && current <= ValidationLimits.MAX_AMOUNT / 1_000L) {
                userManuallyEditedTotal = true
                binding.etTotalAmount.setText(Formatters.formatNumber(current * 1_000L))
                binding.etTotalAmount.setSelection(binding.etTotalAmount.text?.length ?: 0)
            }
        }

        when (selectedType) {
            TransactionType.EXPENSE -> binding.chipTypeExpense.isChecked = true
            TransactionType.INCOME -> binding.chipTypeIncome.isChecked = true
            TransactionType.LOSS -> binding.chipTypeLoss.isChecked = true
        }

        refreshCategoryDropdown(preferredCategoryId = existing?.categoryId ?: presetCategoryId)
        refreshFlockDropdown()
        updateSectionVisibility()
        updateDateLabel()

        // Populate initial / edit values
        if (existing != null) {
            isProgrammaticUpdate = true
            userManuallyEditedUnitPrice = true
            if (existing.type == TransactionType.LOSS) {
                val dead = if (existing.headCountDelta < 0) abs(existing.headCountDelta) else existing.quantity.toInt()
                binding.etDeadCount.setText(Formatters.formatInt(dead.coerceAtLeast(1)))
            } else {
                binding.etQuantity.setText(Formatters.formatQuantity(existing.quantity))
                binding.etUnit.setText(existing.unit)
                if (existing.categoryId == DefaultCategories.ID_SELL_EGG) {
                    if (existing.unit.equals("Vỉ", ignoreCase = true)) {
                        binding.chipEggTray.isChecked = true
                    } else {
                        binding.chipEggSingle.isChecked = true
                    }
                }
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
            updateEggConversionHint()
            updateExportMetricsHint()
            if (existing.type == TransactionType.LOSS) {
                recalculateLossPreview(overwriteAmount = false)
            }
        } else {
            if (selectedType == TransactionType.LOSS) {
                recalculateLossPreview(overwriteAmount = true)
            } else {
                applyLastPriceSuggestionIfApplicable()
                if (presetExportFull && selectedFlock != null) {
                    val available = getAvailableHeadCount(selectedFlock!!)
                    isProgrammaticUpdate = true
                    binding.switchExportFullFlock.isChecked = true
                    binding.etSoldHeadCount.setText(Formatters.formatInt(available))
                    if (isUnitHead()) {
                        binding.etQuantity.setText(Formatters.formatInt(available))
                    }
                    isProgrammaticUpdate = false
                    recalculateStandardTotal()
                    updateExportMetricsHint()
                }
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
                userManuallyEditedUnitPrice = false
                userManuallyEditedTotal = false
                binding.switchSplitFlocks.isChecked = false
                refreshCategoryDropdown(preferredCategoryId = null)
                refreshFlockDropdown()
                updateSectionVisibility()
                if (selectedType == TransactionType.LOSS) {
                    recalculateLossPreview(overwriteAmount = true)
                } else {
                    applyLastPriceSuggestionIfApplicable()
                }
            }
        }

        binding.actvCategory.setOnItemClickListener { _, _, position, _ ->
            selectedCategory = visibleCategories.getOrNull(position)
            userManuallyEditedSoldHeads = false
            userManuallyEditedUnitPrice = false
            userManuallyEditedTotal = false
            binding.switchSplitFlocks.isChecked = false

            selectedCategory?.let { cat ->
                if (selectedType != TransactionType.LOSS) {
                    isProgrammaticUpdate = true
                    binding.etUnit.setText(cat.defaultUnit)
                    if (cat.id == DefaultCategories.ID_SELL_EGG) {
                        binding.chipEggSingle.isChecked = true
                    }
                    isProgrammaticUpdate = false
                }
            }
            refreshFlockDropdown()
            updateSectionVisibility()
            if (selectedType == TransactionType.LOSS) {
                recalculateLossPreview(overwriteAmount = true)
            } else {
                applyLastPriceSuggestionIfApplicable()
                syncSoldHeadCountFromQuantityIfUnitIsHead(Formatters.parseIntInput(binding.etQuantity.text?.toString()))
                updateEggConversionHint()
                updateExportMetricsHint()
            }
        }

        binding.actvFlock.setOnItemClickListener { _, _, position, _ ->
            selectedFlock = if (position == 0) null else eligibleFlocks.getOrNull(position - 1)
            updateSectionVisibility()
            if (selectedType == TransactionType.LOSS) {
                recalculateLossPreview(overwriteAmount = true)
            } else if (binding.switchExportFullFlock.isChecked && selectedFlock != null) {
                val available = getAvailableHeadCount(selectedFlock!!)
                isProgrammaticUpdate = true
                binding.etSoldHeadCount.setText(Formatters.formatInt(available))
                isProgrammaticUpdate = false
                updateExportMetricsHint()
            }
        }

        // A4: Egg unit chips (Quả / Vỉ 30 quả)
        binding.chipGroupEggUnit.setOnCheckedStateChangeListener { _, checkedIds ->
            if (isProgrammaticUpdate) return@setOnCheckedStateChangeListener
            val isTray = checkedIds.firstOrNull() == R.id.chipEggTray
            isProgrammaticUpdate = true
            binding.etUnit.setText(if (isTray) "Vỉ" else "Quả")
            isProgrammaticUpdate = false
            updateEggConversionHint()
        }

        // A5: Split across active flocks toggle
        binding.switchSplitFlocks.setOnCheckedChangeListener { _, isChecked ->
            binding.tilFlock.visibility = if (isChecked) View.GONE else View.VISIBLE
            updateSplitFlocksPreview()
        }

        // A2: Adjust partial sales toggle
        binding.switchAdjustPartialSales.setOnCheckedChangeListener { _, _ ->
            if (selectedType == TransactionType.LOSS) {
                recalculateLossPreview(overwriteAmount = true)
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
                updateExportMetricsHint()
            }
        }

        binding.btnQuickAddCategory.setOnClickListener { showQuickAddCategoryDialog() }

        binding.btnPickDate.setOnClickListener {
            val todayUtc = Formatters.localMillisToUtcPickerMillis(System.currentTimeMillis())
            val constraints = CalendarConstraints.Builder()
                .setEnd(todayUtc)
                .setValidator(DateValidatorPointBackward.now())
                .build()
            val picker = MaterialDatePicker.Builder.datePicker()
                .setTheme(R.style.ThemeOverlay_KhangThuy_DatePicker)
                .setTitleText("Chọn ngày giao dịch")
                .setCalendarConstraints(constraints)
                .setSelection(Formatters.localMillisToUtcPickerMillis(selectedDate).coerceAtMost(todayUtc))
                .build()
            picker.addOnPositiveButtonClickListener { utcMillis ->
                selectedDate = Formatters.utcPickerMillisToLocalDayStart(utcMillis)
                updateDateLabel()
                if (selectedType == TransactionType.LOSS) {
                    recalculateLossPreview(overwriteAmount = editingTx == null)
                }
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

    private fun flockMatchesScope(flock: Flock, scope: AnimalScope?): Boolean {
        return when (scope) {
            AnimalScope.CHICKEN_LAYER -> flock.animalType == AnimalType.CHICKEN_LAYER
            AnimalScope.PIG_MEAT -> flock.animalType == AnimalType.PIG_MEAT
            AnimalScope.ALL, null -> true
        }
    }

    private fun getSplittableFlocks(): List<Flock> {
        val cat = selectedCategory ?: return emptyList()
        if (editingTx != null || selectedType != TransactionType.EXPENSE) return emptyList()
        if (cat.costGroup != CostGroup.FEED && cat.costGroup != CostGroup.MEDICINE) return emptyList()
        return appViewModel.flocks.value.filter {
            it.status == FlockStatus.ACTIVE && it.currentQuantity > 0 && flockMatchesScope(it, cat.animalScope)
        }
    }

    private fun refreshFlockDropdown() {
        val scope = selectedCategory?.animalScope
        val all = appViewModel.flocks.value
        val editingFlockId = editingTx?.flockId

        // A1 + B2: Show ACTIVE flocks matching category animalScope (+ existing flock when editing)
        eligibleFlocks = all.filter { flock ->
            val matchesScope = flockMatchesScope(flock, scope)
            val isUsableStatus = flock.status == FlockStatus.ACTIVE || flock.id == editingFlockId
            (matchesScope && isUsableStatus) || flock.id == editingFlockId
        }

        val labels = mutableListOf("Chung toàn trang trại")
        eligibleFlocks.forEach { flock ->
            val statusSuffix = if (flock.status == FlockStatus.COMPLETED) " · Đã xuất" else ""
            labels.add("${flock.name} · ${Formatters.formatInt(flock.currentQuantity)} con$statusSuffix")
        }

        val adapter = ArrayAdapter(requireContext(), android.R.layout.simple_dropdown_item_1line, labels)
        binding.actvFlock.setAdapter(adapter)

        val keptFlock = selectedFlock?.let { sf -> eligibleFlocks.firstOrNull { it.id == sf.id } }
        selectedFlock = keptFlock ?: if (selectedType == TransactionType.LOSS) {
            eligibleFlocks.firstOrNull()
        } else {
            null
        }

        val selectedIdx = selectedFlock?.let { sf -> eligibleFlocks.indexOfFirst { it.id == sf.id } } ?: -1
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
            isProgrammaticUpdate = true
            binding.etUnit.setText(chosen.defaultUnit)
            isProgrammaticUpdate = false
        }
    }

    private fun applyLastPriceSuggestionIfApplicable() {
        if (editingTx != null || selectedType == TransactionType.LOSS || userManuallyEditedUnitPrice) return
        val cat = selectedCategory ?: return
        val lastPrice = appViewModel.getLastUnitPrice(cat.id)
        if (lastPrice != null && lastPrice > 0L) {
            isProgrammaticUpdate = true
            binding.etUnitPrice.setText(Formatters.formatNumber(lastPrice))
            isProgrammaticUpdate = false
            binding.tvLastPriceHint.text = "Gợi ý đơn giá gần nhất: ${Formatters.formatVnd(lastPrice)}"
            binding.tvLastPriceHint.visibility = View.VISIBLE
            recalculateStandardTotal()
        } else {
            binding.tvLastPriceHint.visibility = View.GONE
        }
    }

    private fun updateSectionVisibility() {
        val isLoss = selectedType == TransactionType.LOSS
        binding.layoutStandardInputs.visibility = if (isLoss) View.GONE else View.VISIBLE
        binding.layoutLossInputs.visibility = if (isLoss) View.VISIBLE else View.GONE
        binding.btnQuickAddCategory.visibility = if (isLoss) View.GONE else View.VISIBLE

        val splittable = getSplittableFlocks()
        val canSplit = splittable.size >= 2
        binding.cardSplitFlocks.visibility = if (canSplit) View.VISIBLE else View.GONE
        if (canSplit) {
            binding.switchSplitFlocks.text =
                "Chia chi phí theo số con cho ${splittable.size} đàn đang nuôi"
        } else if (binding.switchSplitFlocks.isChecked) {
            binding.switchSplitFlocks.isChecked = false
        }
        binding.tilFlock.visibility = if (canSplit && binding.switchSplitFlocks.isChecked) View.GONE else View.VISIBLE
        updateSplitFlocksPreview()

        val isEggSale = selectedType == TransactionType.INCOME && selectedCategory?.id == DefaultCategories.ID_SELL_EGG
        binding.layoutEggUnitChips.visibility = if (isEggSale) View.VISIBLE else View.GONE
        updateEggConversionHint()

        val flock = selectedFlock
        val showFlockExport = selectedType == TransactionType.INCOME &&
            flock != null &&
            selectedCategory?.id != DefaultCategories.ID_SELL_EGG
        binding.cardFlockExport.visibility = if (showFlockExport) View.VISIBLE else View.GONE
        if (showFlockExport && flock != null) {
            val available = getAvailableHeadCount(flock)
            binding.tvExportFlockStatus.text =
                "Xuất chuồng · Tồn đàn hiện tại: ${Formatters.formatInt(available)} con"
            updateExportMetricsHint()
        }
    }

    private fun updateEggConversionHint() {
        if (binding.layoutEggUnitChips.visibility != View.VISIBLE) return
        val qty = Formatters.parseLongInput(binding.etQuantity.text?.toString())
        if (binding.chipEggTray.isChecked && qty > 0L) {
            binding.tvEggConversionHint.text = "= ${Formatters.formatNumber(qty * 30L)} quả"
        } else {
            binding.tvEggConversionHint.text = ""
        }
    }

    private fun updateExportMetricsHint() {
        if (binding.cardFlockExport.visibility != View.VISIBLE) return
        val soldHeads = Formatters.parseIntInput(binding.etSoldHeadCount.text?.toString())
        val qty = Formatters.parseLongInput(binding.etQuantity.text?.toString())
        val amount = Formatters.parseLongInput(binding.etTotalAmount.text?.toString())
        if (soldHeads <= 0 || amount <= 0L) {
            binding.tvExportMetricsHint.visibility = View.GONE
            return
        }
        val avgPerHead = (amount.toDouble() / soldHeads.toDouble()).roundToLong()
        val unit = binding.etUnit.text?.toString().orEmpty().trim()
        val weightPart = if (unit.equals("kg", ignoreCase = true) && qty > 0L) {
            val avgKg = (qty.toDouble() / soldHeads.toDouble()).roundToLong()
            "TB ${Formatters.formatNumber(avgKg)} kg/con · "
        } else {
            ""
        }
        binding.tvExportMetricsHint.text = "${weightPart}Bình quân ${Formatters.formatVnd(avgPerHead)}/con"
        binding.tvExportMetricsHint.visibility = View.VISIBLE
    }

    private fun updateSplitFlocksPreview() {
        if (binding.cardSplitFlocks.visibility != View.VISIBLE || !binding.switchSplitFlocks.isChecked) {
            binding.tvSplitPreview.visibility = View.GONE
            return
        }
        val splittable = getSplittableFlocks()
        val totalQty = Formatters.parseLongInput(binding.etQuantity.text?.toString())
        val totalAmount = Formatters.parseLongInput(binding.etTotalAmount.text?.toString())
        val unit = binding.etUnit.text?.toString().orEmpty().trim().ifBlank {
            selectedCategory?.defaultUnit ?: "Bao"
        }
        if (totalAmount <= 0L) {
            binding.tvSplitPreview.text = "Nhập tổng thành tiền để xem chi tiết phân bổ cho từng đàn."
            binding.tvSplitPreview.visibility = View.VISIBLE
            return
        }
        val shares = CostAllocator.splitByHeadCount(splittable, totalQty, totalAmount)
        binding.tvSplitPreview.text = shares.joinToString("\n") { share ->
            "• ${share.flock.name} · ${Formatters.formatInt(share.flock.currentQuantity)} con: " +
                "${Formatters.formatNumber(share.allocatedQuantity)} $unit · ${Formatters.formatVnd(share.allocatedAmount)}"
        }
        binding.tvSplitPreview.visibility = View.VISIBLE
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

    private fun updateDateLabel() {
        binding.btnPickDate.text = "Ngày ghi: ${Formatters.formatDate(selectedDate)}"
    }

    private fun recalculateStandardTotal() {
        if (selectedType == TransactionType.LOSS) return
        val qty = Formatters.parseLongInput(binding.etQuantity.text?.toString())
        val unitPrice = Formatters.parseLongInput(binding.etUnitPrice.text?.toString())
        if (qty > 0L && unitPrice > 0L) {
            val total = ValidationLimits.safeAmountMultiply(qty, unitPrice)
            if (total != null) {
                isProgrammaticUpdate = true
                binding.etTotalAmount.setText(Formatters.formatNumber(total))
                isProgrammaticUpdate = false
            }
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
            binding.switchAdjustPartialSales.visibility = View.GONE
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
            deadCount = deadCount,
            asOfDateMillis = selectedDate,
            adjustForPartialSales = binding.switchAdjustPartialSales.isChecked
        )

        if (result.priorSoldHeadCount > 0) {
            binding.switchAdjustPartialSales.visibility = View.VISIBLE
            binding.switchAdjustPartialSales.text =
                "Đàn đã xuất bán ${Formatters.formatInt(result.priorSoldHeadCount)} con · Phân bổ theo tổng đàn"
        } else {
            binding.switchAdjustPartialSales.visibility = View.GONE
        }

        latestLossSnapshot = result.toSnapshot()
        latestLossUnitPrice = result.unitLoss

        val remainingAfter = (availableHeads - deadCount).coerceAtLeast(0)
        binding.tvLossFormulaPreview.text = buildString {
            appendLine("Đàn: ${flock.name} · Tính đến ${Formatters.formatDate(selectedDate)}")
            appendLine("• Giá giống / con: ${Formatters.formatVnd(result.seedPricePerHead)}")
            appendLine("• Tổng tiền cám: ${Formatters.formatVnd(result.totalFeedBefore)}")
            appendLine("• Tổng tiền thuốc: ${Formatters.formatVnd(result.totalMedicineBefore)}")
            appendLine("• Mẫu số phân bổ: ${Formatters.formatInt(result.effectiveDenominator)} con")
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

    private fun saveTransaction(skipZeroSoldWarning: Boolean = false) {
        if (isSaving) return
        binding.tvError.visibility = View.GONE

        val category = selectedCategory
        if (category == null) {
            showError("Vui lòng chọn danh mục.")
            return
        }

        // B2: Block future dates
        if (ValidationLimits.isFutureDate(selectedDate)) {
            showError("Ngày giao dịch không được lớn hơn ngày hôm nay.")
            return
        }

        val amount = Formatters.parseLongInput(binding.etTotalAmount.text?.toString())
        if (amount > ValidationLimits.MAX_AMOUNT) {
            showError("Tổng thành tiền vượt giới hạn tối đa cho phép.")
            return
        }
        val note = binding.etNote.text?.toString().orEmpty().trim()

        // A5: Split shared feed/medicine across multiple active flocks
        val isSplitting = binding.cardSplitFlocks.visibility == View.VISIBLE &&
            binding.switchSplitFlocks.isChecked
        if (isSplitting) {
            if (amount <= 0L) {
                showError("Vui lòng nhập tổng thành tiền lớn hơn 0.")
                return
            }
            val splittable = getSplittableFlocks()
            if (splittable.size < 2) {
                showError("Cần ít nhất 2 đàn đang nuôi cùng loại để chia chi phí.")
                return
            }
            val qty = Formatters.parseLongInput(binding.etQuantity.text?.toString())
            if (qty > ValidationLimits.MAX_QUANTITY) {
                showError("Số lượng vượt giới hạn tối đa cho phép.")
                return
            }
            val unit = binding.etUnit.text?.toString().orEmpty().trim().ifBlank { category.defaultUnit }
            val shares = CostAllocator.splitByHeadCount(splittable, qty, amount)
            val now = System.currentTimeMillis()
            val txs = shares.map { share ->
                val perUnit = if (share.allocatedQuantity > 0L && share.allocatedAmount % share.allocatedQuantity == 0L) {
                    share.allocatedAmount / share.allocatedQuantity
                } else {
                    0L
                }
                FarmTransaction(
                    type = TransactionType.EXPENSE,
                    categoryId = category.id,
                    categoryName = category.name,
                    costGroup = category.costGroup,
                    flockId = share.flock.id,
                    flockName = share.flock.name,
                    quantity = share.allocatedQuantity.toDouble(),
                    unit = unit,
                    unitPrice = perUnit.coerceAtMost(ValidationLimits.MAX_UNIT_PRICE),
                    amount = share.allocatedAmount,
                    headCountDelta = 0,
                    lossSnapshot = null,
                    date = selectedDate,
                    note = if (note.isNotBlank()) "$note · Chia theo số con" else "Chia chi phí theo số con",
                    createdAt = now,
                    updatedAt = now
                )
            }
            isSaving = true
            binding.btnSave.isEnabled = false
            appViewModel.addSplitTransactions(txs)
            dismiss()
            return
        }

        val flock = selectedFlock
        // B2: Transaction date cannot precede the linked flock's start date
        if (flock != null && ValidationLimits.isBeforeCalendarDay(selectedDate, flock.startDate)) {
            showError("Ngày giao dịch không được trước ngày nhập đàn ${Formatters.formatDate(flock.startDate)}.")
            return
        }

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
                unitPrice = latestLossUnitPrice.coerceAtMost(ValidationLimits.MAX_UNIT_PRICE),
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
                flock == null && eligibleFlocks.isNotEmpty()
            ) {
                showError("Khoản nhập cám/thuốc cần gắn với một đàn để công thức thiệt hại chính xác.")
                return
            }
            val qty = Formatters.parseLongInput(binding.etQuantity.text?.toString()).coerceAtLeast(0L)
            if (qty > ValidationLimits.MAX_QUANTITY) {
                showError("Số lượng vượt giới hạn tối đa cho phép.")
                return
            }
            val unit = binding.etUnit.text?.toString().orEmpty().trim().ifBlank { category.defaultUnit }
            val unitPriceInput = Formatters.parseLongInput(binding.etUnitPrice.text?.toString())
            if (unitPriceInput > ValidationLimits.MAX_UNIT_PRICE) {
                showError("Đơn giá vượt giới hạn tối đa cho phép.")
                return
            }

            // B2: Keep qty × unitPrice strictly consistent with amount if user overrode total manually
            val expectedFromCalc = if (qty > 0L && unitPriceInput > 0L) {
                ValidationLimits.safeAmountMultiply(qty, unitPriceInput)
            } else {
                null
            }
            val effectiveUnitPrice = when {
                expectedFromCalc == amount -> unitPriceInput
                userManuallyEditedTotal -> {
                    if (qty > 0L && amount % qty == 0L && amount / qty <= ValidationLimits.MAX_UNIT_PRICE) {
                        amount / qty
                    } else {
                        0L
                    }
                }
                unitPriceInput > 0L -> unitPriceInput
                qty > 0L && amount / qty <= ValidationLimits.MAX_UNIT_PRICE -> (amount.toDouble() / qty.toDouble()).roundToLong()
                else -> 0L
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
                // B2: Remind farmer if selling pork for a live flock without entering sold headcount
                if (!skipZeroSoldWarning &&
                    soldHeads == 0 &&
                    available > 0 &&
                    category.id == DefaultCategories.ID_SELL_PORK
                ) {
                    MaterialAlertDialogBuilder(requireContext())
                        .setTitle("Chưa nhập số con xuất chuồng")
                        .setMessage(
                            "Bạn đang ghi \"${category.name}\" cho đàn \"${flock.name}\" nhưng Số con xuất chuồng đang là 0. Chuồng sẽ không tự trừ số lượng."
                        )
                        .setPositiveButton("Nhập số con", null)
                        .setNegativeButton("Lưu không trừ đàn") { _, _ ->
                            saveTransaction(skipZeroSoldWarning = true)
                        }
                        .show()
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

        isSaving = true
        binding.btnSave.isEnabled = false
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
                val duplicate = appViewModel.categories.value.any {
                    it.type == type && it.name.trim().equals(name, ignoreCase = true)
                }
                if (duplicate) {
                    showError("Danh mục \"$name\" đã tồn tại.")
                    return@setPositiveButton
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
