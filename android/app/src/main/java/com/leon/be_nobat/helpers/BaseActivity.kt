package com.leon.be_nobat.helpers

import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.FrameLayout
import android.widget.PopupMenu
import androidx.activity.enableEdgeToEdge
import androidx.annotation.LayoutRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.appbar.MaterialToolbar
import com.leon.be_nobat.R
import com.leon.be_nobat.data.local.ThemeManager
import com.leon.be_nobat.data.local.TokenManager
import androidx.core.view.GravityCompat
import androidx.core.view.isVisible
import androidx.drawerlayout.widget.DrawerLayout
import com.google.android.material.navigation.NavigationView
import com.leon.be_nobat.data.remote.BeNobatApiConfig
import com.leon.be_nobat.domain.model.User
import com.leon.be_nobat.domain.repository.AuthRepository
import com.leon.be_nobat.ui.activities.*
import com.leon.be_nobat.ui.view_models.base.MainViewModel
import android.content.res.ColorStateList
import android.graphics.BitmapFactory
import android.graphics.Rect
import android.util.Base64
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.widget.NestedScrollView
import com.google.android.material.textfield.TextInputLayout
import coil.load
import com.google.android.material.color.MaterialColors
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

abstract class BaseActivity : AppCompatActivity() {

    private lateinit var toolbar: MaterialToolbar
    private val themePreferences: ThemeManager by inject()
    private val tokenManager: TokenManager by inject()
    private val authRepository: AuthRepository by inject()
    private val viewModel = MainViewModel(themePreferences)
    private var isMenuVisible = false
    private var isHorizontalButtonsVisible = true

    @get:LayoutRes
    protected abstract val layoutResourceId: Int

    protected open val applyBottomInsetsOnRoot: Boolean = true

    private val globalFocusChangeListener = ViewTreeObserver.OnGlobalFocusChangeListener { _, newFocus ->
        if (newFocus != null && (newFocus is android.widget.EditText || newFocus is com.google.android.material.textfield.TextInputEditText)) {
            bringCurrentFocusIntoView(150L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        AppLocaleManager.currentLanguage = getCurrentLanguage()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_base)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            val bottomPadding = if (ime.bottom > 0) {
                ime.bottom
            } else if (applyBottomInsetsOnRoot) {
                systemBars.bottom
            } else {
                0
            }
            v.setPadding(
                systemBars.left,
                systemBars.top,
                systemBars.right,
                bottomPadding
            )
            if (ime.bottom > 0) {
                bringCurrentFocusIntoView(100L)
            }
            insets
        }
        val container = findViewById<FrameLayout>(R.id.baseContentContainer)
        LayoutInflater.from(this).inflate(layoutResourceId, container, true)

        toolbar = findViewById(R.id.baseToolbar)
        setSupportActionBar(toolbar)

        container.findViewById<View?>(R.id.bottomNav)?.let { nav ->
            ViewCompat.setOnApplyWindowInsetsListener(nav) { v, insets ->
                val navBars = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
                val extraPadding = (6 * resources.displayMetrics.density).toInt()
                v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, maxOf(navBars.bottom, extraPadding))
                insets
            }
        }

        setupViews()
        observeViewModel()

        // بررسی خودکار به‌روزرسانی اپلیکیشن
        val apiClient: com.leon.be_nobat.data.remote.BeNobatApiClient? = runCatching {
            org.koin.java.KoinJavaComponent.get<com.leon.be_nobat.data.remote.BeNobatApiClient>(com.leon.be_nobat.data.remote.BeNobatApiClient::class.java)
        }.getOrNull()
        if (apiClient != null) {
            AppUpdateManager.checkForUpdate(this, apiClient, lifecycleScope)
        }
    }

    protected var currentAdminMenuItemId: Int? = null
        private set

    override fun onResume() {
        super.onResume()
        AppLocaleManager.currentLanguage = getCurrentLanguage()
        refreshAdminDrawerHeader()
        currentAdminMenuItemId?.let { menuItemId ->
            findViewById<NavigationView>(R.id.navView)?.let { navView ->
                syncAdminDrawerSelection(navView, menuItemId)
            }
        }
        window.decorView.viewTreeObserver.addOnGlobalFocusChangeListener(globalFocusChangeListener)
    }

    override fun onPause() {
        super.onPause()
        if (window.decorView.viewTreeObserver.isAlive) {
            window.decorView.viewTreeObserver.removeOnGlobalFocusChangeListener(globalFocusChangeListener)
        }
    }

    protected fun bringCurrentFocusIntoView(delayMs: Long = 100L) {
        val focused = currentFocus ?: return
        var target: View = focused
        var p = focused.parent
        while (p is View && p !is NestedScrollView && p !is ScrollView) {
            if (p is TextInputLayout) {
                target = p
                break
            }
            p = p.parent
        }

        var scrollContainer: View? = null
        var curr = target.parent
        while (curr != null) {
            if (curr is NestedScrollView || curr is ScrollView) {
                scrollContainer = curr as View
                break
            }
            curr = curr.parent
        }

        scrollContainer?.let { sc ->
            sc.postDelayed({
                if (isFinishing || isDestroyed) return@postDelayed
                val rect = Rect()
                target.getDrawingRect(rect)
                (sc as ViewGroup).offsetDescendantRectToMyCoords(target, rect)

                val density = resources.displayMetrics.density
                val extraBottom = (100 * density).toInt()
                val visibleHeight = sc.height - sc.paddingTop - sc.paddingBottom
                if (visibleHeight <= 0) return@postDelayed

                val targetBottom = rect.bottom + extraBottom
                val currentScrollY = sc.scrollY

                if (targetBottom > currentScrollY + visibleHeight) {
                    val newScrollY = currentScrollY + (targetBottom - (currentScrollY + visibleHeight))
                    if (sc is NestedScrollView) {
                        sc.smoothScrollTo(0, newScrollY)
                    } else if (sc is ScrollView) {
                        sc.smoothScrollTo(0, newScrollY)
                    }
                } else if (rect.top < currentScrollY) {
                    val newScrollY = (rect.top - 16 * density).toInt().coerceAtLeast(0)
                    if (sc is NestedScrollView) {
                        sc.smoothScrollTo(0, newScrollY)
                    } else if (sc is ScrollView) {
                        sc.smoothScrollTo(0, newScrollY)
                    }
                }
            }, delayMs)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        currentAdminMenuItemId?.let { menuItemId ->
            findViewById<NavigationView>(R.id.navView)?.let { navView ->
                syncAdminDrawerSelection(navView, menuItemId)
            }
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        if (isMenuVisible) {
            menuInflater.inflate(R.menu.main_menu, menu)
            menu.add(0, R.id.action_appointment_notifications, 10, "Ø§Ø¹Ù„Ø§Ù†â€ŒÙ‡Ø§ÛŒ Ù†ÙˆØ¨Øª").setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_NEVER)
            menu.findItem(R.id.action_language)?.isVisible = isHorizontalButtonsVisible
            menu.findItem(R.id.switchTheme)?.isVisible = isHorizontalButtonsVisible
            return true
        }
        return super.onCreateOptionsMenu(menu)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_appointment_notifications -> startActivity(Intent(this, AppointmentNotificationsActivity::class.java))
            R.id.action_language -> {
                val anchor = findViewById<View>(R.id.action_language) ?: toolbar
                showLanguageMenu(anchor)
            }
            R.id.switchTheme -> setupThemeToggle()
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    fun getCurrentLanguage(): String {
        val locales = androidx.appcompat.app.AppCompatDelegate.getApplicationLocales()
        if (!locales.isEmpty) {
            val tag = locales.get(0)?.language
            if (!tag.isNullOrBlank()) {
                AppLocaleManager.currentLanguage = tag
                return tag
            }
        }
        val configLocale = resources.configuration.locales.get(0)?.language
        if (!configLocale.isNullOrBlank()) {
            AppLocaleManager.currentLanguage = configLocale
            return configLocale
        }
        return AppLocaleManager.currentLanguage
    }

    fun getCurrentLanguageLabel(): String = when (getCurrentLanguage()) {
        "en" -> "EN"
        "ar" -> "Ø¹Ø±"
        else -> "ÙØ§"
    }

    fun setupThemeToggle() {
        val isNight =
            resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        viewModel.toggleTheme(isNight)
    }

    fun showLanguageMenu(anchor: View) {
        showPopupMenu(anchor, R.menu.language_menu) { menuItemId ->
            val languageTag = when (menuItemId) {
                R.id.language_persian -> "fa"
                R.id.language_arabic -> "ar"
                R.id.language_english -> "en"
                else -> return@showPopupMenu
            }
            if (getCurrentLanguage() != languageTag) {
                viewModel.switchLanguage(languageTag)
            }
        }
    }


    protected abstract fun setupViews()
    protected abstract fun observeViewModel()
    protected open fun onSearchClicked() {}
    protected open fun onFilterClicked() {}
    protected open fun onSortClicked() {}
    protected open fun onRefreshClicked() {}

    protected fun setHorizontalButtonsVisibility(visible: Boolean) {
        isHorizontalButtonsVisible = visible
        invalidateOptionsMenu()
    }

    protected fun setMenuVisibility(visible: Boolean) {
        isMenuVisible = visible
        invalidateOptionsMenu()
    }

    protected fun showPopupMenu(view: View, menuRes: Int, onMenuItemClick: (Int) -> Unit) {
        val popup = PopupMenu(this, view)
        popup.menuInflater.inflate(menuRes, popup.menu)
        popup.setOnMenuItemClickListener { item ->
            onMenuItemClick(item.itemId)
            true
        }
        popup.show()
    }

    protected fun setToolbarTitle(title: String) {
        toolbar.title = title
        setupBaseToolbar()
    }

    protected fun setToolbarTitle(hide: Boolean) {
        if (hide)
            hideToolbar()
        else
            setupBaseToolbar()
    }

    private fun setupBaseToolbar() {
        toolbar.setNavigationOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }
    }

    private fun hideToolbar() {
        toolbar.visibility = View.GONE
    }

    /**
     * Initializes the modern main header bar used across top-level screens
     * (Home, Appointments, Favorites, Profile), hiding the legacy dull toolbar
     * and setting up the title, theme toggle, language menu, and admin panel shortcut if staff.
     */
    protected fun setupMainHeader(title: CharSequence? = null) {
        setToolbarTitle(true) // Hide the legacy dull toolbar

        val themeButton = findViewById<View>(R.id.btnThemeToggle)
        val header = themeButton?.parent as? android.widget.LinearLayout
        if (header != null && header.findViewById<View>(R.id.btnAppointmentNotifications) == null) {
            val density = resources.displayMetrics.density
            val size = (40 * density).toInt()
            val primaryColor = com.google.android.material.color.MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary, 0)
            val surfaceColor = com.google.android.material.color.MaterialColors.getColor(this, com.google.android.material.R.attr.colorSurface, 0)
            val strokeColor = androidx.core.content.ContextCompat.getColor(this, R.color.colorOutline)

            val button = com.google.android.material.button.MaterialButton(
                androidx.appcompat.view.ContextThemeWrapper(this, R.style.Widget_BeNobat_Button_Icon_Header),
                null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle
            ).apply {
                id = R.id.btnAppointmentNotifications
                contentDescription = "Ø§Ø¹Ù„Ø§Ù†â€ŒÙ‡Ø§ÛŒ Ù†ÙˆØ¨Øª"
                setIconResource(R.drawable.ic_appointment_notification)
                iconSize = (20 * density).toInt()
                iconGravity = com.google.android.material.button.MaterialButton.ICON_GRAVITY_TEXT_START
                iconPadding = 0
                iconTint = android.content.res.ColorStateList.valueOf(primaryColor)
                backgroundTintList = android.content.res.ColorStateList.valueOf(surfaceColor)
                cornerRadius = (20 * density).toInt()
                strokeWidth = (1 * density).toInt()
                setStrokeColor(android.content.res.ColorStateList.valueOf(strokeColor))
                insetTop = 0
                insetBottom = 0
                insetLeft = 0
                insetRight = 0
                minWidth = 0
                minHeight = 0
                setPadding(0, 0, 0, 0)
                setOnClickListener { startActivity(Intent(this@BaseActivity, AppointmentNotificationsActivity::class.java)) }
            }
            val lp = android.widget.LinearLayout.LayoutParams(size, size).apply {
                marginEnd = (8 * density).toInt()
            }
            header.addView(button, header.indexOfChild(themeButton), lp)
        }
        val headerTitle = title ?: getString(R.string.app_name)
        findViewById<android.widget.TextView>(R.id.tvHeaderTitle)?.text = headerTitle
        findViewById<View>(R.id.btnThemeToggle)?.setOnClickListener {
            setupThemeToggle()
        }
        findViewById<View>(R.id.btnLanguage)?.setOnClickListener {
            showLanguageMenu(it)
        }
        val btnAdmin = findViewById<com.google.android.material.button.MaterialButton>(R.id.btnAdminPanel)
        if (btnAdmin != null) {
            lifecycleScope.launch {
                val cached = tokenManager.currentSession()
                fun applyAdminButton(user: User?) {
                    if (user?.isStaff == true) {
                        btnAdmin.visibility = View.VISIBLE
                        btnAdmin.setOnClickListener {
                            startActivity(Intent(this@BaseActivity, AdminHomeActivity::class.java))
                        }
                    } else {
                        btnAdmin.visibility = View.GONE
                    }
                }
                applyAdminButton(cached?.user)
                if (cached != null) {
                    authRepository.getMe().onSuccess { freshUser ->
                        applyAdminButton(freshUser)
                    }
                }
            }
        }
    }

    /**
     * Initializes the modern admin header bar used across admin & platform screens,
     * hiding the legacy base toolbar and configuring title, drawer/back, theme toggle,
     * language picker, and public view shortcuts.
     */
    protected fun setupAdminHeader(
        title: CharSequence,
        currentMenuItemId: Int? = null,
        onBack: (() -> Unit)? = null
    ) {
        setToolbarTitle(true) // Hide the legacy dull toolbar

        findViewById<android.widget.TextView>(R.id.tvHeaderTitle)?.text = title

        val btnToggle = findViewById<View>(R.id.btnToggleDrawer)
        val btnBack = findViewById<View>(R.id.btnBack)

        if (currentMenuItemId != null) {
            btnToggle?.visibility = View.VISIBLE
            btnBack?.visibility = View.GONE
            setupAdminDrawer(currentMenuItemId)
        } else {
            btnToggle?.visibility = View.GONE
            btnBack?.visibility = View.VISIBLE
            btnBack?.setOnClickListener {
                if (onBack != null) onBack() else onBackPressedDispatcher.onBackPressed()
            }
        }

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
    }

    suspend fun canManageBusiness(): Boolean {
        val session = tokenManager.currentSession()
        val mgmt = tokenManager.currentManagementContext()
        return mgmt?.canManageBusiness ?: session?.user?.canManageBusiness ?: false
    }

    suspend fun isPlatformAdmin(): Boolean {
        val session = tokenManager.currentSession()
        val mgmt = tokenManager.currentManagementContext()
        return mgmt?.isPlatformAdmin ?: session?.user?.isPlatformAdmin ?: false
    }

    protected fun requireBusinessManagementPermission() {
        lifecycleScope.launch {
            if (!canManageBusiness()) {
                showToast(R.string.error_access_denied)
                finish()
            }
        }
    }

    protected fun requirePlatformAdminPermission() {
        lifecycleScope.launch {
            if (!isPlatformAdmin()) {
                showToast(R.string.error_access_denied)
                finish()
            }
        }
    }

    /**
     * Synchronizes the single checked item across all groups and submenus of the admin navigation drawer.
     */
    protected fun syncAdminDrawerSelection(navView: NavigationView, targetItemId: Int) {
        fun updateMenuCheckedState(menu: Menu) {
            for (i in 0 until menu.size()) {
                val item = menu.getItem(i)
                if (item.hasSubMenu()) {
                    item.subMenu?.let { updateMenuCheckedState(it) }
                }
                if (item.isCheckable) {
                    item.isChecked = (item.itemId == targetItemId)
                }
            }
        }
        updateMenuCheckedState(navView.menu)
        navView.setCheckedItem(targetItemId)
    }

    /**
     * Configures the shared navigation drawer for admin destinations with role-based permissions.
     */
    protected fun setupAdminDrawer(currentMenuItemId: Int) {
        this.currentAdminMenuItemId = currentMenuItemId
        val drawerLayout = findViewById<DrawerLayout>(R.id.drawerLayout) ?: return
        val navView = findViewById<NavigationView>(R.id.navView) ?: return

        syncAdminDrawerSelection(navView, currentMenuItemId)

        drawerLayout.addDrawerListener(object : androidx.drawerlayout.widget.DrawerLayout.SimpleDrawerListener() {
            override fun onDrawerOpened(drawerView: View) {
                currentAdminMenuItemId?.let { syncAdminDrawerSelection(navView, it) }
            }
            override fun onDrawerSlide(drawerView: View, slideOffset: Float) {
                if (slideOffset > 0f) {
                    currentAdminMenuItemId?.let { syncAdminDrawerSelection(navView, it) }
                }
            }
        })

        lifecycleScope.launch {
            val session = tokenManager.currentSession()
            val user = session?.user
            val mgmt = tokenManager.currentManagementContext()
            val canManage = mgmt?.canManageBusiness ?: user?.canManageBusiness ?: false
            val isPlatform = mgmt?.isPlatformAdmin ?: user?.isPlatformAdmin ?: false

            // Bind drawer header if present
            val headerView = if (navView.headerCount > 0) navView.getHeaderView(0) else null
            if (headerView != null && user != null) {
                bindDrawerHeader(headerView, user)
                headerView.setOnClickListener {
                    drawerLayout.closeDrawer(GravityCompat.START)
                    startActivity(Intent(this@BaseActivity, ProfileActivity::class.java))
                }
            }

            // Role-based menu visibility
            val menu = navView.menu
            menu.findItem(R.id.menu_group_business)?.isVisible = canManage
            menu.setGroupVisible(R.id.group_business, canManage)

            menu.findItem(R.id.menu_group_platform)?.isVisible = isPlatform
            menu.setGroupVisible(R.id.group_platform, isPlatform)
            menu.findItem(R.id.drawer_platform_messages)?.isVisible = isPlatform

            // Load drawer badges from server
            var loadedBadges = false
            runCatching {
                val apiClient = org.koin.java.KoinJavaComponent.getKoin().getOrNull<com.leon.be_nobat.data.remote.BeNobatApiClient>()
                apiClient?.adminSidebarBadges<com.leon.be_nobat.domain.model.SidebarBadgesDto>()?.onSuccess { badges ->
                    loadedBadges = true
                    updateDrawerBadge(menu.findItem(R.id.drawer_calendar), badges.pendingAppointments, R.drawable.bg_drawer_badge_red)
                    updateDrawerBadge(menu.findItem(R.id.drawer_reviews), badges.pendingReviews, R.drawable.bg_drawer_badge_amber)
                    updateDrawerBadge(menu.findItem(R.id.drawer_platform_requests), badges.pendingRequests, R.drawable.bg_drawer_badge_red)
                    updateDrawerBadge(menu.findItem(R.id.drawer_platform_branch_requests), badges.pendingBranchRequests, R.drawable.bg_drawer_badge_red)
                    updateDrawerBadge(menu.findItem(R.id.drawer_branches), badges.pendingMyBranches, R.drawable.bg_drawer_badge_amber)
                    updateDrawerBadge(menu.findItem(R.id.drawer_platform_messages), badges.unreadContactMessages, R.drawable.bg_drawer_badge_amber)
                    updateDrawerBadge(menu.findItem(R.id.drawer_platform_access), badges.pendingPasswordResets, R.drawable.bg_drawer_badge_red)

                    val broadcastBg = when (badges.highestBroadcastPriority?.lowercase()) {
                        "urgent" -> R.drawable.bg_drawer_badge_red
                        "important" -> R.drawable.bg_drawer_badge_amber
                        else -> R.drawable.bg_drawer_badge_teal
                    }
                    updateDrawerBadge(menu.findItem(R.id.drawer_system_messages), badges.unreadBroadcasts, broadcastBg)

                    val planDays = badges.businessPlanDaysLeft
                    if (planDays != null && planDays <= 7) {
                        val planBg = if (planDays <= 0) R.drawable.bg_drawer_badge_red else R.drawable.bg_drawer_badge_amber
                        updateDrawerAlertBadge(menu.findItem(R.id.drawer_business_profile), true, planBg)
                    } else {
                        updateDrawerAlertBadge(menu.findItem(R.id.drawer_business_profile), false, R.drawable.bg_drawer_badge_amber)
                    }
                }
            }
            if (!loadedBadges && com.leon.be_nobat.BuildConfig.DEMO_MODE) {
                updateDrawerBadge(menu.findItem(R.id.drawer_calendar), 226, R.drawable.bg_drawer_badge_red)
                updateDrawerBadge(menu.findItem(R.id.drawer_system_messages), 3, R.drawable.bg_drawer_badge_red)
                if (isPlatform) {
                    updateDrawerBadge(menu.findItem(R.id.drawer_platform_messages), 1, R.drawable.bg_drawer_badge_amber)
                }
            }
        }

        findViewById<View>(R.id.btnToggleDrawer)?.setOnClickListener {
            if (drawerLayout.isDrawerOpen(GravityCompat.START)) {
                drawerLayout.closeDrawer(GravityCompat.START)
            } else {
                drawerLayout.openDrawer(GravityCompat.START)
            }
        }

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

        navView.setNavigationItemSelectedListener { item ->
            drawerLayout.closeDrawer(GravityCompat.START)
            if (item.itemId == currentMenuItemId) {
                syncAdminDrawerSelection(navView, currentMenuItemId)
                return@setNavigationItemSelectedListener true
            }

            // Immediately ensure this activity's drawer does not retain the clicked item as checked
            syncAdminDrawerSelection(navView, currentMenuItemId)

            lifecycleScope.launch {
                val canManage = canManageBusiness()
                val isPlatform = isPlatformAdmin()
                val planLocked = !isPlatform && isPlanExpiredLock()
                val allowedWhenLocked = setOf(
                    R.id.drawer_dashboard,
                    R.id.drawer_business_profile,
                    R.id.drawer_branches,
                    R.id.drawer_back_to_user_view,
                    R.id.drawer_logout,
                )
                if (planLocked && item.itemId !in allowedWhenLocked) {
                    showToast("اشتراک کسب‌وکار منقضی شده است؛ لطفاً ابتدا اشتراک خود را تمدید کنید.")
                    return@launch
                }

                when (item.itemId) {
                    R.id.drawer_dashboard -> {
                        startActivity(Intent(this@BaseActivity, AdminHomeActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                        })
                        if (this@BaseActivity !is AdminHomeActivity) {
                            finish()
                        }
                    }
                    R.id.drawer_calendar -> navigateAdminDestination(AdminCalendarActivity::class.java)
                    R.id.drawer_analytics -> navigateAdminDestination(com.leon.be_nobat.ui.activities.AdminAnalyticsActivity::class.java)
                    R.id.drawer_system_messages -> navigateAdminDestination(AdminSystemMessagesActivity::class.java)
                    R.id.drawer_business_profile -> {
                        if (!canManage) showToast(R.string.error_access_denied)
                        else navigateAdminDestination(com.leon.be_nobat.ui.activities.AdminBusinessEditActivity::class.java)
                    }
                    R.id.drawer_branches -> {
                        if (!canManage) showToast(R.string.error_access_denied)
                        else navigateAdminDestination(AdminBranchesActivity::class.java)
                    }
                    R.id.drawer_services -> {
                        if (!canManage) showToast(R.string.error_access_denied)
                        else navigateAdminDestination(AdminServicesActivity::class.java)
                    }
                    R.id.drawer_availability -> {
                        if (!canManage) showToast(R.string.error_access_denied)
                        else navigateAdminDestination(AdminAvailabilityActivity::class.java)
                    }
                    R.id.drawer_reviews -> {
                        if (!canManage) showToast(R.string.error_access_denied)
                        else navigateAdminDestination(AdminReviewsActivity::class.java)
                    }
                    R.id.drawer_customers -> {
                        if (!canManage) showToast(R.string.error_access_denied)
                        else navigateAdminDestination(AdminCustomersActivity::class.java)
                    }
                    R.id.drawer_team -> {
                        if (!canManage) showToast(R.string.error_access_denied)
                        else navigateAdminDestination(AdminTeamActivity::class.java)
                    }
                    R.id.drawer_platform_businesses -> {
                        if (!isPlatform) showToast(R.string.error_access_denied)
                        else navigateAdminDestination(PlatformBusinessesActivity::class.java)
                    }
                    R.id.drawer_platform_catalog -> {
                        if (!isPlatform) showToast(R.string.error_access_denied)
                        else navigateAdminDestination(PlatformCatalogActivity::class.java)
                    }
                    R.id.drawer_platform_categories -> {
                        if (!isPlatform) showToast(R.string.error_access_denied)
                        else navigateAdminDestination(PlatformCategoriesActivity::class.java)
                    }
                    R.id.drawer_platform_access -> {
                        if (!isPlatform) showToast(R.string.error_access_denied)
                        else navigateAdminDestination(PlatformAccessActivity::class.java)
                    }
                    R.id.drawer_platform_requests -> {
                        if (!isPlatform) showToast(R.string.error_access_denied)
                        else navigateAdminDestination(PlatformRequestsActivity::class.java)
                    }
                    R.id.drawer_platform_branch_requests -> {
                        if (!isPlatform) showToast(R.string.error_access_denied)
                        else {
                            startActivity(Intent(this@BaseActivity, AdminBranchesActivity::class.java).apply {
                                putExtra("status", "pending")
                            })
                        }
                    }
                    R.id.drawer_platform_messages -> {
                        if (!isPlatform) showToast(R.string.error_access_denied)
                        else navigateAdminDestination(PlatformMessagesActivity::class.java)
                    }
                    R.id.drawer_platform_announcements -> {
                        if (!isPlatform) showToast(R.string.error_access_denied)
                        else navigateAdminDestination(PlatformAnnouncementsActivity::class.java)
                    }
                    R.id.drawer_platform_settings -> {
                        if (!isPlatform) showToast(R.string.error_access_denied)
                        else navigateAdminDestination(PlatformSettingsActivity::class.java)
                    }
                    R.id.drawer_back_to_user_view -> {
                        startActivity(Intent(this@BaseActivity, HomeActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                        })
                        finishAffinity()
                    }
                    R.id.drawer_logout -> {
                        com.leon.be_nobat.ui.activities.auth.LogoutHelper.logoutAndRestart(this@BaseActivity)
                    }
                }
            }
            false
        }

        if (this !is AdminHomeActivity) {
            onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (drawerLayout.isDrawerOpen(GravityCompat.START)) {
                        drawerLayout.closeDrawer(GravityCompat.START)
                    } else {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                        isEnabled = true
                    }
                }
            })
        }
    }

    protected fun updateDrawerBadge(item: android.view.MenuItem?, count: Int, bgRes: Int) {
        if (item == null) return
        if (count <= 0) {
            item.actionView = null
            return
        }
        val textStr = if (count > 99) "+ 99" else count.toString()
        val display = if (PersianUtils.isEnglishLocale()) textStr else PersianUtils.toPersianDigits(textStr)
        setDrawerBadgeText(item, display, bgRes)
    }

    protected fun updateDrawerAlertBadge(item: android.view.MenuItem?, show: Boolean, bgRes: Int, label: String = "!") {
        if (item == null) return
        if (!show) {
            item.actionView = null
            return
        }
        setDrawerBadgeText(item, label, bgRes)
    }

    private fun setDrawerBadgeText(item: android.view.MenuItem, text: String, bgRes: Int) {
        val view = item.actionView ?: layoutInflater.inflate(R.layout.view_drawer_badge, null).also {
            it.layoutParams = android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            )
            item.actionView = it
        }
        val tv = view.findViewById<android.widget.TextView>(R.id.tvDrawerBadge) ?: return
        val density = resources.displayMetrics.density
        val sizePx = (22 * density).toInt()
        tv.text = text
        tv.setBackgroundResource(bgRes)
        tv.minimumWidth = sizePx
    }

    protected open fun isPlanExpiredLock(): Boolean = false

    private fun navigateAdminDestination(targetActivity: Class<*>) {
        val intent = Intent(this, targetActivity).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        startActivity(intent)
        if (this !is AdminHomeActivity) {
            finish()
        }
    }

    protected fun refreshAdminDrawerHeader() {
        val navView = findViewById<NavigationView>(R.id.navView) ?: return
        if (navView.headerCount == 0) return
        val headerView = navView.getHeaderView(0) ?: return

        lifecycleScope.launch {
            val session = tokenManager.currentSession()
            val user = session?.user
            if (user != null) {
                bindDrawerHeader(headerView, user)
            }
            runCatching {
                authRepository.getMe().onSuccess { freshUser ->
                    bindDrawerHeader(headerView, freshUser)
                }
            }
        }
    }

    private fun bindDrawerHeader(headerView: View, user: User) {
        val tvInitial = headerView.findViewById<TextView>(R.id.tvDrawerAvatarInitial)
        val ivAvatar = headerView.findViewById<ImageView>(R.id.ivDrawerAvatar)
        val cardAvatar = headerView.findViewById<View>(R.id.cardDrawerAvatar)
        val tvName = headerView.findViewById<TextView>(R.id.tvDrawerUserName)
        val tvRole = headerView.findViewById<TextView>(R.id.tvDrawerUserRole)
        val tvEmail = headerView.findViewById<TextView>(R.id.tvDrawerUserEmail)

        tvName?.text = user.displayName
        tvRole?.text = user.roleLabel(this@BaseActivity)
        tvEmail?.text = user.email ?: user.phoneNumber.orEmpty()

        cardAvatar?.setOnClickListener {
            startActivity(Intent(this@BaseActivity, ProfileActivity::class.java))
        }

        val avatarUrl = user.avatarUrl
        if (ivAvatar != null) {
            tvInitial?.isVisible = false
            ivAvatar.isVisible = true

            fun showDefaultAvatar() {
                ivAvatar.setImageResource(R.drawable.ic_person)
                ivAvatar.scaleType = ImageView.ScaleType.CENTER_INSIDE
                val pad = (9 * resources.displayMetrics.density).toInt()
                ivAvatar.setPadding(pad, pad, pad, pad)
                ivAvatar.imageTintList = ColorStateList.valueOf(
                    MaterialColors.getColor(ivAvatar, com.google.android.material.R.attr.colorOnPrimaryContainer)
                )
            }

            if (avatarUrl.isNullOrBlank()) {
                showDefaultAvatar()
            } else if (avatarUrl.startsWith("data:image/")) {
                val bitmap = runCatching {
                    val encoded = avatarUrl.substringAfter("base64,")
                    val bytes = Base64.decode(encoded, Base64.DEFAULT)
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }.getOrNull()
                if (bitmap != null) {
                    ivAvatar.setPadding(0, 0, 0, 0)
                    ivAvatar.imageTintList = null
                    ivAvatar.scaleType = ImageView.ScaleType.CENTER_CROP
                    ivAvatar.setImageBitmap(bitmap)
                } else {
                    showDefaultAvatar()
                }
            } else {
                val fullUrl = BeNobatApiConfig.resolveMediaUrl(avatarUrl)
                if (!fullUrl.isNullOrBlank()) {
                    ivAvatar.setPadding(0, 0, 0, 0)
                    ivAvatar.imageTintList = null
                    ivAvatar.scaleType = ImageView.ScaleType.CENTER_CROP
                    ivAvatar.load(fullUrl) {
                        crossfade(true)
                        placeholder(R.drawable.ic_person)
                        error(R.drawable.ic_person)
                        listener(
                            onSuccess = { _, _ ->
                                ivAvatar.setPadding(0, 0, 0, 0)
                                ivAvatar.imageTintList = null
                                ivAvatar.scaleType = ImageView.ScaleType.CENTER_CROP
                            },
                            onError = { _, _ ->
                                showDefaultAvatar()
                            }
                        )
                    }
                } else {
                    showDefaultAvatar()
                }
            }
        }
    }

    /**
     * Updates the admin cardError state with formatted, localized error message.
     */
    protected fun renderAdminError(error: Any?, onRetry: (() -> Unit)? = null) {
        val cardError = findViewById<View>(R.id.cardError) ?: return
        val tvErrorTitle = findViewById<android.widget.TextView>(R.id.tvErrorTitle)
        val tvError = findViewById<android.widget.TextView>(R.id.tvError)
        val ivErrorIcon = findViewById<android.widget.ImageView>(R.id.ivErrorIcon)
        val btnErrorAction = findViewById<android.widget.Button>(R.id.btnErrorAction)

        val errorMsg = when (error) {
            is Throwable -> error.message
            is String -> error
            else -> null
        }?.lowercase() ?: ""

        if (error != null && !errorMsg.contains("cancel") && !errorMsg.contains("standalonecoroutine")) {
            val formatted = ErrorFormatter.resolve(this, error)
            tvErrorTitle?.text = formatted.title
            tvError?.text = formatted.description
            cardError.visibility = View.VISIBLE

            if (formatted.isAuthError) {
                ivErrorIcon?.setImageResource(R.drawable.ic_person)
                val logoutAction = View.OnClickListener {
                    com.leon.be_nobat.ui.activities.auth.LogoutHelper.logoutAndRestart(this@BaseActivity)
                }
                btnErrorAction?.apply {
                    setText(R.string.action_login_again)
                    visibility = View.VISIBLE
                    setOnClickListener(logoutAction)
                }
                cardError.setOnClickListener(logoutAction)
            } else {
                btnErrorAction?.visibility = View.GONE
                btnErrorAction?.setOnClickListener(null)
                ivErrorIcon?.setImageResource(if (formatted.isConnectionError) R.drawable.ic_wifi_off else R.drawable.ic_refresh)
                if (onRetry != null) {
                    cardError.setOnClickListener { onRetry() }
                } else {
                    cardError.setOnClickListener(null)
                }
            }
        } else {
            btnErrorAction?.visibility = View.GONE
            cardError.visibility = View.GONE
        }
    }

    private var lastBackPressTime = 0L
    private var backToast: AppToast? = null

    /**
     * Shows a toast matching the application font and theme.
     */
    fun showToast(message: CharSequence, isLong: Boolean = false) {
        AppToast.makeText(this, message, if (isLong) 1 else 0).show()
    }

    /**
     * Shows a toast matching the application font and theme from a string resource.
     */
    fun showToast(messageRes: Int, isLong: Boolean = false) {
        AppToast.makeText(this, messageRes, if (isLong) 1 else 0).show()
    }

    /**
     * Enables double-back-to-exit behavior.
     * When pressed once, shows a toast prompting the user to press again within [intervalMs].
     * If pressed a second time within [intervalMs], triggers [onExit] (default finishAffinity()).
     * [intercept] can return true to consume the back press (e.g. closing an open drawer)
     * without triggering the exit flow.
     */
    protected fun setupDoubleBackToExit(
        intercept: (() -> Boolean)? = null,
        intervalMs: Long = 2000L,
        onExit: () -> Unit = { finishAffinity() }
    ) {
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (intercept?.invoke() == true) {
                    return
                }

                val now = System.currentTimeMillis()
                if (now - lastBackPressTime < intervalMs) {
                    backToast?.cancel()
                    onExit()
                } else {
                    lastBackPressTime = now
                    backToast?.cancel()
                    backToast = AppToast.makeText(
                        this@BaseActivity,
                        getString(R.string.press_back_again_to_exit),
                        0
                    )
                    backToast?.show()
                }
            }
        })
    }
}