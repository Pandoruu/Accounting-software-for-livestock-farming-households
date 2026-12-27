package com.khangthuy.application.ui.auth

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.khangthuy.application.KhangThuyApplication
import com.khangthuy.application.R
import com.khangthuy.application.databinding.FragmentLoginBinding
import kotlinx.coroutines.launch

class LoginFragment : Fragment() {

    private var _binding: FragmentLoginBinding? = null
    private val binding get() = _binding!!

    private val viewModel: AuthViewModel by viewModels {
        AuthViewModel.Factory((requireActivity().application as KhangThuyApplication).container.authRepository)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentLoginBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.btnLogin.setOnClickListener {
            viewModel.login(
                email = binding.etEmail.text?.toString().orEmpty(),
                password = binding.etPassword.text?.toString().orEmpty()
            )
        }

        binding.btnGoRegister.setOnClickListener {
            findNavController().navigate(R.id.action_login_to_register)
        }

        binding.btnForgotPassword.setOnClickListener {
            showForgotPasswordDialog()
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    binding.progressBar.visibility = if (state.isLoading) View.VISIBLE else View.GONE
                    binding.btnLogin.isEnabled = !state.isLoading

                    binding.tvError.visibility = if (state.errorMessage != null) View.VISIBLE else View.GONE
                    binding.tvError.text = state.errorMessage.orEmpty()

                    binding.tvInfo.visibility = if (state.infoMessage != null) View.VISIBLE else View.GONE
                    binding.tvInfo.text = state.infoMessage.orEmpty()

                    if (state.isAuthenticated) {
                        findNavController().navigate(R.id.action_login_to_dashboard)
                    }
                }
            }
        }
    }

    private fun showForgotPasswordDialog() {
        val til = TextInputLayout(requireContext()).apply {
            hint = getString(R.string.auth_email)
            setPadding(48, 24, 48, 0)
        }
        val input = TextInputEditText(requireContext()).apply {
            setText(binding.etEmail.text?.toString().orEmpty())
        }
        til.addView(input)

        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Đặt lại mật khẩu")
            .setMessage("Nhập email đã đăng ký để nhận liên kết đặt lại mật khẩu.")
            .setView(til)
            .setPositiveButton("Gửi email") { _, _ ->
                viewModel.sendPasswordReset(input.text?.toString().orEmpty())
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
