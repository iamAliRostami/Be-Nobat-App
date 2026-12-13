package com.leon.be_nobat.ui.activities

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.tabs.TabLayout
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.leon.be_nobat.R
import com.leon.be_nobat.databinding.ItemAdminAppointmentBinding
import com.leon.be_nobat.domain.model.ManagementUser
import com.leon.be_nobat.domain.model.ManagementUserInput
import com.leon.be_nobat.domain.model.PasswordResetRequest
import com.leon.be_nobat.helpers.AdminFormDialog
import com.leon.be_nobat.helpers.BaseActivity
import com.leon.be_nobat.helpers.JalaliDateHelper
import com.leon.be_nobat.helpers.PersianUtils
import com.leon.be_nobat.helpers.StatusBadgeHelper
import com.leon.be_nobat.ui.adapters.BaseAdminAdapter
import com.leon.be_nobat.ui.adapters.simpleDiff
import com.leon.be_nobat.ui.adapters.AdminViewHolder
import com.leon.be_nobat.ui.view_models.platform.PlatformAccessUiState
import com.leon.be_nobat.ui.view_models.platform.PlatformAccessViewModel
import kotlinx.coroutines.launch
import org.koin.androidx.viewmodel.ext.android.viewModel

class PlatformAccessActivity : BaseActivity() {
    override val layoutResourceId: Int = R.layout.activity_admin_list

    private val viewModel: PlatformAccessViewModel by viewModel()
    private lateinit var adapter: UsersAdapter
    private lateinit var resetAdapter: ResetRequestsAdapter
    private lateinit var recyclerView: RecyclerView
    private lateinit var statusTabs: TabLayout
    private lateinit var swipeRefresh: SwipeRefreshLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requirePlatformAdminPermission()
    }

    private fun processPasswordSms() {
        if (viewModel.passwordSms.value == null) return
        sendPasswordSms()
    }

    private fun sendPasswordSms() {
        // Consume before SMS app handoff to avoid prompting again after Activity recreation.
        val pending = viewModel.takePasswordSms() ?: return
        val result = com.leon.be_nobat.notifications.DeviceSms.send(this, pending.phoneNumber, pending.body(), getString(R.string.platform_access_sms_action_reset))
        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.platform_access_temp_password_title))
            .setMessage("$result\n\n${getString(R.string.temporary_password, pending.password)}")
            .setPositiveButton(R.string.action_close, null)
            .show()
    }

    override fun setupViews() {
        setupAdminHeader(getString(R.string.platform_access), currentMenuItemId = R.id.drawer_platform_access)

        swipeRefresh = findViewById(R.id.swipeRefresh)
        swipeRefresh.setOnRefreshListener { viewModel.load() }

        // Setup Tabs (همه، مشتریان، مدیران، پرسنل، درخواست‌های ریست رمز، غیرفعال)
        statusTabs = findViewById(R.id.statusTabs)
        statusTabs.isVisible = true
        statusTabs.removeAllTabs()
        val userTabs = listOf(
            "" to getString(R.string.tab_users_all),
            "Customer" to getString(R.string.tab_users_customers),
            "Manager" to getString(R.string.tab_users_managers),
            "Staff" to getString(R.string.tab_users_staff),
            PlatformAccessViewModel.TAB_PASSWORD_RESETS to getString(R.string.tab_users_password_resets),
            "Inactive" to getString(R.string.status_inactive),
        )
        userTabs.forEach { (key, label) ->
            statusTabs.addTab(statusTabs.newTab().setText(label).also { it.tag = key })
        }
        val currentTab = viewModel.state.value.selectedTab
        val initialTabIndex = userTabs.indexOfFirst { it.first == currentTab }
        if (initialTabIndex > 0) {
            statusTabs.getTabAt(initialTabIndex)?.select()
        }
        statusTabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                val key = (tab.tag as? String).orEmpty()
                viewModel.setSelectedTab(key)
            }
            override fun onTabUnselected(tab: TabLayout.Tab?) {}
            override fun onTabReselected(tab: TabLayout.Tab?) {}
        })

        // Setup Search
        findViewById<TextInputLayout>(R.id.adminSearchLayout)?.apply {
            isVisible = true
            findViewById<TextInputEditText>(R.id.adminSearchInput)?.apply {
                hint = getString(R.string.search_users_hint)
                setText(viewModel.state.value.searchQuery)
                doAfterTextChanged { text ->
                    viewModel.setQuery(text?.toString().orEmpty())
                }
                setOnEditorActionListener { v, actionId, _ ->
                    if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                        imm?.hideSoftInputFromWindow(v.windowToken, 0)
                        true
                    } else false
                }
            }
        }

        adapter = UsersAdapter(
            onToggleActive = { user -> viewModel.toggleActive(user.id, !user.active) },
            onSetRole = { user -> showRoleDialog(user) },
            onResetPassword = { user -> viewModel.resetPassword(user.id) },
        )
        resetAdapter = ResetRequestsAdapter(
            onResolve = { req -> viewModel.resolveResetRequest(req.id) },
            onReject = { req -> viewModel.rejectResetRequest(req.id) },
        )
        recyclerView = findViewById<RecyclerView>(R.id.list).apply {
            layoutManager = LinearLayoutManager(this@PlatformAccessActivity)
            this.adapter = this@PlatformAccessActivity.adapter
        }

        findViewById<com.google.android.material.floatingactionbutton.FloatingActionButton>(R.id.fabAdd).apply {
            visibility = View.VISIBLE
            setOnClickListener { showCreateUserDialog() }
        }
    }

    private fun showCreateUserDialog() {
        val roleOptions = listOf(
            AdminFormDialog.DropdownOption("Customer", getString(R.string.role_customer)),
            AdminFormDialog.DropdownOption("PlatformAdmin", getString(R.string.role_platform_admin)),
        )
        AdminFormDialog.Builder(this)
            .setTitle(getString(R.string.form_create_user_title))
            .field(getString(R.string.form_label_name))
            .field(getString(R.string.form_label_phone), inputType = android.text.InputType.TYPE_CLASS_PHONE)
            .field(getString(R.string.form_label_email), inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
            .dropdownField(getString(R.string.form_label_role), roleOptions, default = "Customer")
            .onSubmit { values ->
                val name = values.getOrNull(0).orEmpty()
                val phone = values.getOrNull(1).orEmpty()
                val email = values.getOrNull(2).orEmpty()
                val role = values.getOrNull(3).orEmpty().ifBlank { "Customer" }
                if (name.isBlank() || phone.isBlank()) {
                    Snackbar.make(findViewById(R.id.swipeRefresh), R.string.msg_invalid_input, Snackbar.LENGTH_SHORT).show()
                    return@onSubmit
                }
                viewModel.createUser(ManagementUserInput(
                    displayName = name,
                    email = email.ifBlank { "" },
                    phoneNumber = phone,
                    role = role,
                ))
            }
            .show()
    }

    private fun showRoleDialog(user: ManagementUser) {
        val roles = listOf("Customer", "PlatformAdmin")
        val labels = roles.map { if (it == "Customer") getString(R.string.role_customer) else getString(R.string.role_platform_admin) }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.platform_access)
            .setItems(labels) { _, which ->
                viewModel.setRole(user.id, roles[which])
            }
            .show()
    }

    override fun observeViewModel() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.passwordSms.collect { processPasswordSms() } }
                viewModel.state.collect { render(it) }
            }
        }
    }

    private fun render(state: PlatformAccessUiState) {
        swipeRefresh.isRefreshing = state.loading
        val isResetTab = state.selectedTab == PlatformAccessViewModel.TAB_PASSWORD_RESETS
        if (isResetTab) {
            if (recyclerView.adapter !== resetAdapter) recyclerView.adapter = resetAdapter
            resetAdapter.submitList(state.filteredResetRequests)
            findViewById<android.widget.ProgressBar>(R.id.loadingProgress).isVisible = state.loading && state.filteredResetRequests.isEmpty()
            findViewById<android.widget.TextView>(R.id.emptyStateText).isVisible = !state.loading && state.filteredResetRequests.isEmpty()
        } else {
            if (recyclerView.adapter !== adapter) recyclerView.adapter = adapter
            adapter.submitList(state.filteredItems)
            findViewById<android.widget.ProgressBar>(R.id.loadingProgress).isVisible = state.loading && state.items.isEmpty()
            findViewById<android.widget.TextView>(R.id.emptyStateText).isVisible = !state.loading && state.filteredItems.isEmpty()
        }

        for (i in 0 until statusTabs.tabCount) {
            val tab = statusTabs.getTabAt(i)
            if (tab?.tag == PlatformAccessViewModel.TAB_PASSWORD_RESETS) {
                if (state.pendingResetCount > 0) {
                    tab.orCreateBadge.apply {
                        number = state.pendingResetCount
                        isVisible = true
                    }
                } else {
                    tab.removeBadge()
                }
                break
            }
        }

        renderAdminError(state.error) { viewModel.load() }

        if (state.message == "reset_rejected") {
            Snackbar.make(swipeRefresh, R.string.password_reset_rejected_msg, Snackbar.LENGTH_SHORT).show()
            viewModel.clearMessage()
        }

        state.temporaryPassword?.takeIf { state.message != "reset_done" }?.let { pwd ->
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.platform_access_temp_password_title)
                .setMessage(getString(R.string.temporary_password, pwd))
                .setPositiveButton(R.string.action_close) { _, _ -> viewModel.clearMessage() }
                .show()
        }
        state.error?.let {
            val formatted = com.leon.be_nobat.helpers.ErrorFormatter.resolve(this, it)
            val snackbar = Snackbar.make(swipeRefresh, formatted.description, Snackbar.LENGTH_LONG)
            if (formatted.isAuthError) {
                snackbar.setAction(R.string.action_login_again) {
                    val intent = Intent(this, LoginActivity::class.java).apply {
                        putExtra(LoginActivity.EXTRA_RETURN_TARGET, this@PlatformAccessActivity::class.java.name)
                    }
                    startActivity(intent)
                }
            }
            snackbar.show()
        }
    }

    private class UsersAdapter(
        private val onToggleActive: (ManagementUser) -> Unit,
        private val onSetRole: (ManagementUser) -> Unit,
        private val onResetPassword: (ManagementUser) -> Unit,
    ) : BaseAdminAdapter<ManagementUser>(simpleDiff({ a, b -> a.id == b.id }, { a, b -> a == b })) {
        override fun bindHolder(holder: AdminViewHolder, item: ManagementUser) {
            holder.binding.apply {
                com.leon.be_nobat.helpers.StatusBadgeHelper.applyActiveStatusIndicator(viewStatusIndicator, item.active)
                tvTitle.text = item.displayName
                val phoneFormatted = item.phoneNumber?.takeIf { it.isNotBlank() }?.let { "☎ ${com.leon.be_nobat.helpers.PersianUtils.toPersianDigits(it)}" }
                val emailFormatted = item.email?.takeIf { it.isNotBlank() }?.let { "✉ $it" }
                val contact = phoneFormatted ?: emailFormatted
                tvSubtitle.text = contact.orEmpty()
                tvSubtitle.isVisible = !contact.isNullOrBlank()

                val localizedRoles = item.roles.map { role ->
                    when (role) {
                        "Customer" -> root.context.getString(R.string.role_customer)
                        "PlatformAdmin" -> root.context.getString(R.string.role_platform_admin)
                        "Owner", "Manager" -> root.context.getString(R.string.role_manager)
                        "Staff" -> root.context.getString(R.string.role_staff)
                        else -> role
                    }
                }.joinToString("، ")
                tvBody.text = "${root.context.getString(R.string.form_label_role)}: $localizedRoles"
                com.leon.be_nobat.helpers.StatusBadgeHelper.applyActiveStatus(tvStatus, item.active)
                btnAction1.text = if (item.active) root.context.getString(R.string.set_inactive) else root.context.getString(R.string.set_active)
                btnAction2.text = root.context.getString(R.string.reset_password)
                btnAction1.setOnClickListener { onToggleActive(item) }
                btnAction2.setOnClickListener { onResetPassword(item) }
                root.setOnClickListener { onSetRole(item) }
                root.setOnLongClickListener { onSetRole(item); true }
            }
        }
    }

    private class ResetRequestsAdapter(
        private val onResolve: (PasswordResetRequest) -> Unit,
        private val onReject: (PasswordResetRequest) -> Unit,
    ) : BaseAdminAdapter<PasswordResetRequest>(simpleDiff({ a, b -> a.id == b.id }, { a, b -> a == b })) {
        override fun bindHolder(holder: AdminViewHolder, item: PasswordResetRequest) {
            holder.binding.apply {
                val ctx = root.context
                val isPending = item.status.equals("Pending", ignoreCase = true)
                val isResolved = item.status.equals("Resolved", ignoreCase = true)
                val (statusLabel, badgeStyle) = when {
                    isPending -> ctx.getString(R.string.password_reset_status_pending) to StatusBadgeHelper.BadgeStyle.PENDING
                    isResolved -> ctx.getString(R.string.password_reset_status_resolved) to StatusBadgeHelper.BadgeStyle.CONFIRMED
                    else -> ctx.getString(R.string.password_reset_status_rejected) to StatusBadgeHelper.BadgeStyle.CANCELLED
                }
                StatusBadgeHelper.applyAppointmentStatusIndicator(
                    viewStatusIndicator,
                    if (isPending) "Pending" else if (isResolved) "Confirmed" else "Cancelled",
                )
                tvStatus.text = statusLabel
                StatusBadgeHelper.applyBadgeStyle(tvStatus, badgeStyle)

                tvTitle.text = item.userDisplayName?.takeIf { it.isNotBlank() }
                    ?: ctx.getString(R.string.password_reset_unknown_user)

                val contact = item.contactInfo?.takeIf { it.isNotBlank() } ?: item.identifier
                val subtitleLines = buildList {
                    if (item.identifier.isNotBlank()) add(item.identifier)
                    add("☎ اطلاعات تماس: ${PersianUtils.toPersianDigits(contact)}")
                }
                tvSubtitle.text = subtitleLines.joinToString("\n")
                tvSubtitle.isVisible = true

                val createdJalali = item.createdAt.takeIf { it.isNotBlank() }?.let { JalaliDateHelper.formatIsoToJalali(it) } ?: item.createdAt
                val bodyLines = mutableListOf("⏱ زمان ثبت: ${PersianUtils.toPersianDigits(createdJalali)}")
                item.resolvedAt?.takeIf { it.isNotBlank() }?.let { resolvedIso ->
                    val resolvedJalali = JalaliDateHelper.formatIsoToJalali(resolvedIso)
                    val noteSuffix = item.adminNote?.takeIf { it.isNotBlank() }?.let { " — $it" }.orEmpty()
                    bodyLines.add("✓ زمان بررسی: ${PersianUtils.toPersianDigits(resolvedJalali)}$noteSuffix")
                }
                tvBody.text = bodyLines.joinToString("\n")
                tvBody.isVisible = true

                actionRow.isVisible = isPending
                if (isPending) {
                    btnAction1.text = ctx.getString(R.string.password_reset_reject_btn)
                    btnAction2.text = ctx.getString(R.string.password_reset_approve_btn)
                    btnAction1.setOnClickListener { onReject(item) }
                    btnAction2.setOnClickListener { onResolve(item) }
                }
            }
        }
    }
}
