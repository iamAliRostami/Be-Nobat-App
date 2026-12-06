package com.leon.be_nobat.ui.activities

import android.content.Intent
import android.view.View
import androidx.core.view.GravityCompat
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.material.navigation.NavigationView
import com.leon.be_nobat.R
import com.leon.be_nobat.helpers.BaseActivity
import com.leon.be_nobat.ui.view_models.admin.AdminDashboardUiState
import com.leon.be_nobat.ui.view_models.admin.AdminDashboardViewModel
import kotlinx.coroutines.launch
import org.koin.androidx.viewmodel.ext.android.viewModel
import org.koin.android.ext.android.inject
import com.leon.be_nobat.domain.usecase.AdminListBranchesUseCase
import com.leon.be_nobat.domain.usecase.AdminListBusinessesUseCase

class AdminHomeActivity : BaseActivity() {
    override val layoutResourceId: Int = R.layout.activity_admin_home

    private val viewModel: AdminDashboardViewModel by viewModel()
    private val listBranchesUseCase: AdminListBranchesUseCase by inject()
    private val listBusinessesUseCase: AdminListBusinessesUseCase by inject()
    private lateinit var drawerLayout: androidx.drawerlayout.widget.DrawerLayout
    private var allPlansExpired = false
    private lateinit var swipeRefresh: SwipeRefreshLayout

    override fun setupViews() {
        setToolbarTitle(true) // Remove the dull base toolbar

        drawerLayout = findViewById(R.id.drawerLayout)
        swipeRefresh = findViewById(R.id.swipeRefresh)
        swipeRefresh.setOnRefreshListener { viewModel.load() }

        setupAdminDrawer(R.id.drawer_dashboard)

        findViewById<View>(R.id.btnThemeToggle)?.setOnClickListener {
            setupThemeToggle()
        }
        findViewById<View>(R.id.btnLanguage)?.setOnClickListener {
            showLanguageMenu(it)
        }
        findViewById<View>(R.id.btnPublicView)?.setOnClickListener {
            startActivity(Intent(this, HomeActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            })
            finishAffinity()
        }

        findViewById<com.google.android.material.button.MaterialButton>(R.id.btnCalendar).setOnClickListener {
            if (checkNotSuspended()) startActivity(Intent(this, AdminCalendarActivity::class.java))
        }
        findViewById<com.google.android.material.button.MaterialButton>(R.id.btnAnalytics)?.setOnClickListener {
            if (checkNotSuspended()) startActivity(Intent(this, AdminAnalyticsActivity::class.java))
        }
        findViewById<com.google.android.material.button.MaterialButton>(R.id.btnServices)?.setOnClickListener {
            if (checkNotSuspended()) startActivity(Intent(this, AdminServicesActivity::class.java))
        }
        findViewById<com.google.android.material.button.MaterialButton>(R.id.btnBranches).setOnClickListener {
            startActivity(Intent(this, AdminBranchesActivity::class.java))
        }
        findViewById<com.google.android.material.button.MaterialButton>(R.id.btnReviews).setOnClickListener {
            if (checkNotSuspended()) startActivity(Intent(this, AdminReviewsActivity::class.java))
        }
        findViewById<com.google.android.material.button.MaterialButton>(R.id.btnShareBusiness)?.setOnClickListener {
            if (!checkNotSuspended()) return@setOnClickListener
            val ctx = viewModel.state.value.context
            val memberships = ctx?.memberships.orEmpty()

            if (memberships.size == 1) {
                val m = memberships.first()
                com.leon.be_nobat.helpers.BusinessShareDialog.show(
                    context = this,
                    businessId = m.businessId,
                    businessName = m.branchName.takeIf { it.isNotBlank() } ?: getString(R.string.my_business),
                    branchId = m.branchId,
                    branchName = m.branchName,
                )
                return@setOnClickListener
            }

            lifecycleScope.launch {
                val branchesResult = listBranchesUseCase(pageSize = 50)
                val branches = branchesResult.getOrNull()?.items.orEmpty()
                if (branches.isNotEmpty()) {
                    if (branches.size == 1) {
                        val b = branches.first()
                        com.leon.be_nobat.helpers.BusinessShareDialog.show(
                            context = this@AdminHomeActivity,
                            businessId = b.businessId,
                            businessName = b.businessName ?: getString(R.string.my_business),
                            branchId = b.id,
                            branchName = b.name,
                        )
                    } else {
                        val items = branches.map { br ->
                            val bName = br.businessName.orEmpty()
                            if (bName.isNotBlank()) "$bName — ${br.name}" else br.name
                        }.toTypedArray()

                        com.google.android.material.dialog.MaterialAlertDialogBuilder(this@AdminHomeActivity)
                            .setTitle(R.string.share_booking_link_title)
                            .setItems(items) { _, which ->
                                val selected = branches[which]
                                com.leon.be_nobat.helpers.BusinessShareDialog.show(
                                    context = this@AdminHomeActivity,
                                    businessId = selected.businessId,
                                    businessName = selected.businessName ?: getString(R.string.my_business),
                                    branchId = selected.id,
                                    branchName = selected.name,
                                )
                            }
                            .setNegativeButton(R.string.action_cancel, null)
                            .show()
                    }
                } else {
                    val businesses = listBusinessesUseCase(pageSize = 50).getOrNull()?.items.orEmpty()
                    if (businesses.isNotEmpty()) {
                        val items = businesses.map { it.name }.toTypedArray()
                        com.google.android.material.dialog.MaterialAlertDialogBuilder(this@AdminHomeActivity)
                            .setTitle(R.string.share_booking_link_title)
                            .setItems(items) { _, which ->
                                val selected = businesses[which]
                                com.leon.be_nobat.helpers.BusinessShareDialog.show(
                                    context = this@AdminHomeActivity,
                                    businessId = selected.id,
                                    businessName = selected.name,
                                )
                            }
                            .setNegativeButton(R.string.action_cancel, null)
                            .show()
                    } else {
                        showToast(getString(R.string.no_business_found))
                    }
                }
            }
        }
        findViewById<android.view.View>(R.id.cardRevenue)?.setOnClickListener {
            if (checkNotSuspended()) startActivity(Intent(this, AdminAnalyticsActivity::class.java))
        }

        findViewById<android.view.View>(R.id.btnViewCalendarHeader)?.setOnClickListener {
            if (checkNotSuspended()) startActivity(AdminCalendarActivity.createIntent(this))
        }
        findViewById<android.view.View>(R.id.cardAppointments)?.setOnClickListener {
            if (checkNotSuspended()) startActivity(AdminCalendarActivity.createIntent(this))
        }
        findViewById<android.view.View>(R.id.cardPending)?.setOnClickListener {
            if (checkNotSuspended()) startActivity(AdminCalendarActivity.createIntent(this, status = "Pending"))
        }
        findViewById<android.view.View>(R.id.cardUpcoming)?.setOnClickListener {
            if (checkNotSuspended()) startActivity(AdminCalendarActivity.createIntent(this, status = "Confirmed"))
        }
        findViewById<android.view.View>(R.id.cardCompleted)?.setOnClickListener {
            if (checkNotSuspended()) startActivity(AdminCalendarActivity.createIntent(this, status = "Completed"))
        }
        findViewById<android.view.View>(R.id.cardPendingReviews)?.setOnClickListener {
            if (checkNotSuspended()) startActivity(Intent(this, AdminReviewsActivity::class.java))
        }
        findViewById<android.view.View>(R.id.cardBusinesses)?.setOnClickListener {
            lifecycleScope.launch {
                if (isPlatformAdmin()) {
                    startActivity(Intent(this@AdminHomeActivity, PlatformBusinessesActivity::class.java))
                } else if (checkNotSuspended()) {
                    startActivity(Intent(this@AdminHomeActivity, AdminServicesActivity::class.java))
                }
            }
        }
        refreshSubscriptionSuspension()
        findViewById<android.view.View>(R.id.cardBranches)?.setOnClickListener {
            lifecycleScope.launch {
                if (allPlansExpired && !canManageBusiness()) {
                    showSuspendedDialog()
                } else {
                    startActivity(Intent(this@AdminHomeActivity, AdminBranchesActivity::class.java))
                }
            }
        }

        findViewById<android.view.View>(R.id.cardError)?.setOnClickListener {
            viewModel.load()
        }

        setupDoubleBackToExit(
            intercept = {
                if (drawerLayout.isDrawerOpen(GravityCompat.START)) {
                    drawerLayout.closeDrawer(GravityCompat.START)
                    true
                } else {
                    false
                }
            }
        )
    }

    override fun onResume() {
        super.onResume()
        viewModel.load()
    }

    override fun isPlanExpiredLock(): Boolean = allPlansExpired

    private fun checkNotSuspended(): Boolean {
        if (!allPlansExpired) return true
        showSuspendedDialog()
        return false
    }

    private fun showSuspendedDialog() {
        lifecycleScope.launch {
            val canManage = canManageBusiness()
            val builder = com.google.android.material.dialog.MaterialAlertDialogBuilder(this@AdminHomeActivity)
                .setTitle("حساب مدیریتی در حالت تعلیق است")
            if (canManage) {
                builder
                    .setMessage("اشتراک کسب‌وکار یا شعبه شما منقضی شده است. تا زمان تمدید یا ارتقای پلن، سایر امکانات به حالت تعلیق درآمده و تنها امکان تمدید فعال است.")
                    .setPositiveButton("تمدید پلن کسب‌وکار") { _, _ ->
                        startActivity(AdminBusinessEditActivity.createIntent(this@AdminHomeActivity))
                    }
                    .setNeutralButton("تمدید پلن شعب") { _, _ ->
                        startActivity(Intent(this@AdminHomeActivity, AdminBranchesActivity::class.java))
                    }
                    .setNegativeButton(android.R.string.cancel, null)
            } else {
                builder
                    .setMessage("اشتراک کسب‌وکار یا شعبه شما منقضی شده است. لطفاً از مدیر یا مالک کسب‌وکار بخواهید نسبت به تمدید اشتراک اقدام کند.")
                    .setPositiveButton("متوجه شدم", null)
            }
            builder.show()
        }
    }

    private fun refreshSubscriptionSuspension() {
        lifecycleScope.launch {
            if (isPlatformAdmin()) {
                allPlansExpired = false
                return@launch
            }
            val businesses = listBusinessesUseCase(pageSize = 100).getOrNull()?.items.orEmpty()
            val branches = listBranchesUseCase(pageSize = 100).getOrNull()?.items.orEmpty()
            allPlansExpired = (businesses.isNotEmpty() || branches.isNotEmpty()) &&
                businesses.all { it.isPlanExpired } &&
                branches.all { it.isPlanExpired }
            if (allPlansExpired) {
                showSuspendedDialog()
            }
        }
    }

    override fun observeViewModel() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { render(it) }
            }
        }
    }

    private fun render(state: AdminDashboardUiState) {
        swipeRefresh.isRefreshing = state.loading
        findViewById<android.widget.ProgressBar>(R.id.loadingProgress).isVisible = state.loading && state.dashboard == null

        val cardError = findViewById<android.view.View>(R.id.cardError)
        val tvErrorTitle = findViewById<android.widget.TextView>(R.id.tvErrorTitle)
        val tvError = findViewById<android.widget.TextView>(R.id.tvError)

        if (state.error != null) {
            val formatted = com.leon.be_nobat.helpers.ErrorFormatter.resolve(this, state.error)
            tvErrorTitle.text = formatted.title
            tvError.text = formatted.description
            cardError.isVisible = true
        } else {
            cardError.isVisible = false
        }

        lifecycleScope.launch {
            val canManage = state.context?.canManageBusiness ?: canManageBusiness()
            val isPlatform = state.context?.isPlatformAdmin ?: isPlatformAdmin()

            val subtitleView = findViewById<android.widget.TextView>(R.id.tvDashboardSubtitle)
            if (subtitleView != null) {
                val apptCount = state.dashboard?.appointments ?: 0
                subtitleView.text = when {
                    isPlatform -> getString(R.string.dashboard_subtitle_platform)
                    canManage -> getString(
                        R.string.dashboard_subtitle_manager,
                        com.leon.be_nobat.helpers.PersianUtils.toPersianDigits(apptCount)
                    )
                    else -> getString(
                        R.string.dashboard_subtitle_staff,
                        com.leon.be_nobat.helpers.PersianUtils.toPersianDigits(apptCount)
                    )
                }
                subtitleView.isVisible = true
            }

            // Role-based visibility
            findViewById<android.view.View>(R.id.rowBusinessesAndBranches)?.isVisible = canManage
            findViewById<android.view.View>(R.id.cardPendingReviews)?.isVisible = canManage
            findViewById<android.view.View>(R.id.btnServices)?.isVisible = canManage
            findViewById<android.view.View>(R.id.btnBranches)?.isVisible = canManage
            findViewById<android.view.View>(R.id.btnReviews)?.isVisible = canManage
            findViewById<android.view.View>(R.id.btnShareBusiness)?.isVisible = canManage
        }

        state.dashboard?.let { d ->
            findViewById<android.widget.TextView>(R.id.tvBusinessesValue).text =
                com.leon.be_nobat.helpers.PersianUtils.toPersianDigits(d.businesses)
            findViewById<android.widget.TextView>(R.id.tvBranchesValue).text =
                com.leon.be_nobat.helpers.PersianUtils.toPersianDigits(d.branches)
            findViewById<android.widget.TextView>(R.id.tvAppointmentsValue).text =
                com.leon.be_nobat.helpers.PersianUtils.toPersianDigits(d.appointments)
            findViewById<android.widget.TextView>(R.id.tvPendingValue).text =
                com.leon.be_nobat.helpers.PersianUtils.toPersianDigits(d.pending)
            findViewById<android.widget.TextView>(R.id.tvUpcomingValue).text =
                com.leon.be_nobat.helpers.PersianUtils.toPersianDigits(d.upcoming)
            findViewById<android.widget.TextView>(R.id.tvCompletedValue).text =
                com.leon.be_nobat.helpers.PersianUtils.toPersianDigits(d.completed)
            findViewById<android.widget.TextView>(R.id.tvRevenueValue).text =
                com.leon.be_nobat.helpers.PersianUtils.formatPrice(d.revenue.toLong())
            findViewById<android.widget.TextView>(R.id.tvPendingReviewsValue).text =
                com.leon.be_nobat.helpers.PersianUtils.toPersianDigits(d.pendingReviews)
        }
    }
}
