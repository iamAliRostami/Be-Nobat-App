package com.leon.be_nobat.ui.activities

import android.content.Context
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
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.tabs.TabLayout
import com.leon.be_nobat.R
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts
import com.leon.be_nobat.domain.model.ManagementBranch
import com.leon.be_nobat.domain.repository.ManagementRepository
import com.leon.be_nobat.helpers.BranchPaymentReceiptHelper
import org.koin.android.ext.android.inject
import com.leon.be_nobat.helpers.BaseActivity
import com.leon.be_nobat.helpers.PersianUtils
import com.leon.be_nobat.ui.adapters.BaseAdminAdapter
import com.leon.be_nobat.ui.adapters.simpleDiff
import com.leon.be_nobat.ui.adapters.AdminViewHolder
import com.leon.be_nobat.ui.view_models.admin.AdminBranchesUiState
import com.leon.be_nobat.ui.view_models.admin.AdminBranchesViewModel
import kotlinx.coroutines.launch
import org.koin.androidx.viewmodel.ext.android.viewModel
import java.util.Locale

class AdminBranchesActivity : BaseActivity() {
    override val layoutResourceId: Int = R.layout.activity_admin_list

    private val viewModel: AdminBranchesViewModel by viewModel()
    private val managementRepository: ManagementRepository by inject()
    private lateinit var adapter: BranchesAdapter
    private lateinit var swipeRefresh: SwipeRefreshLayout
    private lateinit var statusTabs: TabLayout

    private var onImagePickedCallback: ((Uri) -> Unit)? = null
    private val pickReceiptLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            onImagePickedCallback?.invoke(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requireBusinessManagementPermission()
        if (savedInstanceState == null && intent.getStringExtra("status") == "pending") {
            viewModel.setSelectedTab("pending")
            statusTabs.post { statusTabs.getTabAt(1)?.select() }
        }
    }

    override fun setupViews() {
        val isPendingFilter = intent.getStringExtra("status") == "pending"
        val headerTitle = if (isPendingFilter) getString(R.string.drawer_platform_branch_requests) else getString(R.string.admin_branches)
        val menuItemId = if (isPendingFilter) R.id.drawer_platform_branch_requests else R.id.drawer_branches
        setupAdminHeader(headerTitle, currentMenuItemId = menuItemId)

        swipeRefresh = findViewById(R.id.swipeRefresh)
        swipeRefresh.setOnRefreshListener { viewModel.load() }

        // Setup Status Tabs (همه، در انتظار تأیید، فعال، غیرفعال)
        statusTabs = findViewById(R.id.statusTabs)
        statusTabs.isVisible = true
        statusTabs.removeAllTabs()
        val branchTabs = listOf(
            "" to getString(R.string.platform_tab_all),
            "pending" to getString(R.string.branch_tab_pending),
            "active" to getString(R.string.status_active),
            "disabled" to getString(R.string.status_inactive),
        )
        branchTabs.forEach { (key, label) ->
            statusTabs.addTab(statusTabs.newTab().setText(label).also { it.tag = key })
        }
        val initialTab = viewModel.state.value.selectedTab.ifBlank {
            if (isPendingFilter) "pending" else ""
        }
        val initialTabIndex = branchTabs.indexOfFirst { it.first == initialTab }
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

        findViewById<com.google.android.material.textfield.TextInputLayout>(R.id.adminSearchLayout)?.isVisible = true
        findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.adminSearchInput)?.apply {
            hint = getString(R.string.branch_search_hint)
            setText(viewModel.state.value.searchQuery)
            doAfterTextChanged { text -> viewModel.setSearchQuery(text?.toString().orEmpty()) }
            setOnEditorActionListener { v, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                    val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                    imm?.hideSoftInputFromWindow(v.windowToken, 0)
                    true
                } else false
            }
        }

        adapter = BranchesAdapter(
            onToggleActive = { branch -> viewModel.toggleActive(branch.id, !branch.active) },
            onEdit = { branch -> showEditBranchDialog(branch) },
            onDelete = { branch -> viewModel.delete(branch.id) },
            onApprove = { branch -> viewModel.approveBranch(branch.id) },
            onShowReceipt = { branch ->
                BranchPaymentReceiptHelper.showReceiptDialog(this, branch, onEditReceipt = {
                    BranchPaymentReceiptHelper.showPaymentAndUploadDialog(
                        activity = this,
                        branch = branch,
                        managementRepository = managementRepository,
                        pickImageLauncher = pickReceiptLauncher,
                        onSelectedUriCallbackSetter = { callback -> onImagePickedCallback = callback },
                        onReceiptUploaded = { viewModel.load() },
                        isPlatformAdmin = adapter.isPlatformAdmin
                    )
                })
            },
            onUploadReceipt = { branch ->
                BranchPaymentReceiptHelper.showPaymentAndUploadDialog(
                    activity = this,
                    branch = branch,
                    managementRepository = managementRepository,
                    pickImageLauncher = pickReceiptLauncher,
                    onSelectedUriCallbackSetter = { callback -> onImagePickedCallback = callback },
                    onReceiptUploaded = { viewModel.load() },
                    isPlatformAdmin = adapter.isPlatformAdmin
                )
            },
        )
        findViewById<RecyclerView>(R.id.list).apply {
            layoutManager = LinearLayoutManager(this@AdminBranchesActivity)
            this.adapter = this@AdminBranchesActivity.adapter
        }

        lifecycleScope.launch {
            adapter.isPlatformAdmin = isPlatformAdmin()
            adapter.notifyDataSetChanged()
        }

        // Show FAB for branches (Owner/Manager/PlatformAdmin only)
        findViewById<com.google.android.material.floatingactionbutton.FloatingActionButton>(R.id.fabAdd).apply {
            visibility = View.VISIBLE
            setOnClickListener { showCreateBranchDialog() }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.load()
    }

    private fun showCreateBranchDialog() {
        startActivity(AdminBranchEditActivity.createIntent(this, null))
    }

    private fun showEditBranchDialog(item: ManagementBranch) {
        startActivity(AdminBranchEditActivity.createIntent(this, item.id))
    }

    override fun observeViewModel() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { render(it) }
            }
        }
    }

    private fun render(state: AdminBranchesUiState) {
        swipeRefresh.isRefreshing = state.loading
        findViewById<android.widget.ProgressBar>(R.id.loadingProgress).isVisible = state.loading && state.items.isEmpty()
        findViewById<android.widget.TextView>(R.id.emptyStateText).isVisible = !state.loading && state.filteredItems.isEmpty()
        renderAdminError(state.error) { viewModel.load() }
        adapter.submitList(state.filteredItems)

        if (statusTabs.tabCount == 4) {
            statusTabs.getTabAt(0)?.text = "${getString(R.string.platform_tab_all)} (${PersianUtils.toPersianDigits(state.allCount)})"
            statusTabs.getTabAt(1)?.text = "${getString(R.string.branch_tab_pending)} (${PersianUtils.toPersianDigits(state.pendingCount)})"
            statusTabs.getTabAt(2)?.text = "${getString(R.string.status_active)} (${PersianUtils.toPersianDigits(state.activeCount)})"
            statusTabs.getTabAt(3)?.text = "${getString(R.string.status_inactive)} (${PersianUtils.toPersianDigits(state.disabledCount)})"
        }

        state.message?.let { msg ->
            if (msg == "branch_approved") {
                Snackbar.make(swipeRefresh, R.string.branch_approved_success, Snackbar.LENGTH_SHORT).show()
                viewModel.clearMessage()
            }
        }
        state.error?.let { Snackbar.make(swipeRefresh, com.leon.be_nobat.helpers.ErrorFormatter.format(this, it), Snackbar.LENGTH_SHORT).show() }
    }

    private class BranchesAdapter(
        private val onToggleActive: (ManagementBranch) -> Unit,
        private val onEdit: (ManagementBranch) -> Unit,
        private val onDelete: (ManagementBranch) -> Unit,
        private val onApprove: (ManagementBranch) -> Unit,
        private val onShowReceipt: (ManagementBranch) -> Unit,
        private val onUploadReceipt: (ManagementBranch) -> Unit,
    ) : BaseAdminAdapter<ManagementBranch>(simpleDiff({ a, b -> a.id == b.id }, { a, b -> a == b })) {
        var isPlatformAdmin: Boolean = false

        override fun bindHolder(holder: AdminViewHolder, item: ManagementBranch) {
            holder.binding.apply {
                tvTitle.text = item.name

                val bizName = item.businessName?.takeIf { it.isNotBlank() } ?: "کسب‌وکار"
                val addr = item.address.trim()
                tvSubtitle.isVisible = true
                tvSubtitle.text = if (addr.isNotEmpty()) "$bizName · $addr 📍" else bizName
                if (addr.isNotEmpty() || (item.latitude != null && item.longitude != null)) {
                    tvSubtitle.setOnClickListener {
                        com.leon.be_nobat.helpers.MapHelper.openNavigation(root.context, item.latitude, item.longitude, item.name, item.address)
                    }
                } else {
                    tvSubtitle.setOnClickListener(null)
                }

                val openStr = PersianUtils.toPersianDigits("%02d:00".format(Locale.US, item.openHour))
                val closeStr = PersianUtils.toPersianDigits("%02d:00".format(Locale.US, item.closeHour))
                val hoursText = item.weeklyHours?.let {
                    val daysCount = it.map { range -> range.dayOfWeek }.distinct().size
                    "${PersianUtils.toPersianDigits(daysCount.toString())} روز فعال، ${PersianUtils.toPersianDigits(it.size.toString())} بازه هفتگی"
                } ?: "$openStr تا $closeStr"
                tvBody.isVisible = true
                val bodyLines = mutableListOf<String>()
                bodyLines.add(root.context.getString(R.string.branch_working_hours, hoursText))
                if (!item.isApproved) {
                    val fee = item.fee ?: 0.0
                    if (fee > 0) {
                        bodyLines.add(root.context.getString(R.string.branch_fee_display, PersianUtils.formatPrice(fee, "تومان")))
                    }
                    if (item.hasReceipt) {
                        val track = item.receiptTrackingCode?.takeIf { it.isNotBlank() }
                        if (track != null) {
                            bodyLines.add(root.context.getString(R.string.branch_receipt_uploaded_with_track, PersianUtils.toPersianDigits(track)))
                        } else {
                            bodyLines.add(root.context.getString(R.string.branch_receipt_uploaded))
                        }
                    } else {
                        bodyLines.add(root.context.getString(R.string.branch_receipt_not_uploaded))
                    }
                }
                if (!item.planExpiresAt.isNullOrBlank()) {
                    val expJalali = com.leon.be_nobat.helpers.JalaliDateHelper.formatIsoToJalali(item.planExpiresAt)
                    val expPersian = PersianUtils.toPersianDigits(expJalali ?: item.planExpiresAt)
                    if (item.isPlanExpired == true) {
                        bodyLines.add("اعتبار پلن شعبه: ⚠️ منقضی شده ($expPersian)")
                    } else {
                        bodyLines.add("اعتبار پلن شعبه: $expPersian")
                    }
                }
                item.inviteCode?.takeIf { it.isNotBlank() }?.let { code ->
                    bodyLines.add("🔑 کد دعوت پرسنل: $code (لمس برای کپی)")
                }
                tvBody.text = bodyLines.joinToString("\n")
                if (!item.inviteCode.isNullOrBlank()) {
                    tvBody.setOnClickListener {
                        val clip = android.content.ClipData.newPlainText("BranchInviteCode", item.inviteCode)
                        val clipboard = root.context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        clipboard.setPrimaryClip(clip)
                        android.widget.Toast.makeText(root.context, root.context.getString(R.string.invite_code_copied), android.widget.Toast.LENGTH_SHORT).show()
                    }
                } else {
                    tvBody.setOnClickListener(null)
                }

                if (!item.isApproved) {
                    tvStatus.text = root.context.getString(R.string.branch_pending_approval)
                    com.leon.be_nobat.helpers.StatusBadgeHelper.applyBadgeStyle(tvStatus, com.leon.be_nobat.helpers.StatusBadgeHelper.BadgeStyle.PENDING)
                    com.leon.be_nobat.helpers.StatusBadgeHelper.applyAppointmentStatusIndicator(viewStatusIndicator, "Pending")

                    if (isPlatformAdmin) {
                        btnAction1.isVisible = true
                        btnAction1.text = root.context.getString(R.string.branch_approve_action)
                        btnAction1.setOnClickListener { onApprove(item) }
                    } else {
                        btnAction1.isVisible = false
                    }
                    btnAction2.isVisible = true
                    btnAction2.text = root.context.getString(R.string.action_edit)
                    btnAction2.setOnClickListener { onEdit(item) }

                    if (item.hasReceipt) {
                        btnAction3.isVisible = true
                        btnAction3.text = root.context.getString(R.string.branch_view_receipt)
                        btnAction3.setIconResource(R.drawable.ic_document)
                        btnAction3.iconGravity = com.google.android.material.button.MaterialButton.ICON_GRAVITY_TEXT_START
                        btnAction3.setOnClickListener { onShowReceipt(item) }
                    } else if (!isPlatformAdmin) {
                        btnAction3.isVisible = true
                        btnAction3.text = root.context.getString(R.string.branch_attach_receipt)
                        btnAction3.setIconResource(R.drawable.ic_add)
                        btnAction3.iconGravity = com.google.android.material.button.MaterialButton.ICON_GRAVITY_TEXT_START
                        btnAction3.setOnClickListener { onUploadReceipt(item) }
                    } else {
                        btnAction3.isVisible = false
                    }
                } else {
                    com.leon.be_nobat.helpers.StatusBadgeHelper.applyActiveStatus(tvStatus, item.active)
                    com.leon.be_nobat.helpers.StatusBadgeHelper.applyAppointmentStatusIndicator(viewStatusIndicator, if (item.active) "Confirmed" else "Cancelled")

                    btnAction1.isVisible = true
                    btnAction1.text = if (item.active) root.context.getString(R.string.set_inactive) else root.context.getString(R.string.set_active)
                    btnAction1.setOnClickListener { onToggleActive(item) }
                    btnAction2.isVisible = true
                    btnAction2.text = root.context.getString(R.string.action_edit)
                    btnAction2.setOnClickListener { onEdit(item) }

                    btnAction3.isVisible = true
                    if (item.hasReceipt) {
                        btnAction3.text = "مشاهده فیش / تمدید"
                        btnAction3.setIconResource(R.drawable.ic_document)
                        btnAction3.setOnClickListener { onShowReceipt(item) }
                    } else {
                        btnAction3.text = "تمدید / پلن"
                        btnAction3.setIconResource(R.drawable.ic_document)
                        btnAction3.setOnClickListener { onUploadReceipt(item) }
                    }
                    btnAction3.iconGravity = com.google.android.material.button.MaterialButton.ICON_GRAVITY_TEXT_START
                }
                btnQrCode.isVisible = true
                btnQrCode.setOnClickListener {
                    com.leon.be_nobat.helpers.BusinessShareDialog.showForBranch(
                        context = root.context,
                        branchId = item.id,
                        branchName = item.name,
                        businessName = item.businessName?.takeIf { it.isNotBlank() } ?: root.context.getString(R.string.my_business),
                    )
                }
                root.setOnClickListener { onEdit(item) }
                root.setOnLongClickListener {
                    com.leon.be_nobat.helpers.BusinessShareDialog.show(
                        context = root.context,
                        businessId = item.businessId,
                        businessName = item.businessName?.takeIf { it.isNotBlank() } ?: root.context.getString(R.string.my_business),
                        branchId = item.id,
                        branchName = item.name,
                    )
                    true
                }
            }
        }
    }
}