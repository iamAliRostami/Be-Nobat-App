package com.leon.be_nobat.ui.activities

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Filter
import android.widget.Filterable
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.MaterialAutoCompleteTextView
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.leon.be_nobat.R
import com.leon.be_nobat.helpers.BranchPaymentReceiptHelper
import com.leon.be_nobat.domain.model.ManagementBranch
import com.leon.be_nobat.domain.model.ManagementBranchInput
import com.leon.be_nobat.domain.model.WeeklyHours
import com.leon.be_nobat.domain.repository.ManagementRepository
import com.leon.be_nobat.domain.usecase.AdminCreateBranchUseCase
import com.leon.be_nobat.domain.usecase.AdminToggleBranchActiveUseCase
import com.leon.be_nobat.domain.usecase.AdminUpdateBranchUseCase
import com.leon.be_nobat.helpers.BaseActivity
import com.leon.be_nobat.helpers.WeeklyHoursEditor
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

class AdminBranchEditActivity : BaseActivity() {
    override val layoutResourceId: Int = R.layout.activity_admin_branch_edit
    override val applyBottomInsetsOnRoot: Boolean = true

    private val managementRepository: ManagementRepository by inject()
    private val createBranchUseCase: AdminCreateBranchUseCase by inject()
    private val updateBranchUseCase: AdminUpdateBranchUseCase by inject()
    private val toggleBranchActiveUseCase: AdminToggleBranchActiveUseCase by inject()

    private val editingBranchId: String?
        get() = intent.getStringExtra(EXTRA_BRANCH_ID)

    private var existingBranch: ManagementBranch? = null
    private var businessesList: List<Pair<String, String>> = emptyList() // ID to Name
    private var selectedBusinessId: String? = null
    private var businessFilterAdapter: BusinessFilterAdapter? = null

    private var onImagePickedCallback: ((Uri) -> Unit)? = null
    private var pendingCropAspectRatio: Float = 0f
    private val cropImageLauncher = registerForActivityResult(ImageCropContract()) { croppedUri: Uri? -> if (croppedUri != null) onImagePickedCallback?.invoke(croppedUri) }
    private val pickImageWithCropLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            cropImageLauncher.launch(ImageCropRequest(uri, aspectRatio = pendingCropAspectRatio))
        }
    }
    private val pickReceiptLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            onImagePickedCallback?.invoke(uri)
        }
    }

    private lateinit var tilBusiness: TextInputLayout
    private lateinit var autoCompleteBusiness: MaterialAutoCompleteTextView
    private lateinit var tilBranchName: TextInputLayout
    private lateinit var etBranchName: TextInputEditText
    private lateinit var spinnerTimeZone: Spinner
    private lateinit var tilBranchAddress: TextInputLayout
    private lateinit var etBranchAddress: TextInputEditText
    private lateinit var etDepositPercentage: TextInputEditText
    private lateinit var etDepositCardNumber: TextInputEditText
    private lateinit var etDepositIban: TextInputEditText
    private lateinit var etDepositAccountHolder: TextInputEditText

    private lateinit var etBranchPhone: TextInputEditText
    private lateinit var tilBranchInstagram: TextInputLayout
    private lateinit var etBranchInstagram: TextInputEditText
    private lateinit var tilBranchTelegram: TextInputLayout
    private lateinit var etBranchTelegram: TextInputEditText
    private lateinit var tilBranchWhatsApp: TextInputLayout
    private lateinit var etBranchWhatsApp: TextInputEditText
    private lateinit var tilBranchEitaa: TextInputLayout
    private lateinit var etBranchEitaa: TextInputEditText
    private lateinit var tilBranchBale: TextInputLayout
    private lateinit var etBranchBale: TextInputEditText
    private lateinit var tilBranchRubika: TextInputLayout
    private lateinit var etBranchRubika: TextInputEditText
    private lateinit var tilBranchLinkedIn: TextInputLayout
    private lateinit var etBranchLinkedIn: TextInputEditText
    private lateinit var tilBranchTwitter: TextInputLayout
    private lateinit var etBranchTwitter: TextInputEditText
    private lateinit var tilBranchAparat: TextInputLayout
    private lateinit var etBranchAparat: TextInputEditText
    private lateinit var tilBranchWebsite: TextInputLayout
    private lateinit var etBranchWebsite: TextInputEditText

    private lateinit var weeklyHoursEditor: WeeklyHoursEditor
    private lateinit var cancellationEditor: com.leon.be_nobat.helpers.CancellationNoticeEditor
    private lateinit var tilBranchMaxAdvanceDays: TextInputLayout
    private lateinit var etBranchMaxAdvanceDays: TextInputEditText
    private lateinit var cardBranchDetails: View
    private lateinit var switchBranchActive: MaterialSwitch
    private lateinit var tvBranchId: TextView
    private lateinit var btnViewTeam: MaterialButton
    private lateinit var btnViewServices: MaterialButton
    private lateinit var btnManageResources: MaterialButton
    private lateinit var btnSave: MaterialButton
    private lateinit var btnCancel: MaterialButton
    private var selectedLatitude: Double? = null
    private var selectedLongitude: Double? = null
    private lateinit var btnPickLocationOnMap: MaterialButton
    private lateinit var layoutCoordinatesPreview: View
    private lateinit var tvCoordinatesDisplay: TextView
    private lateinit var btnPreviewMap: MaterialButton
    private lateinit var btnClearLocation: MaterialButton

    private val timeZones = listOf(
        "Asia/Tehran" to "تهران (Asia/Tehran +03:30)",
        "Asia/Dubai" to "دبی (Asia/Dubai +04:00)",
        "Asia/Baku" to "باکو (Asia/Baku +04:00)",
        "Europe/Istanbul" to "استانبول (Europe/Istanbul +03:00)",
        "UTC" to "ساعت هماهنگ جهانی (UTC +00:00)",
    )

    companion object {
        const val EXTRA_BRANCH_ID = "extra_branch_id"

        fun createIntent(context: Context, branchId: String? = null): Intent {
            return Intent(context, AdminBranchEditActivity::class.java).apply {
                branchId?.let { putExtra(EXTRA_BRANCH_ID, it) }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requireBusinessManagementPermission()
    }

    override fun setupViews() {
        val isEditing = !editingBranchId.isNullOrBlank()
        setupAdminHeader(
            title = if (isEditing) getString(R.string.form_edit_branch_title) else getString(R.string.form_create_branch_title),
            onBack = { finish() }
        )

        tilBusiness = findViewById(R.id.tilBusiness)
        autoCompleteBusiness = findViewById(R.id.autoCompleteBusiness)
        tilBranchName = findViewById(R.id.tilBranchName)
        etBranchName = findViewById(R.id.etBranchName)
        spinnerTimeZone = findViewById(R.id.spinnerTimeZone)
        tilBranchAddress = findViewById(R.id.tilBranchAddress)
        etBranchAddress = findViewById(R.id.etBranchAddress)
        etDepositPercentage = findViewById(R.id.etDepositPercentage)
        etDepositCardNumber = findViewById(R.id.etDepositCardNumber)
        etDepositIban = findViewById(R.id.etDepositIban)
        etDepositAccountHolder = findViewById(R.id.etDepositAccountHolder)

        etBranchPhone = findViewById(R.id.etBranchPhone)
        com.leon.be_nobat.helpers.PhonePasteHelper.attach(findViewById(R.id.tilBranchPhone), etBranchPhone)
        tilBranchInstagram = findViewById(R.id.tilBranchInstagram)
        etBranchInstagram = findViewById(R.id.etBranchInstagram)
        tilBranchTelegram = findViewById(R.id.tilBranchTelegram)
        etBranchTelegram = findViewById(R.id.etBranchTelegram)
        tilBranchWhatsApp = findViewById(R.id.tilBranchWhatsApp)
        etBranchWhatsApp = findViewById(R.id.etBranchWhatsApp)
        tilBranchEitaa = findViewById(R.id.tilBranchEitaa)
        etBranchEitaa = findViewById(R.id.etBranchEitaa)
        tilBranchBale = findViewById(R.id.tilBranchBale)
        etBranchBale = findViewById(R.id.etBranchBale)
        tilBranchRubika = findViewById(R.id.tilBranchRubika)
        etBranchRubika = findViewById(R.id.etBranchRubika)
        tilBranchLinkedIn = findViewById(R.id.tilBranchLinkedIn)
        etBranchLinkedIn = findViewById(R.id.etBranchLinkedIn)
        tilBranchTwitter = findViewById(R.id.tilBranchTwitter)
        etBranchTwitter = findViewById(R.id.etBranchTwitter)
        tilBranchAparat = findViewById(R.id.tilBranchAparat)
        etBranchAparat = findViewById(R.id.etBranchAparat)
        tilBranchWebsite = findViewById(R.id.tilBranchWebsite)
        etBranchWebsite = findViewById(R.id.etBranchWebsite)

        weeklyHoursEditor = findViewById(R.id.weeklyHoursEditor)
        cancellationEditor = com.leon.be_nobat.helpers.CancellationNoticeEditor(this)
        cancellationEditor.setValue(null)
        val scheduleParent = weeklyHoursEditor.parent as android.widget.LinearLayout
        scheduleParent.addView(cancellationEditor, 0)

        etBranchMaxAdvanceDays = TextInputEditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            filters = arrayOf(android.text.InputFilter.LengthFilter(3))
        }
        tilBranchMaxAdvanceDays = TextInputLayout(this).apply {
            hint = getString(R.string.max_advance_days_label)
            helperText = getString(R.string.max_advance_days_branch_hint)
            layoutParams = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = (12 * resources.displayMetrics.density).toInt()
                bottomMargin = (12 * resources.displayMetrics.density).toInt()
            }
            addView(etBranchMaxAdvanceDays)
        }
        scheduleParent.addView(tilBranchMaxAdvanceDays, 1)
        cardBranchDetails = findViewById(R.id.cardBranchDetails)
        switchBranchActive = findViewById(R.id.switchBranchActive)
        tvBranchId = findViewById(R.id.tvBranchId)
        btnViewTeam = findViewById(R.id.btnViewTeam)
        btnViewServices = findViewById(R.id.btnViewServices)
        btnManageResources = findViewById(R.id.btnManageResources)
        btnSave = findViewById(R.id.btnSave)
        btnCancel = findViewById(R.id.btnCancel)

        btnPickLocationOnMap = findViewById(R.id.btnPickLocationOnMap)
        layoutCoordinatesPreview = findViewById(R.id.layoutCoordinatesPreview)
        tvCoordinatesDisplay = findViewById(R.id.tvCoordinatesDisplay)
        btnPreviewMap = findViewById(R.id.btnPreviewMap)
        btnClearLocation = findViewById(R.id.btnClearLocation)

        btnPickLocationOnMap.setOnClickListener {
            com.leon.be_nobat.helpers.MapHelper.showLocationPicker(this, selectedLatitude, selectedLongitude) { lat, lng ->
                selectedLatitude = lat
                selectedLongitude = lng
                updateCoordinatesUi()
            }
        }

        btnPreviewMap.setOnClickListener {
            val lat = selectedLatitude
            val lng = selectedLongitude
            if (lat != null && lng != null) {
                com.leon.be_nobat.helpers.MapHelper.showMapPreview(
                    this,
                    lat,
                    lng,
                    etBranchName.text?.toString(),
                    etBranchAddress.text?.toString()
                )
            }
        }

        btnClearLocation.setOnClickListener {
            selectedLatitude = null
            selectedLongitude = null
            updateCoordinatesUi()
        }

        btnSave.text = if (isEditing) getString(R.string.platform_biz_save_btn) else "ایجاد شعبه"
        btnCancel.setOnClickListener { finish() }

        setupBusinessSelection()
        setupTimeZoneSpinner()
        loadData()
    }

    override fun observeViewModel() {
        // Direct Coroutine/UseCase invocation
    }

    private fun setupBusinessSelection() {
        tilBusiness.setStartIconOnClickListener {
            if (tilBusiness.isEnabled) {
                showBusinessSearchDialog()
            }
        }

        autoCompleteBusiness.setOnClickListener {
            if (autoCompleteBusiness.isEnabled) {
                autoCompleteBusiness.showDropDown()
            }
        }

        autoCompleteBusiness.setOnItemClickListener { _, _, position, _ ->
            val chosen = businessFilterAdapter?.getItemAt(position)
            if (chosen != null) {
                selectedBusinessId = chosen.first
                autoCompleteBusiness.setText(chosen.second, false)
                tilBusiness.error = null
            }
        }

        autoCompleteBusiness.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val current = s?.toString()?.trim().orEmpty()
                val currentMatch = businessesList.firstOrNull { it.first == selectedBusinessId }
                if (currentMatch == null || !currentMatch.second.equals(current, ignoreCase = true)) {
                    val directMatch = businessesList.firstOrNull { it.second.equals(current, ignoreCase = true) }
                    selectedBusinessId = directMatch?.first
                }
            }
        })
    }

    private fun showBusinessSearchDialog() {
        if (businessesList.isEmpty()) {
            Toast.makeText(this, "کسب‌وکاری یافت نشد", Toast.LENGTH_SHORT).show()
            return
        }

        val context = this
        val dialogView = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val p = (16 * resources.displayMetrics.density).toInt()
            setPadding(p, p, p, 0)
        }

        val radius = 12 * resources.displayMetrics.density
        val searchTil = TextInputLayout(context, null, com.google.android.material.R.attr.textInputOutlinedStyle).apply {
            hint = "جستجوی نام کسب‌وکار…"
            setStartIconDrawable(R.drawable.ic_search)
            setBoxCornerRadii(radius, radius, radius, radius)
        }
        val searchEt = TextInputEditText(searchTil.context).apply {
            inputType = android.text.InputType.TYPE_CLASS_TEXT
            maxLines = 1
            typeface = androidx.core.content.res.ResourcesCompat.getFont(context, R.font.app_font)
        }
        searchTil.addView(searchEt)
        dialogView.addView(searchTil)

        val listView = ListView(context).apply {
            divider = null
            dividerHeight = 0
            val listMarginTop = (8 * resources.displayMetrics.density).toInt()
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (300 * resources.displayMetrics.density).toInt()
            ).apply { topMargin = listMarginTop }
        }
        dialogView.addView(listView)

        var currentFiltered = businessesList
        val listAdapter = ArrayAdapter(
            context,
            android.R.layout.simple_list_item_1,
            currentFiltered.map { it.second }.toMutableList()
        )
        listView.adapter = listAdapter

        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle("انتخاب کسب‌وکار")
            .setView(dialogView)
            .setNegativeButton(R.string.action_close, null)
            .create()

        searchEt.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val q = s?.toString()?.trim()?.lowercase().orEmpty()
                currentFiltered = if (q.isEmpty()) {
                    businessesList
                } else {
                    businessesList.filter { it.second.lowercase().contains(q) }
                }
                listAdapter.clear()
                listAdapter.addAll(currentFiltered.map { it.second })
                listAdapter.notifyDataSetChanged()
            }
        })

        listView.setOnItemClickListener { _, _, position, _ ->
            val chosen = currentFiltered.getOrNull(position)
            if (chosen != null) {
                selectedBusinessId = chosen.first
                autoCompleteBusiness.setText(chosen.second, false)
                tilBusiness.error = null
            }
            dialog.dismiss()
        }

        dialog.show()
    }

    private fun setupTimeZoneSpinner() {
        val adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            timeZones.map { it.second }
        ).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        spinnerTimeZone.adapter = adapter
    }

    private fun updateCoordinatesUi() {
        val lat = selectedLatitude
        val lng = selectedLongitude
        if (lat != null && lng != null) {
            layoutCoordinatesPreview.isVisible = true
            tvCoordinatesDisplay.text = java.lang.String.format(java.util.Locale.US, "%.5f, %.5f", lat, lng)
        } else {
            layoutCoordinatesPreview.isVisible = false
        }
    }

    private fun loadData() {
        lifecycleScope.launch {
            managementRepository.listBusinesses(pageSize = 100).onSuccess { page ->
                businessesList = page.items.filter { it.active }.map { it.id to it.name }
                businessFilterAdapter = BusinessFilterAdapter(this@AdminBranchEditActivity, businessesList)
                autoCompleteBusiness.setAdapter(businessFilterAdapter)

                if (!editingBranchId.isNullOrBlank()) {
                    loadBranchDetails(editingBranchId!!)
                }
            }.onFailure {
                showFeedback(it.message ?: "خطا در دریافت لیست کسب‌وکارها", isError = true)
                if (!editingBranchId.isNullOrBlank()) {
                    loadBranchDetails(editingBranchId!!)
                }
            }
        }
    }

    private suspend fun loadBranchDetails(branchId: String) {
        managementRepository.getBranch(branchId).onSuccess { branch ->
            existingBranch = branch
            cancellationEditor.setValue(branch.cancellationNoticeMinutes)
            etBranchMaxAdvanceDays.setText(branch.maxAdvanceDays?.toString().orEmpty())
            etBranchName.setText(branch.name)
            etBranchAddress.setText(branch.address)
            branch.depositPercentage?.let { etDepositPercentage.setText(it.toInt().toString()) }
            branch.depositCardNumber?.let { etDepositCardNumber.setText(it) }
            branch.depositIban?.let { etDepositIban.setText(it) }
            branch.depositAccountHolder?.let { etDepositAccountHolder.setText(it) }

            // Branch social and phone
            etBranchPhone.setText(branch.phone.orEmpty())
            etBranchInstagram.setText(branch.instagram.orEmpty())
            etBranchTelegram.setText(branch.telegram.orEmpty())
            etBranchWhatsApp.setText(branch.whatsApp.orEmpty())
            etBranchEitaa.setText(branch.eitaa.orEmpty())
            etBranchBale.setText(branch.bale.orEmpty())
            etBranchRubika.setText(branch.rubika.orEmpty())
            etBranchLinkedIn.setText(branch.linkedIn.orEmpty())
            etBranchTwitter.setText(branch.twitter.orEmpty())
            etBranchAparat.setText(branch.aparat.orEmpty())
            etBranchWebsite.setText(branch.website.orEmpty())

            val parentBiz = managementRepository.getBusiness(branch.businessId).getOrNull()
            fun getInheritHint(branchVal: String?, bizVal: String?): String? {
                return if (branchVal.isNullOrBlank() && !bizVal.isNullOrBlank()) "ارث‌بری از کسب‌وکار: $bizVal" else null
            }
            tilBranchInstagram.helperText = getInheritHint(branch.instagram, parentBiz?.instagram)
            tilBranchTelegram.helperText = getInheritHint(branch.telegram, parentBiz?.telegram)
            tilBranchWhatsApp.helperText = getInheritHint(branch.whatsApp, parentBiz?.whatsApp)
            tilBranchEitaa.helperText = getInheritHint(branch.eitaa, parentBiz?.eitaa)
            tilBranchBale.helperText = getInheritHint(branch.bale, parentBiz?.bale)
            tilBranchRubika.helperText = getInheritHint(branch.rubika, parentBiz?.rubika)
            tilBranchLinkedIn.helperText = getInheritHint(branch.linkedIn, parentBiz?.linkedIn)
            tilBranchTwitter.helperText = getInheritHint(branch.twitter, parentBiz?.twitter)
            tilBranchAparat.helperText = getInheritHint(branch.aparat, parentBiz?.aparat)
            tilBranchWebsite.helperText = getInheritHint(branch.website, parentBiz?.website)

            selectedLatitude = branch.latitude
            selectedLongitude = branch.longitude
            updateCoordinatesUi()

            // Select business
            val biz = businessesList.firstOrNull { it.first == branch.businessId }
            if (biz != null) {
                selectedBusinessId = biz.first
                autoCompleteBusiness.setText(biz.second, false)
            } else if (!branch.businessName.isNullOrBlank()) {
                selectedBusinessId = branch.businessId
                autoCompleteBusiness.setText(branch.businessName, false)
            }
            tilBusiness.isEnabled = false
            autoCompleteBusiness.isEnabled = false

            // Select timezone
            val tzIndex = timeZones.indexOfFirst { it.first.equals(branch.timeZoneId, ignoreCase = true) }
            if (tzIndex >= 0) {
                spinnerTimeZone.setSelection(tzIndex)
            }

            // Set weekly hours
            val hours = branch.weeklyHours ?: WeeklyHours.legacy(branch.openHour, branch.closeHour)
            weeklyHoursEditor.setWeeklyHours(hours)

            // Show additional details card
            cardBranchDetails.isVisible = true
            tvBranchId.text = getString(R.string.branch_system_id, branch.id)
            switchBranchActive.isChecked = branch.active

            switchBranchActive.setOnCheckedChangeListener { _, isChecked ->
                lifecycleScope.launch {
                    toggleBranchActiveUseCase(branch.id, isChecked).onSuccess { updated ->
                        existingBranch = updated
                        Toast.makeText(this@AdminBranchEditActivity, if (isChecked) "شعبه فعال شد" else "شعبه غیرفعال شد", Toast.LENGTH_SHORT).show()
                    }.onFailure { err ->
                        switchBranchActive.isChecked = !isChecked
                        showFeedback(err.message ?: "خطا در تغییر وضعیت", isError = true)
                    }
                }
            }

            btnViewTeam.setOnClickListener {
                startActivity(Intent(this@AdminBranchEditActivity, AdminTeamActivity::class.java))
            }
            btnViewServices.setOnClickListener {
                startActivity(Intent(this@AdminBranchEditActivity, AdminServicesActivity::class.java))
            }
            btnManageResources.setOnClickListener {
                val b = existingBranch ?: return@setOnClickListener
                com.leon.be_nobat.helpers.BranchResourcesDialogHelper.show(
                    activity = this@AdminBranchEditActivity,
                    branch = b,
                    managementRepository = managementRepository,
                    onPickImage = { aspect, cb ->
                        pendingCropAspectRatio = aspect
                        onImagePickedCallback = cb
                        pickImageWithCropLauncher.launch("image/*")
                    },
                )
            }
            findViewById<MaterialButton>(R.id.btnManageBranchMedia)?.setOnClickListener {
                val b = existingBranch ?: return@setOnClickListener
                com.leon.be_nobat.helpers.EntityMediaDialogHelper.show(
                    activity = this@AdminBranchEditActivity,
                    entityKind = com.leon.be_nobat.helpers.MediaEntityKind.BRANCH,
                    entityId = b.id,
                    title = b.name,
                    initialAvatarUrl = b.avatarUrl,
                    initialHeaderUrl = b.headerUrl,
                    managementRepository = managementRepository,
                    onPickImage = { aspect, cb ->
                        pendingCropAspectRatio = aspect
                        onImagePickedCallback = cb
                        pickImageWithCropLauncher.launch("image/*")
                    },
                )
            }
            findViewById<com.google.android.material.button.MaterialButton>(R.id.btnShareBranch)?.setOnClickListener {
                val b = existingBranch ?: return@setOnClickListener
                com.leon.be_nobat.helpers.BusinessShareDialog.show(
                    context = this@AdminBranchEditActivity,
                    businessId = b.businessId,
                    businessName = b.businessName?.takeIf { it.isNotBlank() } ?: autoCompleteBusiness.text?.toString()?.takeIf { it.isNotBlank() } ?: getString(R.string.my_business),
                    branchId = b.id,
                    branchName = b.name,
                )
            }

            btnSave.text = getString(R.string.platform_biz_save_btn)
            btnSave.setOnClickListener { saveBranch() }
        }.onFailure { err ->
            showFeedback(err.message ?: "خطا در بارگذاری مشخصات شعبه", isError = true)
        }
    }

    override fun onResume() {
        super.onResume()
        btnSave.setOnClickListener { saveBranch() }
    }

    private fun saveBranch() {
        if (cancellationEditor.validate() != null) return
        val name = etBranchName.text?.toString()?.trim().orEmpty()
        if (name.isBlank()) {
            tilBranchName.error = "نام شعبه الزامی است."
            etBranchName.requestFocus()
            return
        }
        tilBranchName.error = null

        val address = etBranchAddress.text?.toString()?.trim().orEmpty()

        val businessId = if (existingBranch != null) {
            existingBranch!!.businessId
        } else {
            selectedBusinessId ?: businessesList.firstOrNull {
                it.second.equals(autoCompleteBusiness.text?.toString()?.trim(), ignoreCase = true)
            }?.first
        }

        if (businessId.isNullOrBlank()) {
            tilBusiness.error = "لطفاً ابتدا یک کسب‌وکار انتخاب کنید."
            autoCompleteBusiness.requestFocus()
            return
        }
        tilBusiness.error = null

        val tzIndex = spinnerTimeZone.selectedItemPosition
        val timeZoneId = if (tzIndex in timeZones.indices) timeZones[tzIndex].first else "Asia/Tehran"

        val hours = weeklyHoursEditor.value
        val hoursValidation = WeeklyHours.validate(hours)
        if (hoursValidation != null) {
            showFeedback(hoursValidation, isError = true)
            return
        }

        val depositPct = etDepositPercentage.text?.toString()?.trim()?.toDoubleOrNull()
        val depositCard = etDepositCardNumber.text?.toString()?.trim()?.takeIf { it.isNotBlank() }
        val depositIban = etDepositIban.text?.toString()?.trim()?.takeIf { it.isNotBlank() }
        val depositHolder = etDepositAccountHolder.text?.toString()?.trim()?.takeIf { it.isNotBlank() }

        val phone = etBranchPhone.text?.toString()?.trim()?.takeIf { it.isNotBlank() }
        val instagram = etBranchInstagram.text?.toString()?.trim()?.takeIf { it.isNotBlank() }
        val telegram = etBranchTelegram.text?.toString()?.trim()?.takeIf { it.isNotBlank() }
        val whatsApp = etBranchWhatsApp.text?.toString()?.trim()?.takeIf { it.isNotBlank() }
        val eitaa = etBranchEitaa.text?.toString()?.trim()?.takeIf { it.isNotBlank() }
        val bale = etBranchBale.text?.toString()?.trim()?.takeIf { it.isNotBlank() }
        val rubika = etBranchRubika.text?.toString()?.trim()?.takeIf { it.isNotBlank() }
        val linkedIn = etBranchLinkedIn.text?.toString()?.trim()?.takeIf { it.isNotBlank() }
        val twitter = etBranchTwitter.text?.toString()?.trim()?.takeIf { it.isNotBlank() }
        val aparat = etBranchAparat.text?.toString()?.trim()?.takeIf { it.isNotBlank() }
        val website = etBranchWebsite.text?.toString()?.trim()?.takeIf { it.isNotBlank() }

        val maxAdvanceRaw = etBranchMaxAdvanceDays.text?.toString()?.trim()
        val maxAdvanceDays: Int? = if (maxAdvanceRaw.isNullOrEmpty()) {
            null
        } else {
            val parsed = maxAdvanceRaw.toIntOrNull()
            if (parsed == null || parsed !in 1..365) {
                tilBranchMaxAdvanceDays.error = getString(R.string.error_max_advance_days_range)
                return
            }
            parsed
        }
        tilBranchMaxAdvanceDays.error = null

        val input = ManagementBranchInput(
            businessId = businessId,
            name = name,
            address = address,
            timeZoneId = timeZoneId,
            openHour = existingBranch?.openHour ?: 8,
            closeHour = existingBranch?.closeHour ?: 20,
            weeklyHours = hours,
            cancellationNoticeMinutes = cancellationEditor.value,
            maxAdvanceDays = maxAdvanceDays,
            depositPercentage = depositPct,
            depositCardNumber = depositCard,
            depositIban = depositIban,
            depositAccountHolder = depositHolder,
            latitude = selectedLatitude,
            longitude = selectedLongitude,
            phone = phone,
            telegram = telegram,
            instagram = instagram,
            whatsApp = whatsApp,
            eitaa = eitaa,
            bale = bale,
            rubika = rubika,
            linkedIn = linkedIn,
            twitter = twitter,
            aparat = aparat,
            website = website,
        )

        btnSave.isEnabled = false
        lifecycleScope.launch {
            if (editingBranchId.isNullOrBlank()) {
                createBranchUseCase(input).onSuccess { created ->
                    btnSave.isEnabled = true
                    if (!isPlatformAdmin()) {
                        BranchPaymentReceiptHelper.showPaymentAndUploadDialog(
                            activity = this@AdminBranchEditActivity,
                            branch = created,
                            managementRepository = managementRepository,
                            pickImageLauncher = pickReceiptLauncher,
                            onSelectedUriCallbackSetter = { callback -> onImagePickedCallback = callback },
                            onReceiptUploaded = {
                                setResult(RESULT_OK)
                                finish()
                            },
                            onDismiss = {
                                setResult(RESULT_OK)
                                finish()
                            }
                        )
                    } else {
                        Toast.makeText(this@AdminBranchEditActivity, "شعبه با موفقیت ایجاد شد.", Toast.LENGTH_SHORT).show()
                        setResult(RESULT_OK)
                        finish()
                    }
                }.onFailure { err ->
                    btnSave.isEnabled = true
                    showFeedback(err.message ?: "خطا در ثبت شعبه", isError = true)
                }
            } else {
                updateBranchUseCase(editingBranchId!!, input).onSuccess {
                    Toast.makeText(this@AdminBranchEditActivity, "شعبه با موفقیت ویرایش شد.", Toast.LENGTH_SHORT).show()
                    setResult(RESULT_OK)
                    finish()
                }.onFailure { err ->
                    btnSave.isEnabled = true
                    showFeedback(err.message ?: "خطا در ذخیره تغییرات شعبه", isError = true)
                }
            }
        }
    }

    private fun showFeedback(message: String, isError: Boolean = false) {
        val anchor = findViewById<View>(R.id.layoutBottomActions) ?: btnSave
        Snackbar.make(anchor, message, if (isError) Snackbar.LENGTH_LONG else Snackbar.LENGTH_SHORT).apply {
            setAnchorView(anchor)
            show()
        }
    }

    private class BusinessFilterAdapter(
        context: Context,
        private val allItems: List<Pair<String, String>>
    ) : ArrayAdapter<String>(context, android.R.layout.simple_dropdown_item_1line, mutableListOf()), Filterable {

        private var filteredItems: List<Pair<String, String>> = allItems

        init {
            addAll(allItems.map { it.second })
        }

        override fun getCount(): Int = filteredItems.size

        override fun getItem(position: Int): String = filteredItems[position].second

        fun getItemAt(position: Int): Pair<String, String>? = filteredItems.getOrNull(position)

        override fun getFilter(): Filter {
            return object : Filter() {
                override fun performFiltering(constraint: CharSequence?): FilterResults {
                    val query = constraint?.toString()?.trim()?.lowercase().orEmpty()
                    val list = if (query.isEmpty()) {
                        allItems
                    } else {
                        allItems.filter { it.second.lowercase().contains(query) }
                    }
                    return FilterResults().apply {
                        values = list
                        count = list.size
                    }
                }

                @Suppress("UNCHECKED_CAST")
                override fun publishResults(constraint: CharSequence?, results: FilterResults?) {
                    filteredItems = (results?.values as? List<Pair<String, String>>) ?: allItems
                    clear()
                    addAll(filteredItems.map { it.second })
                    notifyDataSetChanged()
                }

                override fun convertResultToString(resultValue: Any?): CharSequence {
                    return (resultValue as? Pair<*, *>)?.second?.toString() ?: (resultValue as? String) ?: ""
                }
            }
        }
    }
}
