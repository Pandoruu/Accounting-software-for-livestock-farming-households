package com.khangthuy.application.ui.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.khangthuy.application.MainActivity
import com.khangthuy.application.R
import com.khangthuy.application.data.model.AnimalScope
import com.khangthuy.application.data.model.Category
import com.khangthuy.application.data.model.CostGroup
import com.khangthuy.application.data.model.TransactionType
import com.khangthuy.application.databinding.DialogAddEditCategoryBinding
import com.khangthuy.application.databinding.FragmentManageCategoriesBinding
import com.khangthuy.application.databinding.ItemCategoryBinding
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class ManageCategoriesFragment : Fragment() {

    private var _binding: FragmentManageCategoriesBinding? = null
    private val binding get() = _binding!!

    private val appViewModel get() = (requireActivity() as MainActivity).appViewModel
    private val filterType = MutableStateFlow<TransactionType?>(null)
    private lateinit var adapter: CategoryAdapter

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentManageCategoriesBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.toolbar.setNavigationOnClickListener { findNavController().popBackStack() }

        adapter = CategoryAdapter(
            onToggleActive = { cat, active ->
                if (!active) {
                    val activeSameType = appViewModel.categories.value.count {
                        it.type == cat.type && it.isActive
                    }
                    if (activeSameType <= 1) {
                        Snackbar.make(
                            view,
                            "Cần giữ ít nhất 1 danh mục ${cat.type.displayName} đang hoạt động.",
                            Snackbar.LENGTH_SHORT
                        ).show()
                        adapter.notifyDataSetChanged()
                        return@CategoryAdapter
                    }
                }
                appViewModel.updateCategory(cat.copy(isActive = active))
            },
            onDelete = { cat ->
                MaterialAlertDialogBuilder(requireContext())
                    .setTitle("Xóa danh mục \"${cat.name}\"?")
                    .setMessage("Các giao dịch cũ đã ghi bằng danh mục này vẫn được giữ nguyên.")
                    .setPositiveButton(R.string.delete) { _, _ ->
                        appViewModel.deleteCustomCategory(cat)
                    }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
            }
        )

        binding.rvCategories.layoutManager = LinearLayoutManager(requireContext())
        binding.rvCategories.adapter = adapter

        binding.chipGroupCategoryType.setOnCheckedStateChangeListener { _, checkedIds ->
            filterType.value = when (checkedIds.firstOrNull()) {
                R.id.chipCatExpense -> TransactionType.EXPENSE
                R.id.chipCatIncome -> TransactionType.INCOME
                R.id.chipCatLoss -> TransactionType.LOSS
                else -> null
            }
        }

        binding.fabAddCategory.setOnClickListener { showAddCategoryDialog(view) }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(appViewModel.categories, filterType) { categories, type ->
                    if (type == null) categories else categories.filter { it.type == type }
                }.collect { list ->
                    adapter.submitList(list)
                }
            }
        }
    }

    private fun showAddCategoryDialog(rootView: View) {
        val dialogBinding = DialogAddEditCategoryBinding.inflate(layoutInflater)

        dialogBinding.chipGroupType.setOnCheckedStateChangeListener { _, checkedIds ->
            val isExpense = checkedIds.firstOrNull() != R.id.chipIncome
            dialogBinding.layoutCostGroup.visibility = if (isExpense) View.VISIBLE else View.GONE
        }

        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Thêm danh mục phát sinh")
            .setView(dialogBinding.root)
            .setPositiveButton(R.string.save) { _, _ ->
                val name = dialogBinding.etCategoryName.text?.toString().orEmpty().trim()
                if (name.isBlank()) {
                    Snackbar.make(rootView, "Vui lòng nhập tên danh mục.", Snackbar.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val type = if (dialogBinding.chipIncome.isChecked) {
                    TransactionType.INCOME
                } else {
                    TransactionType.EXPENSE
                }
                val duplicate = appViewModel.categories.value.any {
                    it.type == type && it.name.trim().equals(name, ignoreCase = true)
                }
                if (duplicate) {
                    Snackbar.make(rootView, "Danh mục \"$name\" đã tồn tại.", Snackbar.LENGTH_SHORT).show()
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
                appViewModel.addCustomCategory(
                    name = name,
                    type = type,
                    costGroup = costGroup,
                    animalScope = AnimalScope.ALL,
                    defaultUnit = unit
                )
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private class CategoryAdapter(
        private val onToggleActive: (Category, Boolean) -> Unit,
        private val onDelete: (Category) -> Unit
    ) : ListAdapter<Category, CategoryAdapter.VH>(Diff) {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val binding = ItemCategoryBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return VH(binding)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            holder.bind(getItem(position))
        }

        inner class VH(private val binding: ItemCategoryBinding) : RecyclerView.ViewHolder(binding.root) {
            fun bind(cat: Category) {
                binding.tvCategoryName.text = cat.name
                binding.tvSystemBadge.text = if (cat.isSystem) "Cố định" else "Tự thêm"
                binding.tvCategoryMeta.text =
                    "${cat.type.displayName} · Nhóm: ${cat.costGroup.displayName} · ĐVT: ${cat.defaultUnit}"

                binding.switchActive.setOnCheckedChangeListener(null)
                binding.switchActive.isChecked = cat.isActive
                binding.switchActive.setOnCheckedChangeListener { _, isChecked ->
                    onToggleActive(cat, isChecked)
                }

                binding.btnDeleteCategory.visibility = if (cat.isSystem) View.GONE else View.VISIBLE
                binding.btnDeleteCategory.setOnClickListener { onDelete(cat) }
            }
        }

        companion object {
            private val Diff = object : DiffUtil.ItemCallback<Category>() {
                override fun areItemsTheSame(oldItem: Category, newItem: Category): Boolean =
                    oldItem.id == newItem.id

                override fun areContentsTheSame(oldItem: Category, newItem: Category): Boolean =
                    oldItem == newItem
            }
        }
    }
}
