package com.leon.be_nobat.helpers

import android.content.Context
import android.view.LayoutInflater
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.leon.be_nobat.R
import com.leon.be_nobat.domain.model.ManagementBusiness
import com.leon.be_nobat.domain.model.PlatformPlanAdjustInput
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.ceil

object PlatformPlanAdjustDialog {

    private val planOptions = listOf(
        "Trial7Days" to "تست رایگان (۷ روز)",
        "Monthly" to "۱ ماهه (عادی)",
        "Quarterly" to "۳ ماهه",
        "SemiAnnual" to "۶ ماهه",
        "Annual" to "۱ ساله",
    )

    private fun normalizePlanKey(planType: String?): String = when (planType?.trim()) {
        "Trial7Days" -> "Trial7Days"
        "Monthly" -> "Monthly"
        "Quarterly", "3Months" -> "Quarterly"
        "SemiAnnual", "6Months" -> "SemiAnnual"
        "Annual", "12Months" -> "Annual"
        else -> "Trial7Days"
    }

    fun formatPlanName(planType: String?): String = when (planType?.trim()) {
        "Trial7Days" -> "تست رایگان (۷ روز)"
        "Monthly" -> "۱ ماهه (عادی)"
        "Quarterly", "3Months" -> "۳ ماهه"
        "SemiAnnual", "6Months" -> "۶ ماهه"
        "Annual", "12Months" -> "۱ ساله"
        else -> "نامشخص"
    }

    fun formatRemainingText(expiresAtIso: String?): String {
        val expiryInstant = parseIsoInstant(expiresAtIso) ?: return "بدون تاریخ پایان"
        val now = Instant.now()
        val days = ceil(Duration.between(now, expiryInstant).toHours() / 24.0).toInt()
        return when {
            days < 0 -> "منقضی‌شده (${PersianUtils.toPersianDigits(kotlin.math.abs(days))} روز پیش)"
            days == 0 -> "امروز منقضی می‌شود"
            else -> "${PersianUtils.toPersianDigits(days)} روز مانده"
        }
    }

    fun show(
        context: Context,
        business: ManagementBusiness,
        onConfirm: (PlatformPlanAdjustInput) -> Unit,
    ) {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_platform_plan_adjust, null)

        val tvSubtitle = view.findViewById<TextView>(R.id.tvPlanDialogSubtitle)
        val tvCurrentPlanName = view.findViewById<TextView>(R.id.tvCurrentPlanName)
        val tvCurrentRemainingBadge = view.findViewById<TextView>(R.id.tvCurrentRemainingBadge)
        val tvCurrentDates = view.findViewById<TextView>(R.id.tvCurrentDates)
        val actvPlanType = view.findViewById<AutoCompleteTextView>(R.id.actvPlanType)
        val btnCalcFromToday = view.findViewById<MaterialButton>(R.id.btnCalcFromToday)
        val btnCalcFromStart = view.findViewById<MaterialButton>(R.id.btnCalcFromStart)
        val chipGroupSubtract = view.findViewById<ChipGroup>(R.id.chipGroupSubtract)
        val chipGroupAdd = view.findViewById<ChipGroup>(R.id.chipGroupAdd)
        val tilCustomDays = view.findViewById<TextInputLayout>(R.id.tilCustomDays)
        val etCustomDays = view.findViewById<TextInputEditText>(R.id.etCustomDays)
        val btnCustomSubtract = view.findViewById<MaterialButton>(R.id.btnCustomSubtract)
        val btnCustomAdd = view.findViewById<MaterialButton>(R.id.btnCustomAdd)
        val btnPickStartDate = view.findViewById<MaterialButton>(R.id.btnPickStartDate)
        val btnPickEndDate = view.findViewById<MaterialButton>(R.id.btnPickEndDate)
        val tvPreviewTitle = view.findViewById<TextView>(R.id.tvPreviewTitle)
        val tvPreviewDates = view.findViewById<TextView>(R.id.tvPreviewDates)
        val btnPlanCancel = view.findViewById<MaterialButton>(R.id.btnPlanCancel)
        val btnPlanConfirm = view.findViewById<MaterialButton>(R.id.btnPlanConfirm)

        val currentStartDate = parseIsoDate(business.planStartedAt) ?: LocalDate.now(ZoneOffset.UTC)
        val currentExpiryDate = parseIsoDate(business.planExpiresAt) ?: LocalDate.now(ZoneOffset.UTC)
        var selectedStartDate = currentStartDate
        var selectedExpiryDate = currentExpiryDate

        fun formatJalali(date: LocalDate): String {
            val jalali = JalaliDateHelper.formatIsoToJalali(date.toString())
            return PersianUtils.toPersianDigits(jalali)
        }

        tvSubtitle.text = business.name
        tvCurrentPlanName.text = formatPlanName(business.planType)
        tvCurrentDates.text = "شروع: ${formatJalali(currentStartDate)}  •  پایان: ${formatJalali(currentExpiryDate)}"
        applyRemainingBadgeStyle(context, tvCurrentRemainingBadge, business.planExpiresAt)

        val normalizedKey = normalizePlanKey(business.planType)
        var selectedPlanIndex = planOptions.indexOfFirst { it.first.equals(normalizedKey, ignoreCase = true) }
            .takeIf { it >= 0 } ?: 0

        val adapter = ArrayAdapter(context, android.R.layout.simple_list_item_1, planOptions.map { it.second })
        actvPlanType.setAdapter(adapter)
        actvPlanType.setText(planOptions[selectedPlanIndex].second, false)
        actvPlanType.setOnClickListener { actvPlanType.showDropDown() }

        fun currentPlanKey(): String = planOptions.getOrNull(selectedPlanIndex)?.first ?: "Trial7Days"

        fun updatePreview() {
            val planType = currentPlanKey()
            val expiryIso = "${selectedExpiryDate}T23:59:59Z"
            tvPreviewTitle.text = "نتیجه جدید: ${formatPlanName(planType)}"
            tvPreviewDates.text = "شروع: ${formatJalali(selectedStartDate)}  •  پایان: ${formatJalali(selectedExpiryDate)} (${formatRemainingText(expiryIso)})"
        }

        actvPlanType.setOnItemClickListener { _, _, position, _ ->
            selectedPlanIndex = position
            updatePreview()
        }

        fun addPlanDuration(start: LocalDate, planType: String): LocalDate = when (planType) {
            "Trial7Days" -> start.plusDays(7)
            "Quarterly" -> start.plusMonths(3)
            "SemiAnnual" -> start.plusMonths(6)
            "Annual" -> start.plusMonths(12)
            else -> start.plusMonths(1)
        }

        btnCalcFromToday.setOnClickListener {
            selectedStartDate = LocalDate.now(ZoneOffset.UTC)
            selectedExpiryDate = addPlanDuration(selectedStartDate, currentPlanKey())
            updatePreview()
        }

        btnCalcFromStart.setOnClickListener {
            selectedExpiryDate = addPlanDuration(selectedStartDate, currentPlanKey())
            updatePreview()
        }

        val subtractPresets = listOf(
            "-۷ روز" to { selectedExpiryDate = selectedExpiryDate.minusDays(7) },
            "-۱ ماه" to { selectedExpiryDate = selectedExpiryDate.minusMonths(1) },
            "-۳ ماه" to { selectedExpiryDate = selectedExpiryDate.minusMonths(3) },
            "-۶ ماه" to { selectedExpiryDate = selectedExpiryDate.minusMonths(6) },
            "-۱ سال" to { selectedExpiryDate = selectedExpiryDate.minusYears(1) },
        )
        subtractPresets.forEach { (label, action) ->
            chipGroupSubtract.addView(
                createPeriodChip(context, label, isSubtract = true) {
                    action()
                    updatePreview()
                },
            )
        }

        val addPresets = listOf(
            "+۷ روز" to { selectedExpiryDate = selectedExpiryDate.plusDays(7) },
            "+۱ ماه" to { selectedExpiryDate = selectedExpiryDate.plusMonths(1) },
            "+۳ ماه" to { selectedExpiryDate = selectedExpiryDate.plusMonths(3) },
            "+۶ ماه" to { selectedExpiryDate = selectedExpiryDate.plusMonths(6) },
            "+۱ سال" to { selectedExpiryDate = selectedExpiryDate.plusYears(1) },
        )
        addPresets.forEach { (label, action) ->
            chipGroupAdd.addView(
                createPeriodChip(context, label, isSubtract = false) {
                    action()
                    updatePreview()
                },
            )
        }

        etCustomDays.doAfterTextChanged {
            tilCustomDays.error = null
        }

        fun readCustomDays(): Long? {
            val raw = etCustomDays.text?.toString()?.trim()
            val parsed = raw?.toLongOrNull()
            if (parsed == null || parsed !in 1..3650) {
                tilCustomDays.error = "عدد ۱ تا ۳۶۵۰ وارد کنید"
                return null
            }
            tilCustomDays.error = null
            return parsed
        }

        btnCustomSubtract.setOnClickListener {
            val d = readCustomDays() ?: return@setOnClickListener
            selectedExpiryDate = selectedExpiryDate.minusDays(d)
            updatePreview()
        }

        btnCustomAdd.setOnClickListener {
            val d = readCustomDays() ?: return@setOnClickListener
            selectedExpiryDate = selectedExpiryDate.plusDays(d)
            updatePreview()
        }

        btnPickStartDate.setOnClickListener {
            PersianDatePickerDialog.show(context, initialIsoDate = selectedStartDate.toString()) { isoDate, _ ->
                parseIsoDate(isoDate)?.let { selectedStartDate = it }
                updatePreview()
            }
        }

        btnPickEndDate.setOnClickListener {
            PersianDatePickerDialog.show(context, initialIsoDate = selectedExpiryDate.toString()) { isoDate, _ ->
                parseIsoDate(isoDate)?.let { selectedExpiryDate = it }
                updatePreview()
            }
        }

        updatePreview()

        val dialog = MaterialAlertDialogBuilder(context)
            .setView(view)
            .create()

        btnPlanCancel.setOnClickListener { dialog.dismiss() }
        btnPlanConfirm.setOnClickListener {
            dialog.dismiss()
            onConfirm(
                PlatformPlanAdjustInput(
                    planType = currentPlanKey(),
                    mode = "set",
                    planStartedAt = "${selectedStartDate}T00:00:00Z",
                    planExpiresAt = "${selectedExpiryDate}T23:59:59Z",
                ),
            )
        }

        dialog.show()
    }

    private fun createPeriodChip(
        context: Context,
        label: String,
        isSubtract: Boolean,
        onClick: () -> Unit,
    ): Chip {
        val density = context.resources.displayMetrics.density
        return Chip(context).apply {
            text = label
            textSize = 12f
            isCheckable = false
            isClickable = true
            typeface = ResourcesCompat.getFont(context, R.font.app_font)
            chipCornerRadius = 10f * density
            chipStrokeWidth = 1f * density
            chipMinHeight = 34f * density
            setEnsureMinTouchTargetSize(false)
            if (isSubtract) {
                chipBackgroundColor = ContextCompat.getColorStateList(context, R.color.colorErrorContainer)
                chipStrokeColor = ContextCompat.getColorStateList(context, R.color.colorErrorBorder)
                setTextColor(ContextCompat.getColor(context, R.color.colorOnErrorContainer))
            } else {
                chipBackgroundColor = ContextCompat.getColorStateList(context, R.color.colorSecondaryContainer)
                chipStrokeColor = ContextCompat.getColorStateList(context, R.color.colorOutline)
                setTextColor(ContextCompat.getColor(context, R.color.colorOnSecondaryContainer))
            }
            setOnClickListener { onClick() }
        }
    }

    private fun applyRemainingBadgeStyle(
        context: Context,
        badge: TextView,
        expiresAtIso: String?,
    ) {
        badge.text = formatRemainingText(expiresAtIso)
        val expiryInstant = parseIsoInstant(expiresAtIso)
        if (expiryInstant == null) {
            badge.setBackgroundResource(R.drawable.bg_badge_monthly)
            badge.setTextColor(ContextCompat.getColor(context, R.color.badge_monthly_text))
            return
        }
        val days = ceil(Duration.between(Instant.now(), expiryInstant).toHours() / 24.0).toInt()
        when {
            days < 0 -> {
                badge.setBackgroundResource(R.drawable.bg_badge_discount_red)
                badge.setTextColor(ContextCompat.getColor(context, R.color.badge_red_text))
            }
            days <= 7 -> {
                badge.setBackgroundResource(R.drawable.bg_badge_discount_amber)
                badge.setTextColor(ContextCompat.getColor(context, R.color.badge_amber_text))
            }
            else -> {
                badge.setBackgroundResource(R.drawable.bg_badge_discount_green)
                badge.setTextColor(ContextCompat.getColor(context, R.color.badge_green_text))
            }
        }
    }

    private fun parseIsoInstant(iso: String?): Instant? {
        if (iso.isNullOrBlank()) return null
        return runCatching { Instant.parse(iso) }.getOrNull()
            ?: runCatching { java.time.OffsetDateTime.parse(iso).toInstant() }.getOrNull()
    }

    private fun parseIsoDate(iso: String?): LocalDate? {
        val instant = parseIsoInstant(iso)
        if (instant != null) return instant.atZone(ZoneOffset.UTC).toLocalDate()
        val raw = iso?.take(10) ?: return null
        return runCatching { LocalDate.parse(raw) }.getOrNull()
    }
}
