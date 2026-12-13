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
import com.leon.be_nobat.domain.model.ManagementBusiness
import com.leon.be_nobat.helpers.BaseActivity
import com.leon.be_nobat.helpers.PlatformPlanAdjustDialog
import com.leon.be_nobat.helpers.StatusBadgeHelper
import com.leon.be_nobat.ui.adapters.AdminViewHolder
import com.leon.be_nobat.ui.adapters.BaseAdminAdapter
import com.leon.be_nobat.ui.adapters.simpleDiff
import com.leon.be_nobat.ui.view_models.platform.PlatformBusinessesUiState
import com.leon.be_nobat.ui.view_models.platform.PlatformBusinessesViewModel
import kotlinx.coroutines.launch
import org.koin.androidx.viewmodel.ext.android.viewModel

class PlatformBusinessesActivity : BaseActivity() {
    override val layoutResourceId: Int = R.layout.activity_admin_list

    private val viewModel: PlatformBusinessesViewModel by viewModel()
    private lateinit var adapter: BusinessesAdapter
    private lateinit var swipeRefresh: SwipeRefreshLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requirePlatformAdminPermission()
        findViewById<TabLayout>(R.id.statusTabs).visibility = View.GONE
    }

    override fun setupViews() {
        setupAdminHeader(getString(R.string.platform_businesses), currentMenuItemId = R.id.drawer_platform_businesses)

        swipeRefresh = findViewById(R.id.swipeRefresh)
        swipeRefresh.setOnRefreshListener { viewModel.load() }

        findViewById<com.google.android.material.textfield.TextInputLayout>(R.id.adminSearchLayout)?.isVisible = true
        findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.adminSearchInput)?.apply {
            hint = "جست‌وجوی نام، دسته‌بندی یا شهر کسب‌وکار..."
            doAfterTextChanged { text -> viewModel.setSearchQuery(text?.toString().orEmpty()) }
            setOnEditorActionListener { v, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                    val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                    imm?.hideSoftInputFromWindow(v.windowToken, 0)
                    true
                } else {
                    false
                }
            }
        }

        adapter = BusinessesAdapter(
            onToggle = { biz -> viewModel.toggleActive(biz.id, !biz.active) },
            onEdit = { biz -> showEditBusinessDialog(biz) },
            onAdjustPlan = { biz -> showAdjustPlanDialog(biz) },
            onDelete = { biz -> showDeleteConfirmDialog(biz) },
        )
        findViewById<RecyclerView>(R.id.list).apply {
            layoutManager = LinearLayoutManager(this@PlatformBusinessesActivity)
            this.adapter = this@PlatformBusinessesActivity.adapter
        }

        findViewById<com.google.android.material.floatingactionbutton.FloatingActionButton>(R.id.fabAdd).apply {
            visibility = View.VISIBLE
            setOnClickListener { showCreateBusinessDialog() }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.load()
    }

    private fun showCreateBusinessDialog() {
        startActivity(PlatformBusinessEditActivity.createIntent(this, null))
    }

    private fun showEditBusinessDialog(item: ManagementBusiness) {
        startActivity(PlatformBusinessEditActivity.createIntent(this, item.id))
    }

    private fun showAdjustPlanDialog(item: ManagementBusiness) {
        PlatformPlanAdjustDialog.show(this, item) { input ->
            viewModel.adjustPlan(item.id, input)
        }
    }

    private fun showDeleteConfirmDialog(item: ManagementBusiness) {
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle("حذف دائمی کسب‌وکار")
            .setMessage("آیا از حذف کامل کسب‌وکار «${item.name}» مطمئن هستید؟\nتمام شعب، خدمات و نوبت‌های این کسب‌وکار حذف می‌شوند، اما حساب کاربری مالک و اعضا فعال و دست‌نخورده باقی می‌ماند.")
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton("حذف دائمی") { _, _ ->
                viewModel.delete(item.id)
            }
            .show()
    }

    override fun observeViewModel() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { render(it) }
            }
        }
    }

    private fun render(state: PlatformBusinessesUiState) {
        swipeRefresh.isRefreshing = state.loading
        findViewById<android.widget.ProgressBar>(R.id.loadingProgress).isVisible = state.loading && state.filteredItems.isEmpty()
        findViewById<android.widget.TextView>(R.id.emptyStateText).isVisible = !state.loading && state.filteredItems.isEmpty()
        renderAdminError(state.error) { viewModel.load() }
        adapter.submitList(state.filteredItems)
        if (state.message == "plan_updated") {
            Snackbar.make(swipeRefresh, "پلن و اشتراک کسب‌وکار با موفقیت اصلاح شد.", Snackbar.LENGTH_SHORT).show()
        }
        state.error?.let { Snackbar.make(swipeRefresh, com.leon.be_nobat.helpers.ErrorFormatter.format(this, it), Snackbar.LENGTH_SHORT).show() }
    }

    private class BusinessesAdapter(
        private val onToggle: (ManagementBusiness) -> Unit,
        private val onEdit: (ManagementBusiness) -> Unit,
        private val onAdjustPlan: (ManagementBusiness) -> Unit,
        private val onDelete: (ManagementBusiness) -> Unit,
    ) : BaseAdminAdapter<ManagementBusiness>(simpleDiff({ a, b -> a.id == b.id }, { a, b -> a == b })) {
        override fun bindHolder(holder: AdminViewHolder, item: ManagementBusiness) {
            holder.binding.apply {
                tvTitle.text = item.name
                tvSubtitle.isVisible = true
                tvSubtitle.text = "${item.category} • ${item.city}"
                val planLabel = PlatformPlanAdjustDialog.formatPlanName(item.planType)
                val remainingLabel = PlatformPlanAdjustDialog.formatRemainingText(item.planExpiresAt)
                val planSummary = "پلن: $planLabel • $remainingLabel"
                tvBody.isVisible = true
                tvBody.text = if (item.description.isNotBlank()) "$planSummary\n${item.description}" else planSummary
                StatusBadgeHelper.applyActiveStatus(tvStatus, item.active)
                StatusBadgeHelper.applyAppointmentStatusIndicator(viewStatusIndicator, if (item.active) "Confirmed" else "Cancelled")
                btnAction1.text = if (item.active) root.context.getString(R.string.set_inactive) else root.context.getString(R.string.set_active)
                btnAction2.isVisible = true
                btnAction2.text = root.context.getString(R.string.action_edit)
                btnAction1.setOnClickListener { onToggle(item) }
                btnAction2.setOnClickListener { onEdit(item) }
                btnAction3.isVisible = true
                btnAction3.text = "حذف"
                btnAction3.setOnClickListener { onDelete(item) }
                btnAction4.isVisible = true
                btnAction4.text = "اصلاح پلن"
                btnAction4.setOnClickListener { onAdjustPlan(item) }
                btnQrCode.isVisible = true
                btnQrCode.setOnClickListener {
                    com.leon.be_nobat.helpers.BusinessShareDialog.show(
                        context = root.context,
                        businessId = item.id,
                        businessName = item.name,
                    )
                }
                root.setOnClickListener { onEdit(item) }
            }
        }
    }
}
