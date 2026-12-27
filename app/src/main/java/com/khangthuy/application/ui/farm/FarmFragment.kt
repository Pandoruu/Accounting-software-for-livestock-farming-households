package com.khangthuy.application.ui.farm

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.khangthuy.application.MainActivity
import com.khangthuy.application.R
import com.khangthuy.application.data.model.AnimalType
import com.khangthuy.application.data.model.FlockStatus
import com.khangthuy.application.databinding.FragmentFarmBinding
import com.khangthuy.application.domain.LossCalculator
import com.khangthuy.application.ui.common.Formatters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class FarmFragment : Fragment() {

    private var _binding: FragmentFarmBinding? = null
    private val binding get() = _binding!!

    private val appViewModel get() = (requireActivity() as MainActivity).appViewModel

    private enum class FlockFilter { ALL, ACTIVE, CHICKEN, PIG, COMPLETED }
    private val selectedFilter = MutableStateFlow(FlockFilter.ALL)

    private lateinit var adapter: FlockAdapter

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentFarmBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        adapter = FlockAdapter { summary ->
            findNavController().navigate(
                R.id.action_farm_to_flock_detail,
                Bundle().apply { putString("flockId", summary.flock.id) }
            )
        }

        binding.rvFlocks.layoutManager = LinearLayoutManager(requireContext())
        binding.rvFlocks.adapter = adapter

        binding.chipGroupFilter.setOnCheckedStateChangeListener { _, checkedIds ->
            selectedFilter.value = when (checkedIds.firstOrNull()) {
                R.id.chipActive -> FlockFilter.ACTIVE
                R.id.chipChicken -> FlockFilter.CHICKEN
                R.id.chipPig -> FlockFilter.PIG
                R.id.chipCompleted -> FlockFilter.COMPLETED
                else -> FlockFilter.ALL
            }
        }

        binding.fabAddFlock.setOnClickListener {
            AddEditFlockBottomSheet.newInstance().show(parentFragmentManager, "add_flock")
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    appViewModel.flocks,
                    appViewModel.transactions,
                    selectedFilter
                ) { flocks, txs, filter ->
                    val activeFlocks = flocks.filter { it.status == FlockStatus.ACTIVE }
                    val totalChickens = activeFlocks
                        .filter { it.animalType == AnimalType.CHICKEN_LAYER }
                        .sumOf { it.currentQuantity }
                    val totalPigs = activeFlocks
                        .filter { it.animalType == AnimalType.PIG_MEAT }
                        .sumOf { it.currentQuantity }

                    val filteredFlocks = when (filter) {
                        FlockFilter.ALL -> flocks
                        FlockFilter.ACTIVE -> flocks.filter { it.status == FlockStatus.ACTIVE }
                        FlockFilter.CHICKEN -> flocks.filter { it.animalType == AnimalType.CHICKEN_LAYER }
                        FlockFilter.PIG -> flocks.filter { it.animalType == AnimalType.PIG_MEAT }
                        FlockFilter.COMPLETED -> flocks.filter { it.status == FlockStatus.COMPLETED }
                    }

                    val summaries = filteredFlocks.map { flock ->
                        LossCalculator.summarizeFlock(flock, txs)
                    }
                    Triple(Triple(activeFlocks.size, totalChickens, totalPigs), summaries, flocks.isEmpty())
                }.collect { (counts, summaries, _) ->
                    binding.tvActiveFlockCount.text = Formatters.formatInt(counts.first)
                    binding.tvTotalChickens.text = Formatters.formatInt(counts.second)
                    binding.tvTotalPigs.text = Formatters.formatInt(counts.third)

                    adapter.submitList(summaries)
                    binding.tvEmpty.visibility = if (summaries.isEmpty()) View.VISIBLE else View.GONE
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
