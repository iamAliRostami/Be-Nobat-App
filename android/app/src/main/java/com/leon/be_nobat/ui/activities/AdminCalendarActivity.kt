package com.leon.be_nobat.ui.activities

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.tabs.TabLayout
import com.leon.be_nobat.R
import com.leon.be_nobat.domain.model.ManagementAppointment
import com.leon.be_nobat.helpers.BaseActivity
import com.leon.be_nobat.helpers.JalaliDateHelper
import com.leon.be_nobat.helpers.PersianUtils
import com.leon.be_nobat.helpers.StatusBadgeHelper
import com.leon.be_nobat.ui.adapters.AdminViewHolder
import com.leon.be_nobat.ui.adapters.BaseAdminAdapter
import com.leon.be_nobat.ui.adapters.simpleDiff
import com.leon.be_nobat.ui.view_models.admin.AdminCalendarUiState
import com.leon.be_nobat.ui.view_models.admin.AdminCalendarViewModel
import kotlinx.coroutines.launch
import org.koin.androidx.viewmodel.ext.android.viewModel
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class AdminCalendarActivity : BaseActivity() {
    override val layoutResourceId: Int = R.layout.activity_admin_list

    private val viewModel: AdminCalendarViewModel by viewModel()
    private lateinit var adapter: ApptsAdapter
    private lateinit var slotsAdapter: CalendarSlotsAdapter
    private lateinit var swipeRefresh: SwipeRefreshLayout
    private lateinit var listView: RecyclerView
    private lateinit var slotsGrid: RecyclerView
    private var isSettingUp = true
    private var hasResumedOnce = false
    private var smsDialogShowing = false

    private fun sendNextSms() {
        val appointment = viewModel.smsQueue.value.firstOrNull() ?: return
        val isReschedule = viewModel.isRescheduleSms(appointment.id)
        // Acknowledge before handing off to the SMS app so recreation cannot prompt twice.
        viewModel.acknowledgeSms(appointment.id)
        val msg = if (isReschedule) {
            com.leon.be_nobat.notifications.AppointmentSms.sendRescheduled(this, appointment)
        } else {
            com.leon.be_nobat.notifications.AppointmentSms.send(this, appointment)
        }
        showFeedback(msg)
    }

    private fun skipSms() {
        smsDialogShowing = false
        viewModel.smsQueue.value.firstOrNull()?.let { viewModel.acknowledgeSms(it.id) }
        showFeedback("وضعیت ذخیره شد؛ پیامک ارسال نشد.")
    }

    private fun processSmsQueue() {
        val next = viewModel.smsQueue.value.firstOrNull() ?: return
        if (smsDialogShowing) return
        if (com.leon.be_nobat.BuildConfig.DEMO_MODE ||
            com.leon.be_nobat.notifications.AppointmentMessages.phone(next.customerPhoneNumber) == null) {
            sendNextSms()
        } else {
            smsDialogShowing = true
            val isReschedule = viewModel.isRescheduleSms(next.id)
            val title = if (isReschedule) "پیامک اصلاح نوبت" else "پیامک وضعیت نوبت"
            val body = if (isReschedule) {
                "نوبت جابجا شد. برای ارسال پیامک اصلاح نوبت به مشتری، برنامهٔ پیامک گوشی باز می‌شود."
            } else {
                "وضعیت نوبت ذخیره شد. برای ارسال پیامک اطلاع‌رسانی به مشتری، برنامهٔ پیامک گوشی باز می‌شود."
            }
            MaterialAlertDialogBuilder(this)
                .setTitle(title)
                .setMessage(body)
                .setPositiveButton("ارسال پیامک") { _, _ ->
                    smsDialogShowing = false
                    sendNextSms()
                }
                .setNegativeButton("بدون پیامک") { _, _ -> skipSms() }
                .setOnCancelListener { skipSms() }
                .show()
        }
    }

    companion object {
        const val EXTRA_STATUS = "extra_status"
        const val EXTRA_DATE = "extra_date"
        const val EXTRA_CUSTOMER_ID = "extra_customer_id"
        const val EXTRA_CUSTOMER_NAME = "extra_customer_name"

        fun createIntent(
            context: Context,
            status: String? = null,
            date: String? = null,
            customerId: String? = null,
            customerName: String? = null,
        ): Intent {
            return Intent(context, AdminCalendarActivity::class.java).apply {
                status?.let { putExtra(EXTRA_STATUS, it) }
                date?.let { putExtra(EXTRA_DATE, it) }
                customerId?.let { putExtra(EXTRA_CUSTOMER_ID, it) }
                customerName?.let { putExtra(EXTRA_CUSTOMER_NAME, it) }
            }
        }
    }

    override fun setupViews() {
        val initialStatus = intent.getStringExtra(EXTRA_STATUS)
        val initialDate = intent.getStringExtra(EXTRA_DATE)
        val initialCustomerId = intent.getStringExtra(EXTRA_CUSTOMER_ID)
        val initialCustomerName = intent.getStringExtra(EXTRA_CUSTOMER_NAME)

        val headerTitle = if (!initialCustomerName.isNullOrBlank()) {
            "نوبت‌های $initialCustomerName"
        } else {
            getString(R.string.admin_calendar)
        }
        setupAdminHeader(headerTitle, currentMenuItemId = R.id.drawer_calendar)

        swipeRefresh = findViewById(R.id.swipeRefresh)
        swipeRefresh.setOnRefreshListener { viewModel.load() }

        // Setup Calendar Date Toolbar
        val layoutCalendarToolbar = findViewById<android.view.View>(R.id.layoutCalendarToolbar)
        layoutCalendarToolbar.isVisible = true

        findViewById<android.view.View>(R.id.btnCalendarToday).setOnClickListener {
            viewModel.changeDay(0)
        }
        findViewById<android.view.View>(R.id.btnCalendarPrev).setOnClickListener {
            viewModel.changeDay(-1)
        }
        findViewById<android.view.View>(R.id.btnCalendarNext).setOnClickListener {
            viewModel.changeDay(1)
        }
        findViewById<android.view.View>(R.id.layoutDateClickable).setOnClickListener {
            showDatePickerDialog()
        }

        val toggleDateMode = findViewById<MaterialButtonToggleGroup>(R.id.toggleDateMode)
        toggleDateMode.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked || isSettingUp) return@addOnButtonCheckedListener
            when (checkedId) {
                R.id.btnModeDay -> viewModel.setAllDates(false)
                R.id.btnModeAllDates -> viewModel.setAllDates(true)
            }
        }

        listView = findViewById(R.id.list)
        slotsGrid = findViewById(R.id.rvCalendarSlotsGrid)

        slotsAdapter = CalendarSlotsAdapter { slot -> onSlotClicked(slot) }
        slotsGrid.apply {
            layoutManager = androidx.recyclerview.widget.GridLayoutManager(this@AdminCalendarActivity, 4)
            adapter = slotsAdapter
        }

        adapter = ApptsAdapter(
            onItemClick = { appt -> showAppointmentDetails(appt) },
            onConfirm = { appt -> openConfirmRescheduleDialog(appt) },
            onComplete = { appt ->
                viewModel.changeStatus(appt.id, "Completed")
            },
            onNoShow = { appt ->
                viewModel.changeStatus(appt.id, "NoShow")
            },
            onCancel = { appt -> confirmCancel(appt) },
        )

        listView.apply {
            layoutManager = LinearLayoutManager(this@AdminCalendarActivity)
            this.adapter = this@AdminCalendarActivity.adapter
        }

        val tabs = findViewById<TabLayout>(R.id.statusTabs)
        val statusList = listOf(
            "" to getString(R.string.all),
            "Pending" to getString(R.string.appointment_status_pending),
            "Confirmed" to getString(R.string.appointment_status_confirmed),
            "Completed" to getString(R.string.appointment_status_completed),
            "Cancelled" to getString(R.string.appointment_status_cancelled),
            "NoShow" to getString(R.string.appointment_status_no_show)
        )

        var selectedIndex = 0
        statusList.forEachIndexed { index, (key, label) ->
            val tab = tabs.newTab().setText(label).also { it.tag = key }
            tabs.addTab(tab)
            if (!initialStatus.isNullOrBlank() && key.equals(initialStatus, ignoreCase = true)) {
                selectedIndex = index
            }
        }

        if (selectedIndex > 0) {
            tabs.getTabAt(selectedIndex)?.select()
        }

        tabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                if (isSettingUp) return
                viewModel.setStatusFilter((tab.tag as? String)?.ifBlank { null })
            }
            override fun onTabUnselected(tab: TabLayout.Tab) {}
            override fun onTabReselected(tab: TabLayout.Tab) {}
        })

        // Initialize ViewModel filters cleanly in one single batch
        viewModel.initFilters(initialStatus, initialDate, initialCustomerId, initialCustomerName)
        isSettingUp = false

        val fabAdd = findViewById<com.google.android.material.floatingactionbutton.FloatingActionButton>(R.id.fabAdd)
        fabAdd.isVisible = true
        fabAdd.contentDescription = "ثبت نوبت حضوری / متفرقه"
        fabAdd.setOnClickListener { openWalkInDialog(null) }

        findViewById<View>(R.id.layoutAvailabilityToolbar)?.isVisible = true
        findViewById<com.google.android.material.button.MaterialButton>(R.id.btnFilterBusiness)?.setOnClickListener {
            showBusinessFilterPicker()
        }
        findViewById<com.google.android.material.button.MaterialButton>(R.id.btnFilterBranch)?.setOnClickListener {
            showBranchFilterPicker()
        }
        findViewById<com.google.android.material.button.MaterialButton>(R.id.btnFilterResource)?.setOnClickListener {
            showResourceFilterPicker()
        }
        findViewById<com.google.android.material.button.MaterialButton>(R.id.btnClearFilters)?.setOnClickListener {
            viewModel.clearFilters()
        }
    }

    override fun onResume() {
        super.onResume()
        if (hasResumedOnce) {
            viewModel.load()
        }
        hasResumedOnce = true
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val newStatus = intent.getStringExtra(EXTRA_STATUS)
        val newDate = intent.getStringExtra(EXTRA_DATE)
        val newCustomerId = intent.getStringExtra(EXTRA_CUSTOMER_ID)
        val newCustomerName = intent.getStringExtra(EXTRA_CUSTOMER_NAME)

        if (!newCustomerName.isNullOrBlank()) {
            setupAdminHeader("نوبت‌های $newCustomerName", currentMenuItemId = R.id.drawer_calendar)
        }

        isSettingUp = true
        val tabs = findViewById<TabLayout>(R.id.statusTabs)
        for (i in 0 until tabs.tabCount) {
            val tag = tabs.getTabAt(i)?.tag as? String
            if ((newStatus.isNullOrBlank() && tag.isNullOrBlank()) || (!newStatus.isNullOrBlank() && tag.equals(newStatus, ignoreCase = true))) {
                tabs.getTabAt(i)?.select()
                break
            }
        }
        isSettingUp = false
        viewModel.initFilters(newStatus, newDate, newCustomerId, newCustomerName)
    }

    private fun showDatePickerDialog() {
        val currentIso = viewModel.state.value.dateFilter.ifBlank { null }
        com.leon.be_nobat.helpers.PersianDatePickerDialog.show(this, initialIsoDate = currentIso) { iso, _ ->
            viewModel.setDateFilter(iso)
        }
    }

    private fun showFeedback(message: String) {
        findViewById<android.view.View>(R.id.list)?.let {
            Snackbar.make(it, message, Snackbar.LENGTH_SHORT).show()
        }
    }

    private fun confirmCancel(appt: ManagementAppointment) {
        val customer = appt.customerName.ifBlank { getString(R.string.role_customer) }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.cancel_appointment_admin)
            .setMessage(getString(R.string.confirm_cancel_appointment_msg, customer))
            .setPositiveButton(R.string.confirm_cancel_positive) { _, _ ->
                viewModel.changeStatus(appt.id, "Cancelled")
            }
            .setNegativeButton(R.string.action_close, null)
            .show()
    }

    private fun showAppointmentDetails(item: ManagementAppointment) {
        val phone = if (!item.customerPhoneNumber.isNullOrBlank()) {
            item.customerPhoneNumber
        } else if (!item.customerEmail.isNullOrBlank() && item.customerEmail.startsWith("customer")) {
            val digits = item.customerEmail.filter { it.isDigit() }
            digits.toIntOrNull()?.let { n -> "0912%03d%04d".format(Locale.US, 100 + n, 2000 + n) }
        } else null

        val startCal = JalaliDateHelper.parseIsoToCalendar(item.startsAt)
        val timeStr = startCal?.let { "%02d:%02d".format(Locale.US, it.get(Calendar.HOUR_OF_DAY), it.get(Calendar.MINUTE)) } ?: "10:00"

        val details = buildString {
            append("${getString(R.string.label_customer, item.customerName.ifBlank { getString(R.string.role_customer) })}\n")
            if (!phone.isNullOrBlank()) {
                append("${getString(R.string.label_phone, PersianUtils.toPersianDigits(phone))}\n")
            } else {
                append("شماره تماس: ثبت نشده\n")
            }
            append("${getString(R.string.label_business, "${item.businessName} - ${item.branchName}")}\n")
            if (item.serviceNames.isNotEmpty()) {
                append("${getString(R.string.label_services, item.serviceNames.joinToString("، "))}\n")
            }
            if (!item.resourceName.isNullOrBlank()) {
                append("${getString(R.string.label_provider, item.resourceName)}\n")
            }
            append("${getString(R.string.label_time, JalaliDateHelper.formatIsoDateTime(item.startsAt))}\n")
            append("${getString(R.string.label_price, PersianUtils.formatPrice(item.finalPrice, item.currency))}\n")
            append("${getString(R.string.label_tracking_code, "\u200E${PersianUtils.toPersianDigits(item.trackingCode)}\u200E")}\n")
            append(getString(R.string.label_status, resolveStatusLabel(item.status)))
            if (item.status == "Cancelled") {
                append("\nلغو شده توسط: ${cancelledByLabel(item)} (این ساعت اکنون خالی است)")
            }
            if (item.customerNote.isNotBlank()) {
                append("\n${getString(R.string.label_customer_note, item.customerNote)}")
            }
        }

        val dialogView = layoutInflater.inflate(R.layout.dialog_admin_appointment_details, null)
        dialogView.findViewById<TextView>(R.id.tvApptDetailTitle).text =
            item.customerName.ifBlank { getString(R.string.admin_calendar) }
        dialogView.findViewById<TextView>(R.id.tvApptDetailTimeBadge).text =
            "ساعت ${PersianUtils.toPersianDigits(timeStr)}"
        dialogView.findViewById<TextView>(R.id.tvApptDetailBody).text = details

        val btnCall = dialogView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnApptCallPhone)
        val btnAddAnother = dialogView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnApptAddAnother)
        val btnMove = dialogView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnApptMove)
        val btnConfirm = dialogView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnApptConfirm)
        val btnComplete = dialogView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnApptComplete)
        val btnNoShow = dialogView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnApptNoShow)
        val btnCancel = dialogView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnApptCancel)
        val btnCopyCode = dialogView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnApptCopyCode)
        val btnClose = dialogView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnApptClose)

        val dialog = MaterialAlertDialogBuilder(this)
            .setView(dialogView)
            .create()

        if (!phone.isNullOrBlank()) {
            btnCall.isVisible = true
            btnCall.setOnClickListener {
                try {
                    startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone")))
                } catch (_: Exception) { }
            }
        }

        btnAddAnother.setOnClickListener {
            dialog.dismiss()
            openWalkInDialog(timeStr)
        }

        val canMove = item.status == "Pending" || item.status == "Confirmed"
        btnMove.isVisible = canMove
        btnMove.setOnClickListener {
            dialog.dismiss()
            openMoveAppointmentDialog(item)
        }

        btnCopyCode.isVisible = item.trackingCode.isNotBlank()
        btnCopyCode.setOnClickListener {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
            val clip = android.content.ClipData.newPlainText("tracking_code", item.trackingCode)
            clipboard?.setPrimaryClip(clip)
            com.leon.be_nobat.helpers.AppToast.show(this, getString(R.string.tracking_code_copied))
        }

        val hasStarted = (startCal?.timeInMillis ?: Long.MAX_VALUE) <= System.currentTimeMillis()
        when (item.status) {
            "Pending" -> {
                btnConfirm.isVisible = true
                btnCancel.isVisible = true
                btnConfirm.setOnClickListener {
                    dialog.dismiss()
                    openConfirmRescheduleDialog(item)
                }
                btnCancel.setOnClickListener {
                    dialog.dismiss()
                    viewModel.changeStatus(item.id, "Cancelled")
                }
            }
            "Confirmed" -> {
                btnComplete.isVisible = hasStarted
                btnNoShow.isVisible = hasStarted
                btnCancel.isVisible = true
                btnComplete.setOnClickListener {
                    dialog.dismiss()
                    viewModel.changeStatus(item.id, "Completed")
                }
                btnNoShow.setOnClickListener {
                    dialog.dismiss()
                    viewModel.changeStatus(item.id, "NoShow")
                }
                btnCancel.setOnClickListener {
                    dialog.dismiss()
                    viewModel.changeStatus(item.id, "Cancelled")
                }
            }
        }

        btnClose.setOnClickListener { dialog.dismiss() }
        dialog.show()
    }

    private fun openMoveAppointmentDialog(item: ManagementAppointment) {
        val dialogView = layoutInflater.inflate(R.layout.dialog_admin_move_appointment, null)
        val tvSubtitle = dialogView.findViewById<TextView>(R.id.tvMoveSubtitle)
        val etDate = dialogView.findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etMoveDate)
        val etTime = dialogView.findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etMoveTime)
        val btnPickSlot = dialogView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnMovePickSlot)
        val layoutConflict = dialogView.findViewById<View>(R.id.layoutMoveConflict)
        val tvConflictTitle = dialogView.findViewById<TextView>(R.id.tvMoveConflictTitle)
        val rgMode = dialogView.findViewById<android.widget.RadioGroup>(R.id.rgMoveConflictMode)
        val rbSwap = dialogView.findViewById<android.widget.RadioButton>(R.id.rbMoveSwap)
        val tvSwapTarget = dialogView.findViewById<TextView>(R.id.tvMoveSwapTarget)
        val tvError = dialogView.findViewById<TextView>(R.id.tvMoveError)

        listOf(etDate, etTime).forEach { et ->
            et.isFocusable = false
            et.isFocusableInTouchMode = false
            et.isClickable = true
            et.isCursorVisible = false
            et.keyListener = null
        }

        val startCal = JalaliDateHelper.parseIsoToCalendar(item.startsAt)
        val origDateIso = startCal?.let { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(it.time) }
        val origTime = startCal?.let { "%02d:%02d".format(Locale.US, it.get(Calendar.HOUR_OF_DAY), it.get(Calendar.MINUTE)) }
        var selectedDateIso = origDateIso
            ?: viewModel.state.value.dateFilter.ifBlank { JalaliDateHelper.getTodayIso() }
        var selectedTime = origTime ?: "10:00"

        tvSubtitle.text = "${item.customerName.ifBlank { "مشتری" }} — ${JalaliDateHelper.formatIsoDateTime(item.startsAt)}"
        etDate.setText(JalaliDateHelper.formatIsoToJalali(selectedDateIso))
        etTime.setText(PersianUtils.toPersianDigits(selectedTime))

        val endCal = JalaliDateHelper.parseIsoToCalendar(item.endsAt)
        val durationMillis = ((endCal?.timeInMillis ?: 0L) - (startCal?.timeInMillis ?: 0L)).coerceAtLeast(15 * 60_000L)

        var dayAppointments = emptyList<ManagementAppointment>()
        var daySlots = emptyList<com.leon.be_nobat.ui.view_models.admin.CalendarGridSlot>()
        var conflictingAppointments = emptyList<ManagementAppointment>()
        var selectedSwapTarget: ManagementAppointment? = null

        fun isSameAsCurrentTime(): Boolean =
            origDateIso != null && origTime != null && selectedDateIso == origDateIso && selectedTime == origTime

        fun updateConflictUi() {
            if (isSameAsCurrentTime()) {
                conflictingAppointments = emptyList()
                layoutConflict.isVisible = false
                selectedSwapTarget = null
                return
            }
            val targetIso = JalaliDateHelper.parseTimeToIso(selectedDateIso, selectedTime)
            val targetStartMillis = JalaliDateHelper.parseIsoToCalendar(targetIso)?.timeInMillis ?: 0L
            val targetEndMillis = targetStartMillis + durationMillis

            conflictingAppointments = dayAppointments.filter { other ->
                val oStart = JalaliDateHelper.parseIsoToCalendar(other.startsAt)?.timeInMillis ?: return@filter false
                val oEnd = JalaliDateHelper.parseIsoToCalendar(other.endsAt)?.timeInMillis ?: (oStart + 30 * 60_000L)
                oStart < targetEndMillis && oEnd > targetStartMillis
            }

            if (conflictingAppointments.isEmpty()) {
                layoutConflict.isVisible = false
                selectedSwapTarget = null
            } else {
                layoutConflict.isVisible = true
                tvConflictTitle.text = "در ساعت ${PersianUtils.toPersianDigits(selectedTime)} نوبت فعال دیگری ثبت شده است:"
                if (selectedSwapTarget == null || conflictingAppointments.none { it.id == selectedSwapTarget?.id }) {
                    selectedSwapTarget = conflictingAppointments.first()
                }
                val swapTarget = selectedSwapTarget
                if (rbSwap.isChecked && swapTarget != null) {
                    tvSwapTarget.isVisible = true
                    tvSwapTarget.text = if (conflictingAppointments.size > 1) {
                        "تعویض با: ${swapTarget.customerName} (برای تغییر ضربه بزنید)"
                    } else {
                        "نوبت «${swapTarget.customerName}» به ساعت ${PersianUtils.toPersianDigits(timeFormatFromIso(item.startsAt))} منتقل می‌شود."
                    }
                } else {
                    tvSwapTarget.isVisible = false
                }
            }
        }

        fun loadDayContext() {
            lifecycleScope.launch {
                val (appts, slots) = viewModel.getMoveDayData(
                    branchId = item.branchId,
                    businessId = item.businessId,
                    resourceId = item.resourceId,
                    dateIso = selectedDateIso,
                    excludeAppointmentId = item.id,
                )
                dayAppointments = appts
                daySlots = slots
                updateConflictUi()
            }
        }

        loadDayContext()

        rgMode.setOnCheckedChangeListener { _, _ -> updateConflictUi() }
        tvSwapTarget.setOnClickListener {
            if (conflictingAppointments.size <= 1) return@setOnClickListener
            val labels = conflictingAppointments.map {
                "${it.customerName} (${PersianUtils.toPersianDigits(timeFormatFromIso(it.startsAt))})"
            }.toTypedArray()
            MaterialAlertDialogBuilder(this)
                .setTitle("انتخاب نوبت برای تعویض")
                .setItems(labels) { _, which ->
                    selectedSwapTarget = conflictingAppointments[which]
                    updateConflictUi()
                }
                .show()
        }

        etDate.setOnClickListener {
            val cal = Calendar.getInstance()
            try {
                val parts = selectedDateIso.split("-").mapNotNull { it.toIntOrNull() }
                if (parts.size == 3) cal.set(parts[0], parts[1] - 1, parts[2])
            } catch (_: Exception) { }
            android.app.DatePickerDialog(
                this,
                R.style.ThemeOverlay_BeNobat_DatePickerDialog,
                { _, y, m, d ->
                    val chosen = Calendar.getInstance().apply { set(y, m, d) }
                    selectedDateIso = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(chosen.time)
                    etDate.setText(JalaliDateHelper.formatIsoToJalali(selectedDateIso))
                    loadDayContext()
                },
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH),
                cal.get(Calendar.DAY_OF_MONTH)
            ).show()
        }

        etTime.setOnClickListener {
            val parts = selectedTime.split(":").mapNotNull { it.toIntOrNull() }
            val h = parts.getOrElse(0) { 10 }
            val m = parts.getOrElse(1) { 0 }
            android.app.TimePickerDialog(
                this,
                { _, hourOfDay, minute ->
                    selectedTime = "%02d:%02d".format(Locale.US, hourOfDay, minute)
                    etTime.setText(PersianUtils.toPersianDigits(selectedTime))
                    updateConflictUi()
                },
                h, m, true
            ).show()
        }

        btnPickSlot.setOnClickListener {
            val slotSource = if (origDateIso == selectedDateIso) dayAppointments + item else dayAppointments
            val builtSlots = buildDaySlots(slotSource, daySlots.ifEmpty { null }, selectedDateIso)
            if (builtSlots.isEmpty()) {
                com.leon.be_nobat.helpers.AppToast.show(this, "ساعتی برای این روز یافت نشد.")
                return@setOnClickListener
            }
            val labels = builtSlots.map { slot ->
                val t = PersianUtils.toPersianDigits(slot.time)
                val otherAppts = slot.appointments.filter { it.id != item.id }
                val isCurrentSlot = origDateIso == selectedDateIso && origTime == slot.time
                if (isCurrentSlot && otherAppts.isNotEmpty()) {
                    "$t — زمان فعلی (${otherAppts.joinToString("، ") { it.customerName }})"
                } else if (isCurrentSlot) {
                    "$t — زمان فعلی"
                } else if (otherAppts.isNotEmpty()) {
                    "$t — پر (${otherAppts.joinToString("، ") { it.customerName }})"
                } else if (slot.isActive) {
                    "$t — آزاد"
                } else {
                    "$t — غیرفعال"
                }
            }.toTypedArray()
            MaterialAlertDialogBuilder(this)
                .setTitle("ساعات روز ${JalaliDateHelper.formatIsoToJalali(selectedDateIso)}")
                .setItems(labels) { _, which ->
                    selectedTime = builtSlots[which].time
                    etTime.setText(PersianUtils.toPersianDigits(selectedTime))
                    updateConflictUi()
                }
                .show()
        }

        val dialog = MaterialAlertDialogBuilder(this)
            .setView(dialogView)
            .setPositiveButton("ثبت جابجایی", null)
            .setNegativeButton(R.string.action_cancel, null)
            .create()

        dialog.setOnShowListener {
            val btnSubmit = dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE)
            btnSubmit.setOnClickListener {
                if (isSameAsCurrentTime()) {
                    tvError.text = "زمان انتخاب‌شده با زمان فعلی نوبت یکسان است."
                    tvError.isVisible = true
                    return@setOnClickListener
                }
                val targetStartsAtIso = JalaliDateHelper.parseTimeToIso(selectedDateIso, selectedTime)
                val hasConflict = conflictingAppointments.isNotEmpty()
                val swapWithId = if (hasConflict && rbSwap.isChecked) selectedSwapTarget?.id else null
                val allowOverlap = hasConflict && !rbSwap.isChecked

                btnSubmit.isEnabled = false
                btnSubmit.text = "در حال ثبت..."
                tvError.isVisible = false

                viewModel.moveAppointment(
                    appointmentId = item.id,
                    targetStartsAt = targetStartsAtIso,
                    swapWithAppointmentId = swapWithId,
                    allowOverlap = allowOverlap,
                ) { success, errorMsg ->
                    if (success) {
                        dialog.dismiss()
                        com.leon.be_nobat.helpers.AppToast.show(
                            this@AdminCalendarActivity,
                            if (swapWithId != null) "زمان دو نوبت با موفقیت جابجا شد." else "نوبت با موفقیت جابجا شد."
                        )
                    } else {
                        btnSubmit.isEnabled = true
                        btnSubmit.text = "ثبت جابجایی"
                        tvError.text = errorMsg ?: "خطا در جابجایی نوبت"
                        tvError.isVisible = true
                    }
                }
            }
        }
        dialog.show()
    }

    private fun timeFormatFromIso(iso: String): String {
        val cal = JalaliDateHelper.parseIsoToCalendar(iso) ?: return ""
        return "%02d:%02d".format(Locale.US, cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE))
    }

    override fun observeViewModel() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.smsQueue.collect { processSmsQueue() } }
                viewModel.state.collect { render(it) }
            }
        }
    }

    private fun render(state: AdminCalendarUiState) {
        swipeRefresh.isRefreshing = state.loading
        findViewById<android.widget.ProgressBar>(R.id.loadingProgress).isVisible = state.loading && state.items.isEmpty()
        renderAdminError(state.error) { viewModel.load() }
        updateFilterBar(state)

        val emptyStateView = findViewById<android.widget.TextView>(R.id.emptyStateText)
        val isSlotsOverview = state.statusFilter.isNullOrBlank() && !state.allDates
        if (isSlotsOverview) {
            listView.isVisible = false
            val slots = buildDaySlots(state.items, state.activeSlots, state.dateFilter)
            slotsGrid.isVisible = slots.isNotEmpty()
            slotsAdapter.submitList(slots)
            emptyStateView.text = getString(R.string.calendar_no_slots_or_appointments)
            emptyStateView.isVisible = !state.loading && slots.isEmpty()
        } else {
            slotsGrid.isVisible = false
            listView.isVisible = true
            adapter.submitList(state.items)
            emptyStateView.text = getString(R.string.empty_list)
            emptyStateView.isVisible = !state.loading && state.items.isEmpty()
        }

        // Date toolbar rendering
        val tvCalendarDate = findViewById<android.widget.TextView>(R.id.tvCalendarDate)
        val toggleDateMode = findViewById<MaterialButtonToggleGroup>(R.id.toggleDateMode)
        val btnPrev = findViewById<android.view.View>(R.id.btnCalendarPrev)
        val btnNext = findViewById<android.view.View>(R.id.btnCalendarNext)
        val btnToday = findViewById<android.view.View>(R.id.btnCalendarToday)
        val layoutDateClickable = findViewById<android.view.View>(R.id.layoutDateClickable)

        if (state.allDates) {
            tvCalendarDate.text = getString(R.string.calendar_all_dates)
            if (toggleDateMode.checkedButtonId != R.id.btnModeAllDates) {
                toggleDateMode.check(R.id.btnModeAllDates)
            }
            btnPrev.isEnabled = false
            btnNext.isEnabled = false
            btnPrev.alpha = 0.35f
            btnNext.alpha = 0.35f
            layoutDateClickable.isEnabled = false
            layoutDateClickable.alpha = 0.6f
            btnToday.isEnabled = true
            btnToday.alpha = 1.0f
        } else {
            val dateDisplay = JalaliDateHelper.formatIsoToJalaliDisplay(state.dateFilter)
            tvCalendarDate.text = dateDisplay
            if (toggleDateMode.checkedButtonId != R.id.btnModeDay) {
                toggleDateMode.check(R.id.btnModeDay)
            }
            btnPrev.isEnabled = true
            btnNext.isEnabled = true
            btnPrev.alpha = 1.0f
            btnNext.alpha = 1.0f
            layoutDateClickable.isEnabled = true
            layoutDateClickable.alpha = 1.0f
            val isToday = (state.dateFilter == JalaliDateHelper.getTodayIso())
            btnToday.isEnabled = !isToday
            btnToday.alpha = if (isToday) 0.5f else 1.0f
        }
    }

    private fun updateFilterBar(state: AdminCalendarUiState) {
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
        findViewById<com.google.android.material.button.MaterialButton>(R.id.btnFilterResource)?.apply {
            if (state.selectedResourceId != null) {
                text = "${getString(R.string.filter_provider_title)}: ${state.selectedResourceName ?: ""}"
                setStrokeColorResource(R.color.colorPrimary)
            } else {
                text = getString(R.string.filter_all_providers)
                setStrokeColorResource(R.color.colorOutline)
            }
        }
        findViewById<View>(R.id.btnClearFilters)?.isVisible = false
        findViewById<android.widget.TextView>(R.id.tvAvailabilityFilterSummary)?.text = listOfNotNull(
            state.selectedBusinessName,
            state.selectedBranchName,
            state.selectedResourceName,
        ).joinToString(" • ").ifBlank { "—" }
        findViewById<android.widget.TextView>(R.id.tvAvailabilityCount)?.text =
            "${PersianUtils.toPersianDigits(state.items.size)} نوبت"
    }

    private fun showBusinessFilterPicker() {
        val s = viewModel.state.value
        val options = s.businesses.map { it.id to it.name }
        if (options.isEmpty()) return
        val labels = options.map { it.second }.toTypedArray()
        val checkedIdx = options.indexOfFirst { it.first == s.selectedBusinessId }.coerceAtLeast(0)
        MaterialAlertDialogBuilder(this)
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
        val options = s.filterBranches.map { it.id to it.name }
        if (options.isEmpty()) return
        val labels = options.map { it.second }.toTypedArray()
        val checkedIdx = options.indexOfFirst { it.first == s.selectedBranchId }.coerceAtLeast(0)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.filter_branch_title)
            .setSingleChoiceItems(labels, checkedIdx) { dialog, which ->
                viewModel.setBranchFilter(options[which].first)
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showResourceFilterPicker() {
        val s = viewModel.state.value
        val options = s.filterResources.map { it.id to it.name }
        if (options.isEmpty()) return
        val labels = options.map { it.second }.toTypedArray()
        val checkedIdx = options.indexOfFirst { it.first == s.selectedResourceId }.coerceAtLeast(0)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.filter_provider_title)
            .setSingleChoiceItems(labels, checkedIdx) { dialog, which ->
                viewModel.setResourceFilter(options[which].first)
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun resolveStatusLabel(status: String): String = when (status) {
        "Pending" -> getString(R.string.appointment_status_pending)
        "Confirmed" -> getString(R.string.appointment_status_confirmed)
        "Completed" -> getString(R.string.appointment_status_completed)
        "Cancelled" -> getString(R.string.appointment_status_cancelled)
        "NoShow" -> getString(R.string.appointment_status_no_show)
        else -> status
    }

    private class ApptsAdapter(
        private val onItemClick: (ManagementAppointment) -> Unit,
        private val onConfirm: (ManagementAppointment) -> Unit,
        private val onComplete: (ManagementAppointment) -> Unit,
        private val onNoShow: (ManagementAppointment) -> Unit,
        private val onCancel: (ManagementAppointment) -> Unit,
    ) : BaseAdminAdapter<ManagementAppointment>(
        simpleDiff({ a, b -> a.id == b.id }, { a, b -> a == b })
    ) {
        override fun bindHolder(holder: AdminViewHolder, item: ManagementAppointment) {
            holder.binding.apply {
                root.setOnClickListener { onItemClick(item) }
                tvTitle.text = item.customerName.ifBlank { item.businessName }
                val isEn = PersianUtils.isEnglishLocale()
                val providerLabel = if (isEn) "Provider:" else "ارائه‌دهنده:"
                val provider = item.resourceName?.let { " • $providerLabel $it" } ?: ""
                val commaSep = if (isEn) ", " else "، "
                tvSubtitle.text = "${item.businessName} • ${item.branchName} • ${item.serviceNames.joinToString(commaSep)}$provider"
                val dateStr = JalaliDateHelper.formatIsoDateTime(item.startsAt)
                val priceStr = PersianUtils.formatPrice(item.finalPrice, item.currency)
                val codeStr = "\u200E${PersianUtils.toPersianDigits(item.trackingCode)}\u200E"
                val priceLabel = if (isEn) "Price:" else "مبلغ:"
                val codeLabel = if (isEn) "Tracking:" else "کد پیگیری:"
                tvBody.text = "$dateStr • $priceLabel $priceStr • $codeLabel $codeStr"
                val copyTrackingCodeAction = {
                    if (item.trackingCode.isNotBlank()) {
                        val clipboard = root.context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                        val clip = android.content.ClipData.newPlainText("tracking_code", item.trackingCode)
                        clipboard?.setPrimaryClip(clip)
                        com.leon.be_nobat.helpers.AppToast.show(root.context, root.context.getString(R.string.tracking_code_copied))
                    }
                }
                tvBody.setOnClickListener { copyTrackingCodeAction() }
                root.setOnLongClickListener {
                    copyTrackingCodeAction()
                    true
                }

                com.leon.be_nobat.helpers.StatusBadgeHelper.applyAppointmentStatus(tvStatus, item.status)
                com.leon.be_nobat.helpers.StatusBadgeHelper.applyAppointmentStatusIndicator(viewStatusIndicator, item.status)

                val hasStarted = (JalaliDateHelper.parseIsoToCalendar(item.startsAt)?.timeInMillis ?: Long.MAX_VALUE) <= System.currentTimeMillis()
                btnAction1.isVisible = item.status == "Pending" || (item.status == "Confirmed" && hasStarted)
                btnActionNoShow.isVisible = item.status == "Confirmed" && hasStarted
                btnAction2.isVisible = item.status == "Pending" || item.status == "Confirmed"

                btnAction1.text = root.context.getString(
                    if (item.status == "Pending") R.string.confirm_appointment else R.string.complete_appointment
                )
                btnAction2.text = root.context.getString(R.string.cancel_appointment_admin)

                btnAction1.setOnClickListener {
                    val next = if (item.status == "Pending") onConfirm else onComplete
                    next(item)
                }
                btnActionNoShow.setOnClickListener { onNoShow(item) }
                btnAction2.setOnClickListener { onCancel(item) }
            }
        }
    }

    private fun buildDaySlots(
        items: List<ManagementAppointment>,
        activeSlots: List<com.leon.be_nobat.ui.view_models.admin.CalendarGridSlot>?,
        dateIso: String,
    ): List<CalendarSlotItem> {
        fun minuteOfDay(iso: String): Int? {
            val cal = JalaliDateHelper.parseIsoToCalendar(iso) ?: return null
            return cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        }

        val activeSpans = items
            .filter { it.status != "Cancelled" }
            .mapNotNull { appt ->
                val s = minuteOfDay(appt.startsAt) ?: return@mapNotNull null
                val eRaw = minuteOfDay(appt.endsAt)
                val e = if (eRaw == null || eRaw <= s) 1440 else eRaw
                s to e
            }
            .sortedBy { it.first }

        val allStarts = items.mapNotNull { minuteOfDay(it.startsAt) }.sorted()

        val activeRanges: List<Pair<Int, Int>>
        val minActiveStart: Int
        val maxActiveEnd: Int
        if (activeSlots != null) {
            if (activeSlots.isEmpty() && allStarts.isEmpty()) return emptyList()
            val ranges = mutableListOf<Pair<Int, Int>>()
            var minS = Int.MAX_VALUE
            var maxE = Int.MIN_VALUE
            activeSlots.forEach { slot ->
                val parts = slot.time.split(":")
                val m = parts[0].toInt() * 60 + parts[1].toInt()
                if (m < minS) minS = m
                if (m + 30 > maxE) maxE = minOf(1440, m + 30)
                if (slot.isActive) {
                    val endM = minOf(1440, m + 30)
                    if (ranges.isNotEmpty() && ranges.last().second == m) {
                        ranges[ranges.lastIndex] = ranges.last().first to endM
                    } else {
                        ranges.add(m to endM)
                    }
                }
            }
            activeRanges = ranges
            minActiveStart = if (minS == Int.MAX_VALUE) 600 else minS
            maxActiveEnd = if (maxE == Int.MIN_VALUE) 1140 else maxE
        } else {
            var startHour = 10
            var endHour = 18
            items.forEach { appt ->
                val cal = JalaliDateHelper.parseIsoToCalendar(appt.startsAt)
                if (cal != null) {
                    val h = cal.get(Calendar.HOUR_OF_DAY)
                    if (h < startHour) startHour = h
                    if (h > endHour) endHour = h
                }
            }
            minActiveStart = startHour * 60
            maxActiveEnd = minOf(1440, (endHour + 1) * 60)
            activeRanges = listOf(minActiveStart to maxActiveEnd)
        }

        val generatedSlots: List<Pair<Int, Boolean>> = if (activeRanges.isEmpty()) {
            allStarts.map { (it / 30) * 30 }.distinct().sorted().map { it to false }
        } else {
            val minApptStart = if (allStarts.isNotEmpty()) (allStarts.first() / 30) * 30 else minActiveStart
            val maxApptEnd = when {
                activeSpans.isNotEmpty() -> activeSpans.maxOf { it.second }
                allStarts.isNotEmpty() -> allStarts.last() + 30
                else -> maxActiveEnd
            }
            val minSpan = minOf(minActiveStart, minApptStart)
            val maxSpan = maxOf(maxActiveEnd, maxApptEnd)

            val list = mutableListOf<Pair<Int, Boolean>>()
            var startMin = minSpan
            while (startMin < 1440) {
                val overlapping = activeSpans.filter { it.first <= startMin && it.second > startMin }
                val nextMin = if (overlapping.isNotEmpty()) {
                    minOf(1440, maxOf(startMin + 1, overlapping.maxOf { it.second }))
                } else {
                    val upcoming = activeSpans.firstOrNull { it.first > startMin && it.first < startMin + 30 }
                    if (upcoming != null) upcoming.first else minOf(1440, startMin + 30)
                }

                val endMin = minOf(1440, nextMin)
                val inActive = activeRanges.any { (rs, re) -> startMin < re && endMin > rs }
                val hasAppt = overlapping.isNotEmpty() || allStarts.any { it in startMin until endMin }
                if (!inActive && !hasAppt && startMin >= maxSpan) break
                if (inActive || hasAppt || (startMin in minActiveStart until maxActiveEnd)) {
                    list.add(startMin to inActive)
                }
                if (nextMin <= startMin) break
                startMin = nextMin
            }
            list
        }

        val minBookableMillis = System.currentTimeMillis() + 30 * 60_000L
        return generatedSlots.mapIndexed { idx, (startMin, isActive) ->
            val timeStr = "%02d:%02d".format(Locale.US, startMin / 60, startMin % 60)
            val nextStartMin = if (idx + 1 < generatedSlots.size) generatedSlots[idx + 1].first else startMin + 30
            val matching = items.filter { appt ->
                val apptMin = minuteOfDay(appt.startsAt) ?: return@filter false
                apptMin in startMin until nextStartMin
            }
            val slotIso = JalaliDateHelper.parseTimeToIso(dateIso, timeStr)
            val slotMillis = JalaliDateHelper.parseIsoToCalendar(slotIso)?.timeInMillis ?: Long.MAX_VALUE
            val hasActive = matching.any { it.status != "Cancelled" }
            val isUnbookable = !hasActive && isActive && slotMillis <= minBookableMillis
            CalendarSlotItem(timeStr, matching, isActive = isActive, isUnbookable = isUnbookable)
        }
    }

    private fun cancelledByLabel(appt: ManagementAppointment): String {
        val actor = appt.cancelledBy?.takeIf { it.isNotBlank() }
        val customer = appt.customerName.ifBlank { getString(R.string.role_customer) }
        return if (actor == null || actor == "مشتری") "مشتری ($customer)" else actor
    }

    private fun onSlotClicked(slot: CalendarSlotItem) {
        val activeAppts = slot.appointments.filter { it.status != "Cancelled" }
        val cancelledAppts = slot.appointments.filter { it.status == "Cancelled" }

        if (activeAppts.isEmpty() && cancelledAppts.isEmpty()) {
            MaterialAlertDialogBuilder(this)
                .setTitle(getString(R.string.label_time, PersianUtils.toPersianDigits(slot.time)))
                .setMessage("در این ساعت نوبتی ثبت نشده است (ساعت آزاد).")
                .setPositiveButton("ثبت نوبت حضوری") { _, _ ->
                    openWalkInDialog(slot.time)
                }
                .setNegativeButton(R.string.action_close, null)
                .show()
        } else if (activeAppts.isEmpty()) {
            val info = cancelledAppts.joinToString("\n") { appt ->
                val customer = appt.customerName.ifBlank { getString(R.string.role_customer) }
                "• نوبت $customer توسط ${cancelledByLabel(appt)} لغو شده است."
            }
            MaterialAlertDialogBuilder(this)
                .setTitle("${getString(R.string.label_time, PersianUtils.toPersianDigits(slot.time))} (ساعت آزاد)")
                .setMessage("این ساعت هم‌اکنون خالی و قابل رزرو است.\n\n$info")
                .setPositiveButton("ثبت نوبت حضوری") { _, _ ->
                    openWalkInDialog(slot.time)
                }
                .setNeutralButton("جزئیات نوبت لغوشده") { _, _ ->
                    showAppointmentDetails(cancelledAppts.first())
                }
                .setNegativeButton(R.string.action_close, null)
                .show()
        } else if (activeAppts.size == 1) {
            showAppointmentDetails(activeAppts.first())
        } else {
            val names = activeAppts.map { appt ->
                val name = appt.customerName.ifBlank { appt.businessName }
                val status = resolveStatusLabel(appt.status)
                "$name ($status)"
            }.toTypedArray()
            MaterialAlertDialogBuilder(this)
                .setTitle("نوبت‌های ساعت ${PersianUtils.toPersianDigits(slot.time)}")
                .setItems(names) { _, which ->
                    showAppointmentDetails(activeAppts[which])
                }
                .setNeutralButton("ثبت نوبت دیگر") { _, _ ->
                    openWalkInDialog(slot.time)
                }
                .setNegativeButton(R.string.action_close, null)
                .show()
        }
    }

    private fun openWalkInDialog(defaultTime: String?) {
        val dialogView = layoutInflater.inflate(R.layout.dialog_admin_walk_in, null)
        val etName = dialogView.findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etWalkInCustomerName)
        val etPhone = dialogView.findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etWalkInCustomerPhone)
        com.leon.be_nobat.helpers.PhonePasteHelper.attach(
            dialogView.findViewById(R.id.layoutWalkInPhone),
            etPhone,
        )
        val etBranch = dialogView.findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etWalkInBranch)
        val layoutService = dialogView.findViewById<com.google.android.material.textfield.TextInputLayout>(R.id.layoutWalkInService)
        val etService = dialogView.findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etWalkInService)
        val etResource = dialogView.findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etWalkInResource)
        val etDate = dialogView.findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etWalkInDate)
        val etTime = dialogView.findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etWalkInTime)
        val etNote = dialogView.findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etWalkInNote)
        val tvError = dialogView.findViewById<android.widget.TextView>(R.id.tvWalkInError)

        listOf(etBranch, etResource, etDate, etTime).forEach { et ->
            et.isFocusable = false
            et.isFocusableInTouchMode = false
            et.isClickable = true
            et.isCursorVisible = false
            et.keyListener = null
            et.isSingleLine = true
            et.maxLines = 1
            et.ellipsize = android.text.TextUtils.TruncateAt.END
        }
        etService.isFocusable = false
        etService.isFocusableInTouchMode = false
        etService.isClickable = true
        etService.isCursorVisible = false
        etService.keyListener = null
        etService.maxLines = 2
        etService.ellipsize = android.text.TextUtils.TruncateAt.END

        var selectedDateIso = viewModel.state.value.dateFilter.ifBlank { JalaliDateHelper.getTodayIso() }
        var selectedTime = defaultTime ?: "10:00"

        etDate.setText(JalaliDateHelper.formatIsoToJalali(selectedDateIso))
        etTime.setText(PersianUtils.toPersianDigits(selectedTime))

        var branches = emptyList<com.leon.be_nobat.domain.model.ManagementBranch>()
        var services = emptyList<com.leon.be_nobat.domain.model.ManagementService>()
        var resources = emptyList<com.leon.be_nobat.domain.model.ManagementResource>()

        var selectedBranch: com.leon.be_nobat.domain.model.ManagementBranch? = null
        val selectedServices = linkedSetOf<com.leon.be_nobat.domain.model.ManagementService>()
        var selectedResource: com.leon.be_nobat.domain.model.ManagementResource? = null

        fun updateBranch(b: com.leon.be_nobat.domain.model.ManagementBranch?) {
            selectedBranch = b
            etBranch.setText(b?.let {
                val bName = it.businessName
                val hasMultipleBusinesses = branches.mapNotNull { br -> br.businessName }.distinct().size > 1
                if (hasMultipleBusinesses && !bName.isNullOrBlank() && it.name.isNotBlank() && !it.name.contains(bName)) {
                    "$bName - ${it.name}"
                } else {
                    it.name.ifBlank { bName ?: "" }
                }
            } ?: "")
        }

        fun updateServicesDisplay() {
            if (selectedServices.isEmpty()) {
                etService.setText("")
                layoutService.helperText = null
            } else {
                etService.setText(selectedServices.joinToString("، ") { it.name })
                val totalMinutes = selectedServices.sumOf { it.durationMinutes }
                val totalPrice = selectedServices.sumOf { it.price }
                val currency = selectedServices.first().currency
                layoutService.helperText = "${PersianUtils.toPersianDigits(selectedServices.size.toString())} خدمت • ${PersianUtils.toPersianDigits(totalMinutes.toString())} دقیقه • ${PersianUtils.formatPrice(totalPrice, currency)}"
            }
        }

        fun updateResource(r: com.leon.be_nobat.domain.model.ManagementResource?) {
            selectedResource = r
            etResource.setText(r?.name ?: "بدون ارائه‌دهنده (شعبه بدون کارمند)")
        }

        fun loadServicesAndResourcesForBranch(branch: com.leon.be_nobat.domain.model.ManagementBranch) {
            services = emptyList()
            resources = emptyList()
            selectedServices.clear()
            updateServicesDisplay()
            selectedResource = null
            etResource.setText("در حال بارگذاری...")
            lifecycleScope.launch {
                val loadedServices = viewModel.getServices(businessId = branch.businessId, branchId = branch.id)
                val loadedResources = viewModel.getResources(branchId = branch.id, businessId = branch.businessId)
                if (selectedBranch?.id != branch.id) return@launch
                services = loadedServices
                resources = loadedResources
                if (services.isNotEmpty()) {
                    selectedServices.add(services.first())
                }
                updateServicesDisplay()
                val activeResourceId = viewModel.state.value.selectedResourceId
                val defaultRes = loadedResources.firstOrNull { it.id == activeResourceId } ?: loadedResources.firstOrNull()
                updateResource(defaultRes)
            }
        }

        lifecycleScope.launch {
            branches = viewModel.getBranches()
            if (branches.isNotEmpty()) {
                val currentState = viewModel.state.value
                val initialBranch = currentState.selectedBranchId?.let { bid -> branches.firstOrNull { it.id == bid } }
                    ?: currentState.selectedBusinessId?.let { bizId -> branches.firstOrNull { it.businessId == bizId } }
                    ?: branches.first()
                updateBranch(initialBranch)
                loadServicesAndResourcesForBranch(initialBranch)
            }
        }

        etBranch.setOnClickListener {
            if (branches.isEmpty()) return@setOnClickListener
            val hasMultipleBusinesses = branches.mapNotNull { br -> br.businessName }.distinct().size > 1
            val names = branches.map {
                val bName = it.businessName
                if (hasMultipleBusinesses && !bName.isNullOrBlank() && it.name.isNotBlank() && !it.name.contains(bName)) {
                    "$bName - ${it.name}"
                } else {
                    it.name.ifBlank { bName ?: "" }
                }
            }.toTypedArray()
            MaterialAlertDialogBuilder(this)
                .setTitle("انتخاب شعبه")
                .setItems(names) { _, which ->
                    val chosenBranch = branches[which]
                    if (selectedBranch?.id != chosenBranch.id) {
                        updateBranch(chosenBranch)
                        loadServicesAndResourcesForBranch(chosenBranch)
                    }
                }
                .show()
        }

        etService.setOnClickListener {
            if (services.isEmpty()) return@setOnClickListener
            val names = services.map {
                "${it.name} (${PersianUtils.formatPrice(it.price, it.currency)} - ${PersianUtils.toPersianDigits(it.durationMinutes.toString())} دقیقه)"
            }.toTypedArray()
            val tempSelectedIds = selectedServices.map { it.id }.toMutableSet()
            val checkedItems = services.map { it.id in tempSelectedIds }.toBooleanArray()
            MaterialAlertDialogBuilder(this)
                .setTitle("انتخاب خدمات")
                .setMultiChoiceItems(names, checkedItems) { _, which, isChecked ->
                    val svcId = services[which].id
                    if (isChecked) tempSelectedIds.add(svcId) else tempSelectedIds.remove(svcId)
                }
                .setPositiveButton("تأیید") { _, _ ->
                    selectedServices.clear()
                    selectedServices.addAll(services.filter { it.id in tempSelectedIds })
                    updateServicesDisplay()
                }
                .setNegativeButton(R.string.action_cancel, null)
                .show()
        }

        etResource.setOnClickListener {
            if (resources.isEmpty()) {
                com.leon.be_nobat.helpers.AppToast.show(this, "ارائه‌دهنده‌ای برای این شعبه ثبت نشده است.")
                return@setOnClickListener
            }
            val list = resources.map { it.name }
            MaterialAlertDialogBuilder(this)
                .setTitle("انتخاب ارائه‌دهنده")
                .setItems(list.toTypedArray()) { _, which ->
                    updateResource(resources[which])
                }
                .show()
        }

        etDate.setOnClickListener {
            val cal = Calendar.getInstance()
            try {
                val parts = selectedDateIso.split("-").mapNotNull { it.toIntOrNull() }
                if (parts.size == 3) cal.set(parts[0], parts[1] - 1, parts[2])
            } catch (_: Exception) {}
            android.app.DatePickerDialog(
                this,
                R.style.ThemeOverlay_BeNobat_DatePickerDialog,
                { _, y, m, d ->
                    val chosen = Calendar.getInstance().apply { set(y, m, d) }
                    selectedDateIso = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(chosen.time)
                    etDate.setText(JalaliDateHelper.formatIsoToJalali(selectedDateIso))
                },
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH),
                cal.get(Calendar.DAY_OF_MONTH)
            ).show()
        }

        etTime.setOnClickListener {
            val parts = selectedTime.split(":").mapNotNull { it.toIntOrNull() }
            val h = if (parts.isNotEmpty()) parts[0] else 10
            val m = if (parts.size > 1) parts[1] else 0
            android.app.TimePickerDialog(
                this,
                { _, hourOfDay, minute ->
                    selectedTime = "%02d:%02d".format(Locale.US, hourOfDay, minute)
                    etTime.setText(PersianUtils.toPersianDigits(selectedTime))
                },
                h, m, true
            ).show()
        }

        val dialog = MaterialAlertDialogBuilder(this)
            .setView(dialogView)
            .setPositiveButton("ثبت و تأیید نوبت", null)
            .setNegativeButton(R.string.action_cancel, null)
            .create()

        dialog.setOnShowListener {
            val btnSubmit = dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE)
            btnSubmit.setOnClickListener {
                val branch = selectedBranch
                if (branch == null || selectedServices.isEmpty()) {
                    tvError.text = "شعبه و حداقل یک نوع خدمت الزامی هستند."
                    tvError.isVisible = true
                    return@setOnClickListener
                }
                if (resources.isNotEmpty() && selectedResource == null) {
                    tvError.text = "لطفاً ارائه‌دهنده / کارمند را انتخاب کنید."
                    tvError.isVisible = true
                    return@setOnClickListener
                }
                val name = etName.text?.toString()?.trim()
                val phone = etPhone.text?.toString()?.trim()
                val note = etNote.text?.toString()?.trim()
                val startsAtIso = JalaliDateHelper.parseTimeToIso(selectedDateIso, selectedTime)

                btnSubmit.isEnabled = false
                btnSubmit.text = "در حال ثبت..."
                tvError.isVisible = false

                viewModel.createWalkInAppointment(
                    branchId = branch.id,
                    serviceIds = selectedServices.map { it.id },
                    resourceId = selectedResource?.id,
                    startsAt = startsAtIso,
                    customerName = name,
                    phoneNumber = phone,
                    note = note,
                ) { success, errorMsg ->
                    if (success) {
                        dialog.dismiss()
                        com.leon.be_nobat.helpers.AppToast.show(this@AdminCalendarActivity, "نوبت با موفقیت ثبت و تأیید شد.")
                    } else {
                        btnSubmit.isEnabled = true
                        btnSubmit.text = "ثبت و تأیید نوبت"
                        tvError.text = errorMsg ?: "خطا در ثبت نوبت"
                        tvError.isVisible = true
                    }
                }
            }
        }
        dialog.show()
    }

    private fun openConfirmRescheduleDialog(appt: ManagementAppointment) {
        val dialog = BottomSheetDialog(this)
        val sheetView = layoutInflater.inflate(R.layout.dialog_confirm_reschedule, null)
        dialog.setContentView(sheetView)

        val btnClose = sheetView.findViewById<View>(R.id.btnCloseDialog)
        val tvMeta = sheetView.findViewById<TextView>(R.id.tvAppointmentMeta)
        val tvReqTime = sheetView.findViewById<TextView>(R.id.tvRequestedTime)
        val btnPrev = sheetView.findViewById<View>(R.id.btnDayPrev)
        val btnNext = sheetView.findViewById<View>(R.id.btnDayNext)
        val tvDateDisplay = sheetView.findViewById<TextView>(R.id.tvSelectedDateDisplay)
        val progress = sheetView.findViewById<View>(R.id.progressSlots)
        val tvEmpty = sheetView.findViewById<View>(R.id.tvEmptySlots)
        val rvSlots = sheetView.findViewById<RecyclerView>(R.id.rvRescheduleSlots)
        val btnClear = sheetView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnClearReschedule)
        val btnConfirm = sheetView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnConfirmAction)

        btnClose.setOnClickListener { dialog.dismiss() }

        val customer = appt.customerName.ifBlank { getString(R.string.role_customer) }
        val services = appt.serviceNames.joinToString("، ")
        val provider = if (!appt.resourceName.isNullOrBlank()) " · ${appt.resourceName}" else ""
        tvMeta.text = "$customer · $services$provider"
        tvReqTime.text = "زمان درخواستی مشتری: ${JalaliDateHelper.formatIsoDateTime(appt.startsAt)}"

        val apptCal = JalaliDateHelper.parseIsoToCalendar(appt.startsAt) ?: Calendar.getInstance()
        val currentDate = Calendar.getInstance().apply { time = apptCal.time }
        var selectedSlot: String? = null

        fun updateSelectionUI() {
            if (selectedSlot != null) {
                btnConfirm.text = "تأیید و انتقال به ساعت ${PersianUtils.toPersianDigits(selectedSlot)}"
                btnClear.isVisible = true
            } else {
                btnConfirm.text = "تأیید در زمان درخواستی"
                btnClear.isVisible = false
            }
        }

        class RescheduleSlotAdapter(
            private var slots: List<String>,
        ) : RecyclerView.Adapter<RescheduleSlotAdapter.VH>() {
            fun setSlots(newSlots: List<String>) {
                slots = newSlots
                notifyDataSetChanged()
            }

            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
                val v = layoutInflater.inflate(R.layout.item_booking_slot, parent, false)
                return VH(v)
            }

            override fun onBindViewHolder(holder: VH, position: Int) {
                val slot = slots[position]
                holder.bind(slot, slot == selectedSlot) {
                    selectedSlot = if (selectedSlot == slot) null else slot
                    updateSelectionUI()
                    notifyDataSetChanged()
                }
            }

            override fun getItemCount() = slots.size

            inner class VH(view: View) : RecyclerView.ViewHolder(view) {
                private val card = view.findViewById<MaterialCardView>(R.id.cardSlot)
                private val tv = view.findViewById<TextView>(R.id.tvTime)
                private val badge = view.findViewById<View>(R.id.tvBookedBadge)

                fun bind(slot: String, isSelected: Boolean, onClick: () -> Unit) {
                    card.setOnClickListener { onClick() }
                    badge.isVisible = false
                    tv.text = PersianUtils.toPersianDigits(slot)
                    if (isSelected) {
                        card.setCardBackgroundColor(com.google.android.material.color.MaterialColors.getColor(itemView, androidx.appcompat.R.attr.colorPrimary))
                        card.strokeColor = com.google.android.material.color.MaterialColors.getColor(itemView, androidx.appcompat.R.attr.colorPrimary)
                        tv.setTextColor(com.google.android.material.color.MaterialColors.getColor(itemView, com.google.android.material.R.attr.colorOnPrimary))
                    } else {
                        card.setCardBackgroundColor(com.google.android.material.color.MaterialColors.getColor(itemView, com.google.android.material.R.attr.colorSurface))
                        card.strokeColor = androidx.core.content.ContextCompat.getColor(itemView.context, R.color.colorOutline)
                        tv.setTextColor(com.google.android.material.color.MaterialColors.getColor(itemView, com.google.android.material.R.attr.colorOnSurface))
                    }
                }
            }
        }

        val slotAdapter = RescheduleSlotAdapter(emptyList())
        rvSlots.layoutManager = androidx.recyclerview.widget.GridLayoutManager(this, 4)
        rvSlots.adapter = slotAdapter

        fun loadSlotsForCurrentDate() {
            val iso = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(currentDate.time)
            tvDateDisplay.text = JalaliDateHelper.formatIsoToJalaliDisplay(iso)
            progress.isVisible = true
            tvEmpty.isVisible = false
            rvSlots.isVisible = false
            lifecycleScope.launch {
                val slots = viewModel.loadRescheduleSlots(appt, iso)
                progress.isVisible = false
                if (slots.isEmpty()) {
                    tvEmpty.isVisible = true
                    rvSlots.isVisible = false
                } else {
                    tvEmpty.isVisible = false
                    rvSlots.isVisible = true
                    slotAdapter.setSlots(slots)
                }
            }
        }

        btnPrev.setOnClickListener {
            currentDate.add(Calendar.DAY_OF_YEAR, -1)
            selectedSlot = null
            updateSelectionUI()
            loadSlotsForCurrentDate()
        }

        btnNext.setOnClickListener {
            currentDate.add(Calendar.DAY_OF_YEAR, 1)
            selectedSlot = null
            updateSelectionUI()
            loadSlotsForCurrentDate()
        }

        btnClear.setOnClickListener {
            selectedSlot = null
            updateSelectionUI()
            slotAdapter.notifyDataSetChanged()
        }

        btnConfirm.setOnClickListener {
            val isoDate = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(currentDate.time)
            val newStartsAt = if (selectedSlot != null) {
                JalaliDateHelper.parseTimeToIso(isoDate, selectedSlot!!)
            } else null

            btnConfirm.isEnabled = false
            viewModel.confirmAppointment(appt.id, newStartsAt) { success, err ->
                dialog.dismiss()
                if (success) {
                    showFeedback(if (newStartsAt != null) "نوبت تأیید و منتقل شد." else "نوبت تأیید شد.")
                } else {
                    showFeedback(err ?: "تأیید نوبت انجام نشد.")
                }
            }
        }

        loadSlotsForCurrentDate()
        updateSelectionUI()
        dialog.show()
    }

    data class CalendarSlotItem(
        val time: String,
        val appointments: List<ManagementAppointment> = emptyList(),
        val isActive: Boolean = true,
        val isUnbookable: Boolean = false,
    )

    private class CalendarSlotsAdapter(
        private val onSlotClick: (CalendarSlotItem) -> Unit,
    ) : RecyclerView.Adapter<CalendarSlotsAdapter.SlotViewHolder>() {
        private var items: List<CalendarSlotItem> = emptyList()

        fun submitList(list: List<CalendarSlotItem>) {
            items = list
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SlotViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_admin_calendar_slot, parent, false)
            return SlotViewHolder(view)
        }

        override fun onBindViewHolder(holder: SlotViewHolder, position: Int) {
            holder.bind(items[position], onSlotClick)
        }

        override fun getItemCount(): Int = items.size

        class SlotViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val cardSlot: MaterialCardView = itemView.findViewById(R.id.cardSlot)
            private val tvTime: TextView = itemView.findViewById(R.id.tvTime)
            private val tvStatusBadge: TextView = itemView.findViewById(R.id.tvStatusBadge)

            fun bind(item: CalendarSlotItem, onClick: (CalendarSlotItem) -> Unit) {
                val ctx = itemView.context
                tvTime.text = PersianUtils.toPersianDigits(item.time)
                val activeAppts = item.appointments.filter { it.status != "Cancelled" }
                val cancelledAppts = item.appointments.filter { it.status == "Cancelled" }
                if (activeAppts.isEmpty() && item.isUnbookable) {
                    cardSlot.isEnabled = false
                    cardSlot.isClickable = false
                    cardSlot.setOnClickListener(null)
                    cardSlot.alpha = 0.85f
                    tvStatusBadge.isVisible = true
                    tvStatusBadge.text = "غیرقابل رزرو"
                    tvStatusBadge.setTextColor(androidx.core.content.ContextCompat.getColor(ctx, R.color.colorSlotUnbookableBadgeText))
                    tvStatusBadge.backgroundTintList = android.content.res.ColorStateList.valueOf(androidx.core.content.ContextCompat.getColor(ctx, R.color.colorSlotUnbookableBadgeBg))
                    cardSlot.setStrokeColor(androidx.core.content.ContextCompat.getColor(ctx, R.color.colorSlotUnbookableStroke))
                    cardSlot.setCardBackgroundColor(androidx.core.content.ContextCompat.getColor(ctx, R.color.colorSlotUnbookableBackground))
                } else if (activeAppts.isEmpty() && !item.isActive) {
                    cardSlot.isEnabled = false
                    cardSlot.isClickable = false
                    cardSlot.setOnClickListener(null)
                    cardSlot.alpha = 0.72f
                    tvStatusBadge.isVisible = true
                    tvStatusBadge.text = "غیرفعال"
                    tvStatusBadge.setTextColor(androidx.core.content.ContextCompat.getColor(ctx, R.color.colorSlotInactiveText))
                    tvStatusBadge.backgroundTintList = android.content.res.ColorStateList.valueOf(androidx.core.content.ContextCompat.getColor(ctx, R.color.colorSlotInactiveBadgeBg))
                    cardSlot.setStrokeColor(androidx.core.content.ContextCompat.getColor(ctx, R.color.colorSlotInactiveStroke))
                    cardSlot.setCardBackgroundColor(androidx.core.content.ContextCompat.getColor(ctx, R.color.colorSlotInactiveBackground))
                } else if (activeAppts.isEmpty()) {
                    cardSlot.isEnabled = true
                    cardSlot.isClickable = true
                    cardSlot.alpha = 1.0f
                    cardSlot.setOnClickListener { onClick(item) }
                    if (cancelledAppts.isNotEmpty()) {
                        tvStatusBadge.isVisible = true
                        tvStatusBadge.backgroundTintList = null
                        tvStatusBadge.text = "خالی (لغوشده)"
                        StatusBadgeHelper.applyBadgeStyle(tvStatusBadge, StatusBadgeHelper.BadgeStyle.NEUTRAL)
                    } else {
                        tvStatusBadge.isVisible = false
                    }
                    cardSlot.setStrokeColor(androidx.core.content.ContextCompat.getColor(ctx, R.color.colorOutline))
                    cardSlot.setCardBackgroundColor(com.google.android.material.color.MaterialColors.getColor(itemView, com.google.android.material.R.attr.colorSurface))
                } else {
                    cardSlot.isEnabled = true
                    cardSlot.isClickable = true
                    cardSlot.alpha = 1.0f
                    cardSlot.setOnClickListener { onClick(item) }
                    tvStatusBadge.isVisible = true
                    tvStatusBadge.backgroundTintList = null
                    val primary = activeAppts.first()
                    StatusBadgeHelper.applyAppointmentStatus(tvStatusBadge, primary.status)
                    if (activeAppts.size > 1) {
                        tvStatusBadge.text = "${PersianUtils.toPersianDigits(activeAppts.size)} نوبت"
                    }
                    val strokeColor = when (primary.status) {
                        "Pending" -> R.color.status_indicator_pending
                        "Confirmed" -> R.color.status_indicator_confirmed
                        "Completed" -> R.color.status_indicator_completed
                        "Cancelled" -> R.color.status_indicator_cancelled
                        else -> R.color.colorOutline
                    }
                    cardSlot.setStrokeColor(androidx.core.content.ContextCompat.getColor(itemView.context, strokeColor))
                }
            }
        }
    }
}

