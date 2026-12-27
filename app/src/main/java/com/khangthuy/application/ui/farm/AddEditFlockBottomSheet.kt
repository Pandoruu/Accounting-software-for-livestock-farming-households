package com.khangthuy.application.ui.farm

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.datepicker.MaterialDatePicker
import com.khangthuy.application.MainActivity
import com.khangthuy.application.R
import com.khangthuy.application.data.model.AnimalType
import com.khangthuy.application.data.model.Flock
import com.khangthuy.application.data.model.FlockStatus
import com.khangthuy.application.databinding.BottomSheetAddEditFlockBinding
import com.khangthuy.application.ui.common.Formatters
import com.khangthuy.application.ui.common.attachCommaNumberFormatter

class AddEditFlockBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetAddEditFlockBinding? = null
    private val binding get() = _binding!!

    private val appViewModel get() = (requireActivity() as MainActivity).appViewModel

    private var editingFlock: Flock? = null
    private var selectedStartDate: Long = System.currentTimeMillis()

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
            val picker = MaterialDatePicker.Builder.datePicker()
                .setTheme(R.style.ThemeOverlay_KhangThuy_DatePicker)
                .setTitleText("Chọn ngày nhập đàn")
                .setSelection(Formatters.localMillisToUtcPickerMillis(selectedStartDate))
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
        val total = qty * price
        binding.tvTotalSeedPreview.text = "Tổng tiền nhập giống: ${Formatters.formatVnd(total)}"
    }

    private fun saveFlock() {
        val name = binding.etFlockName.text?.toString().orEmpty().trim()
        if (name.isBlank()) {
            showError("Vui lòng nhập tên đàn.")
            return
        }
        val initialQty = Formatters.parseIntInput(binding.etInitialQty.text?.toString())
        if (initialQty <= 0) {
            showError("Số lượng nhập giống phải lớn hơn 0.")
            return
        }
        val seedPrice = Formatters.parseLongInput(binding.etSeedPrice.text?.toString())
        if (seedPrice < 0L) {
            showError("Giá giống không hợp lệ.")
            return
        }

        val animalType = when (binding.chipGroupAnimalType.checkedChipId) {
            R.id.chipTypePig -> AnimalType.PIG_MEAT
            R.id.chipTypeOther -> AnimalType.OTHER
            else -> AnimalType.CHICKEN_LAYER
        }

        val existing = editingFlock
        if (existing != null) {
            val rawStatus = if (binding.chipStatusCompleted.isChecked) {
                FlockStatus.COMPLETED
            } else {
                FlockStatus.ACTIVE
            }
            val currentQty = if (rawStatus == FlockStatus.COMPLETED) {
                0
            } else {
                Formatters.parseIntInput(binding.etCurrentQty.text?.toString()).coerceIn(0, 1_000_000)
            }
            val finalStatus = if (currentQty == 0) FlockStatus.COMPLETED else rawStatus
            appViewModel.updateFlock(
                existing.copy(
                    name = name,
                    animalType = animalType,
                    seedPricePerHead = seedPrice,
                    initialQuantity = initialQty,
                    currentQuantity = currentQty,
                    startDate = selectedStartDate,
                    status = finalStatus,
                    note = binding.etNote.text?.toString().orEmpty().trim()
                )
            )
        } else {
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
        }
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
