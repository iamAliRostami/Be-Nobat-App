package com.leon.be_nobat.ui.activities

import android.content.Intent
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.leon.be_nobat.R
import com.leon.be_nobat.domain.model.AuthException
import com.leon.be_nobat.helpers.BaseActivity
import com.leon.be_nobat.ui.view_models.RegisterUiState
import com.leon.be_nobat.ui.view_models.RegisterViewModel
import kotlinx.coroutines.launch
import org.koin.androidx.viewmodel.ext.android.viewModel

class RegisterActivity : BaseActivity() {
    override val layoutResourceId: Int = R.layout.activity_register

    private val viewModel: RegisterViewModel by viewModel()

    override fun setupViews() {
        setMenuVisibility(false)
        setToolbarTitle(true) // hide the toolbar

        val etPhone = findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etPhone)
        etPhone.filters = arrayOf(android.text.InputFilter.LengthFilter(11))
        com.leon.be_nobat.helpers.PhonePasteHelper.attach(findViewById(R.id.tilPhone), etPhone)

        findViewById<android.widget.ImageButton>(R.id.btnBack).setOnClickListener { onBackPressedDispatcher.onBackPressed() }

        findViewById<com.google.android.material.button.MaterialButton>(R.id.btnRegister).setOnClickListener {
            val name = findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etDisplayName).text.toString()
            val email = findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etEmail).text.toString()
            val phone = findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etPhone).text.toString()
            val pass = findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etPassword).text.toString()
            val inviteCode = findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etInviteCode).text?.toString()
            viewModel.register(name, email, phone, pass, inviteCode)
        }

        findViewById<com.google.android.material.button.MaterialButton>(R.id.btnGoLogin).setOnClickListener {
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
        }
    }

    override fun observeViewModel() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { state ->
                    when (state) {
                        is RegisterUiState.Idle -> Unit
                        is RegisterUiState.Loading -> {
                            findViewById<com.google.android.material.button.MaterialButton>(R.id.btnRegister).apply {
                                text = getString(R.string.registering)
                                enabled(false)
                            }
                            findViewById<android.widget.TextView>(R.id.tvError).isVisible = false
                        }
                        is RegisterUiState.Success -> routeAfterRegister(state.session.user)
                        is RegisterUiState.Error -> {
                            findViewById<com.google.android.material.button.MaterialButton>(R.id.btnRegister).apply {
                                text = getString(R.string.register)
                                enabled(true)
                            }
                            val errView = findViewById<android.widget.TextView>(R.id.tvError)
                            errView.isVisible = true
                            errView.text = when (val err = state.error as? AuthException) {
                                AuthException.InvalidDisplayName -> getString(R.string.error_name_phone_required)
                                AuthException.InvalidPhone -> getString(R.string.error_phone_invalid)
                                AuthException.InvalidEmail -> getString(R.string.error_invalid_email)
                                is AuthException.InvalidInput -> err.message.ifBlank { getString(R.string.error_generic) }
                                AuthException.InvalidIdentifier -> getString(R.string.error_phone_invalid)
                                AuthException.EmptyPassword -> getString(R.string.error_empty_password)
                                AuthException.DuplicateEmail -> getString(R.string.error_duplicate_email)
                                AuthException.DuplicatePhone -> getString(R.string.error_duplicate_phone)
                                AuthException.WeakPassword -> getString(R.string.error_weak_password)
                                AuthException.TooManyRequests -> getString(R.string.error_too_many_requests)
                                AuthException.NetworkUnavailable -> getString(R.string.error_network_unavailable)
                                AuthException.RequestTimedOut -> getString(R.string.error_request_timed_out)
                                AuthException.ServiceUnavailable -> getString(R.string.error_service_unavailable)
                                else -> state.error.message ?: getString(R.string.unexpected_error)
                            }
                            viewModel.reset()
                        }
                    }
                }
            }
        }
    }

    private fun com.google.android.material.button.MaterialButton.enabled(value: Boolean) {
        isEnabled = value
    }

    private fun routeAfterRegister(user: com.leon.be_nobat.domain.model.User) {
        val intent = Intent(this, ProfileActivity::class.java).apply {
            putExtra(ProfileActivity.EXTRA_JUST_REGISTERED, true)
            putExtra(ProfileActivity.EXTRA_REGISTERED_NAME, user.displayName)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        startActivity(intent)
        finishAffinity()
    }
}
