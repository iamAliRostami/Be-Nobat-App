package com.leon.be_nobat.ui.activities

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.textfield.TextInputEditText
import com.leon.be_nobat.R
import com.leon.be_nobat.domain.model.AnnouncementTargetBranchDto
import com.leon.be_nobat.domain.model.AnnouncementTargetBusinessDto
import com.leon.be_nobat.domain.model.AnnouncementTargetUserDto
import com.leon.be_nobat.helpers.BaseActivity
import com.leon.be_nobat.helpers.PersianUtils
import com.leon.be_nobat.ui.view_models.platform.PlatformAnnouncementsUiState
import com.leon.be_nobat.ui.view_models.platform.PlatformAnnouncementsViewModel
import kotlinx.coroutines.launch
import org.koin.androidx.viewmodel.ext.android.viewModel

class PlatformSendAnnouncementActivity : BaseActivity() {
    override val layoutResourceId: Int = R.layout.activity_platform_send_announcement
    override val applyBottomInsetsOnRoot: Boolean = true

    private val viewModel: PlatformAnnouncementsViewModel by viewModel()

    private lateinit var etTitle: TextInputEditText
    private lateinit var etContent: TextInputEditText
    private lateinit var rgTarget: RadioGroup
    private lateinit var rgPriority: RadioGroup
    private lateinit var cardTargetPicker: MaterialCardView
    private lateinit var etTargetSearch: TextInputEditText
    private lateinit var layoutMultiActions: View
    private lateinit var tvSelectedCount: TextView
    private lateinit var tvTargetEmpty: TextView
    private lateinit var rvTargets: RecyclerView
    private lateinit var btnSend: MaterialButton

    private val selectedUserIds = linkedSetOf<String>()
    private var selectedBranchId: String? = null
    private var selectedBusinessId: String? = null
    private var targetSearchQuery: String = ""
    private var currentMode: TargetMode = TargetMode.ALL

    private var allUsers: List<AnnouncementTargetUserDto> = emptyList()
    private var allBranches: List<AnnouncementTargetBranchDto> = emptyList()
    private var allBusinesses: List<AnnouncementTargetBusinessDto> = emptyList()

    private val targetAdapter = TargetPickerAdapter()

    private enum class TargetMode { ALL, USERS, BRANCH, BUSINESS }

    private data class TargetRow(
        val id: String,
        val title: String,
        val subtitle: String,
        val isMulti: Boolean,
        val checked: Boolean,
    )

    companion object {
        fun createIntent(context: Context): Intent =
            Intent(context, PlatformSendAnnouncementActivity::class.java)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requirePlatformAdminPermission()
    }

    override fun setupViews() {
        findViewById<View>(R.id.btnBack)?.setOnClickListener { finish() }

        etTitle = findViewById(R.id.etTitle)
        etContent = findViewById(R.id.etContent)
        rgTarget = findViewById(R.id.rgTarget)
        rgPriority = findViewById(R.id.rgPriority)
        cardTargetPicker = findViewById(R.id.cardTargetPicker)
        etTargetSearch = findViewById(R.id.etTargetSearch)
        layoutMultiActions = findViewById(R.id.layoutMultiActions)
        tvSelectedCount = findViewById(R.id.tvSelectedCount)
        tvTargetEmpty = findViewById(R.id.tvTargetEmpty)
        rvTargets = findViewById(R.id.rvTargets)
        btnSend = findViewById(R.id.btnSend)

        findViewById<Chip>(R.id.chipSuggestImportant)?.setOnClickListener {
            etTitle.setText("اطلاعیه مهم سامانه به‌نوبت")
        }
        findViewById<Chip>(R.id.chipSuggestUpdate)?.setOnClickListener {
            etTitle.setText("به‌روزرسانی و ارتقای امکانات سامانه")
        }
        findViewById<Chip>(R.id.chipSuggestCalendar)?.setOnClickListener {
            etTitle.setText("تعطیلات رسمی و هماهنگی ساعات کاری")
        }

        rvTargets.layoutManager = LinearLayoutManager(this)
        rvTargets.adapter = targetAdapter

        etTargetSearch.doAfterTextChanged { text ->
            targetSearchQuery = text?.toString().orEmpty()
            refreshTargetList()
        }

        findViewById<View>(R.id.btnSelectAllUsers)?.setOnClickListener {
            filteredUsers().forEach { selectedUserIds.add(it.id) }
            refreshTargetList()
        }
        findViewById<View>(R.id.btnClearUsers)?.setOnClickListener {
            selectedUserIds.clear()
            refreshTargetList()
        }

        rgTarget.setOnCheckedChangeListener { _, checkedId ->
            currentMode = when (checkedId) {
                R.id.rbTargetUsers -> TargetMode.USERS
                R.id.rbTargetBranch -> TargetMode.BRANCH
                R.id.rbTargetBusiness -> TargetMode.BUSINESS
                else -> TargetMode.ALL
            }
            etTargetSearch.setText("")
            targetSearchQuery = ""
            updateTargetPickerVisibility()
            refreshTargetList()
        }

        btnSend.setOnClickListener { submit() }
        updateTargetPickerVisibility()
    }

    override fun observeViewModel() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { render(it) }
            }
        }
    }

    private fun render(state: PlatformAnnouncementsUiState) {
        allUsers = state.users
        allBranches = state.branches
        allBusinesses = state.businesses
        refreshTargetList()

        btnSend.isEnabled = !state.isSending
        btnSend.text = getString(if (state.isSending) R.string.announcement_sending else R.string.action_send_announcement)

        state.error?.let {
            showToast(it)
            viewModel.clearTransientState()
        }

        if (state.sentSuccess) {
            showToast(state.successMessage ?: "پیام با موفقیت برای کاربران ارسال شد.")
            viewModel.clearTransientState()
            setResult(Activity.RESULT_OK)
            finish()
        }
    }

    private fun updateTargetPickerVisibility() {
        cardTargetPicker.isVisible = currentMode != TargetMode.ALL
        layoutMultiActions.isVisible = currentMode == TargetMode.USERS
        etTargetSearch.hint = when (currentMode) {
            TargetMode.USERS -> getString(R.string.announcement_search_users_hint)
            TargetMode.BRANCH -> getString(R.string.announcement_search_branches_hint)
            TargetMode.BUSINESS -> getString(R.string.announcement_search_businesses_hint)
            TargetMode.ALL -> ""
        }
    }

    private fun filteredUsers(): List<AnnouncementTargetUserDto> {
        val q = PersianUtils.toEnglishDigits(targetSearchQuery).trim().lowercase()
        if (q.isEmpty()) return allUsers
        return allUsers.filter { u ->
            PersianUtils.toEnglishDigits(u.displayName).lowercase().contains(q) ||
                PersianUtils.toEnglishDigits(u.phoneNumber).lowercase().contains(q) ||
                PersianUtils.toEnglishDigits(u.email).lowercase().contains(q)
        }
    }

    private fun filteredBranches(): List<AnnouncementTargetBranchDto> {
        val q = PersianUtils.toEnglishDigits(targetSearchQuery).trim().lowercase()
        if (q.isEmpty()) return allBranches
        return allBranches.filter { b ->
            PersianUtils.toEnglishDigits(b.name).lowercase().contains(q) ||
                PersianUtils.toEnglishDigits(b.businessName).lowercase().contains(q)
        }
    }

    private fun filteredBusinesses(): List<AnnouncementTargetBusinessDto> {
        val q = PersianUtils.toEnglishDigits(targetSearchQuery).trim().lowercase()
        if (q.isEmpty()) return allBusinesses
        return allBusinesses.filter { b ->
            PersianUtils.toEnglishDigits(b.name).lowercase().contains(q) ||
                PersianUtils.toEnglishDigits(b.city).lowercase().contains(q)
        }
    }

    private fun refreshTargetList() {
        val rows: List<TargetRow> = when (currentMode) {
            TargetMode.ALL -> emptyList()
            TargetMode.USERS -> filteredUsers().map { u ->
                val contact = u.phoneNumber?.takeIf { it.isNotBlank() } ?: u.email ?: "بدون شماره"
                val localized = if (getCurrentLanguage() == "en") contact else PersianUtils.toPersianDigits(contact)
                TargetRow(
                    id = u.id,
                    title = u.displayName,
                    subtitle = localized,
                    isMulti = true,
                    checked = u.id in selectedUserIds,
                )
            }
            TargetMode.BRANCH -> filteredBranches().map { b ->
                val countText = "${PersianUtils.toPersianDigits(b.memberCount)} کاربر"
                TargetRow(
                    id = b.id,
                    title = "${b.businessName} - ${b.name}",
                    subtitle = countText,
                    isMulti = false,
                    checked = b.id == selectedBranchId,
                )
            }
            TargetMode.BUSINESS -> filteredBusinesses().map { b ->
                val countText = "${PersianUtils.toPersianDigits(b.memberCount)} کاربر"
                TargetRow(
                    id = b.id,
                    title = b.name,
                    subtitle = if (b.city.isNotBlank()) "${b.city} · $countText" else countText,
                    isMulti = false,
                    checked = b.id == selectedBusinessId,
                )
            }
        }

        if (currentMode == TargetMode.USERS) {
            tvSelectedCount.text = "${PersianUtils.toPersianDigits(selectedUserIds.size)} کاربر انتخاب شده"
        }

        tvTargetEmpty.isVisible = currentMode != TargetMode.ALL && rows.isEmpty()
        if (tvTargetEmpty.isVisible) {
            tvTargetEmpty.text = when (currentMode) {
                TargetMode.USERS -> "کاربر مدیریتی با این مشخصات یافت نشد."
                TargetMode.BRANCH -> "شعبه‌ای یافت نشد."
                TargetMode.BUSINESS -> "کسب‌وکاری یافت نشد."
                TargetMode.ALL -> ""
            }
        }

        targetAdapter.submit(rows)
    }

    private fun submit() {
        val title = etTitle.text?.toString()?.trim().orEmpty()
        val content = etContent.text?.toString()?.trim().orEmpty()
        if (title.isBlank()) {
            showToast("عنوان پیام را وارد نمایید.")
            return
        }
        if (content.isBlank()) {
            showToast("متن پیام را وارد نمایید.")
            return
        }

        val priority = when (rgPriority.checkedRadioButtonId) {
            R.id.rbUrgent -> "Urgent"
            R.id.rbImportant -> "Important"
            else -> "Normal"
        }

        when (currentMode) {
            TargetMode.ALL -> {
                viewModel.sendAnnouncement(title = title, content = content, priority = priority)
            }
            TargetMode.USERS -> {
                if (selectedUserIds.isEmpty()) {
                    showToast("لطفاً حداقل یک کاربر دارای دسترسی مدیریت را انتخاب فرمایید.")
                    return
                }
                viewModel.sendAnnouncement(
                    title = title,
                    content = content,
                    priority = priority,
                    targetUserIds = selectedUserIds.toList(),
                )
            }
            TargetMode.BRANCH -> {
                val branchId = selectedBranchId
                if (branchId.isNullOrBlank()) {
                    showToast("لطفاً شعبه مورد نظر را انتخاب فرمایید.")
                    return
                }
                viewModel.sendAnnouncement(
                    title = title,
                    content = content,
                    priority = priority,
                    targetBranchId = branchId,
                )
            }
            TargetMode.BUSINESS -> {
                val businessId = selectedBusinessId
                if (businessId.isNullOrBlank()) {
                    showToast("لطفاً کسب‌وکار مورد نظر را انتخاب فرمایید.")
                    return
                }
                viewModel.sendAnnouncement(
                    title = title,
                    content = content,
                    priority = priority,
                    targetBusinessId = businessId,
                )
            }
        }
    }

    private inner class TargetPickerAdapter : RecyclerView.Adapter<TargetPickerAdapter.Holder>() {
        private var items: List<TargetRow> = emptyList()

        fun submit(newItems: List<TargetRow>) {
            items = newItems
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_announcement_target, parent, false)
            return Holder(view)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: Holder, position: Int) {
            holder.bind(items[position])
        }

        inner class Holder(v: View) : RecyclerView.ViewHolder(v) {
            private val cbSelect: CheckBox = v.findViewById(R.id.cbSelect)
            private val rbSelect: RadioButton = v.findViewById(R.id.rbSelect)
            private val tvTitle: TextView = v.findViewById(R.id.tvTargetTitle)
            private val tvSubtitle: TextView = v.findViewById(R.id.tvTargetSubtitle)

            fun bind(row: TargetRow) {
                tvTitle.text = row.title
                tvSubtitle.text = row.subtitle

                cbSelect.isVisible = row.isMulti
                rbSelect.isVisible = !row.isMulti

                cbSelect.setOnCheckedChangeListener(null)
                rbSelect.setOnCheckedChangeListener(null)

                if (row.isMulti) {
                    cbSelect.isChecked = row.checked
                } else {
                    rbSelect.isChecked = row.checked
                }

                val onClick = View.OnClickListener {
                    when (currentMode) {
                        TargetMode.USERS -> {
                            if (row.id in selectedUserIds) selectedUserIds.remove(row.id)
                            else selectedUserIds.add(row.id)
                        }
                        TargetMode.BRANCH -> selectedBranchId = row.id
                        TargetMode.BUSINESS -> selectedBusinessId = row.id
                        TargetMode.ALL -> Unit
                    }
                    refreshTargetList()
                }
                itemView.setOnClickListener(onClick)
                cbSelect.setOnClickListener(onClick)
                rbSelect.setOnClickListener(onClick)
            }
        }
    }
}
