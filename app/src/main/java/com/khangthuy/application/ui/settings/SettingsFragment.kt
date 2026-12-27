package com.khangthuy.application.ui.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatDelegate
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.khangthuy.application.MainActivity
import com.khangthuy.application.R
import com.khangthuy.application.databinding.FragmentSettingsBinding
import com.khangthuy.application.ui.common.Formatters
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class SettingsFragment : Fragment() {

    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!

    private val appViewModel get() = (requireActivity() as MainActivity).appViewModel
    private var isUpdatingThemeChips = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.btnEditProfile.setOnClickListener { showEditProfileDialog() }

        binding.btnManageCategories.setOnClickListener {
            findNavController().navigate(R.id.action_settings_to_categories)
        }

        binding.btnSyncNow.setOnClickListener {
            appViewModel.syncNow { ok ->
                val message = if (ok) {
                    "Đồng bộ Firebase thành công!"
                } else {
                    "Chưa thể kết nối máy chủ Firebase. Dữ liệu vẫn an toàn trên máy và sẽ tự đồng bộ khi có mạng."
                }
                Snackbar.make(view, message, Snackbar.LENGTH_LONG).show()
            }
        }

        binding.chipGroupTheme.setOnCheckedStateChangeListener { _, checkedIds ->
            if (isUpdatingThemeChips) return@setOnCheckedStateChangeListener
            val mode = when (checkedIds.firstOrNull()) {
                R.id.chipThemeLight -> AppCompatDelegate.MODE_NIGHT_NO
                R.id.chipThemeDark -> AppCompatDelegate.MODE_NIGHT_YES
                else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            }
            appViewModel.setThemeMode(mode)
        }

        binding.btnChangePassword.setOnClickListener {
            appViewModel.sendPasswordReset { _, msg ->
                Snackbar.make(view, msg, Snackbar.LENGTH_LONG).show()
            }
        }

        binding.btnLogout.setOnClickListener { confirmLogout() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    appViewModel.authState.collect { auth ->
                        binding.tvProfileFarmName.text = auth.farmName
                        binding.tvProfileDetails.text = buildString {
                            if (auth.ownerName.isNotBlank()) {
                                appendLine("Chủ hộ: ${auth.ownerName}")
                            }
                            append("Email: ${auth.email.ifBlank { "Chưa có" }}")
                        }
                    }
                }

                launch {
                    combine(
                        appViewModel.isOnline,
                        appViewModel.pendingWritesCount,
                        appViewModel.session,
                        appViewModel.isSyncing
                    ) { online, pending, session, syncing ->
                        Quad(online, pending, session.lastSyncTime, syncing)
                    }.collect { (online, pending, lastSync, syncing) ->
                        val networkText = if (online) "Trực tuyến" else "Ngoại tuyến"
                        val lastSyncText = if (lastSync > 0L) Formatters.formatDateTime(lastSync) else "Chưa đồng bộ"
                        binding.tvSyncSummary.text = buildString {
                            appendLine("• Trạng thái mạng: $networkText")
                            appendLine("• Bản ghi chờ đẩy lên Firebase: ${Formatters.formatInt(pending)}")
                            append("• Đồng bộ gần nhất: $lastSyncText")
                        }
                        binding.btnSyncNow.isEnabled = !syncing
                        binding.btnSyncNow.text = if (syncing) "Đang đồng bộ..." else getString(R.string.settings_sync_now)
                    }
                }

                launch {
                    appViewModel.session.collect { session ->
                        isUpdatingThemeChips = true
                        when (session.themeMode) {
                            AppCompatDelegate.MODE_NIGHT_NO -> binding.chipThemeLight.isChecked = true
                            AppCompatDelegate.MODE_NIGHT_YES -> binding.chipThemeDark.isChecked = true
                            else -> binding.chipThemeSystem.isChecked = true
                        }
                        isUpdatingThemeChips = false
                    }
                }
            }
        }
    }

    private fun showEditProfileDialog() {
        val ctx = requireContext()
        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 8)
        }

        val current = appViewModel.authState.value
        val tilFarm = TextInputLayout(ctx).apply { hint = getString(R.string.auth_farm_name) }
        val etFarm = TextInputEditText(ctx).apply { setText(current.farmName) }
        tilFarm.addView(etFarm)

        val tilOwner = TextInputLayout(ctx).apply {
            hint = getString(R.string.auth_owner_name)
            setPadding(0, 16, 0, 0)
        }
        val etOwner = TextInputEditText(ctx).apply { setText(current.ownerName) }
        tilOwner.addView(etOwner)

        container.addView(tilFarm)
        container.addView(tilOwner)

        MaterialAlertDialogBuilder(ctx)
            .setTitle("Cập nhật thông tin trang trại")
            .setView(container)
            .setPositiveButton(R.string.save) { _, _ ->
                appViewModel.updateFarmProfile(
                    farmName = etFarm.text?.toString().orEmpty(),
                    ownerName = etOwner.text?.toString().orEmpty()
                ) {
                    view?.let { v -> Snackbar.make(v, "Đã lưu thông tin trang trại", Snackbar.LENGTH_SHORT).show() }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun confirmLogout() {
        val pending = appViewModel.pendingWritesCount.value
        val message = if (pending > 0) {
            "Hiện còn $pending bản ghi offline chưa đồng bộ lên Firebase! Bạn nên kết nối mạng để đồng bộ trước khi đăng xuất. Vẫn muốn đăng xuất?"
        } else {
            "Bạn có chắc chắn muốn đăng xuất khỏi tài khoản này?"
        }

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.auth_logout)
            .setMessage(message)
            .setPositiveButton(R.string.auth_logout) { _, _ ->
                appViewModel.logout {
                    findNavController().navigate(R.id.action_global_login)
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private data class Quad(val a: Boolean, val b: Int, val c: Long, val d: Boolean)
}
