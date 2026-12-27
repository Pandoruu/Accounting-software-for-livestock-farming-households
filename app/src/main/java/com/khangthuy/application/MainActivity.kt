package com.khangthuy.application

import android.os.Bundle
import android.view.View
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavController
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.ui.setupWithNavController
import com.khangthuy.application.databinding.ActivityMainBinding
import com.khangthuy.application.ui.FarmAppViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var navController: NavController

    val appViewModel: FarmAppViewModel by viewModels {
        FarmAppViewModel.Factory((application as KhangThuyApplication).container)
    }

    private val topLevelDestinations = setOf(
        R.id.dashboardFragment,
        R.id.transactionsFragment,
        R.id.farmFragment,
        R.id.settingsFragment
    )

    private val authDestinations = setOf(
        R.id.loginFragment,
        R.id.registerFragment
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge()
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.updatePadding(left = systemBars.left, top = systemBars.top, right = systemBars.right)
            binding.bottomNavigation.updatePadding(bottom = systemBars.bottom)
            insets
        }

        val navHostFragment =
            supportFragmentManager.findFragmentById(R.id.navHostFragment) as NavHostFragment
        navController = navHostFragment.navController
        binding.bottomNavigation.setupWithNavController(navController)

        navController.addOnDestinationChangedListener { _, destination, _ ->
            binding.bottomNavigation.visibility =
                if (destination.id in topLevelDestinations) View.VISIBLE else View.GONE
        }

        lifecycleScope.launch {
            val container = (application as KhangThuyApplication).container
            val cachedUid = container.authRepository.getEffectiveUid()
            if (cachedUid.isBlank()) {
                val currentId = navController.currentDestination?.id
                if (currentId !in authDestinations) {
                    navController.navigate(R.id.action_global_login)
                }
            }

            repeatOnLifecycle(Lifecycle.State.STARTED) {
                appViewModel.authState.collect { state ->
                    val currentId = navController.currentDestination?.id
                    if (!state.isLoggedIn && currentId != null && currentId !in authDestinations) {
                        // Re-verify persisted session before bouncing to login during initial emit
                        val persistedUid = container.authRepository.getEffectiveUid()
                        if (persistedUid.isBlank()) {
                            navController.navigate(R.id.action_global_login)
                        }
                    }
                }
            }
        }
    }
}
