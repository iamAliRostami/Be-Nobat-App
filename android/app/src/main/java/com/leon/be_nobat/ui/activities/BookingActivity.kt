package com.leon.be_nobat.ui.activities

import android.app.DatePickerDialog
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.activity.addCallback
import androidx.core.view.isVisible
import androidx.core.widget.NestedScrollView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.MaterialAutoCompleteTextView
import com.google.android.material.textfield.TextInputLayout
import com.leon.be_nobat.R
import com.leon.be_nobat.data.local.TokenManager
import com.leon.be_nobat.databinding.ItemServiceSelectableBinding
import com.leon.be_nobat.domain.model.Service
import com.leon.be_nobat.domain.model.Slot
import com.leon.be_nobat.helpers.BaseActivity
import com.leon.be_nobat.helpers.JalaliDateHelper
import com.leon.be_nobat.helpers.PersianDatePickerDialog
import com.leon.be_nobat.helpers.PersianUtils
import com.leon.be_nobat.helpers.toPersianDigits
import com.leon.be_nobat.ui.adapters.simpleDiff
import com.leon.be_nobat.ui.view_models.BookingUiState
import com.leon.be_nobat.ui.view_models.BookingViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

data class BookingDayItem(
    val isoDate: String,
    val weekday: String,
    val dayNumber: String,
    val monthName: String,
    val isToday: Boolean,
)

class BookingActivity : BaseActivity() {
    override val layoutResourceId: Int = R.layout.activity_booking

    private val viewModel: BookingViewModel by viewModel()
    private val tokenManager: TokenManager by inject()
    private var hasAutoShownTermsDialog = false

    private var servicesAdapter: ServicesAdapter? = null
    private var dateStripAdapter: DateStripAdapter? = null
    private var slotsAdapter: SlotsAdapter? = null
    private var windowOffsetDays: Int = 0
    private var hasNavigatedToSuccess: Boolean = false
    private var receiptJob: Job? = null
    private var lastBranchNames = emptyList<String>()
    private var lastRenderedDate: String? = null
    private var lastSlotSource: Pair<List<Slot>, String?>? = null
    private var renderedSlots = emptyList<Slot>()
    private val pickDepositReceiptLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            receiptJob?.cancel()
            val branchId = viewModel.state.value.branchId
            receiptJob = lifecycleScope.launch {
                try {
                    val receipt = withContext(Dispatchers.IO) {
                        val limit = 5 * 1024 * 1024
                        val output = ByteArrayOutputStream()
                        val stream = contentResolver.openInputStream(uri) ?: throw IOException("Missing receipt")
                        stream.use { input ->
                            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                            while (true) {
                                val count = input.read(buffer, 0, minOf(buffer.size, limit - output.size() + 1))
                                if (count < 0) break
                                if (output.size() + count > limit) return@withContext null
                                output.write(buffer, 0, count)
                            }
                        }
                        if (output.size() == 0) throw IOException("Empty receipt")
                        val encoded = android.util.Base64.encodeToString(output.toByteArray(), android.util.Base64.NO_WRAP)
                        val type = contentResolver.getType(uri)?.takeIf { it.startsWith("image/") } ?: "image/jpeg"
                        encoded to type
                    }
                    if (viewModel.state.value.branchId != branchId) return@launch
                    if (receipt == null) {
                        showToast(getString(R.string.booking_receipt_size_error))
                    } else {
                        viewModel.setDepositReceipt(receipt.first, receipt.second, uri.lastPathSegment ?: "receipt.jpg")
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    showToast(getString(R.string.error_generic))
                }
            }
        }
    }

    private var lastProviderOptions: List<String> = emptyList()

    override fun setupViews() {
        setupAdminHeader(getString(R.string.book_now)) {
            handleBackPress()
        }

        onBackPressedDispatcher.addCallback(this) {
            handleBackPress()
        }

        val bizId = intent.getStringExtra("businessId") ?: ""
        val branchIdExtra = intent.getStringExtra("branchId")
        val serviceIdExtra = intent.getStringExtra("serviceId")
        val dateExtra = intent.getStringExtra("selectedDate")
        val slotStartsAtExtra = intent.getStringExtra("slotStartsAt")
        val slotResourceIdExtra = intent.getStringExtra("slotResourceId")
        viewModel.setBusinessId(bizId, branchIdExtra, serviceIdExtra, dateExtra, slotStartsAtExtra, slotResourceIdExtra)

        // Services List setup (Step 1)
        servicesAdapter = ServicesAdapter(
            selectedIds = { viewModel.state.value.selectedServiceIds },
            onToggle = { viewModel.toggleService(it) },
        )
        findViewById<RecyclerView>(R.id.servicesList).apply {
            layoutManager = LinearLayoutManager(this@BookingActivity)
            adapter = servicesAdapter
        }

        // Step 1 Continue button
        findViewById<View>(R.id.btnStep1Next).setOnClickListener {
            if (viewModel.state.value.selectedServices.isEmpty()) {
                showToast(getString(R.string.booking_select_service_first))
            } else {
                viewModel.setStep(2)
                findViewById<NestedScrollView>(R.id.scrollBooking).smoothScrollTo(0, 0)
            }
        }

        // Horizontal Date Strip setup (Step 2)
        dateStripAdapter = DateStripAdapter(
            getSelectedDate = { viewModel.state.value.date },
            onSelect = viewModel::setDate
        )
        findViewById<RecyclerView>(R.id.rvDateStrip).apply {
            layoutManager = LinearLayoutManager(this@BookingActivity, LinearLayoutManager.HORIZONTAL, false)
            adapter = dateStripAdapter
        }
        refreshDateStrip(windowOffsetDays)

        findViewById<View>(R.id.btnPrevWindow).setOnClickListener {
            if (windowOffsetDays > 0) {
                windowOffsetDays = maxOf(0, windowOffsetDays - 7)
                refreshDateStrip(windowOffsetDays)
            }
        }
        findViewById<View>(R.id.btnNextWindow).setOnClickListener {
            val maxDays = effectiveMaxAdvanceDays()
            if (windowOffsetDays + 14 <= maxDays) {
                windowOffsetDays += 7
                refreshDateStrip(windowOffsetDays)
            }
        }
        findViewById<View>(R.id.btnPickCalendar).setOnClickListener {
            showStandardCalendar()
        }

        // Time Slots Grid setup (Step 2 - 3 columns)
        slotsAdapter = SlotsAdapter(
            getSelectedSlot = { viewModel.state.value.selectedSlot },
            onSelect = { slot ->
                viewModel.selectSlot(slot)
                slotsAdapter?.notifyDataSetChanged()
            }
        )
        findViewById<RecyclerView>(R.id.rvSlots).apply {
            layoutManager = GridLayoutManager(this@BookingActivity, 3)
            adapter = slotsAdapter
        }

        // Step 2 Navigation buttons
        findViewById<View>(R.id.btnStep2Back).setOnClickListener {
            viewModel.setStep(1)
            findViewById<NestedScrollView>(R.id.scrollBooking).smoothScrollTo(0, 0)
        }
        findViewById<View>(R.id.btnStep2Next).setOnClickListener {
            if (viewModel.state.value.selectedSlot == null) {
                showToast(getString(R.string.booking_select_slot))
            } else {
                viewModel.setStep(3)
                findViewById<NestedScrollView>(R.id.scrollBooking).smoothScrollTo(0, 0)
            }
        }

        // Step 3 Navigation buttons
        findViewById<View>(R.id.btnStep3Back).setOnClickListener {
            viewModel.setStep(2)
            findViewById<NestedScrollView>(R.id.scrollBooking).smoothScrollTo(0, 0)
        }

        findViewById<View>(R.id.btnUploadDepositReceipt)?.setOnClickListener {
            pickDepositReceiptLauncher.launch("image/*")
        }

        // Pre-fill user phone if logged in
        val tilPhone = findViewById<com.google.android.material.textfield.TextInputLayout>(R.id.tilPhone)
        val etPhone = findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etPhone)
        com.leon.be_nobat.helpers.PhonePasteHelper.attach(tilPhone, etPhone)
        lifecycleScope.launch {
            val phone = tokenManager.currentSession()?.user?.phoneNumber
            if (!phone.isNullOrBlank()) {
                etPhone.setText(phone)
            }
        }

        // Terms agreement checkbox & rules text listeners
        val cbTerms = findViewById<com.google.android.material.checkbox.MaterialCheckBox>(R.id.cbTerms)
        cbTerms.setOnCheckedChangeListener { _, isChecked ->
            if (viewModel.state.value.termsAccepted != isChecked) {
                viewModel.setTerms(isChecked)
            }
        }

        findViewById<View>(R.id.tvTermsText)?.let { tv ->
            val termsHtml = getString(R.string.accept_terms_with_link)
            (tv as? TextView)?.text = android.text.Html.fromHtml(termsHtml, android.text.Html.FROM_HTML_MODE_LEGACY)
            tv.setOnClickListener {
                showBookingRulesDialog()
            }
        }

        // Confirm button
        findViewById<com.google.android.material.button.MaterialButton>(R.id.btnConfirm).setOnClickListener {
            lifecycleScope.launch {
                if (tokenManager.currentSession() == null) {
                    MaterialAlertDialogBuilder(this@BookingActivity)
                        .setTitle(R.string.login_required_title)
                        .setMessage(R.string.login_required_desc)
                        .setPositiveButton(R.string.login) { _, _ ->
                            val intent = Intent(this@BookingActivity, LoginActivity::class.java).apply {
                                putExtra(LoginActivity.EXTRA_RETURN_TARGET, BookingActivity::class.java.name)
                                putExtra(LoginActivity.EXTRA_BUSINESS_ID, viewModel.state.value.businessId)
                            }
                            startActivity(intent)
                        }
                        .setNegativeButton(android.R.string.cancel, null)
                        .show()
                    return@launch
                }

                val etDeposit = findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etDepositTrackingCode)
                if (etDeposit != null) {
                    viewModel.setDepositTrackingCode(etDeposit.text.toString())
                }
                if (viewModel.state.value.isDepositRequired &&
                    viewModel.state.value.depositReceiptBase64.isNullOrBlank()) {
                    showToast("ثبت بیعانه برای این نوبت الزامی است. لطفاً تصویر فیش واریز را الصاق کنید.")
                    return@launch
                }
                viewModel.setPhone(findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etPhone).text.toString())
                viewModel.setNote(findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etNote).text.toString())
                viewModel.setTerms(findViewById<com.google.android.material.checkbox.MaterialCheckBox>(R.id.cbTerms).isChecked)
                viewModel.book()
            }
        }
    }

    private fun handleBackPress() {
        val state = viewModel.state.value
        if (state.bookedTrackingCode != null) {
            finish()
            return
        }
        when (state.currentStep) {
            3 -> {
                viewModel.setStep(2)
                findViewById<NestedScrollView>(R.id.scrollBooking)?.smoothScrollTo(0, 0)
            }
            2 -> {
                viewModel.setStep(1)
                findViewById<NestedScrollView>(R.id.scrollBooking)?.smoothScrollTo(0, 0)
            }
            else -> finish()
        }
    }

    private var lastMaxAdvanceDays: Int = 90

    private fun effectiveMaxAdvanceDays(): Int {
        val state = viewModel.state.value
        return state.selectedBranch?.maxAdvanceDays ?: 90
    }

    private fun maxAdvanceIsoDate(): String {
        val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, effectiveMaxAdvanceDays()) }
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
    }

    private fun refreshDateStrip(offset: Int) {
        val maxDays = effectiveMaxAdvanceDays()
        val days = buildDayItems(offset)
        dateStripAdapter?.submitList(days)
        findViewById<View>(R.id.btnPrevWindow)?.isEnabled = offset > 0
        findViewById<View>(R.id.btnNextWindow)?.isEnabled = (offset + 14) <= maxDays
    }

    private fun buildDayItems(startOffset: Int): List<BookingDayItem> {
        val items = mutableListOf<BookingDayItem>()
        val cal = Calendar.getInstance()
        val todayIso = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
        val endExclusive = minOf(startOffset + 14, effectiveMaxAdvanceDays() + 1)
        for (i in startOffset until endExclusive) {
            val c = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, i) }
            val iso = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(c.time)
            val parts = iso.split("-").mapNotNull { it.toIntOrNull() }
            if (parts.size == 3) {
                val j = JalaliDateHelper.gregorianToJalali(parts[0], parts[1], parts[2])
                val weekdayIdx = when (c.get(Calendar.DAY_OF_WEEK)) {
                    Calendar.SATURDAY -> 0
                    Calendar.SUNDAY -> 1
                    Calendar.MONDAY -> 2
                    Calendar.TUESDAY -> 3
                    Calendar.WEDNESDAY -> 4
                    Calendar.THURSDAY -> 5
                    Calendar.FRIDAY -> 6
                    else -> 0
                }
                items.add(
                    BookingDayItem(
                        isoDate = iso,
                        weekday = JalaliDateHelper.getWeekdayName(weekdayIdx),
                        dayNumber = PersianUtils.toPersianDigits(j.day),
                        monthName = j.monthName,
                        isToday = (iso == todayIso)
                    )
                )
            }
        }
        return items
    }

    private fun showStandardCalendar() {
        val currentIso = viewModel.state.value.date.ifBlank { null }
        val todayIso = JalaliDateHelper.getTodayIso()
        val maxIso = maxAdvanceIsoDate()
        PersianDatePickerDialog.show(this, initialIsoDate = currentIso, minIsoDate = todayIso, maxIsoDate = maxIso) { iso, _ ->
            val chosenCal = JalaliDateHelper.parseIsoToCalendar(iso)
            val todayCal = Calendar.getInstance()
            val diffMs = if (chosenCal != null) chosenCal.timeInMillis - todayCal.timeInMillis else 0L
            val daysDiff = maxOf(0, (diffMs / (1000 * 60 * 60 * 24)).toInt())
            windowOffsetDays = (daysDiff / 7) * 7
            viewModel.setDate(iso)
            refreshDateStrip(windowOffsetDays)
        }
    }

    override fun observeViewModel() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { render(it) }
            }
        }
    }

    private fun render(state: BookingUiState) {
        val isSuccess = state.bookedTrackingCode != null

        val maxDays = state.selectedBranch?.maxAdvanceDays ?: 90
        if (maxDays != lastMaxAdvanceDays) {
            lastMaxAdvanceDays = maxDays
            if (windowOffsetDays > maxDays) windowOffsetDays = 0
            refreshDateStrip(windowOffsetDays)
        }

        // Display error toast if present and clear it
        if (!state.error.isNullOrBlank()) {
            val errorText = com.leon.be_nobat.helpers.ErrorFormatter.format(this, state.error)
            showToast(errorText, isLong = true)
            viewModel.clearError()
        }

        // Step visibility
        findViewById<View>(R.id.layoutStepProgress).isVisible = !isSuccess
        findViewById<View>(R.id.layoutSuccess).isVisible = isSuccess
        findViewById<View>(R.id.layoutStep1).isVisible = !isSuccess && state.currentStep == 1
        findViewById<View>(R.id.layoutStep2).isVisible = !isSuccess && state.currentStep == 2
        findViewById<View>(R.id.layoutStep3).isVisible = !isSuccess && state.currentStep == 3

        if (!isSuccess) {
            renderStepProgress(state.currentStep)
            if (state.currentStep == 3 && !hasAutoShownTermsDialog) {
                hasAutoShownTermsDialog = true
                showBookingRulesDialog()
            }
        }

        // Branch dropdown
        val branchTv = findViewById<MaterialAutoCompleteTextView>(R.id.dropdownBranch)
        if (state.branches.isNotEmpty()) {
            val branchNames = state.branches.map { it.name }
            if (branchNames != lastBranchNames) {
                lastBranchNames = branchNames
                branchTv.setSimpleItems(branchNames.toTypedArray())
            }
            branchTv.setOnItemClickListener { _, _, pos, _ ->
                val chosen = state.branches.getOrNull(pos)
                if (chosen != null && chosen.id != state.branchId) {
                    receiptJob?.cancel()
                    findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etDepositTrackingCode)?.text?.clear()
                    viewModel.selectBranch(chosen.id)
                }
            }
            val currentBranch = state.branches.firstOrNull { it.id == state.branchId }
            if (currentBranch != null && branchTv.text.toString() != currentBranch.name) {
                branchTv.setText(currentBranch.name, false)
            }
        }

        // Services (Step 1)
        servicesAdapter?.submitList(state.services)

        // Step 1 Summary Card
        val hasServices = state.selectedServices.isNotEmpty()
        val btnStep1Next = findViewById<View>(R.id.btnStep1Next)
        btnStep1Next.isEnabled = hasServices
        btnStep1Next.alpha = if (hasServices) 1.0f else 0.5f

        val tvStep1Duration = findViewById<TextView>(R.id.tvStep1Duration)
        val tvStep1Price = findViewById<TextView>(R.id.tvStep1Price)
        tvStep1Duration.text = getString(
            R.string.selected_services_badge,
            PersianUtils.toPersianDigits(state.selectedServices.size)
        ) + " • " + PersianUtils.formatDuration(state.totalDuration)
        tvStep1Price.text = PersianUtils.formatPrice(state.totalPrice.toLong())

        // Provider dropdown (Step 2)
        renderProviderDropdown(state)

        // Date selection display text & adapter refresh (Step 2)
        val selectedDateDisplay = JalaliDateHelper.formatIsoToJalaliDisplay(state.date)
        if (state.date != lastRenderedDate) {
            lastRenderedDate = state.date
            findViewById<TextView>(R.id.tvSelectedDateDisplay).text = selectedDateDisplay
            dateStripAdapter?.notifyDataSetChanged()
        }

        // Time slots grid (Step 2)
        val rawSlots = state.slots?.slots.orEmpty()
        val slotSource = rawSlots to state.selectedProviderId
        if (slotSource != lastSlotSource) {
            lastSlotSource = slotSource
            val baseSlots = rawSlots
                .filter { state.selectedProviderId == null || it.resourceId == state.selectedProviderId }
                .groupBy { it.startsAt }
                .map { (_, group) ->
                    group.firstOrNull { it.isAvailable }
                        ?: group.firstOrNull { it.status == "Booked" }
                        ?: group.first()
                }
            renderedSlots = fillInactiveSlotGaps(baseSlots)
            slotsAdapter?.submitList(renderedSlots)
        }
        val slots = renderedSlots
        findViewById<View>(R.id.progressSlots).isVisible = state.loadingSlots || state.loadingProviders
        findViewById<View>(R.id.tvNoSlots).isVisible = (state.slots != null && slots.isEmpty() && !state.loadingSlots)

        val badge = findViewById<TextView>(R.id.tvSlotsCountBadge)
        if (!state.loadingSlots && slots.isNotEmpty()) {
            badge.isVisible = true
            val availCount = slots.count { it.isAvailable }
            badge.text = getString(R.string.booking_available_slots_count, PersianUtils.toPersianDigits(availCount))
        } else {
            badge.isVisible = false
        }

        // Step 2 Continue Button
        val hasSlot = state.selectedSlot != null
        val btnStep2Next = findViewById<View>(R.id.btnStep2Next)
        btnStep2Next.isEnabled = hasSlot
        btnStep2Next.alpha = if (hasSlot) 1.0f else 0.5f

        // Step 3 Confirmation Card
        val currentBranch = state.branches.firstOrNull { it.id == state.branchId }
        val branchName = currentBranch?.name.orEmpty()
        val branchAddress = currentBranch?.address.orEmpty()
        findViewById<TextView>(R.id.tvConfirmBusiness).text = intent.getStringExtra("businessName") ?: branchName
        findViewById<TextView>(R.id.tvConfirmBranch).text = if (branchAddress.isNotBlank()) "$branchName — $branchAddress" else branchName
        val commaSep = if (PersianUtils.isEnglishLocale()) ", " else "، "
        findViewById<TextView>(R.id.tvConfirmServices).text = state.selectedServices.joinToString(commaSep) { it.name }
        val currentProvider = state.providers.firstOrNull { it.id == state.selectedProviderId }
        findViewById<TextView>(R.id.tvConfirmSpecialist).text = currentProvider?.name ?: getString(R.string.any_provider)
        val selectedTimeDisplay = state.selectedSlot?.let { JalaliDateHelper.formatIsoTime(it.startsAt) } ?: "—"
        val atSeparator = if (PersianUtils.isEnglishLocale()) "at" else "ساعت"
        findViewById<TextView>(R.id.tvConfirmTime).text = "$selectedDateDisplay • $atSeparator $selectedTimeDisplay"
        findViewById<TextView>(R.id.tvConfirmPrice).text = PersianUtils.formatPrice(state.totalPrice.toLong())

        // Deposit UI binding
        val cardDepositPayment = findViewById<View>(R.id.cardDepositPayment)
        if (state.isDepositRequired) {
            cardDepositPayment?.isVisible = true
            findViewById<TextView>(R.id.tvDepositTitle)?.text = "پرداخت بیعانه جهت نهایی‌سازی رزرو (${PersianUtils.toPersianDigits(state.depositPercentage.toInt())}٪)"
            findViewById<TextView>(R.id.tvDepositAmount)?.text = "مبلغ بیعانه: ${PersianUtils.formatPrice(state.depositAmount.toLong())}"

            val hasBank = !state.depositCardNumber.isNullOrBlank() || !state.depositIban.isNullOrBlank()
            findViewById<View>(R.id.layoutBankInfo)?.isVisible = hasBank
            val tvCard = findViewById<TextView>(R.id.tvDepositCardNumber)
            if (!state.depositCardNumber.isNullOrBlank()) {
                tvCard.isVisible = true
                tvCard.text = "شماره کارت: ${state.depositCardNumber}"
            } else tvCard.isVisible = false

            val tvIban = findViewById<TextView>(R.id.tvDepositIban)
            if (!state.depositIban.isNullOrBlank()) {
                tvIban.isVisible = true
                tvIban.text = "شماره شبا: ${state.depositIban}"
            } else tvIban.isVisible = false

            val tvHolder = findViewById<TextView>(R.id.tvDepositAccountHolder)
            if (!state.depositAccountHolder.isNullOrBlank()) {
                tvHolder.isVisible = true
                tvHolder.text = "به نام: ${state.depositAccountHolder}"
            } else tvHolder.isVisible = false

            val tvReceipt = findViewById<TextView>(R.id.tvDepositReceiptSelected)
            if (!state.depositReceiptFileName.isNullOrBlank()) {
                tvReceipt?.isVisible = true
                tvReceipt?.text = "✓ تصویر فیش انتخاب شد: ${state.depositReceiptFileName}"
            } else {
                tvReceipt?.isVisible = false
            }
        } else {
            cardDepositPayment?.isVisible = false
        }

        // Terms checkbox sync
        val cbTerms = findViewById<com.google.android.material.checkbox.MaterialCheckBox>(R.id.cbTerms)
        if (cbTerms.isChecked != state.termsAccepted) {
            cbTerms.isChecked = state.termsAccepted
        }

        // Confirm button state (Step 3)
        val btnConfirm = findViewById<com.google.android.material.button.MaterialButton>(R.id.btnConfirm)
        btnConfirm.text = if (state.booking) getString(R.string.booking_in_progress) else getString(R.string.confirm_booking)
        val canConfirm = !state.booking &&
            state.termsAccepted &&
            state.selectedSlot != null &&
            state.selectedServices.isNotEmpty() &&
            state.date.isNotBlank() &&
            (!state.isDepositRequired || !state.depositReceiptBase64.isNullOrBlank())
        btnConfirm.isEnabled = canConfirm
        btnConfirm.alpha = if (canConfirm) 1.0f else 0.5f

        findViewById<View>(R.id.loadingProgress).isVisible = state.booking

        // Success Activity navigation
        if (!hasNavigatedToSuccess && state.bookedTrackingCode != null) {
            hasNavigatedToSuccess = true
            val successIntent = Intent(this, BookingSuccessActivity::class.java).apply {
                putExtra(BookingSuccessActivity.EXTRA_TRACKING_CODE, state.bookedTrackingCode)
                val servicesText = state.bookedAppointment?.serviceNames?.takeIf { it.isNotEmpty() }?.joinToString(commaSep)
                    ?: state.selectedServices.joinToString(commaSep) { it.name }
                putExtra(BookingSuccessActivity.EXTRA_SERVICES, servicesText)
                val providerText = state.bookedAppointment?.resourceName?.takeIf { !it.isNullOrBlank() }
                    ?: state.providers.firstOrNull { it.id == state.selectedProviderId }?.name
                    ?: getString(R.string.any_provider)
                putExtra(BookingSuccessActivity.EXTRA_PROVIDER, providerText)
                val timeIso = state.bookedAppointment?.startsAt?.takeIf { it.isNotBlank() }
                    ?: state.selectedSlot?.startsAt
                    ?: ""
                val selectedDateDisplay = JalaliDateHelper.formatIsoToJalaliDisplay(state.date.ifBlank { timeIso.take(10) })
                val selectedTimeDisplay = if (timeIso.isNotBlank()) JalaliDateHelper.formatIsoTime(timeIso) else ""
                val formattedTime = if (selectedTimeDisplay.isNotBlank()) {
                    "$selectedDateDisplay • ساعت $selectedTimeDisplay"
                } else {
                    selectedDateDisplay
                }
                putExtra(BookingSuccessActivity.EXTRA_TIME, formattedTime)
                val businessName = state.bookedAppointment?.businessName?.takeIf { it.isNotBlank() }
                    ?: intent.getStringExtra("businessName")
                    ?: state.branches.firstOrNull { it.id == state.branchId }?.name
                    ?: ""
                putExtra(BookingSuccessActivity.EXTRA_BUSINESS_NAME, businessName)
                putExtra(BookingSuccessActivity.EXTRA_PRICE, state.bookedAppointment?.finalPrice ?: state.totalPrice)
                putExtra(BookingSuccessActivity.EXTRA_CURRENCY, state.bookedAppointment?.currency ?: "IRR")
            }
            startActivity(successIntent)
            finish()
            return
        }
    }

    private fun renderProviderDropdown(state: BookingUiState) {
        val providerTv = findViewById<MaterialAutoCompleteTextView>(R.id.dropdownProvider)
        val tilProvider = findViewById<TextInputLayout>(R.id.tilProvider)
        tilProvider.hint = "ارائه‌دهنده سرویس"

        if (state.selectedServices.isEmpty()) {
            tilProvider.helperText = getString(R.string.booking_select_service_first)
            if (lastProviderOptions.isNotEmpty()) {
                lastProviderOptions = emptyList()
                providerTv.setSimpleItems(emptyArray())
            }
            providerTv.setText("", false)
            providerTv.isEnabled = false
            return
        }

        if (state.providers.isEmpty() && !state.loadingProviders) {
            tilProvider.helperText = "برای ترکیب خدمات انتخابی، کارمند فعالی در این شعبه تعریف نشده است."
            if (lastProviderOptions.isNotEmpty()) {
                lastProviderOptions = emptyList()
                providerTv.setSimpleItems(emptyArray())
            }
            providerTv.setText("", false)
            providerTv.isEnabled = false
            return
        }

        tilProvider.helperText = if (state.loadingProviders) "در حال دریافت ارائه‌دهندگان..." else null
        providerTv.isEnabled = !state.loadingProviders
        val providerOptions = if (state.providers.size > 1) {
            listOf(getString(R.string.any_provider)) + state.providers.map { it.name }
        } else {
            state.providers.map { it.name }
        }

        if (providerOptions != lastProviderOptions) {
            lastProviderOptions = providerOptions
            providerTv.setSimpleItems(providerOptions.toTypedArray())
        }

        providerTv.setOnItemClickListener { _, _, pos, _ ->
            val id = if (state.providers.size > 1) {
                if (pos == 0) null else state.providers.getOrNull(pos - 1)?.id
            } else {
                state.providers.getOrNull(pos)?.id
            }
            viewModel.selectProvider(id)
        }

        val currentProvider = state.providers.firstOrNull { it.id == state.selectedProviderId }
        val expectedProviderText = when {
            currentProvider != null -> currentProvider.name
            state.providers.size > 1 -> getString(R.string.any_provider)
            else -> ""
        }
        if (providerTv.text.toString() != expectedProviderText) {
            providerTv.setText(expectedProviderText, false)
        }
    }

    private fun renderStepProgress(step: Int) {
        val colorPrimary = MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary, 0)
        val colorOnPrimary = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnPrimary, 0)
        val colorOnSurfaceVariant = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant, 0)
        val colorOutline = androidx.core.content.ContextCompat.getColor(this, R.color.colorOutline)

        val circle1 = findViewById<TextView>(R.id.tvStepCircle1)
        val label1 = findViewById<TextView>(R.id.tvStepLabel1)
        val div1 = findViewById<View>(R.id.stepDivider1)

        val circle2 = findViewById<TextView>(R.id.tvStepCircle2)
        val label2 = findViewById<TextView>(R.id.tvStepLabel2)
        val div2 = findViewById<View>(R.id.stepDivider2)

        val circle3 = findViewById<TextView>(R.id.tvStepCircle3)
        val label3 = findViewById<TextView>(R.id.tvStepLabel3)

        // Step 1
        if (step > 1) {
            circle1.setBackgroundResource(R.drawable.bg_step_circle_done)
            circle1.text = "✓"
            circle1.setTextColor(colorPrimary)
            label1.setTextColor(colorPrimary)
            div1.setBackgroundColor(colorPrimary)
        } else {
            circle1.setBackgroundResource(R.drawable.bg_step_circle_active)
            circle1.text = PersianUtils.toPersianDigits(1)
            circle1.setTextColor(colorOnPrimary)
            label1.setTextColor(colorPrimary)
            div1.setBackgroundColor(colorOutline)
        }

        // Step 2
        if (step > 2) {
            circle2.setBackgroundResource(R.drawable.bg_step_circle_done)
            circle2.text = "✓"
            circle2.setTextColor(colorPrimary)
            label2.setTextColor(colorPrimary)
            div2.setBackgroundColor(colorPrimary)
        } else if (step == 2) {
            circle2.setBackgroundResource(R.drawable.bg_step_circle_active)
            circle2.text = PersianUtils.toPersianDigits(2)
            circle2.setTextColor(colorOnPrimary)
            label2.setTextColor(colorPrimary)
            div2.setBackgroundColor(colorOutline)
        } else {
            circle2.setBackgroundResource(R.drawable.bg_step_circle_inactive)
            circle2.text = PersianUtils.toPersianDigits(2)
            circle2.setTextColor(colorOnSurfaceVariant)
            label2.setTextColor(colorOnSurfaceVariant)
            div2.setBackgroundColor(colorOutline)
        }

        // Step 3
        if (step >= 3) {
            circle3.setBackgroundResource(R.drawable.bg_step_circle_active)
            circle3.text = PersianUtils.toPersianDigits(3)
            circle3.setTextColor(colorOnPrimary)
            label3.setTextColor(colorPrimary)
        } else {
            circle3.setBackgroundResource(R.drawable.bg_step_circle_inactive)
            circle3.text = PersianUtils.toPersianDigits(3)
            circle3.setTextColor(colorOnSurfaceVariant)
            label3.setTextColor(colorOnSurfaceVariant)
        }
    }

    private class ServicesAdapter(
        private val selectedIds: () -> List<String>,
        private val onToggle: (Service) -> Unit,
    ) : androidx.recyclerview.widget.ListAdapter<Service, ServicesAdapter.VH>(
        simpleDiff({ a, b -> a.id == b.id }, { a, b -> a == b })
    ) {
        inner class VH(val binding: ItemServiceSelectableBinding) :
            RecyclerView.ViewHolder(binding.root) {
            fun bind(item: Service) {
                binding.apply {
                    tvName.text = item.name
                    tvDescription.text = item.description
                    tvDurationPrice.text = "${PersianUtils.formatDuration(item.durationMinutes)} — ${PersianUtils.formatPrice(item.price, item.currency)}"
                    cbSelected.setOnCheckedChangeListener(null)
                    cbSelected.isChecked = selectedIds().contains(item.id)
                    cbSelected.setOnCheckedChangeListener { _, _ -> onToggle(item) }
                    root.setOnClickListener {
                        cbSelected.isChecked = !cbSelected.isChecked
                    }
                }
            }
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val inflater = LayoutInflater.from(parent.context)
            return VH(ItemServiceSelectableBinding.inflate(inflater, parent, false))
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            holder.bind(getItem(position))
        }
    }

    private class DateStripAdapter(
        private val getSelectedDate: () -> String,
        private val onSelect: (String) -> Unit
    ) : androidx.recyclerview.widget.ListAdapter<BookingDayItem, DateStripAdapter.VH>(
        simpleDiff({ a, b -> a.isoDate == b.isoDate }, { a, b -> a == b })
    ) {
        inner class VH(itemView: View) : RecyclerView.ViewHolder(itemView) {
            val card: MaterialCardView = itemView.findViewById(R.id.cardDate)
            val tvWeekday: TextView = itemView.findViewById(R.id.tvWeekday)
            val tvDayNumber: TextView = itemView.findViewById(R.id.tvDayNumber)
            val tvMonth: TextView = itemView.findViewById(R.id.tvMonth)

            fun bind(item: BookingDayItem) {
                val isSelected = item.isoDate == getSelectedDate()
                tvWeekday.text = item.weekday
                tvDayNumber.text = item.dayNumber
                tvMonth.text = item.monthName

                val ctx = itemView.context
                val colorPrimary = MaterialColors.getColor(card, androidx.appcompat.R.attr.colorPrimary)
                val colorOnPrimary = MaterialColors.getColor(card, com.google.android.material.R.attr.colorOnPrimary)
                val colorSurface = MaterialColors.getColor(card, com.google.android.material.R.attr.colorSurface)
                val colorOnSurface = MaterialColors.getColor(card, com.google.android.material.R.attr.colorOnSurface)
                val colorMuted = MaterialColors.getColor(card, com.google.android.material.R.attr.colorOnSurfaceVariant)

                if (isSelected) {
                    card.setCardBackgroundColor(colorPrimary)
                    card.strokeWidth = 0
                    tvWeekday.setTextColor(colorOnPrimary)
                    tvDayNumber.setTextColor(colorOnPrimary)
                    tvMonth.setTextColor(colorOnPrimary)
                } else {
                    card.setCardBackgroundColor(colorSurface)
                    card.strokeWidth = (1 * ctx.resources.displayMetrics.density).toInt()
                    tvWeekday.setTextColor(colorMuted)
                    tvDayNumber.setTextColor(colorOnSurface)
                    tvMonth.setTextColor(colorMuted)
                }

                card.setOnClickListener { onSelect(item.isoDate) }
            }
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_booking_date, parent, false)
            return VH(view)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            holder.bind(getItem(position))
        }
    }

    private class SlotsAdapter(
        private val getSelectedSlot: () -> Slot?,
        private val onSelect: (Slot) -> Unit
    ) : androidx.recyclerview.widget.ListAdapter<Slot, SlotsAdapter.VH>(
        simpleDiff({ a, b -> a.startsAt == b.startsAt }, { a, b -> a == b })
    ) {
        inner class VH(itemView: View) : RecyclerView.ViewHolder(itemView) {
            val card: MaterialCardView = itemView.findViewById(R.id.cardSlot)
            val tvTime: TextView = itemView.findViewById(R.id.tvTime)
            val tvBookedBadge: TextView? = itemView.findViewById(R.id.tvBookedBadge)

            fun bind(slot: Slot) {
                tvTime.text = JalaliDateHelper.formatIsoTime(slot.startsAt)
                val isBooked = !slot.isAvailable || slot.status == "Booked"
                val ctx = itemView.context
                val colorPrimary = MaterialColors.getColor(card, androidx.appcompat.R.attr.colorPrimary)
                val colorOnPrimary = MaterialColors.getColor(card, com.google.android.material.R.attr.colorOnPrimary)
                val colorSurface = MaterialColors.getColor(card, com.google.android.material.R.attr.colorSurface)
                val colorOnSurface = MaterialColors.getColor(card, com.google.android.material.R.attr.colorOnSurface)

                if (slot.status == "Inactive") {
                    card.isEnabled = false
                    card.isClickable = false
                    card.alpha = 0.72f
                    card.setCardBackgroundColor(androidx.core.content.ContextCompat.getColor(ctx, R.color.colorSlotInactiveBackground))
                    card.setStrokeColor(android.content.res.ColorStateList.valueOf(androidx.core.content.ContextCompat.getColor(ctx, R.color.colorSlotInactiveStroke)))
                    card.strokeWidth = (1 * ctx.resources.displayMetrics.density).toInt()
                    tvTime.setTextColor(androidx.core.content.ContextCompat.getColor(ctx, R.color.colorSlotInactiveText))
                    tvBookedBadge?.apply {
                        isVisible = true
                        text = "غیرفعال"
                        setTextColor(androidx.core.content.ContextCompat.getColor(ctx, R.color.colorSlotInactiveText))
                        backgroundTintList = android.content.res.ColorStateList.valueOf(androidx.core.content.ContextCompat.getColor(ctx, R.color.colorSlotInactiveBadgeBg))
                    }
                    card.setOnClickListener(null)
                } else if (slot.status == "Unavailable") {
                    card.isEnabled = false
                    card.isClickable = false
                    card.alpha = 0.85f
                    card.setCardBackgroundColor(androidx.core.content.ContextCompat.getColor(ctx, R.color.colorSlotUnbookableBackground))
                    card.setStrokeColor(android.content.res.ColorStateList.valueOf(androidx.core.content.ContextCompat.getColor(ctx, R.color.colorSlotUnbookableStroke)))
                    card.strokeWidth = (1 * ctx.resources.displayMetrics.density).toInt()
                    tvTime.setTextColor(androidx.core.content.ContextCompat.getColor(ctx, R.color.colorSlotUnbookableText))
                    tvBookedBadge?.apply {
                        isVisible = true
                        text = "غیرقابل رزرو"
                        setTextColor(androidx.core.content.ContextCompat.getColor(ctx, R.color.colorSlotUnbookableBadgeText))
                        backgroundTintList = android.content.res.ColorStateList.valueOf(androidx.core.content.ContextCompat.getColor(ctx, R.color.colorSlotUnbookableBadgeBg))
                    }
                    card.setOnClickListener(null)
                } else if (isBooked) {
                    card.isEnabled = false
                    card.isClickable = false
                    card.alpha = 0.9f
                    card.setCardBackgroundColor(androidx.core.content.ContextCompat.getColor(ctx, R.color.colorSlotBookedBackground))
                    card.setStrokeColor(android.content.res.ColorStateList.valueOf(androidx.core.content.ContextCompat.getColor(ctx, R.color.colorSlotBookedStroke)))
                    card.strokeWidth = (1 * ctx.resources.displayMetrics.density).toInt()
                    tvTime.setTextColor(androidx.core.content.ContextCompat.getColor(ctx, R.color.colorSlotBookedText))
                    tvBookedBadge?.apply {
                        isVisible = true
                        text = "رزرو شده"
                        setTextColor(androidx.core.content.ContextCompat.getColor(ctx, R.color.colorSlotBookedBadgeText))
                        backgroundTintList = android.content.res.ColorStateList.valueOf(androidx.core.content.ContextCompat.getColor(ctx, R.color.colorSlotBookedBadgeBg))
                    }
                    card.setOnClickListener(null)
                } else {
                    card.isEnabled = true
                    card.isClickable = true
                    card.alpha = 1.0f
                    tvBookedBadge?.isVisible = false
                    val isSelected = slot.startsAt == getSelectedSlot()?.startsAt
                    if (isSelected) {
                        card.setCardBackgroundColor(colorPrimary)
                        card.strokeWidth = 0
                        tvTime.setTextColor(colorOnPrimary)
                    } else {
                        card.setCardBackgroundColor(colorSurface)
                        card.setStrokeColor(android.content.res.ColorStateList.valueOf(androidx.core.content.ContextCompat.getColor(ctx, R.color.colorOutline)))
                        card.strokeWidth = (1 * ctx.resources.displayMetrics.density).toInt()
                        tvTime.setTextColor(colorOnSurface)
                    }
                    card.setOnClickListener { onSelect(slot) }
                }
            }
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_booking_slot, parent, false)
            return VH(view)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            holder.bind(getItem(position))
        }
    }
    private fun fillInactiveSlotGaps(slots: List<Slot>): List<Slot> {
        if (slots.size <= 1) return slots
        val stepMs = 30 * 60_000L
        val ordered = slots.map { it to JalaliDateHelper.parseIsoToCalendar(it.startsAt) }
            .sortedBy { (_, calendar) -> calendar?.timeInMillis ?: Long.MAX_VALUE }
        val firstCal = ordered.first().second ?: return slots.sortedBy { it.startsAt }
        val isoFmt = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", java.util.Locale.US).apply {
            timeZone = firstCal.timeZone
        }
        val result = mutableListOf(ordered.first().first)
        for (i in 1 until ordered.size) {
            val (prev, prevTime) = ordered[i - 1]
            val (next, nextTime) = ordered[i]
            val prevMs = prevTime?.timeInMillis
            val nextMs = nextTime?.timeInMillis
            if (prevMs != null && nextMs != null && !prev.status.equals("Booked", ignoreCase = true)) {
                var cursor = prevMs + stepMs
                while (cursor < nextMs) {
                    result.add(
                        Slot(
                            startsAt = isoFmt.format(java.util.Date(cursor)),
                            endsAt = isoFmt.format(java.util.Date(cursor + stepMs)),
                            isAvailable = false,
                            status = "Inactive",
                        )
                    )
                    cursor += stepMs
                }
            }
            result.add(next)
        }
        return result
    }

    private fun showBookingRulesDialog() {
        val message = buildString {
            append(getString(R.string.booking_rule_1))
            append("\n\n")
            append(getString(R.string.booking_rule_2))
            append("\n\n")
            append(getString(R.string.booking_rule_3))
            append("\n\n")
            append(getString(R.string.booking_rule_4))
            append("\n\n")
            append(getString(R.string.booking_rule_5))
        }

        val cbTerms = findViewById<com.google.android.material.checkbox.MaterialCheckBox>(R.id.cbTerms)
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(R.string.booking_rules_title)
            .setIcon(R.drawable.ic_help)
            .setMessage(message)
            .setPositiveButton(R.string.accept_rules) { _, _ ->
                cbTerms?.isChecked = true
                viewModel.setTerms(true)
            }
            .setNegativeButton(R.string.action_close, null)
            .show()
    }
}
