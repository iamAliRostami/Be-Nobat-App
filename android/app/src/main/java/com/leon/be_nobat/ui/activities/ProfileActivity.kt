package com.leon.be_nobat.ui.activities

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.core.view.isVisible
import coil.load
import android.widget.ArrayAdapter
import android.widget.Spinner
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import com.leon.be_nobat.R
import com.leon.be_nobat.data.local.TokenManager
import com.leon.be_nobat.data.remote.BeNobatApiConfig
import com.leon.be_nobat.domain.model.BusinessRequest
import com.leon.be_nobat.domain.model.BusinessRequestInput
import com.leon.be_nobat.helpers.BaseActivity
import com.leon.be_nobat.ui.view_models.ProfileUiState
import com.leon.be_nobat.ui.view_models.ProfileViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel
import java.io.ByteArrayOutputStream

class ProfileActivity : BaseActivity() {
    override val layoutResourceId: Int = R.layout.activity_profile
    override val applyBottomInsetsOnRoot: Boolean = false

    private val viewModel: ProfileViewModel by viewModel()

    private val cropImageLauncher = registerForActivityResult(ImageCropContract()) { croppedUri: Uri? -> if (croppedUri != null) uploadAvatarFromUri(croppedUri) }
    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            cropImageLauncher.launch(ImageCropRequest(uri, aspectRatio = 1f))
        }
    }

    private val upgradeLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        viewModel.refreshProfileStatus()
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshProfileStatus()
    }

    private val tokenManager: TokenManager by inject()

    companion object {
        const val EXTRA_JUST_REGISTERED = "extra_just_registered"
        const val EXTRA_REGISTERED_NAME = "extra_registered_name"
    }

    override fun setupViews() {
        setupMainHeader(getString(R.string.profile_title))

        if (intent.getBooleanExtra(EXTRA_JUST_REGISTERED, false)) {
            val cardWelcome = findViewById<com.google.android.material.card.MaterialCardView>(R.id.cardWelcomeRegister)
            val tvWelcomeMessage = findViewById<android.widget.TextView>(R.id.tvWelcomeMessage)
            val name = intent.getStringExtra(EXTRA_REGISTERED_NAME).orEmpty()
            cardWelcome?.isVisible = true
            tvWelcomeMessage?.text = if (name.isNotBlank()) {
                getString(R.string.welcome_registered_user, name)
            } else {
                getString(R.string.welcome_registered_default)
            }
            findViewById<android.widget.ImageButton>(R.id.btnCloseWelcome)?.setOnClickListener {
                cardWelcome?.isVisible = false
            }
        }

        lifecycleScope.launch {
            if (tokenManager.currentSession() == null) {
                val intent = Intent(this@ProfileActivity, LoginActivity::class.java).apply {
                    putExtra(LoginActivity.EXTRA_RETURN_TARGET, ProfileActivity::class.java.name)
                }
                startActivity(intent)
                finish()
                return@launch
            }
        }

        findViewById<View>(R.id.avatarCard)?.setOnClickListener {
            pickImageLauncher.launch("image/*")
        }

        findViewById<com.google.android.material.button.MaterialButton>(R.id.btnUploadAvatar).setOnClickListener {
            pickImageLauncher.launch("image/*")
        }

        findViewById<com.google.android.material.button.MaterialButton>(R.id.btnRemoveAvatar).setOnClickListener {
            viewModel.deleteAvatar()
        }

        com.leon.be_nobat.helpers.PhonePasteHelper.attach(
            findViewById(R.id.tilPhone),
            findViewById(R.id.etPhone),
        )

        findViewById<com.google.android.material.button.MaterialButton>(R.id.btnSaveProfile).setOnClickListener {
            val name = findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etDisplayName).text.toString()
            val phone = findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etPhone).text.toString()
            viewModel.setDisplayName(name)
            viewModel.setPhoneNumber(phone)
            viewModel.saveProfile()
        }

        findViewById<com.google.android.material.button.MaterialButton>(R.id.btnChangePassword).setOnClickListener {
            val current = findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etCurrentPassword).text.toString()
            val new = findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etNewPassword).text.toString()
            viewModel.changePassword(current, new)
        }

        findViewById<com.google.android.material.button.MaterialButton>(R.id.btnChangeEmail).setOnClickListener {
            val current = findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etCurrentPassword).text.toString()
            val email = findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etNewEmail).text.toString()
            viewModel.changeEmail(email, current)
        }

        findViewById<com.google.android.material.button.MaterialButton>(R.id.btnAddAccount)?.setOnClickListener {
            val intent = Intent(this, LoginActivity::class.java).apply {
                putExtra(LoginActivity.EXTRA_ADD_ACCOUNT, true)
            }
            startActivity(intent)
        }

        findViewById<com.google.android.material.button.MaterialButton>(R.id.btnLogout).setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.logout_confirm_title)
                .setMessage(R.string.logout_confirm_message)
                .setPositiveButton(R.string.logout_confirm_positive) { _, _ ->
                    lifecycleScope.launch {
                        val current = tokenManager.user.first()
                        val remaining = if (current != null) tokenManager.removeAccount(current.id) else null
                        if (remaining == null) {
                            val intent = Intent(this@ProfileActivity, StartActivity::class.java).apply {
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                            }
                            startActivity(intent)
                            finishAffinity()
                        } else {
                            val target = if (remaining.user.isStaff) {
                                Intent(this@ProfileActivity, AdminHomeActivity::class.java)
                            } else {
                                Intent(this@ProfileActivity, HomeActivity::class.java)
                            }
                            target.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                            startActivity(target)
                            finishAffinity()
                        }
                    }
                }
                .setNegativeButton(R.string.action_cancel, null)
                .show()
        }

        val btnResetDemo = findViewById<com.google.android.material.button.MaterialButton>(R.id.btnResetDemo)
        if (com.leon.be_nobat.BuildConfig.DEMO_MODE) {
            btnResetDemo?.visibility = View.VISIBLE
            btnResetDemo?.setOnClickListener {
                androidx.appcompat.app.AlertDialog.Builder(this)
                    .setTitle(R.string.demo_reset_positive)
                    .setMessage(R.string.demo_reset_confirm_msg)
                    .setNegativeButton(R.string.action_cancel, null)
                    .setPositiveButton(R.string.demo_reset_positive) { _, _ ->
                        lifecycleScope.launch {
                            runCatching {
                                org.koin.java.KoinJavaComponent.get<com.leon.be_nobat.data.demo.DemoDataStore>(com.leon.be_nobat.data.demo.DemoDataStore::class.java).resetToSeed()
                            }.onSuccess {
                                showToast(getString(R.string.demo_reset_success), isLong = true)
                                viewModel.load()
                            }.onFailure { err ->
                                showToast(err.message ?: "", isLong = true)
                            }
                        }
                    }.show()
            }
        } else {
            btnResetDemo?.visibility = View.GONE
        }

        val bottomNav = findViewById<BottomNavigationView>(R.id.bottomNav)
        bottomNav.setOnItemSelectedListener(BottomNavigationView.OnNavigationItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_home -> { startActivity(Intent(this, HomeActivity::class.java)); finish(); true }
                R.id.nav_appointments -> { startActivity(Intent(this, AppointmentsActivity::class.java)); finish(); true }
                R.id.nav_favorites -> { startActivity(Intent(this, FavoritesActivity::class.java)); finish(); true }
                R.id.nav_profile -> { true }
                else -> false
            }
        })
        bottomNav.selectedItemId = R.id.nav_profile
    }

    override fun observeViewModel() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { render(it) }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                tokenManager.accounts.collect { accountsList ->
                    renderAccounts(accountsList)
                }
            }
        }
    }

    private fun renderAccounts(accounts: List<com.leon.be_nobat.domain.model.SavedAccount>) {
        val container = findViewById<android.widget.LinearLayout>(R.id.layoutAccountsList) ?: return
        container.removeAllViews()
        val currentUserId = viewModel.state.value.user?.id

        for (acc in accounts) {
            val itemView = layoutInflater.inflate(R.layout.item_saved_account, container, false)
            val tvName = itemView.findViewById<android.widget.TextView>(R.id.tvAccountName)
            val tvPhone = itemView.findViewById<android.widget.TextView>(R.id.tvAccountPhone)
            val tvBadge = itemView.findViewById<android.widget.TextView>(R.id.tvActiveBadge)
            val ivCheck = itemView.findViewById<android.widget.ImageView>(R.id.ivActiveCheck)
            val btnRemove = itemView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnRemoveAccount)
            val ivAvatar = itemView.findViewById<android.widget.ImageView>(R.id.ivAccountAvatar)

            val u = acc.session.user
            tvName.text = u.displayName.ifBlank { u.email ?: u.phoneNumber ?: "-" }
            tvPhone.text = u.phoneNumber ?: u.email ?: ""

            val isActive = u.id == currentUserId
            tvBadge.isVisible = isActive
            ivCheck.isVisible = isActive

            val card = itemView.findViewById<com.google.android.material.card.MaterialCardView>(R.id.cardAccountItem)
            if (isActive) {
                card.strokeColor = getColor(R.color.colorPrimary)
                card.strokeWidth = (2 * resources.displayMetrics.density).toInt()
            }

            val avatarUrl = u.avatarUrl
            if (!avatarUrl.isNullOrBlank()) {
                val fullUrl = BeNobatApiConfig.resolveMediaUrl(avatarUrl)
                ivAvatar.load(fullUrl) {
                    crossfade(true)
                    placeholder(R.drawable.ic_person)
                    error(R.drawable.ic_person)
                }
            } else {
                ivAvatar.setImageResource(R.drawable.ic_person)
            }

            itemView.setOnClickListener {
                if (!isActive) {
                    lifecycleScope.launch {
                        val ok = tokenManager.switchAccount(u.id)
                        if (ok) {
                            showToast(getString(R.string.account_switch_success, u.displayName))
                            val target = if (u.isStaff) {
                                Intent(this@ProfileActivity, AdminHomeActivity::class.java)
                            } else {
                                Intent(this@ProfileActivity, HomeActivity::class.java)
                            }
                            target.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                            startActivity(target)
                            finishAffinity()
                        }
                    }
                }
            }

            btnRemove.setOnClickListener {
                MaterialAlertDialogBuilder(this@ProfileActivity)
                    .setTitle(R.string.account_remove_confirm_title)
                    .setMessage(getString(R.string.account_remove_confirm_message, u.displayName))
                    .setPositiveButton(R.string.action_delete) { _, _ ->
                        lifecycleScope.launch {
                            val remaining = tokenManager.removeAccount(u.id)
                            showToast(getString(R.string.account_removed))
                            if (remaining == null) {
                                val intent = Intent(this@ProfileActivity, StartActivity::class.java).apply {
                                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                                }
                                startActivity(intent)
                                finishAffinity()
                            } else if (isActive) {
                                val target = if (remaining.user.isStaff) {
                                    Intent(this@ProfileActivity, AdminHomeActivity::class.java)
                                } else {
                                    Intent(this@ProfileActivity, HomeActivity::class.java)
                                }
                                target.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                                startActivity(target)
                                finishAffinity()
                            }
                        }
                    }
                    .setNegativeButton(R.string.action_cancel, null)
                    .show()
            }

            container.addView(itemView)
        }
    }

    private fun render(state: ProfileUiState) {
        val user = state.user
        if (user != null) {
            findViewById<android.widget.TextView>(R.id.tvDisplayName).text = user.displayName
            findViewById<android.widget.TextView>(R.id.tvEmail).text = user.email ?: ""
            findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etDisplayName).setText(state.displayName)
            findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etPhone).setText(state.phoneNumber)
        }
        val avatar = findViewById<android.widget.ImageView>(R.id.ivAvatar)
        val avatarUrl = state.avatarUrl
        val resolvedAvatarSource = when {
            avatarUrl.isNullOrBlank() -> null
            avatarUrl.startsWith("data:image/") -> avatarUrl
            else -> BeNobatApiConfig.resolveMediaUrl(avatarUrl)
        }
        findViewById<View>(R.id.avatarCard)?.setOnClickListener {
            if (resolvedAvatarSource != null) {
                ImageViewerActivity.open(this, resolvedAvatarSource, state.displayName)
            } else {
                pickImageLauncher.launch("image/*")
            }
        }
        if (avatarUrl.isNullOrBlank()) {
            avatar.setImageResource(R.drawable.ic_person)
        } else if (avatarUrl.startsWith("data:image/")) {
            val bitmap = runCatching {
                val encoded = avatarUrl.substringAfter("base64,")
                val bytes = Base64.decode(encoded, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }.getOrNull()
            if (bitmap != null) {
                avatar.setPadding(0, 0, 0, 0)
                avatar.imageTintList = null
                avatar.scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
                avatar.setImageBitmap(bitmap)
            } else {
                avatar.setImageResource(R.drawable.ic_person)
            }
        } else {
            val fullUrl = BeNobatApiConfig.resolveMediaUrl(avatarUrl)
            avatar.setPadding(0, 0, 0, 0)
            avatar.imageTintList = null
            avatar.scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
            avatar.load(fullUrl) {
                crossfade(true)
                placeholder(R.drawable.ic_person)
                error(R.drawable.ic_person)
                listener(
                    onSuccess = { _, _ ->
                        avatar.setPadding(0, 0, 0, 0)
                        avatar.imageTintList = null
                        avatar.scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
                    },
                    onError = { _, result ->
                        android.util.Log.e("ProfileActivity", "Failed loading avatar: ${result.throwable.message}")
                    }
                )
            }
        }
        // Avatar upload/remove button states
        val btnUpload = findViewById<com.google.android.material.button.MaterialButton>(R.id.btnUploadAvatar)
        val btnRemove = findViewById<com.google.android.material.button.MaterialButton>(R.id.btnRemoveAvatar)

        val hasAvatar = !state.avatarUrl.isNullOrBlank()
        btnUpload.isEnabled = !state.uploadingAvatar
        btnUpload.text = when {
            state.uploadingAvatar -> getString(R.string.saving)
            hasAvatar -> getString(R.string.change_avatar)
            else -> getString(R.string.upload_avatar)
        }
        btnRemove.isEnabled = !state.uploadingAvatar
        btnRemove.isVisible = hasAvatar
        // Save button state
        findViewById<com.google.android.material.button.MaterialButton>(R.id.btnSaveProfile).let {
            it.text = if (state.savingProfile) getString(R.string.saving) else getString(R.string.save)
            it.isEnabled = !state.savingProfile
        }
        findViewById<com.google.android.material.button.MaterialButton>(R.id.btnChangePassword).let {
            it.text = if (state.changingPassword) getString(R.string.saving) else getString(R.string.change_password)
            it.isEnabled = !state.changingPassword
        }
        findViewById<com.google.android.material.button.MaterialButton>(R.id.btnChangeEmail).let {
            it.text = if (state.changingEmail) getString(R.string.saving) else getString(R.string.change_email)
            it.isEnabled = !state.changingEmail
        }
        // Business Upgrade / Request card
        renderBusinessCard(state)

        // Messages
        state.message?.let { msg ->
            val resId = when (msg) {
                "saved" -> R.string.saved
                "password_changed" -> R.string.password_changed
                "email_changed" -> R.string.email_changed
                "avatar_updated" -> R.string.avatar_updated
                "avatar_removed" -> R.string.avatar_removed
                "business_request_submitted" -> R.string.business_request_submitted_success
                else -> null
            }
            resId?.let { Snackbar.make(findViewById(R.id.scrollView), getString(it), Snackbar.LENGTH_LONG).show() }
            viewModel.clearMessages()
        }
        state.error?.let { err ->
            Snackbar.make(findViewById(R.id.scrollView), err, Snackbar.LENGTH_LONG).show()
            viewModel.clearMessages()
        }
    }

    private fun renderBusinessCard(state: ProfileUiState) {
        val user = state.user
        val cardBusiness = findViewById<View>(R.id.cardBusinessUpgrade)
        val ivIcon = findViewById<android.widget.ImageView>(R.id.ivBusinessStatusIcon) ?: return
        val tvTitle = findViewById<android.widget.TextView>(R.id.tvBusinessCardTitle) ?: return
        val tvBadge = findViewById<android.widget.TextView>(R.id.tvBusinessCardBadge) ?: return
        val tvDesc = findViewById<android.widget.TextView>(R.id.tvBusinessCardDesc) ?: return
        val tvNote = findViewById<android.widget.TextView>(R.id.tvBusinessCardNote) ?: return
        val btnRequest = findViewById<com.google.android.material.button.MaterialButton>(R.id.btnRequestBusiness) ?: return
        val btnGoAdmin = findViewById<com.google.android.material.button.MaterialButton>(R.id.btnGoToAdminPanel) ?: return

        btnRequest.isEnabled = !state.submittingBusinessRequest

        val roles = user?.roles ?: emptyList()
        val isPlatformAdmin = user?.isPlatformAdmin == true
        val isOwner = roles.contains(com.leon.be_nobat.domain.model.User.ROLE_OWNER)
        val isManager = roles.contains(com.leon.be_nobat.domain.model.User.ROLE_MANAGER)
        val isStaff = user?.isStaff == true
        val isBranchStaffOnly = isStaff && !isOwner && !isManager && !isPlatformAdmin
        val req = state.businessRequest

        when {
            isPlatformAdmin -> {
                ivIcon.setImageResource(R.drawable.ic_platform)
                tvTitle.text = getString(R.string.role_platform_admin)
                tvBadge.visibility = View.VISIBLE
                tvBadge.text = getString(R.string.status_active)
                com.leon.be_nobat.helpers.StatusBadgeHelper.applyBadgeStyle(tvBadge, com.leon.be_nobat.helpers.StatusBadgeHelper.BadgeStyle.COMPLETED)
                tvDesc.text = getString(R.string.profile_manager_active_desc)
                tvNote.visibility = View.GONE
                btnRequest.visibility = View.GONE
                btnGoAdmin.visibility = View.VISIBLE
                btnGoAdmin.text = getString(R.string.nav_admin)
                btnGoAdmin.setOnClickListener {
                    startActivity(Intent(this, AdminHomeActivity::class.java))
                }
                cardBusiness?.setOnClickListener {
                    startActivity(Intent(this, AdminHomeActivity::class.java))
                }
            }
            isOwner -> {
                ivIcon.setImageResource(R.drawable.ic_dashboard)
                tvTitle.text = if (req?.status.equals("Approved", ignoreCase = true)) {
                    getString(R.string.business_request_status_approved)
                } else {
                    getString(R.string.profile_manager_business_title)
                }
                tvBadge.visibility = View.VISIBLE
                tvBadge.text = getString(R.string.status_active)
                com.leon.be_nobat.helpers.StatusBadgeHelper.applyBadgeStyle(tvBadge, com.leon.be_nobat.helpers.StatusBadgeHelper.BadgeStyle.COMPLETED)
                tvDesc.text = getString(R.string.profile_manager_active_desc)
                tvNote.visibility = View.GONE
                btnRequest.visibility = View.GONE
                btnGoAdmin.visibility = View.VISIBLE
                btnGoAdmin.text = getString(R.string.nav_admin)
                btnGoAdmin.setOnClickListener {
                    startActivity(Intent(this, AdminHomeActivity::class.java))
                }
                cardBusiness?.setOnClickListener {
                    startActivity(Intent(this, AdminHomeActivity::class.java))
                }
            }
            isManager -> {
                ivIcon.setImageResource(R.drawable.ic_branch)
                tvTitle.text = getString(R.string.profile_manager_branch_title)
                tvBadge.visibility = View.VISIBLE
                tvBadge.text = getString(R.string.status_active)
                com.leon.be_nobat.helpers.StatusBadgeHelper.applyBadgeStyle(tvBadge, com.leon.be_nobat.helpers.StatusBadgeHelper.BadgeStyle.COMPLETED)
                tvDesc.text = getString(R.string.profile_manager_branch_desc)
                tvNote.visibility = View.GONE
                btnRequest.visibility = View.GONE
                btnGoAdmin.visibility = View.VISIBLE
                btnGoAdmin.text = getString(R.string.nav_admin)
                btnGoAdmin.setOnClickListener {
                    startActivity(Intent(this, AdminHomeActivity::class.java))
                }
                cardBusiness?.setOnClickListener {
                    startActivity(Intent(this, AdminHomeActivity::class.java))
                }
            }
            isBranchStaffOnly -> {
                ivIcon.setImageResource(R.drawable.ic_person)
                tvTitle.text = getString(R.string.profile_staff_active_title)
                tvBadge.visibility = View.VISIBLE
                tvBadge.text = getString(R.string.status_active)
                com.leon.be_nobat.helpers.StatusBadgeHelper.applyBadgeStyle(tvBadge, com.leon.be_nobat.helpers.StatusBadgeHelper.BadgeStyle.COMPLETED)
                tvDesc.text = getString(R.string.profile_staff_active_desc)
                tvNote.visibility = View.GONE
                btnRequest.visibility = View.GONE
                btnGoAdmin.visibility = View.VISIBLE
                btnGoAdmin.text = getString(R.string.nav_admin)
                btnGoAdmin.setOnClickListener {
                    startActivity(Intent(this, AdminHomeActivity::class.java))
                }
                cardBusiness?.setOnClickListener {
                    startActivity(Intent(this, AdminHomeActivity::class.java))
                }
            }
            req?.status.equals("Pending", ignoreCase = true) -> {
                ivIcon.setImageResource(R.drawable.ic_calendar)
                tvTitle.text = getString(R.string.profile_request_business_title, req?.businessName.orEmpty())
                tvBadge.visibility = View.VISIBLE
                tvBadge.text = getString(R.string.platform_tab_pending)
                com.leon.be_nobat.helpers.StatusBadgeHelper.applyBadgeStyle(tvBadge, com.leon.be_nobat.helpers.StatusBadgeHelper.BadgeStyle.PENDING)
                val details = getString(R.string.profile_request_meta_format, req?.category.orEmpty(), req?.city.orEmpty(), req?.firstBranchName.orEmpty())
                tvDesc.text = "${getString(R.string.business_request_status_pending, req?.businessName.orEmpty())}\n$details"
                tvNote.visibility = View.GONE
                btnRequest.visibility = View.VISIBLE
                btnRequest.isEnabled = true
                btnRequest.setIconResource(R.drawable.ic_document)
                if (req?.hasReceipt == true) {
                    btnRequest.text = getString(R.string.profile_pending_view_request)
                } else {
                    btnRequest.text = getString(R.string.profile_pending_attach_receipt)
                }
                btnRequest.setOnClickListener {
                    upgradeLauncher.launch(Intent(this, BusinessUpgradeActivity::class.java))
                }
                btnGoAdmin.visibility = View.GONE
                cardBusiness?.setOnClickListener {
                    upgradeLauncher.launch(Intent(this, BusinessUpgradeActivity::class.java))
                }
            }
            req?.status.equals("Rejected", ignoreCase = true) -> {
                ivIcon.setImageResource(R.drawable.ic_platform)
                tvTitle.text = getString(R.string.business_request_status_rejected)
                tvBadge.visibility = View.VISIBLE
                tvBadge.text = getString(R.string.platform_tab_rejected)
                com.leon.be_nobat.helpers.StatusBadgeHelper.applyBadgeStyle(tvBadge, com.leon.be_nobat.helpers.StatusBadgeHelper.BadgeStyle.CANCELLED)
                tvDesc.text = getString(R.string.profile_request_rejected_info, req?.businessName.orEmpty())
                if (!req?.reviewNote.isNullOrBlank()) {
                    tvNote.visibility = View.VISIBLE
                    tvNote.text = getString(R.string.business_request_review_note, req.reviewNote)
                } else {
                    tvNote.visibility = View.GONE
                }
                btnRequest.visibility = View.VISIBLE
                btnRequest.text = getString(R.string.business_request_resubmit_btn)
                btnRequest.setOnClickListener {
                    upgradeLauncher.launch(Intent(this, BusinessUpgradeActivity::class.java))
                }
                btnGoAdmin.visibility = View.GONE
                cardBusiness?.setOnClickListener {
                    upgradeLauncher.launch(Intent(this, BusinessUpgradeActivity::class.java))
                }
            }
            else -> {
                ivIcon.setImageResource(R.drawable.ic_platform)
                tvTitle.text = getString(R.string.business_upgrade_card_title)
                tvBadge.visibility = View.GONE
                tvDesc.text = getString(R.string.business_upgrade_card_desc)
                tvNote.visibility = View.GONE
                btnRequest.visibility = View.VISIBLE
                btnRequest.text = getString(R.string.business_request_submit_btn)
                btnRequest.setOnClickListener {
                    upgradeLauncher.launch(Intent(this, BusinessUpgradeActivity::class.java))
                }
                btnGoAdmin.visibility = View.GONE
                cardBusiness?.setOnClickListener {
                    upgradeLauncher.launch(Intent(this, BusinessUpgradeActivity::class.java))
                }
            }
        }
    }

    private fun showBusinessRequestDialog(existing: BusinessRequest?) {
        val dialogView = layoutInflater.inflate(R.layout.dialog_business_request, null)
        val etName = dialogView.findViewById<TextInputEditText>(R.id.etReqBusinessName)
        val spCategory = dialogView.findViewById<Spinner>(R.id.spReqCategory)
        val etCity = dialogView.findViewById<TextInputEditText>(R.id.etReqCity)
        val etPhone = dialogView.findViewById<TextInputEditText>(R.id.etReqContactPhone)
        com.leon.be_nobat.helpers.PhonePasteHelper.attach(
            dialogView.findViewById(R.id.tilReqContactPhone),
            etPhone,
        )
        val etBranch = dialogView.findViewById<TextInputEditText>(R.id.etReqFirstBranchName)
        val etAddress = dialogView.findViewById<TextInputEditText>(R.id.etReqFirstBranchAddress)
        val etDesc = dialogView.findViewById<TextInputEditText>(R.id.etReqDescription)
        val btnCancel = dialogView.findViewById<View>(R.id.btnCancelReq)
        val btnSubmit = dialogView.findViewById<View>(R.id.btnSubmitReq)

        val categories = viewModel.state.value.categories.ifEmpty {
            listOf(
                "زیبایی و آرایش", "پیرایش آقایان", "پزشکی", "دندانپزشکی", "فیزیوتراپی و توان‌بخشی",
                "ماساژ و تندرستی", "مشاوره و روان‌شناسی", "ورزش و تناسب اندام", "دامپزشکی",
                "آموزش", "خدمات خودرو", "خدمات منزل", "عمومی"
            )
        }
        val catAdapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, categories).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        spCategory.adapter = catAdapter

        if (existing != null) {
            etName.setText(existing.businessName)
            val catIdx = categories.indexOf(existing.category).takeIf { it >= 0 } ?: 0
            spCategory.setSelection(catIdx)
            etCity.setText(existing.city)
            etPhone.setText(existing.contactPhone)
            etBranch.setText(existing.firstBranchName)
            etAddress.setText(existing.firstBranchAddress)
            etDesc.setText(existing.description)
        } else {
            val userPhone = viewModel.state.value.phoneNumber
            if (userPhone.isNotBlank()) etPhone.setText(userPhone)
        }

        val dialog = MaterialAlertDialogBuilder(this)
            .setView(dialogView)
            .create()

        btnCancel.setOnClickListener { dialog.dismiss() }
        btnSubmit.setOnClickListener {
            val name = etName.text?.toString()?.trim().orEmpty()
            val cat = categories.getOrElse(spCategory.selectedItemPosition) { "عمومی" }
            val city = etCity.text?.toString()?.trim().orEmpty().ifBlank { "تهران" }
            val phone = etPhone.text?.toString()?.trim().orEmpty()
            val branch = etBranch.text?.toString()?.trim().orEmpty().ifBlank { "شعبه مرکزی" }
            val address = etAddress.text?.toString()?.trim().orEmpty()
            val desc = etDesc.text?.toString()?.trim().orEmpty()

            if (name.isBlank()) {
                etName.error = getString(R.string.msg_invalid_input)
                return@setOnClickListener
            }
            if (phone.isBlank()) {
                etPhone.error = getString(R.string.msg_invalid_input)
                return@setOnClickListener
            }
            if (address.isBlank()) {
                etAddress.error = getString(R.string.msg_invalid_input)
                return@setOnClickListener
            }

            viewModel.submitBusinessRequest(
                BusinessRequestInput(
                    businessName = name,
                    category = cat,
                    city = city,
                    description = desc,
                    contactPhone = phone,
                    firstBranchName = branch,
                    firstBranchAddress = address,
                )
            )
            dialog.dismiss()
        }

        dialog.show()
    }

    private fun uploadAvatarFromUri(uri: Uri) {
        try {
            val orientation = try {
                contentResolver.openInputStream(uri)?.use { stream ->
                    ExifInterface(stream).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                } ?: ExifInterface.ORIENTATION_NORMAL
            } catch (_: Exception) {
                ExifInterface.ORIENTATION_NORMAL
            }

            val maxDim = 2048
            val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOptions)
            }

            var sampleSize = 1
            while (boundsOptions.outWidth / sampleSize > maxDim * 2 || boundsOptions.outHeight / sampleSize > maxDim * 2) {
                sampleSize *= 2
            }

            val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val rawBitmap = contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOptions)
            }
            if (rawBitmap == null) {
                Snackbar.make(findViewById(R.id.scrollView), getString(R.string.error_generic), Snackbar.LENGTH_SHORT).show()
                return
            }

            val oriented = rotateBitmapIfRequired(rawBitmap, orientation)

            // Downscale large bitmaps so we stay well under the 2 MiB raw
            // server-side limit even before base64 encoding (which inflates
            // by ~33%). 2048x2048 is a generous max for a profile avatar.
            val scaled = if (oriented.width > maxDim || oriented.height > maxDim) {
                val scale = maxDim.toFloat() / maxOf(oriented.width, oriented.height)
                Bitmap.createScaledBitmap(
                    oriented,
                    (oriented.width * scale).toInt().coerceAtLeast(1),
                    (oriented.height * scale).toInt().coerceAtLeast(1),
                    true,
                ).also { if (it !== oriented) oriented.recycle() }
            } else oriented

            // Encode as JPEG (much smaller than PNG for photo content),
            // then fall back to PNG if JPEG size is unexpectedly large.
            val jpegStream = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 85, jpegStream)
            var bytes = jpegStream.toByteArray()
            var contentType = "image/jpeg"

            // Hard cap at ~1.4 MiB raw so base64 output stays under 2 MiB.
            val maxRaw = 1_400_000
            if (bytes.size > maxRaw) {
                val lowered = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, 60, lowered)
                bytes = lowered.toByteArray()
            }
            // Final fallback: if JPEG is still too big, drop quality to 40.
            if (bytes.size > maxRaw) {
                val last = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, 40, last)
                bytes = last.toByteArray()
            }

            scaled.recycle()
            val base64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
            viewModel.uploadAvatar(contentType, base64)
        } catch (e: Exception) {
            Snackbar.make(findViewById(R.id.scrollView), e.message ?: getString(R.string.error_generic), Snackbar.LENGTH_SHORT).show()
        }
    }

    private fun rotateBitmapIfRequired(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap) {
            bitmap.recycle()
        }
        return rotated
    }
}