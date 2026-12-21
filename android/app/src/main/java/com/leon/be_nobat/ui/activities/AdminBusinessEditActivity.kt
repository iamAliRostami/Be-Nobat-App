package com.leon.be_nobat.ui.activities

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import coil.load
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.leon.be_nobat.BuildConfig
import com.leon.be_nobat.R
import com.leon.be_nobat.data.local.TokenManager
import com.leon.be_nobat.data.remote.BeNobatApiConfig
import com.leon.be_nobat.domain.model.ManagementBranch
import com.leon.be_nobat.domain.model.ManagementBusiness
import com.leon.be_nobat.domain.model.ManagementBusinessInput
import com.leon.be_nobat.domain.model.WeeklyHours
import com.leon.be_nobat.domain.model.BusinessRenewInput
import com.leon.be_nobat.domain.repository.BusinessRepository
import com.leon.be_nobat.domain.repository.ManagementRepository
import com.leon.be_nobat.helpers.EntityMediaDialogHelper
import com.leon.be_nobat.helpers.JalaliDateHelper
import com.leon.be_nobat.helpers.MediaEntityKind
import com.leon.be_nobat.helpers.PersianUtils
import com.leon.be_nobat.helpers.StoreChannel
import com.leon.be_nobat.helpers.BaseActivity
import com.leon.be_nobat.helpers.CancellationNoticeEditor
import com.leon.be_nobat.helpers.DeepLinkHelper
import com.leon.be_nobat.helpers.WeeklyHoursEditor
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.inject
import java.io.ByteArrayOutputStream

class AdminBusinessEditActivity : BaseActivity() {
    override val layoutResourceId: Int = R.layout.activity_admin_business_edit
    override val applyBottomInsetsOnRoot: Boolean = true

    private val managementRepository: ManagementRepository by inject()
    private val businessRepository: BusinessRepository by inject()
    private val tokenManager: TokenManager by inject()

    private val initialBusinessId: String?
        get() = intent.getStringExtra(EXTRA_BUSINESS_ID)

    private var editingBusinessId: String? = null
    private var existingBusiness: ManagementBusiness? = null
    private var firstBranch: ManagementBranch? = null
    private var managedBusinesses: List<ManagementBusiness> = emptyList()

    private var selectedAvatarBase64: String? = null
    private var selectedHeaderBase64: String? = null

    private lateinit var cardSelectBusiness: View
    private lateinit var tilSelectBusiness: TextInputLayout
    private lateinit var etSelectBusiness: TextInputEditText
    private lateinit var ivLogoPreview: ImageView
    private lateinit var ivCoverPreview: ImageView
    private lateinit var cardBusinessPlan: View
    private lateinit var tvBusinessPlanTitle: android.widget.TextView
    private lateinit var tvBusinessPlanBadge: android.widget.TextView
    private lateinit var tvBusinessPlanMeta: android.widget.TextView
    private lateinit var btnRenewBusinessPlan: MaterialButton
    private lateinit var btnChangeLogo: MaterialButton
    private lateinit var btnRemoveLogo: MaterialButton
    private lateinit var btnChangeCover: MaterialButton
    private lateinit var btnRemoveCover: MaterialButton
    private lateinit var btnManageBusinessGallery: MaterialButton

    private lateinit var tilBusinessName: TextInputLayout
    private lateinit var etBusinessName: TextInputEditText
    private lateinit var tilBusinessSlug: TextInputLayout
    private lateinit var etBusinessSlug: TextInputEditText
    private lateinit var spinnerCategory: Spinner
    private lateinit var spinnerCity: Spinner
    private lateinit var tilBusinessDescription: TextInputLayout
    private lateinit var etBusinessDescription: TextInputEditText

    private lateinit var switchRequiresApproval: MaterialSwitch
    private lateinit var cancellationEditor: CancellationNoticeEditor

    private lateinit var tilDepositPercentage: TextInputLayout
    private lateinit var etDepositPercentage: TextInputEditText
    private lateinit var tilDepositAccountHolder: TextInputLayout
    private lateinit var etDepositAccountHolder: TextInputEditText
    private lateinit var tilDepositCardNumber: TextInputLayout
    private lateinit var etDepositCardNumber: TextInputEditText
    private lateinit var tilDepositIban: TextInputLayout
    private lateinit var etDepositIban: TextInputEditText

    private lateinit var etInstagram: TextInputEditText
    private lateinit var etTelegram: TextInputEditText
    private lateinit var etWhatsApp: TextInputEditText
    private lateinit var etEitaa: TextInputEditText
    private lateinit var etBale: TextInputEditText
    private lateinit var etRubika: TextInputEditText
    private lateinit var etLinkedIn: TextInputEditText
    private lateinit var etTwitter: TextInputEditText
    private lateinit var etAparat: TextInputEditText
    private lateinit var etWebsite: TextInputEditText

    private lateinit var tilFirstBranchName: TextInputLayout
    private lateinit var etFirstBranchName: TextInputEditText
    private lateinit var tilFirstBranchAddress: TextInputLayout
    private lateinit var etFirstBranchAddress: TextInputEditText
    private lateinit var weeklyHoursEditor: WeeklyHoursEditor

    private lateinit var btnSave: MaterialButton
    private lateinit var btnViewPublicPage: MaterialButton
    private lateinit var loadingProgress: ProgressBar

    private val categoryOptions = mutableListOf(
        "عمومی", "پزشکی و سلامت", "زیبایی و آرایش", "زیبایی و سلامت", "آموزش", "خدمات فنی", "ورزش", "مشاوره", "فروشگاهی", "رستوران و کافه", "سایر"
    )

    private val cityOptions = mutableListOf(
        "تهران", "مشهد", "اصفهان", "شیراز", "تبریز", "کرج", "قم", "اهواز", "رشت", "کرمانشاه", "یزد", "سایر"
    )

    private var currentAvatarViewerSource: String? = null
    private var currentCoverViewerSource: String? = null
    private var onImagePickedCallback: ((Uri) -> Unit)? = null
    private var pendingCropAspectRatio: Float = 0f

    private val cropGenericLauncher = registerForActivityResult(ImageCropContract()) { croppedUri: Uri? ->
        if (croppedUri != null) onImagePickedCallback?.invoke(croppedUri)
    }

    private val pickGenericLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            cropGenericLauncher.launch(ImageCropRequest(uri, aspectRatio = pendingCropAspectRatio))
        }
    }

    private val pickReceiptLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            onImagePickedCallback?.invoke(uri)
        }
    }

    private val cropAvatarLauncher = registerForActivityResult(ImageCropContract()) { croppedUri: Uri? ->
        croppedUri ?: return@registerForActivityResult
        currentAvatarViewerSource = croppedUri.toString()
        processImage(croppedUri) { base64, bmp -> selectedAvatarBase64 = base64; ivLogoPreview.setImageBitmap(bmp); btnRemoveLogo.isVisible = true }
        /*
        // selectedAvatarBase64 handled in cropAvatarLauncher
        if (false) { // placeholder removed
        } */
    }

    private val cropCoverLauncher = registerForActivityResult(ImageCropContract()) { croppedUri: Uri? ->
        croppedUri ?: return@registerForActivityResult
        currentCoverViewerSource = croppedUri.toString()
        processImage(croppedUri) { base64, bmp -> selectedHeaderBase64 = base64; ivCoverPreview.setImageBitmap(bmp); btnRemoveCover.isVisible = true }
        /*
        // selectedHeaderBase64 handled in cropCoverLauncher
        if (false) { // placeholder removed
        } */
    }

    private val pickAvatarLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri ?: return@registerForActivityResult
        cropAvatarLauncher.launch(ImageCropRequest(uri, aspectRatio = 1f))
        // cropAvatarLauncher handles processing after crop
        // selectedAvatarBase64 handled in cropAvatarLauncher
        if (false) { // placeholder removed
        }
    }

    private val pickCoverLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri ?: return@registerForActivityResult
        cropCoverLauncher.launch(ImageCropRequest(uri, aspectRatio = 16f / 9f))
        // cropAvatarLauncher handles processing after crop
        // selectedHeaderBase64 handled in cropCoverLauncher
        if (false) { // placeholder removed
        }
    }

    companion object {
        const val EXTRA_BUSINESS_ID = "extra_business_id"

        fun createIntent(context: Context, businessId: String? = null): Intent {
            return Intent(context, AdminBusinessEditActivity::class.java).apply {
                businessId?.let { putExtra(EXTRA_BUSINESS_ID, it) }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requireBusinessManagementPermission()
    }

    override fun setupViews() {
        setupAdminHeader(
            title = getString(R.string.admin_business_profile),
            currentMenuItemId = R.id.drawer_business_profile,
            onBack = { finish() }
        )

        cardSelectBusiness = findViewById(R.id.cardSelectBusiness)
        tilSelectBusiness = findViewById(R.id.tilSelectBusiness)
        etSelectBusiness = findViewById(R.id.etSelectBusiness)

        ivLogoPreview = findViewById(R.id.ivLogoPreview)
        ivCoverPreview = findViewById(R.id.ivCoverPreview)
        cardBusinessPlan = findViewById(R.id.cardBusinessPlan)
        tvBusinessPlanTitle = findViewById(R.id.tvBusinessPlanTitle)
        tvBusinessPlanBadge = findViewById(R.id.tvBusinessPlanBadge)
        tvBusinessPlanMeta = findViewById(R.id.tvBusinessPlanMeta)
        btnRenewBusinessPlan = findViewById(R.id.btnRenewBusinessPlan)
        btnChangeLogo = findViewById(R.id.btnChangeLogo)
        btnRemoveLogo = findViewById(R.id.btnRemoveLogo)
        btnChangeCover = findViewById(R.id.btnChangeCover)
        btnRemoveCover = findViewById(R.id.btnRemoveCover)
        btnManageBusinessGallery = findViewById(R.id.btnManageBusinessGallery)

        tilBusinessName = findViewById(R.id.tilBusinessName)
        etBusinessName = findViewById(R.id.etBusinessName)
        tilBusinessSlug = findViewById(R.id.tilBusinessSlug)
        etBusinessSlug = findViewById(R.id.etBusinessSlug)
        spinnerCategory = findViewById(R.id.spinnerCategory)
        spinnerCity = findViewById(R.id.spinnerCity)
        tilBusinessDescription = findViewById(R.id.tilBusinessDescription)
        etBusinessDescription = findViewById(R.id.etBusinessDescription)

        switchRequiresApproval = findViewById(R.id.switchRequiresApproval)
        cancellationEditor = findViewById(R.id.cancellationEditor)
        cancellationEditor.setValue(120, allowInheritance = false)

        tilDepositPercentage = findViewById(R.id.tilDepositPercentage)
        etDepositPercentage = findViewById(R.id.etDepositPercentage)
        tilDepositAccountHolder = findViewById(R.id.tilDepositAccountHolder)
        etDepositAccountHolder = findViewById(R.id.etDepositAccountHolder)
        tilDepositCardNumber = findViewById(R.id.tilDepositCardNumber)
        etDepositCardNumber = findViewById(R.id.etDepositCardNumber)
        tilDepositIban = findViewById(R.id.tilDepositIban)
        etDepositIban = findViewById(R.id.etDepositIban)

        etInstagram = findViewById(R.id.etInstagram)
        etTelegram = findViewById(R.id.etTelegram)
        etWhatsApp = findViewById(R.id.etWhatsApp)
        etEitaa = findViewById(R.id.etEitaa)
        etBale = findViewById(R.id.etBale)
        etRubika = findViewById(R.id.etRubika)
        etLinkedIn = findViewById(R.id.etLinkedIn)
        etTwitter = findViewById(R.id.etTwitter)
        etAparat = findViewById(R.id.etAparat)
        etWebsite = findViewById(R.id.etWebsite)

        tilFirstBranchName = findViewById(R.id.tilFirstBranchName)
        etFirstBranchName = findViewById(R.id.etFirstBranchName)
        tilFirstBranchAddress = findViewById(R.id.tilFirstBranchAddress)
        etFirstBranchAddress = findViewById(R.id.etFirstBranchAddress)
        weeklyHoursEditor = findViewById(R.id.weeklyHoursEditor)

        btnSave = findViewById(R.id.btnSave)
        btnViewPublicPage = findViewById(R.id.btnViewPublicPage)
        loadingProgress = findViewById(R.id.loadingProgress)

        btnChangeLogo.setOnClickListener { pickAvatarLauncher.launch("image/*") }
        btnRemoveLogo.setOnClickListener {
            selectedAvatarBase64 = ""
            currentAvatarViewerSource = null
            ivLogoPreview.setImageResource(R.drawable.ic_person)
            btnRemoveLogo.isVisible = false
        }
        btnChangeCover.setOnClickListener { pickCoverLauncher.launch("image/*") }
        btnRemoveCover.setOnClickListener {
            selectedHeaderBase64 = ""
            currentCoverViewerSource = null
            ivCoverPreview.setImageResource(R.drawable.ic_empty_box)
            btnRemoveCover.isVisible = false
        }
        btnManageBusinessGallery.setOnClickListener {
            val biz = existingBusiness ?: return@setOnClickListener
            EntityMediaDialogHelper.show(
                activity = this,
                entityKind = MediaEntityKind.BUSINESS,
                entityId = biz.id,
                title = biz.name,
                initialAvatarUrl = biz.avatarUrl,
                initialHeaderUrl = biz.headerUrl,
                managementRepository = managementRepository,
                onPickImage = { aspect, cb ->
                    pendingCropAspectRatio = aspect
                    onImagePickedCallback = cb
                    pickGenericLauncher.launch("image/*")
                },
                onChanged = { editingBusinessId?.let { loadBusinessDetails(it) } },
            )
        }
        btnRenewBusinessPlan.setOnClickListener {
            existingBusiness?.let { openRenewPlanDialog(it) }
        }
        ivLogoPreview.setOnClickListener { currentAvatarViewerSource?.let { ImageViewerActivity.open(this, it, "لوگوی کسب‌وکار") } }
        ivCoverPreview.setOnClickListener { currentCoverViewerSource?.let { ImageViewerActivity.open(this, it, "تصویر کاور کسب‌وکار") } }


        btnViewPublicPage.setOnClickListener { openPublicView() }

        setupSpinners()
        btnSave.setOnClickListener { saveBusiness() }

        loadTargetBusiness()
    }

    override fun observeViewModel() {
        // Direct Coroutine/Repository invocation
    }

    private fun setupSpinners() {
        val catAdapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, categoryOptions).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        spinnerCategory.adapter = catAdapter

        val cityAdapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, cityOptions).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        spinnerCity.adapter = cityAdapter
    }

    private fun openPublicView() {
        val targetId = editingBusinessId?.takeIf { it.isNotBlank() }
            ?: etBusinessSlug.text?.toString()?.trim()?.takeIf { it.isNotBlank() }
        if (!targetId.isNullOrBlank()) {
            val intent = Intent(this, BusinessDetailActivity::class.java).apply {
                putExtra("businessId", targetId)
            }
            startActivity(intent)
        } else {
            showFeedback("شناسه یا آدرس صفحه عمومی مشخص نیست.", isError = true)
        }
    }

    private fun processImage(uri: Uri, onResult: (String, Bitmap) -> Unit) {
        lifecycleScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    contentResolver.openInputStream(uri)?.use { stream ->
                        val bmp = BitmapFactory.decodeStream(stream) ?: return@withContext null
                        val maxDim = 1024
                        val scaled = if (bmp.width > maxDim || bmp.height > maxDim) {
                            val ratio = bmp.width.toFloat() / bmp.height.toFloat()
                            val (w, h) = if (ratio > 1) maxDim to (maxDim / ratio).toInt() else (maxDim * ratio).toInt() to maxDim
                            Bitmap.createScaledBitmap(bmp, w, h, true)
                        } else bmp

                        val baos = ByteArrayOutputStream()
                        scaled.compress(Bitmap.CompressFormat.JPEG, 85, baos)
                        val base64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                        base64 to scaled
                    }
                } ?: return@launch
                onResult(result.first, result.second)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showFeedback("خطا در پردازش تصویر: ${e.message}", isError = true)
            }
        }
    }

    private fun loadTargetBusiness() {
        lifecycleScope.launch {
            loadingProgress.isVisible = true
            val dynCats = businessRepository.getCategories().getOrNull()?.items.orEmpty()
                .filter { it.kind.equals("Business", ignoreCase = true) }
                .map { it.name }
                .filter { it.isNotBlank() }
                .distinct()
            if (dynCats.isNotEmpty()) {
                categoryOptions.clear()
                categoryOptions.addAll(dynCats)
                setupSpinners()
            }
            val listRes = managementRepository.listBusinesses(pageSize = 100).getOrNull()?.items.orEmpty()
            managedBusinesses = listRes

            if (managedBusinesses.size > 1) {
                cardSelectBusiness.isVisible = true
                val openBusinessPicker = {
                    val items = managedBusinesses.map { biz ->
                        com.leon.be_nobat.helpers.SearchablePickerDialog.PickerItem(
                            value = biz.id,
                            label = biz.name,
                            subtitle = "${biz.category} • ${biz.city}",
                        )
                    }
                    com.leon.be_nobat.helpers.SearchablePickerDialog.show(
                        context = this@AdminBusinessEditActivity,
                        title = "انتخاب کسب‌وکار",
                        items = items,
                        selectedValue = editingBusinessId,
                        searchHint = "جست‌وجوی کسب‌وکار...",
                    ) { chosen ->
                        etSelectBusiness.setText(chosen.label)
                        if (chosen.value != editingBusinessId) {
                            editingBusinessId = chosen.value
                            loadBusinessDetails(chosen.value)
                        }
                    }
                }
                etSelectBusiness.setOnClickListener { openBusinessPicker() }
                tilSelectBusiness.setEndIconOnClickListener { openBusinessPicker() }
            } else {
                cardSelectBusiness.isVisible = false
            }

            val targetId = initialBusinessId ?: run {
                val mgmtContext = tokenManager.currentManagementContext()
                val firstBizId = mgmtContext?.memberships?.firstOrNull()?.businessId
                if (!firstBizId.isNullOrBlank()) {
                    firstBizId
                } else {
                    managedBusinesses.firstOrNull()?.id
                }
            }

            if (targetId.isNullOrBlank()) {
                loadingProgress.isVisible = false
                showFeedback("کسب‌وکاری برای مدیریت یافت نشد.", isError = true)
                return@launch
            }

            editingBusinessId = targetId
            val selectedBiz = managedBusinesses.firstOrNull { it.id == targetId }
            if (selectedBiz != null && managedBusinesses.size > 1) {
                etSelectBusiness.setText(selectedBiz.name)
            }

            loadBusinessDetails(targetId)
        }
    }

    private fun loadBusinessDetails(businessId: String) {
        lifecycleScope.launch {
            loadingProgress.isVisible = true
            selectedAvatarBase64 = null
            selectedHeaderBase64 = null

            managementRepository.getBusiness(businessId).onSuccess { business ->
                loadingProgress.isVisible = false
                existingBusiness = business
                cancellationEditor.setValue(business.cancellationNoticeMinutes, allowInheritance = false)
                findViewById<TextInputEditText>(R.id.etMaxAdvanceDays)?.setText(business.maxAdvanceDays.toString())
                etBusinessName.setText(business.name)
                etBusinessSlug.setText(business.slug)
                etBusinessDescription.setText(business.description)
                switchRequiresApproval.isChecked = business.requiresApproval

                // Plan status banner
                renderPlanBanner(business)

                // Avatar preview
                val resolvedAvatar = BeNobatApiConfig.resolveMediaUrl(business.avatarUrl)
                currentAvatarViewerSource = resolvedAvatar
                if (!resolvedAvatar.isNullOrBlank()) {
                    ivLogoPreview.load(resolvedAvatar) {
                        crossfade(true)
                        error(R.drawable.ic_person)
                    }
                    btnRemoveLogo.isVisible = true
                } else {
                    ivLogoPreview.setImageResource(R.drawable.ic_person)
                    btnRemoveLogo.isVisible = false
                }

                // Cover preview
                val resolvedCover = BeNobatApiConfig.resolveMediaUrl(business.headerUrl)
                currentCoverViewerSource = resolvedCover
                if (!resolvedCover.isNullOrBlank()) {
                    ivCoverPreview.load(resolvedCover) {
                        crossfade(true)
                        error(R.drawable.ic_empty_box)
                    }
                    btnRemoveCover.isVisible = true
                } else {
                    ivCoverPreview.setImageResource(R.drawable.ic_empty_box)
                    btnRemoveCover.isVisible = false
                }

                // Deposit settings
                val depositPct = business.depositPercentage
                etDepositPercentage.setText(depositPct?.let { if (it > 0) it.toInt().toString() else "" }.orEmpty())
                etDepositAccountHolder.setText(business.depositAccountHolder.orEmpty())
                etDepositCardNumber.setText(business.depositCardNumber.orEmpty())
                etDepositIban.setText(business.depositIban.orEmpty())

                // Social channels
                etInstagram.setText(business.instagram.orEmpty())
                etTelegram.setText(business.telegram.orEmpty())
                etWhatsApp.setText(business.whatsApp.orEmpty())
                etEitaa.setText(business.eitaa.orEmpty())
                etBale.setText(business.bale.orEmpty())
                etRubika.setText(business.rubika.orEmpty())
                etLinkedIn.setText(business.linkedIn.orEmpty())
                etTwitter.setText(business.twitter.orEmpty())
                etAparat.setText(business.aparat.orEmpty())
                etWebsite.setText(business.website.orEmpty())

                if (business.category.isNotBlank() && !categoryOptions.contains(business.category)) {
                    categoryOptions.add(0, business.category)
                    setupSpinners()
                    spinnerCategory.setSelection(0)
                } else {
                    val catIdx = categoryOptions.indexOf(business.category)
                    if (catIdx >= 0) spinnerCategory.setSelection(catIdx)
                }

                if (business.city.isNotBlank() && !cityOptions.contains(business.city)) {
                    cityOptions.add(0, business.city)
                    setupSpinners()
                    spinnerCity.setSelection(0)
                } else {
                    val cityIdx = cityOptions.indexOf(business.city)
                    if (cityIdx >= 0) spinnerCity.setSelection(cityIdx)
                }

                // Load first branch for address and weekly hours
                val branch = if (!business.firstBranchId.isNullOrBlank()) {
                    managementRepository.getBranch(business.firstBranchId).getOrNull()
                } else {
                    managementRepository.listBranches(businessId = business.id, pageSize = 1).getOrNull()?.items?.firstOrNull()
                }

                if (branch != null) {
                    firstBranch = branch
                    etFirstBranchName.setText(branch.name)
                    etFirstBranchAddress.setText(branch.address)
                    val hours = branch.weeklyHours ?: WeeklyHours.legacy(branch.openHour, branch.closeHour)
                    weeklyHoursEditor.setWeeklyHours(hours)
                } else {
                    etFirstBranchName.setText("شعبه مرکزی")
                    weeklyHoursEditor.setWeeklyHours(WeeklyHours.defaults())
                }
            }.onFailure { err ->
                loadingProgress.isVisible = false
                showFeedback(err.message ?: getString(R.string.platform_biz_load_error), isError = true)
            }
        }
    }

    private fun saveBusiness() {
        val bizId = editingBusinessId
        if (bizId.isNullOrBlank()) {
            showFeedback("شناسه کسب‌وکار مشخص نیست.", isError = true)
            return
        }

        if (cancellationEditor.validate() != null) {
            return
        }

        val name = etBusinessName.text?.toString()?.trim().orEmpty()
        val slug = etBusinessSlug.text?.toString()?.trim().orEmpty()
        val description = etBusinessDescription.text?.toString()?.trim().orEmpty()
        val catIdx = spinnerCategory.selectedItemPosition
        val category = if (catIdx in categoryOptions.indices) categoryOptions[catIdx] else "عمومی"
        val cityIdx = spinnerCity.selectedItemPosition
        val city = if (cityIdx in cityOptions.indices) cityOptions[cityIdx] else "تهران"
        val requiresApproval = switchRequiresApproval.isChecked
        val branchName = etFirstBranchName.text?.toString()?.trim().orEmpty()
        val branchAddress = etFirstBranchAddress.text?.toString()?.trim().orEmpty()

        if (name.isBlank()) {
            tilBusinessName.error = getString(R.string.platform_biz_name_required)
            etBusinessName.requestFocus()
            return
        } else {
            tilBusinessName.error = null
        }

        if (branchName.isBlank()) {
            tilFirstBranchName.error = getString(R.string.platform_biz_branch_required)
            etFirstBranchName.requestFocus()
            return
        } else {
            tilFirstBranchName.error = null
        }

        if (slug.isNotBlank() && !slug.matches(Regex("^[a-z0-9]+(-[a-z0-9]+)*$"))) {
            tilBusinessSlug.error = "شناسه اینترنتی فقط می‌تواند شامل حروف کوچک انگلیسی، اعداد و خط تیره باشد."
            etBusinessSlug.requestFocus()
            return
        } else {
            tilBusinessSlug.error = null
        }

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

        val instagram = etInstagram.text?.toString()?.trim()?.takeIf { it.isNotBlank() }
        val telegram = etTelegram.text?.toString()?.trim()?.takeIf { it.isNotBlank() }
        val whatsApp = etWhatsApp.text?.toString()?.trim()?.takeIf { it.isNotBlank() }
        val eitaa = etEitaa.text?.toString()?.trim()?.takeIf { it.isNotBlank() }
        val bale = etBale.text?.toString()?.trim()?.takeIf { it.isNotBlank() }
        val rubika = etRubika.text?.toString()?.trim()?.takeIf { it.isNotBlank() }
        val linkedIn = etLinkedIn.text?.toString()?.trim()?.takeIf { it.isNotBlank() }
        val twitter = etTwitter.text?.toString()?.trim()?.takeIf { it.isNotBlank() }
        val aparat = etAparat.text?.toString()?.trim()?.takeIf { it.isNotBlank() }
        val website = etWebsite.text?.toString()?.trim()?.takeIf { it.isNotBlank() }

        val maxAdvanceRaw = findViewById<TextInputEditText>(R.id.etMaxAdvanceDays)?.text?.toString()?.trim()
        val maxAdvanceDays = if (maxAdvanceRaw.isNullOrEmpty()) 90 else maxAdvanceRaw.toIntOrNull()
        if (maxAdvanceDays == null || maxAdvanceDays !in 1..365) {
            findViewById<TextInputLayout>(R.id.tilMaxAdvanceDays)?.error = getString(R.string.error_max_advance_days_range)
            return
        }
        findViewById<TextInputLayout>(R.id.tilMaxAdvanceDays)?.error = null

        val input = ManagementBusinessInput(
            name = name,
            slug = slug,
            category = category,
            city = city,
            description = description,
            requiresApproval = requiresApproval,
            firstBranchName = branchName,
            firstBranchAddress = branchAddress,
            firstBranchWeeklyHours = hours,
            cancellationNoticeMinutes = cancellationEditor.value,
            maxAdvanceDays = maxAdvanceDays,
            depositPercentage = depositPct,
            depositCardNumber = depositCard,
            depositIban = depositIban,
            depositAccountHolder = depositHolder,
            avatarBase64 = selectedAvatarBase64,
            headerBase64 = selectedHeaderBase64,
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
        loadingProgress.isVisible = true

        lifecycleScope.launch {
            managementRepository.updateBusiness(bizId, input).onSuccess {
                btnSave.isEnabled = true
                loadingProgress.isVisible = false
                selectedAvatarBase64 = null
                selectedHeaderBase64 = null
                Toast.makeText(this@AdminBusinessEditActivity, "مشخصات کسب‌وکار با موفقیت ذخیره شد.", Toast.LENGTH_SHORT).show()
                setResult(RESULT_OK)
                loadBusinessDetails(bizId)
            }.onFailure { err ->
                btnSave.isEnabled = true
                loadingProgress.isVisible = false
                showFeedback(mapErrorMessage(err.message), isError = true)
            }
        }
    }

    private fun formatPlanTitle(planType: String?): String = when (planType) {
        "Trial7Days" -> "تست رایگان (۷ روز)"
        "Quarterly" -> "۳ ماهه"
        "SemiAnnual" -> "۶ ماهه"
        "Annual" -> "۱ ساله"
        else -> "تعرفه پایه"
    }

    private fun renderPlanBanner(business: ManagementBusiness) {
        cardBusinessPlan.isVisible = true
        tvBusinessPlanTitle.text = "وضعیت اشتراک: ${formatPlanTitle(business.planType)}"
        val daysLeft = business.daysUntilPlanExpiration
        val isExpired = business.isPlanExpired
        val isWarning = !isExpired && daysLeft != null && daysLeft <= 7
        tvBusinessPlanBadge.text = when {
            isExpired -> "منقضی شده"
            daysLeft == null -> "فعال"
            isWarning -> "رو به پایان (${PersianUtils.toPersianDigits(daysLeft)} روز)"
            else -> "فعال (${PersianUtils.toPersianDigits(daysLeft)} روز)"
        }
        tvBusinessPlanBadge.setTextColor(
            getColor(
                when {
                    isExpired -> R.color.colorError
                    isWarning -> R.color.colorWarning
                    else -> R.color.colorSuccess
                }
            )
        )
        val metaParts = mutableListOf<String>()
        business.planStartedAt?.takeIf { it.isNotBlank() }?.let {
            metaParts.add("شروع: ${JalaliDateHelper.formatIsoToJalaliDisplay(it)}")
        }
        business.planExpiresAt?.takeIf { it.isNotBlank() }?.let {
            metaParts.add("پایان: ${JalaliDateHelper.formatIsoToJalaliDisplay(it)}")
        }
        val branchCount = if (business.activeBranchesCount > 0) business.activeBranchesCount else 1
        metaParts.add("شعب فعال: ${PersianUtils.toPersianDigits(branchCount)} شعبه")
        tvBusinessPlanMeta.text = metaParts.joinToString("  •  ")
    }

    private fun openRenewPlanDialog(business: ManagementBusiness) {
        lifecycleScope.launch {
            val pricing = managementRepository.getPlatformPricing().getOrElse {
                showFeedback(it.message ?: "خطا در دریافت تعرفه‌ها", isError = true)
                return@launch
            }
            val activeBranches = if (business.activeBranchesCount > 0) business.activeBranchesCount else 1
            val plans = listOf(
                Triple("Monthly", "۱ ماهه (عادی)", 1),
                Triple("Quarterly", "۳ ماهه (${PersianUtils.toPersianDigits(pricing.discountPercent3Months)}٪ تخفیف)", 3),
                Triple("SemiAnnual", "۶ ماهه (${PersianUtils.toPersianDigits(pricing.discountPercent6Months)}٪ تخفیف)", 6),
                Triple("Annual", "۱ ساله (${PersianUtils.toPersianDigits(pricing.discountPercent12Months)}٪ تخفیف)", 12),
            )
            var selectedIdx = 1
            var receiptBase64: String? = null
            val isPlatform = isPlatformAdmin()
            val isMyketChannel = StoreChannel.from(BuildConfig.STORE_CHANNEL) == StoreChannel.MYKET

            val dialogView = android.view.LayoutInflater.from(this@AdminBusinessEditActivity)
                .inflate(R.layout.dialog_renew_plan, null)

            val tvSubtitle = dialogView.findViewById<TextView>(R.id.tvRenewSubtitle)
            val actvPlan = dialogView.findViewById<android.widget.AutoCompleteTextView>(R.id.actvRenewPlan)
            val tvCostLabel = dialogView.findViewById<TextView>(R.id.tvRenewCostLabel)
            val tvCostValue = dialogView.findViewById<TextView>(R.id.tvRenewCostValue)
            val cardBankDetails = dialogView.findViewById<View>(R.id.cardRenewBankDetails)
            val tvRenewMyketNotice = dialogView.findViewById<TextView>(R.id.tvRenewMyketNotice)
            val layoutBankCardRow = dialogView.findViewById<View>(R.id.layoutBankCardRow)
            val tvBankCard = dialogView.findViewById<TextView>(R.id.tvBankCard)
            val btnCopyCard = dialogView.findViewById<android.widget.ImageButton>(R.id.btnCopyCard)
            val layoutBankIbanRow = dialogView.findViewById<View>(R.id.layoutBankIbanRow)
            val tvBankIban = dialogView.findViewById<TextView>(R.id.tvBankIban)
            val btnCopyIban = dialogView.findViewById<android.widget.ImageButton>(R.id.btnCopyIban)
            val tvBankEmpty = dialogView.findViewById<TextView>(R.id.tvBankEmpty)
            val tilTracking = dialogView.findViewById<View>(R.id.tilRenewTracking)
            val etTracking = dialogView.findViewById<TextInputEditText>(R.id.etRenewTracking)
            val btnPickReceipt = dialogView.findViewById<MaterialButton>(R.id.btnRenewPickReceipt)
            val btnCancel = dialogView.findViewById<MaterialButton>(R.id.btnRenewCancel)
            val btnConfirm = dialogView.findViewById<MaterialButton>(R.id.btnRenewConfirm)

            tvSubtitle.text = "${business.name} • ${PersianUtils.toPersianDigits(activeBranches)} شعبه فعال"

            val planLabels = plans.map { it.second }
            actvPlan.setAdapter(ArrayAdapter(this@AdminBusinessEditActivity, android.R.layout.simple_list_item_1, planLabels))
            actvPlan.setText(planLabels[selectedIdx], false)
            actvPlan.setOnClickListener { actvPlan.showDropDown() }

            fun updateCost() {
                val (_, _, months) = plans[selectedIdx]
                val discount = when (months) {
                    3 -> pricing.discountPercent3Months
                    6 -> pricing.discountPercent6Months
                    12 -> pricing.discountPercent12Months
                    else -> 0
                }
                val monthly = pricing.baseBusinessPrice + (activeBranches - 1).coerceAtLeast(0) * pricing.extraBranchPrice
                val total = (monthly * months * (100 - discount) / 100.0).toLong()
                tvCostLabel.text = "مبلغ قابل پرداخت (${PersianUtils.toPersianDigits(activeBranches)} شعبه)"
                tvCostValue.text = "${PersianUtils.toPersianDigits(String.format("%,d", total))} تومان"
            }
            updateCost()

            actvPlan.setOnItemClickListener { _, _, pos, _ ->
                selectedIdx = pos
                updateCost()
            }

            fun copyToClipboard(label: String, text: String) {
                val cm = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText(label, text))
                Toast.makeText(this@AdminBusinessEditActivity, "$label کپی شد", Toast.LENGTH_SHORT).show()
            }

            val cardNum = pricing.cardNumber?.trim().orEmpty()
            val holder = pricing.accountHolder?.trim().orEmpty()
            val iban = pricing.iban?.trim().orEmpty()

            if (isMyketChannel) {
                cardBankDetails.visibility = View.GONE
                tilTracking.visibility = View.GONE
                btnPickReceipt.visibility = View.GONE
                if (!isPlatform) {
                    tvRenewMyketNotice.visibility = View.VISIBLE
                    btnConfirm.visibility = View.GONE
                    btnCancel.text = "بستن"
                } else {
                    btnConfirm.text = "تمدید فوری"
                }
            } else {
                if (cardNum.isNotEmpty()) {
                    layoutBankCardRow.visibility = View.VISIBLE
                    tvBankCard.text = buildString {
                        append("شماره کارت: $cardNum")
                        if (holder.isNotEmpty()) append(" ($holder)")
                    }
                    btnCopyCard.setOnClickListener { copyToClipboard("شماره کارت", cardNum) }
                } else {
                    layoutBankCardRow.visibility = View.GONE
                }

                if (iban.isNotEmpty()) {
                    layoutBankIbanRow.visibility = View.VISIBLE
                    tvBankIban.text = "شبا: $iban"
                    btnCopyIban.setOnClickListener { copyToClipboard("شماره شبا", iban) }
                } else {
                    layoutBankIbanRow.visibility = View.GONE
                }

                tvBankEmpty.visibility = if (cardNum.isEmpty() && iban.isEmpty()) View.VISIBLE else View.GONE

                btnPickReceipt.text = if (isPlatform) {
                    "انتخاب تصویر فیش واریزی (اختیاری)"
                } else {
                    "انتخاب تصویر فیش واریزی *"
                }
                btnPickReceipt.setOnClickListener {
                    pendingCropAspectRatio = 0f
                    onImagePickedCallback = { uri ->
                        lifecycleScope.launch {
                            processImage(uri) { b64, _ ->
                                receiptBase64 = b64
                                btnPickReceipt.text = "✓ تصویر فیش انتخاب شد (تغییر)"
                                btnPickReceipt.strokeColor = androidx.core.content.ContextCompat.getColorStateList(
                                    this@AdminBusinessEditActivity,
                                    R.color.colorPrimary,
                                )
                                btnPickReceipt.backgroundTintList = androidx.core.content.ContextCompat.getColorStateList(
                                    this@AdminBusinessEditActivity,
                                    R.color.plan_calc_card_bg,
                                )
                            }
                        }
                    }
                    pickReceiptLauncher.launch("image/*")
                }

                btnConfirm.text = if (isPlatform) "تمدید فوری" else "ارسال درخواست"
            }

            val dialog = com.google.android.material.dialog.MaterialAlertDialogBuilder(this@AdminBusinessEditActivity)
                .setView(dialogView)
                .create()

            btnCancel.setOnClickListener { dialog.dismiss() }
            btnConfirm.setOnClickListener {
                val b64 = receiptBase64
                if (!isPlatform && b64.isNullOrBlank()) {
                    Toast.makeText(this@AdminBusinessEditActivity, "لطفاً تصویر فیش واریزی را انتخاب کنید.", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                dialog.dismiss()
                val (planKey, _, months) = plans[selectedIdx]
                lifecycleScope.launch {
                    managementRepository.renewBusinessPlan(
                        business.id,
                        BusinessRenewInput(
                            planType = planKey,
                            planDurationMonths = months,
                            trackingCode = etTracking.text?.toString()?.trim(),
                            contentType = "image/jpeg",
                            dataBase64 = b64.orEmpty(),
                        ),
                    ).onSuccess {
                        showFeedback(if (isPlatform) "اشتراک کسب‌وکار با موفقیت تمدید شد." else "درخواست تمدید پلن با موفقیت ثبت شد.")
                        if (isPlatform) {
                            loadBusinessDetails(business.id)
                        }
                    }.onFailure {
                        showFeedback(it.message ?: "خطا در ثبت درخواست تمدید", isError = true)
                    }
                }
            }

            dialog.show()
        }
    }

    private fun showFeedback(message: String, isError: Boolean = false) {
        val anchor = findViewById<View>(R.id.layoutBottomActions) ?: btnSave
        Snackbar.make(anchor, message, if (isError) Snackbar.LENGTH_LONG else Snackbar.LENGTH_SHORT).apply {
            setAnchorView(anchor)
            show()
        }
    }

    private fun mapErrorMessage(raw: String?): String {
        return when {
            raw.isNullOrBlank() -> getString(R.string.platform_biz_save_error)
            raw.contains("The record changed", ignoreCase = true) || raw.contains("conflict", ignoreCase = true) ->
                "اطلاعات همزمان تغییر کرده است؛ لطفاً صفحه را مجدداً باز کرده و تلاش کنید."
            raw.contains("slug is already in use", ignoreCase = true) ->
                "این شناسه اینترنتی قبلاً برای کسب‌وکار دیگری ثبت شده است."
            else -> raw
        }
    }
}