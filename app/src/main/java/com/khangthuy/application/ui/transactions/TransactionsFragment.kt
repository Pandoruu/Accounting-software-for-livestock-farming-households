package com.khangthuy.application.ui.transactions

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import androidx.core.content.ContextCompat
import androidx.core.util.Pair
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.khangthuy.application.MainActivity
import com.khangthuy.application.R
import com.khangthuy.application.data.model.TransactionType
import com.khangthuy.application.databinding.BottomSheetTxFilterBinding
import com.khangthuy.application.databinding.FragmentTransactionsBinding
import com.khangthuy.application.domain.TransactionFilter
import com.khangthuy.application.domain.TransactionFilterEngine
import com.khangthuy.application.domain.TransactionSort
import com.khangthuy.application.ui.common.Formatters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class TransactionsFragment : Fragment() {

    private var _binding: FragmentTransactionsBinding? = null
    private val binding get() = _binding!!

    private val appViewModel get() = (requireActivity() as MainActivity).appViewModel
    private val filterState = MutableStateFlow(TransactionFilter())

    private lateinit var adapter: TransactionRowAdapter

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentTransactionsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        adapter = TransactionRowAdapter { tx ->
            AddEditTransactionBottomSheet.newInstance(transactionId = tx.id)
                .show(parentFragmentManager, "edit_tx")
        }
        binding.rvTransactions.layoutManager = LinearLayoutManager(requireContext())
        binding.rvTransactions.adapter = adapter

        binding.etSearch.doAfterTextChanged { text ->
            filterState.value = filterState.value.copy(query = text?.toString().orEmpty())
        }

        binding.chipGroupTypeFilter.setOnCheckedStateChangeListener { _, checkedIds ->
            val type = when (checkedIds.firstOrNull()) {
                R.id.chipExpense -> TransactionType.EXPENSE
                R.id.chipIncome -> TransactionType.INCOME
                R.id.chipLoss -> TransactionType.LOSS
                else -> null
            }
            filterState.value = filterState.value.copy(type = type)
        }

        binding.btnFilter.setOnClickListener { showFilterBottomSheet() }
        binding.btnSort.setOnClickListener { showSortDialog() }

        binding.chipActiveDateRange.setOnClickListener { showFilterBottomSheet() }
        binding.chipActiveDateRange.setOnCloseIconClickListener {
            filterState.value = filterState.value.copy(startDateMillis = null, endDateMillis = null)
        }

        binding.fabAddTransaction.setOnClickListener {
            AddEditTransactionBottomSheet.newInstance().show(parentFragmentManager, "add_tx")
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(appViewModel.transactions, filterState) { txs, filter ->
                    filter to TransactionFilterEngine.apply(txs, filter)
                }.collect { (filter, result) ->
                    adapter.submitList(result.items)
                    binding.tvEmpty.visibility = if (result.items.isEmpty()) View.VISIBLE else View.GONE

                    binding.tvFilteredIncome.text = Formatters.formatVnd(result.totalIncome)
                    binding.tvFilteredExpense.text = Formatters.formatVnd(result.totalExpense)
                    binding.tvFilteredLoss.text = Formatters.formatVnd(result.totalLoss)

                    val activeCount = filter.activeFilterCount
                    binding.btnFilter.text = if (activeCount > 0) "Lọc · $activeCount" else getString(R.string.tx_filter)
                    binding.btnSort.text = filter.sort.displayName

                    if (filter.hasDateFilter) {
                        val startStr = filter.startDateMillis?.let { Formatters.formatDate(it) } ?: "..."
                        val endStr = filter.endDateMillis?.let { Formatters.formatDate(it) } ?: "..."
                        binding.chipActiveDateRange.text = "$startStr → $endStr"
                        binding.chipActiveDateRange.visibility = View.VISIBLE
                    } else {
                        binding.chipActiveDateRange.visibility = View.GONE
                    }
                }
            }
        }
    }

    private fun showFilterBottomSheet() {
        val ctx = requireContext()
        val dialog = BottomSheetDialog(ctx)
        val sheetBinding = BottomSheetTxFilterBinding.inflate(layoutInflater)
        dialog.setContentView(sheetBinding.root)

        val current = filterState.value
        val flocks = appViewModel.flocks.value
        val categories = appViewModel.categories.value

        var pickedStart: Long? = current.startDateMillis
        var pickedEnd: Long? = current.endDateMillis
        var pickedFlockId: String? = current.flockId
        var pickedCategoryId: String? = current.categoryId

        fun renderDateTiles() {
            val primaryText = ContextCompat.getColor(ctx, R.color.text_primary)
            val mutedText = ContextCompat.getColor(ctx, R.color.text_muted)
            val activeStroke = ContextCompat.getColor(ctx, R.color.brand_primary)
            val defaultStroke = ContextCompat.getColor(ctx, R.color.outline_subtle)

            if (pickedStart != null) {
                sheetBinding.tvStartDateValue.text = Formatters.formatDate(pickedStart!!)
                sheetBinding.tvStartDateValue.setTextColor(primaryText)
                sheetBinding.cardStartDate.strokeColor = activeStroke
            } else {
                sheetBinding.tvStartDateValue.text = "Chọn ngày"
                sheetBinding.tvStartDateValue.setTextColor(mutedText)
                sheetBinding.cardStartDate.strokeColor = defaultStroke
            }

            if (pickedEnd != null) {
                sheetBinding.tvEndDateValue.text = Formatters.formatDate(pickedEnd!!)
                sheetBinding.tvEndDateValue.setTextColor(primaryText)
                sheetBinding.cardEndDate.strokeColor = activeStroke
            } else {
                sheetBinding.tvEndDateValue.text = "Chọn ngày"
                sheetBinding.tvEndDateValue.setTextColor(mutedText)
                sheetBinding.cardEndDate.strokeColor = defaultStroke
            }

            sheetBinding.btnClearDates.visibility =
                if (pickedStart != null || pickedEnd != null) View.VISIBLE else View.GONE
        }

        renderDateTiles()

        sheetBinding.cardStartDate.setOnClickListener {
            val initial = Formatters.localMillisToUtcPickerMillis(pickedStart ?: System.currentTimeMillis())
            val picker = MaterialDatePicker.Builder.datePicker()
                .setTheme(R.style.ThemeOverlay_KhangThuy_DatePicker)
                .setTitleText("Chọn ngày bắt đầu")
                .setSelection(initial)
                .build()
            picker.addOnPositiveButtonClickListener { utcMillis ->
                pickedStart = Formatters.utcPickerMillisToLocalDayStart(utcMillis)
                if (pickedEnd != null && pickedStart!! > pickedEnd!!) {
                    pickedEnd = pickedStart
                }
                renderDateTiles()
            }
            picker.show(parentFragmentManager, "filter_start_date")
        }

        sheetBinding.cardEndDate.setOnClickListener {
            val initial = Formatters.localMillisToUtcPickerMillis(pickedEnd ?: pickedStart ?: System.currentTimeMillis())
            val picker = MaterialDatePicker.Builder.datePicker()
                .setTheme(R.style.ThemeOverlay_KhangThuy_DatePicker)
                .setTitleText("Chọn ngày kết thúc")
                .setSelection(initial)
                .build()
            picker.addOnPositiveButtonClickListener { utcMillis ->
                pickedEnd = Formatters.utcPickerMillisToLocalDayStart(utcMillis)
                if (pickedStart != null && pickedEnd!! < pickedStart!!) {
                    pickedStart = pickedEnd
                }
                renderDateTiles()
            }
            picker.show(parentFragmentManager, "filter_end_date")
        }

        sheetBinding.btnPickDateRange.setOnClickListener {
            val builder = MaterialDatePicker.Builder.dateRangePicker()
                .setTheme(R.style.ThemeOverlay_KhangThuy_DateRangePicker)
                .setTitleText("Chọn khoảng thời gian")
            if (pickedStart != null && pickedEnd != null) {
                builder.setSelection(
                    Pair(
                        Formatters.localMillisToUtcPickerMillis(pickedStart!!),
                        Formatters.localMillisToUtcPickerMillis(pickedEnd!!)
                    )
                )
            }
            val rangePicker = builder.build()
            rangePicker.addOnPositiveButtonClickListener { range ->
                pickedStart = range.first?.let { Formatters.utcPickerMillisToLocalDayStart(it) }
                pickedEnd = range.second?.let { Formatters.utcPickerMillisToLocalDayStart(it) }
                renderDateTiles()
            }
            rangePicker.show(parentFragmentManager, "filter_date_range")
        }

        sheetBinding.btnClearDates.setOnClickListener {
            pickedStart = null
            pickedEnd = null
            renderDateTiles()
        }

        val flockLabels = listOf("Tất cả các đàn") + flocks.map { it.name }
        sheetBinding.actvFilterFlock.setAdapter(
            ArrayAdapter(ctx, android.R.layout.simple_dropdown_item_1line, flockLabels)
        )
        val flockIndex = flocks.indexOfFirst { it.id == current.flockId }
        sheetBinding.actvFilterFlock.setText(
            if (flockIndex >= 0) flockLabels[flockIndex + 1] else flockLabels[0],
            false
        )
        sheetBinding.actvFilterFlock.setOnItemClickListener { _, _, pos, _ ->
            pickedFlockId = if (pos == 0) null else flocks.getOrNull(pos - 1)?.id
        }

        val catLabels = listOf("Tất cả danh mục") + categories.map { it.name }
        sheetBinding.actvFilterCategory.setAdapter(
            ArrayAdapter(ctx, android.R.layout.simple_dropdown_item_1line, catLabels)
        )
        val catIndex = categories.indexOfFirst { it.id == current.categoryId }
        sheetBinding.actvFilterCategory.setText(
            if (catIndex >= 0) catLabels[catIndex + 1] else catLabels[0],
            false
        )
        sheetBinding.actvFilterCategory.setOnItemClickListener { _, _, pos, _ ->
            pickedCategoryId = if (pos == 0) null else categories.getOrNull(pos - 1)?.id
        }

        sheetBinding.btnResetFilter.setOnClickListener {
            filterState.value = TransactionFilter(
                query = filterState.value.query,
                type = filterState.value.type,
                sort = filterState.value.sort
            )
            dialog.dismiss()
        }

        sheetBinding.btnApplyFilter.setOnClickListener {
            filterState.value = filterState.value.copy(
                startDateMillis = pickedStart,
                endDateMillis = pickedEnd,
                flockId = pickedFlockId,
                categoryId = pickedCategoryId
            )
            dialog.dismiss()
        }

        dialog.show()
    }

    private fun showSortDialog() {
        val options = TransactionSort.entries
        val labels = options.map { it.displayName }.toTypedArray()
        val currentIdx = options.indexOf(filterState.value.sort).coerceAtLeast(0)

        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Sắp xếp khoản thu chi")
            .setSingleChoiceItems(labels, currentIdx) { dialog, which ->
                filterState.value = filterState.value.copy(sort = options[which])
                dialog.dismiss()
            }
            .setNegativeButton(R.string.close, null)
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
