package com.khangthuy.application.ui.farm

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.datepicker.CalendarConstraints
import com.google.android.material.datepicker.DateValidatorPointBackward
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.khangthuy.application.MainActivity
import com.khangthuy.application.R
import com.khangthuy.application.data.model.AnimalType
import com.khangthuy.application.data.model.CostGroup
import com.khangthuy.application.data.model.Flock
import com.khangthuy.application.data.model.FlockStatus
import com.khangthuy.application.data.model.TransactionType
import com.khangthuy.application.databinding.BottomSheetAddEditFlockBinding
import com.khangthuy.application.domain.ValidationLimits
import com.khangthuy.application.ui.common.Formatters
import com.khangthuy.application.ui.common.attachCommaNumberFormatter

class AddEditFlockBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetAddEditFlockBinding? = null
    private val binding get() = _binding!!

    private val appViewModel get() = (requireActivity() as MainActivity).appViewModel

    private var editingFlock: Flock? = null
    private var selectedStartDate: Long = System.currentTimeMillis()
    private var isSaving = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetAddEditFlockBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val flockId = arguments?.getString(ARG_FLOCK_ID)
        editingFlock = flockId?.let { id -> appViewModel.flocks.value.firstOrNull { it.id == id } }

        binding.etInitialQty.attachCommaNumberFormatter { updateSeedPreview() }
        binding.etSeedPrice.attachCommaNumberFormatter { updateSeedPreview() }
        binding.etCurrentQty.attachCommaNumberFormatter()

        binding.btnSeedPriceThousand.setOnClickListener {
            val current = Formatters.parseLongInput(binding.etSeedPrice.text?.toString())
            if (current > 0L && current <= ValidationLimits.MAX_SEED_PRICE / 1_000L) {
                binding.etSeedPrice.setText(Formatters.formatNumber(current * 1_000L))
                binding.etSeedPrice.setSelection(binding.etSeedPrice.text?.length ?: 0)
            }
        }

        val existing = editingFlock
        if (existing != null) {
            binding.tvSheetTitle.setText(R.string.farm_edit_flock)
            binding.etFlockName.setText(existing.name)
            when (existing.animalType) {
                AnimalType.CHICKEN_LAYER -> binding.chipTypeChicken.isChecked = true
                AnimalType.PIG_MEAT -> binding.chipTypePig.isChecked = true
                AnimalType.OTHER -> binding.chipTypeOther.isChecked = true
            }
            binding.etInitialQty.setText(Formatters.formatInt(existing.initialQuantity))
            binding.etSeedPrice.setText(Formatters.formatNumber(existing.seedPricePerHead))
            binding.tilCurrentQty.visibility = View.VISIBLE
            binding.etCurrentQty.setText(Formatters.formatInt(existing.currentQuantity))
            binding.switchAutoSeedExpense.visibility = View.GONE
            binding.layoutStatusSection.visibility = View.VISIBLE
            if (existing.status == FlockStatus.ACTIVE) {
                binding.chipStatusActive.isChecked = true
            } else {
                binding.chipStatusCompleted.isChecked = true
            }
            binding.etNote.setText(existing.note)
            selectedStartDate = existing.startDate
        } else {
            binding.tvSheetTitle.setText(R.string.farm_add_flock)
            binding.switchAutoSeedExpense.visibility = View.VISIBLE
            binding.switchAutoSeedExpense.isChecked = true
            selectedStartDate = System.currentTimeMillis()
        }

        binding.chipGroupStatus.setOnCheckedStateChangeListener { _, checkedIds ->
            if (checkedIds.firstOrNull() == R.id.chipStatusCompleted) {
                binding.etCurrentQty.setText("0")
            }
        }

        updateDateButtonLabel()
        updateSeedPreview()

        binding.btnPickStartDate.setOnClickListener {
            val todayUtc = Formatters.localMillisToUtcPickerMillis(System.currentTimeMillis())
            val constraints = CalendarConstraints.Builder()
                .setEnd(todayUtc)
                .setValidator(DateValidatorPointBackward.now())
                .build()
            val picker = MaterialDatePicker.Builder.datePicker()
                .setTheme(R.style.ThemeOverlay_KhangThuy_DatePicker)
                .setTitleText("Chọn ngày nhập đàn")
                .setCalendarConstraints(constraints)
                .setSelection(Formatters.localMillisToUtcPickerMillis(selectedStartDate).coerceAtMost(todayUtc))
                .build()
            picker.addOnPositiveButtonClickListener { utcMillis ->
                selectedStartDate = Formatters.utcPickerMillisToLocalDayStart(utcMillis)
                updateDateButtonLabel()
            }
            picker.show(parentFragmentManager, "flock_date_picker")
        }

        binding.btnCancel.setOnClickListener { dismiss() }
        binding.btnSave.setOnClickListener { saveFlock() }
    }

    private fun updateDateButtonLabel() {
        binding.btnPickStartDate.text = "Ngày nhập đàn: ${Formatters.formatDate(selectedStartDate)}"
    }

    private fun updateSeedPreview() {
        val qty = Formatters.parseLongInput(binding.etInitialQty.text?.toString())
        val price = Formatters.parseLongInput(binding.etSeedPrice.text?.toString())
        val total = ValidationLimits.safeAmountMultiply(qty, price)
        binding.tvTotalSeedPreview.text = if (total != null) {
            "Tổng tiền nhập giống: ${Formatters.formatVnd(total)}"
        } else {
            "Tổng tiền nhập giống vượt giới hạn cho phép"
        }
    }

    private fun saveFlock() {
        if (isSaving) return
        binding.tvError.visibility = View.GONE

        val name = binding.etFlockName.text?.toString().orEmpty().trim()
        if (name.isBlank()) {
            showError("Vui lòng nhập tên đàn.")
            return
        }

        val initialQty = Formatters.parseIntInput(binding.etInitialQty.text?.toString())
        if (initialQty <= 0 || initialQty > ValidationLimits.MAX_HEAD_COUNT) {
            showError("Số lượng nhập giống phải từ 1 đến ${Formatters.formatInt(ValidationLimits.MAX_HEAD_COUNT)} con.")
            return
        }

        val seedPrice = Formatters.parseLongInput(binding.etSeedPrice.text?.toString())
        if (seedPrice < 0L || seedPrice > ValidationLimits.MAX_SEED_PRICE) {
            showError("Giá giống mỗi con vượt giới hạn cho phép.")
            return
        }

        if (ValidationLimits.safeAmountMultiply(initialQty.toLong(), seedPrice) == null) {
            showError("Tổng tiền nhập giống vượt giới hạn tối đa cho phép.")
            return
        }

        if (ValidationLimits.isFutureDate(selectedStartDate)) {
            showError("Ngày nhập đàn không được lớn hơn ngày hôm nay.")
            return
        }

        val animalType = when (binding.chipGroupAnimalType.checkedChipId) {
            R.id.chipTypePig -> AnimalType.PIG_MEAT
            R.id.chipTypeOther -> AnimalType.OTHER
            else -> AnimalType.CHICKEN_LAYER
        }

        val existing = editingFlock
        val targetStatus = if (existing != null && binding.chipStatusCompleted.isChecked) {
            FlockStatus.COMPLETED
        } else {
            FlockStatus.ACTIVE
        }

        // B1: Prevent duplicate active flock names
        if (targetStatus == FlockStatus.ACTIVE) {
            val hasDuplicateActive = appViewModel.flocks.value.any { other ->
                other.id != existing?.id &&
                    other.status == FlockStatus.ACTIVE &&
                    other.name.trim().equals(name, ignoreCase = true)
            }
            if (hasDuplicateActive) {
                showError("Đã có đàn đang nuôi trùng tên \"$name\". Vui lòng đặt tên khác để dễ phân biệt.")
                return
            }
        }

        if (existing != null) {
            val currentQty = if (targetStatus == FlockStatus.COMPLETED) {
                0
            } else {
                Formatters.parseIntInput(binding.etCurrentQty.text?.toString())
            }
            if (currentQty > initialQty) {
                showError("Số lượng con hiện tại không được lớn hơn số lượng nhập giống ban đầu.")
                return
            }
            val finalStatus = if (currentQty == 0) FlockStatus.COMPLETED else targetStatus
            val updated = existing.copy(
                name = name,
                animalType = animalType,
                seedPricePerHead = seedPrice,
                initialQuantity = initialQty,
                currentQuantity = currentQty,
                startDate = selectedStartDate,
                status = finalStatus,
                note = binding.etNote.text?.toString().orEmpty().trim()
            )

            val hasLinkedSeedTx = appViewModel.transactions.value.any {
                it.flockId == existing.id &&
                    it.type == TransactionType.EXPENSE &&
                    it.costGroup == CostGroup.SEED
            }
            val seedChanged = existing.initialQuantity != updated.initialQuantity ||
                existing.seedPricePerHead != updated.seedPricePerHead ||
                existing.startDate != updated.startDate

            // A3: Ask to sync linked SEED expense if initial quantity / seed price / start date changed
            if (hasLinkedSeedTx && seedChanged) {
                MaterialAlertDialogBuilder(requireContext())
                    .setTitle("Đồng bộ khoản chi nhập giống?")
                    .setMessage(
                        "Đàn này đã có khoản chi \"Nhập con giống\". Bạn có muốn cập nhật lại khoản chi đó thành ${Formatters.formatVnd(updated.totalSeedCost)} không?"
                    )
                    .setPositiveButton("Cập nhật cả hai") { _, _ ->
                        commitFlockUpdate(existing, updated, syncSeedExpense = true)
                    }
                    .setNegativeButton("Chỉ sửa đàn") { _, _ ->
                        commitFlockUpdate(existing, updated, syncSeedExpense = false)
                    }
                    .show()
                return
            }

            commitFlockUpdate(existing, updated, syncSeedExpense = false)
        } else {
            isSaving = true
            binding.btnSave.isEnabled = false
            val newFlock = Flock(
                name = name,
                animalType = animalType,
                seedPricePerHead = seedPrice,
                initialQuantity = initialQty,
                currentQuantity = initialQty,
                startDate = selectedStartDate,
                status = FlockStatus.ACTIVE,
                note = binding.etNote.text?.toString().orEmpty().trim()
            )
            appViewModel.addFlock(
                flock = newFlock,
                autoCreateSeedExpense = binding.switchAutoSeedExpense.isChecked
            )
            dismiss()
        }
    }

    private fun commitFlockUpdate(oldFlock: Flock, updatedFlock: Flock, syncSeedExpense: Boolean) {
        if (isSaving) return
        isSaving = true
        binding.btnSave.isEnabled = false
        appViewModel.updateFlock(oldFlock, updatedFlock, syncSeedExpense)
        dismiss()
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
        private const val ARG_FLOCK_ID = "flock_id"

        fun newInstance(flockId: String? = null): AddEditFlockBottomSheet {
            return AddEditFlockBottomSheet().apply {
                arguments = Bundle().apply {
                    putString(ARG_FLOCK_ID, flockId)
                }
            }
        }
    }
}
