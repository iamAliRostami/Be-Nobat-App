package com.leon.be_nobat.ui.activities

import android.os.Bundle
import android.view.View
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.tabs.TabLayout
import com.leon.be_nobat.R
import com.leon.be_nobat.domain.model.ManagementService
import com.leon.be_nobat.helpers.BaseActivity
import com.leon.be_nobat.helpers.PersianUtils
import com.leon.be_nobat.ui.adapters.AdminViewHolder
import com.leon.be_nobat.ui.adapters.BaseAdminAdapter
import com.leon.be_nobat.ui.adapters.simpleDiff
import com.leon.be_nobat.ui.view_models.admin.AdminServicesUiState
import com.leon.be_nobat.ui.view_models.admin.AdminServicesViewModel
import kotlinx.coroutines.launch
import org.koin.androidx.viewmodel.ext.android.viewModel

class AdminServicesActivity : BaseActivity() {
    override val layoutResourceId: Int = R.layout.activity_admin_list

    private val viewModel: AdminServicesViewModel by viewModel()
    private lateinit var adapter: ServicesAdapter
    private lateinit var swipeRefresh: SwipeRefreshLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requireBusinessManagementPermission()
        findViewById<TabLayout>(R.id.statusTabs).visibility = View.GONE
    }

    override fun onResume() {
        super.onResume()
        viewModel.load()
    }

    override fun setupViews() {
        setupAdminHeader(getString(R.string.admin_services), currentMenuItemId = R.id.drawer_services)

        swipeRefresh = findViewById(R.id.swipeRefresh)
        swipeRefresh.setOnRefreshListener { viewModel.load() }

        findViewById<View>(R.id.layoutAvailabilityToolbar)?.isVisible = true
        findViewById<View>(R.id.btnFilterResource)?.isVisible = false
        findViewById<com.google.android.material.button.MaterialButton>(R.id.btnFilterBusiness)?.setOnClickListener {
            showBusinessFilterPicker()
        }
        findViewById<com.google.android.material.button.MaterialButton>(R.id.btnFilterBranch)?.setOnClickListener {
            showBranchFilterPicker()
        }
        findViewById<com.google.android.material.button.MaterialButton>(R.id.btnClearFilters)?.setOnClickListener {
            viewModel.clearFilters()
        }

        adapter = ServicesAdapter(
            onToggleActive = { svc -> viewModel.toggleActive(svc.id, !svc.active) },
            onEdit = { svc -> showEditServiceDialog(svc) },
        )
        findViewById<RecyclerView>(R.id.list).apply {
            layoutManager = LinearLayoutManager(this@AdminServicesActivity)
            this.adapter = this@AdminServicesActivity.adapter
        }

        findViewById<com.google.android.material.floatingactionbutton.FloatingActionButton>(R.id.fabAdd).apply {
            visibility = View.VISIBLE
            setOnClickListener { showCreateServiceDialog() }
        }
    }

    private fun showCreateServiceDialog() {
        startActivity(AdminServiceEditActivity.createIntent(this, null))
    }

    private fun showEditServiceDialog(item: ManagementService) {
        startActivity(AdminServiceEditActivity.createIntent(this, item.id))
    }

    override fun observeViewModel() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { render(it) }
            }
        }
    }

    private fun render(state: AdminServicesUiState) {
        swipeRefresh.isRefreshing = state.loading
        findViewById<android.widget.ProgressBar>(R.id.loadingProgress).isVisible = state.loading && state.filteredItems.isEmpty()
        findViewById<android.widget.TextView>(R.id.emptyStateText).isVisible = !state.loading && state.filteredItems.isEmpty()
        renderAdminError(state.error) { viewModel.load() }
        updateFilterBar(state)
        adapter.updateLookups(state.businessNames, state.branchNames, state.resourceNames)
        adapter.submitList(state.filteredItems)
        state.error?.let { Snackbar.make(swipeRefresh, com.leon.be_nobat.helpers.ErrorFormatter.format(this, it), Snackbar.LENGTH_SHORT).show() }
    }

    private fun updateFilterBar(state: AdminServicesUiState) {
        findViewById<com.google.android.material.button.MaterialButton>(R.id.btnFilterBusiness)?.apply {
            if (state.selectedBusinessId != null) {
                text = "${getString(R.string.filter_business_title)}: ${state.selectedBusinessName ?: ""}"
                setStrokeColorResource(R.color.colorPrimary)
            } else {
                text = getString(R.string.filter_all_businesses)
                setStrokeColorResource(R.color.colorOutline)
            }
        }
        findViewById<com.google.android.material.button.MaterialButton>(R.id.btnFilterBranch)?.apply {
            if (state.selectedBranchId != null) {
                text = "${getString(R.string.filter_branch_title)}: ${state.selectedBranchName ?: ""}"
                setStrokeColorResource(R.color.colorPrimary)
            } else {
                text = getString(R.string.filter_all_branches)
                setStrokeColorResource(R.color.colorOutline)
            }
        }
        findViewById<View>(R.id.btnClearFilters)?.isVisible = state.hasActiveFilters
        findViewById<android.widget.TextView>(R.id.tvAvailabilityFilterSummary)?.text = when {
            state.selectedBranchId != null -> state.selectedBranchName ?: getString(R.string.filter_all_branches)
            state.selectedBusinessId != null -> state.selectedBusinessName ?: getString(R.string.filter_all_businesses)
            else -> getString(R.string.filter_all_businesses)
        }
        findViewById<android.widget.TextView>(R.id.tvAvailabilityCount)?.text =
            "${PersianUtils.toPersianDigits(state.filteredItems.size)} خدمت"
    }

    private fun showBusinessFilterPicker() {
        val s = viewModel.state.value
        val options = listOf(null to getString(R.string.filter_all_businesses)) +
            s.businesses.map { it.id to it.name }
        val labels = options.map { it.second }.toTypedArray()
        val checkedIdx = options.indexOfFirst { it.first == s.selectedBusinessId }.coerceAtLeast(0)
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(R.string.filter_business_title)
            .setSingleChoiceItems(labels, checkedIdx) { dialog, which ->
                viewModel.setBusinessFilter(options[which].first)
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showBranchFilterPicker() {
        val s = viewModel.state.value
        val options = listOf(null to getString(R.string.filter_all_branches)) +
            s.filterBranches.map { it.id to it.name }
        val labels = options.map { it.second }.toTypedArray()
        val checkedIdx = options.indexOfFirst { it.first == s.selectedBranchId }.coerceAtLeast(0)
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(R.string.filter_branch_title)
            .setSingleChoiceItems(labels, checkedIdx) { dialog, which ->
                viewModel.setBranchFilter(options[which].first)
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private class ServicesAdapter(
        private val onToggleActive: (ManagementService) -> Unit,
        private val onEdit: (ManagementService) -> Unit,
    ) : BaseAdminAdapter<ManagementService>(simpleDiff({ a, b -> a.id == b.id }, { a, b -> a == b })) {
        private var businessNames: Map<String, String> = emptyMap()
        private var branchNames: Map<String, String> = emptyMap()
        private var resourceNames: Map<String, String> = emptyMap()

        fun updateLookups(
            businesses: Map<String, String>,
            branches: Map<String, String>,
            resources: Map<String, String>,
        ) {
            if (businessNames != businesses || branchNames != branches || resourceNames != resources) {
                businessNames = businesses
                branchNames = branches
                resourceNames = resources
                notifyDataSetChanged()
            }
        }

        override fun bindHolder(holder: AdminViewHolder, item: ManagementService) {
            holder.binding.apply {
                val sourceLabel = if (item.catalogItemId == null) "اختصاصی" else "کاتالوگ"
                tvTitle.text = item.name
                tvSubtitle.text = "${PersianUtils.formatDuration(item.durationMinutes)} • ${PersianUtils.formatPrice(item.price, item.currency)} • $sourceLabel • ترتیب: ${PersianUtils.toPersianDigits(item.sortOrder)}"

                val bizName = businessNames[item.businessId] ?: "—"
                val brList = item.branchIds.mapNotNull { branchNames[it] }.joinToString("، ").ifBlank { "—" }
                val resList = item.resourceIds.mapNotNull { resourceNames[it] }.joinToString("، ").ifBlank { "—" }
                val details = buildString {
                    append("🏢 کسب‌وکار: ").append(bizName)
                    append("\n📍 شعب: ").append(brList)
                    append("\n👤 ارائه‌دهندگان: ").append(resList)
                    if (item.description.isNotBlank()) {
                        append("\n").append(item.description)
                    }
                }
                tvBody.isVisible = true
                tvBody.maxLines = 6
                tvBody.text = details

                com.leon.be_nobat.helpers.StatusBadgeHelper.applyActiveStatus(tvStatus, item.active)
                btnAction1.text = if (item.active) root.context.getString(R.string.set_inactive) else root.context.getString(R.string.set_active)
                btnAction2.isVisible = true
                btnAction2.text = root.context.getString(R.string.action_edit)
                btnAction1.setOnClickListener { onToggleActive(item) }
                btnAction2.setOnClickListener { onEdit(item) }
                root.setOnClickListener { onEdit(item) }
            }
        }
    }
}