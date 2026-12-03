package com.leon.be_nobat.helpers

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import coil.load
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.leon.be_nobat.R
import com.leon.be_nobat.data.remote.BeNobatApiConfig
import com.leon.be_nobat.domain.model.AddGalleryItemInput
import com.leon.be_nobat.domain.model.GalleryItem
import com.leon.be_nobat.domain.repository.ManagementRepository
import com.leon.be_nobat.ui.activities.ImageViewerActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

enum class MediaEntityKind { BUSINESS, BRANCH, RESOURCE }

/**
 * Shared dialog helper for managing Avatar, Header banner (business/branch) and Gallery
 * for Businesses, Branches, and Resources in the Android admin panel.
 */
object EntityMediaDialogHelper {

    fun show(
        activity: ComponentActivity,
        entityKind: MediaEntityKind,
        entityId: String,
        title: String,
        initialAvatarUrl: String?,
        initialHeaderUrl: String?,
        managementRepository: ManagementRepository,
        onPickImage: (aspectRatio: Float, onPicked: (Uri) -> Unit) -> Unit,
        onChanged: () -> Unit = {},
    ) {
        val dp = activity.resources.displayMetrics.density
        val pad = (16 * dp).toInt()
        val supportsHeader = entityKind == MediaEntityKind.BUSINESS || entityKind == MediaEntityKind.BRANCH

        var avatarUrl = initialAvatarUrl
        var headerUrl = initialHeaderUrl

        val scroll = ScrollView(activity)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, (12 * dp).toInt(), pad, pad)
        }
        scroll.addView(root)

        val progress = ProgressBar(activity).apply {
            isVisible = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { gravity = Gravity.CENTER_HORIZONTAL }
        }
        root.addView(progress)

        // --- Avatar Section ---
        root.addView(sectionTitle(activity, "تصویر نماد / آواتار", dp))
        val avatarRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, (8 * dp).toInt(), 0, (12 * dp).toInt())
        }
        val ivAvatar = ImageView(activity).apply {
            layoutParams = LinearLayout.LayoutParams((64 * dp).toInt(), (64 * dp).toInt()).apply {
                marginEnd = (12 * dp).toInt()
            }
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundResource(R.color.colorSurfaceVariant)
        }
        val btnUploadAvatar = MaterialButton(activity, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "تغییر آواتار"
        }
        val btnRemoveAvatar = MaterialButton(activity, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "حذف"
            setTextColor(activity.getColor(R.color.colorError))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { marginStart = (8 * dp).toInt() }
        }
        avatarRow.addView(ivAvatar)
        avatarRow.addView(btnUploadAvatar)
        avatarRow.addView(btnRemoveAvatar)
        root.addView(avatarRow)

        fun renderAvatar() {
            val resolved = BeNobatApiConfig.resolveMediaUrl(avatarUrl)
            if (!resolved.isNullOrBlank()) {
                ivAvatar.load(resolved) { crossfade(true); error(R.drawable.ic_person) }
                btnRemoveAvatar.isVisible = true
                ivAvatar.setOnClickListener { ImageViewerActivity.open(activity, resolved, "آواتار") }
            } else {
                ivAvatar.setImageResource(R.drawable.ic_person)
                btnRemoveAvatar.isVisible = false
                ivAvatar.setOnClickListener(null)
            }
        }
        renderAvatar()

        // --- Header Section ---
        var ivHeader: ImageView? = null
        var btnRemoveHeader: MaterialButton? = null
        fun renderHeader() {
            if (!supportsHeader) return
            val resolved = BeNobatApiConfig.resolveMediaUrl(headerUrl)
            if (!resolved.isNullOrBlank()) {
                ivHeader?.load(resolved) { crossfade(true); error(R.drawable.ic_empty_box) }
                btnRemoveHeader?.isVisible = true
                ivHeader?.setOnClickListener { ImageViewerActivity.open(activity, resolved, "بنر هدر") }
            } else {
                ivHeader?.setImageResource(R.drawable.ic_empty_box)
                btnRemoveHeader?.isVisible = false
                ivHeader?.setOnClickListener(null)
            }
        }
        if (supportsHeader) {
            root.addView(sectionTitle(activity, "تصویر پس‌زمینه هدر (بنر)", dp))
            ivHeader = ImageView(activity).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    (110 * dp).toInt(),
                ).apply { topMargin = (8 * dp).toInt(); bottomMargin = (8 * dp).toInt() }
                scaleType = ImageView.ScaleType.CENTER_CROP
                setBackgroundResource(R.color.colorSurfaceVariant)
            }
            root.addView(ivHeader)
            val headerBtnRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, 0, 0, (12 * dp).toInt())
            }
            val btnUploadHeader = MaterialButton(activity, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                text = "تغییر بنر"
            }
            btnRemoveHeader = MaterialButton(activity, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                text = "حذف بنر"
                setTextColor(activity.getColor(R.color.colorError))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { marginStart = (8 * dp).toInt() }
            }
            headerBtnRow.addView(btnUploadHeader)
            headerBtnRow.addView(btnRemoveHeader)
            root.addView(headerBtnRow)
            renderHeader()

            btnUploadHeader.setOnClickListener {
                onPickImage(16f / 9f) { uri ->
                    activity.lifecycleScope.launch {
                        val b64 = encodeUriToBase64(activity, uri) ?: return@launch
                        progress.isVisible = true
                        val res = when (entityKind) {
                            MediaEntityKind.BUSINESS -> managementRepository.uploadBusinessHeader(entityId, b64)
                            MediaEntityKind.BRANCH -> managementRepository.uploadBranchHeader(entityId, b64)
                            MediaEntityKind.RESOURCE -> Result.success(null)
                        }
                        progress.isVisible = false
                        res.onSuccess { url ->
                            headerUrl = "${url ?: headerUrl}?t=${System.currentTimeMillis()}"
                            renderHeader()
                            onChanged()
                            Toast.makeText(activity, "بنر هدر ذخیره شد.", Toast.LENGTH_SHORT).show()
                        }.onFailure {
                            Toast.makeText(activity, it.message ?: "خطا در آپلود بنر", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }

            btnRemoveHeader.setOnClickListener {
                activity.lifecycleScope.launch {
                    progress.isVisible = true
                    val res = when (entityKind) {
                        MediaEntityKind.BUSINESS -> managementRepository.uploadBusinessHeader(entityId, "")
                        MediaEntityKind.BRANCH -> managementRepository.uploadBranchHeader(entityId, "")
                        MediaEntityKind.RESOURCE -> Result.success(null)
                    }
                    progress.isVisible = false
                    res.onSuccess {
                        headerUrl = null
                        renderHeader()
                        onChanged()
                        Toast.makeText(activity, "بنر هدر حذف شد.", Toast.LENGTH_SHORT).show()
                    }.onFailure {
                        Toast.makeText(activity, it.message ?: "خطا در حذف بنر", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }

        // --- Gallery Section ---
        root.addView(sectionTitle(activity, "گالری تصاویر", dp))
        val btnAddGallery = MaterialButton(activity, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "+ افزودن تصویر به گالری"
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = (8 * dp).toInt(); bottomMargin = (8 * dp).toInt() }
        }
        root.addView(btnAddGallery)

        val tvEmptyGallery = TextView(activity).apply {
            text = "هنوز تصویری در گالری ثبت نشده است."
            isVisible = false
            setPadding(0, (4 * dp).toInt(), 0, (8 * dp).toInt())
        }
        root.addView(tvEmptyGallery)

        val galleryContainer = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }
        root.addView(galleryContainer)

        fun reloadGallery() {
            progress.isVisible = true
            activity.lifecycleScope.launch {
                val res = when (entityKind) {
                    MediaEntityKind.BUSINESS -> managementRepository.listBusinessGallery(entityId)
                    MediaEntityKind.BRANCH -> managementRepository.listBranchGallery(entityId)
                    MediaEntityKind.RESOURCE -> managementRepository.listResourceGallery(entityId)
                }
                progress.isVisible = false
                res.onSuccess { items ->
                    galleryContainer.removeAllViews()
                    tvEmptyGallery.isVisible = items.isEmpty()
                    items.forEach { item ->
                        galleryContainer.addView(
                            buildGalleryRow(
                                activity = activity,
                                item = item,
                                dp = dp,
                                onDelete = {
                                    activity.lifecycleScope.launch {
                                        progress.isVisible = true
                                        val delRes = when (entityKind) {
                                            MediaEntityKind.BUSINESS -> managementRepository.deleteBusinessGalleryItem(item.id)
                                            MediaEntityKind.BRANCH -> managementRepository.deleteBranchGalleryItem(item.id)
                                            MediaEntityKind.RESOURCE -> managementRepository.deleteResourceGalleryItem(item.id)
                                        }
                                        progress.isVisible = false
                                        delRes.onSuccess {
                                            reloadGallery()
                                            onChanged()
                                            Toast.makeText(activity, "تصویر حذف شد.", Toast.LENGTH_SHORT).show()
                                        }.onFailure {
                                            Toast.makeText(activity, it.message ?: "خطا در حذف تصویر", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                },
                            ),
                        )
                    }
                }.onFailure {
                    tvEmptyGallery.isVisible = true
                    tvEmptyGallery.text = it.message ?: "خطا در بارگذاری گالری"
                }
            }
        }

        btnUploadAvatar.setOnClickListener {
            onPickImage(1f) { uri ->
                activity.lifecycleScope.launch {
                    val b64 = encodeUriToBase64(activity, uri) ?: return@launch
                    progress.isVisible = true
                    val res = when (entityKind) {
                        MediaEntityKind.BUSINESS -> managementRepository.uploadBusinessAvatar(entityId, b64)
                        MediaEntityKind.BRANCH -> managementRepository.uploadBranchAvatar(entityId, b64)
                        MediaEntityKind.RESOURCE -> managementRepository.uploadResourceAvatar(entityId, b64)
                    }
                    progress.isVisible = false
                    res.onSuccess { url ->
                        avatarUrl = "${url ?: avatarUrl}?t=${System.currentTimeMillis()}"
                        renderAvatar()
                        onChanged()
                        Toast.makeText(activity, "آواتار ذخیره شد.", Toast.LENGTH_SHORT).show()
                    }.onFailure {
                        Toast.makeText(activity, it.message ?: "خطا در آپلود آواتار", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }

        btnRemoveAvatar.setOnClickListener {
            activity.lifecycleScope.launch {
                progress.isVisible = true
                val res = when (entityKind) {
                    MediaEntityKind.BUSINESS -> managementRepository.uploadBusinessAvatar(entityId, "")
                    MediaEntityKind.BRANCH -> managementRepository.uploadBranchAvatar(entityId, "")
                    MediaEntityKind.RESOURCE -> managementRepository.uploadResourceAvatar(entityId, "")
                }
                progress.isVisible = false
                res.onSuccess {
                    avatarUrl = null
                    renderAvatar()
                    onChanged()
                    Toast.makeText(activity, "آواتار حذف شد.", Toast.LENGTH_SHORT).show()
                }.onFailure {
                    Toast.makeText(activity, it.message ?: "خطا در حذف آواتار", Toast.LENGTH_SHORT).show()
                }
            }
        }

        btnAddGallery.setOnClickListener {
            onPickImage(0f) { uri ->
                val tilCaption = TextInputLayout(activity).apply { hint = "عنوان یا توضیح تصویر (اختیاری)" }
                val etCaption = TextInputEditText(activity)
                tilCaption.addView(etCaption)
                val box = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(pad, (8 * dp).toInt(), pad, 0)
                    addView(tilCaption)
                }
                MaterialAlertDialogBuilder(activity)
                    .setTitle("افزودن به گالری")
                    .setView(box)
                    .setPositiveButton("ثبت تصویر") { _, _ ->
                        val caption = etCaption.text?.toString()?.trim()?.takeIf { it.isNotBlank() }
                        activity.lifecycleScope.launch {
                            val b64 = encodeUriToBase64(activity, uri) ?: return@launch
                            progress.isVisible = true
                            val input = AddGalleryItemInput(imageBase64 = b64, contentType = "image/jpeg", caption = caption)
                            val res = when (entityKind) {
                                MediaEntityKind.BUSINESS -> managementRepository.addBusinessGalleryItem(entityId, input)
                                MediaEntityKind.BRANCH -> managementRepository.addBranchGalleryItem(entityId, input)
                                MediaEntityKind.RESOURCE -> managementRepository.addResourceGalleryItem(entityId, input)
                            }
                            progress.isVisible = false
                            res.onSuccess {
                                reloadGallery()
                                onChanged()
                                Toast.makeText(activity, "تصویر به گالری اضافه شد.", Toast.LENGTH_SHORT).show()
                            }.onFailure {
                                Toast.makeText(activity, it.message ?: "خطا در ثبت تصویر", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
            }
        }

        MaterialAlertDialogBuilder(activity)
            .setTitle("مدیریت تصاویر · $title")
            .setView(scroll)
            .setPositiveButton("بستن", null)
            .show()

        reloadGallery()
    }

    private fun sectionTitle(activity: ComponentActivity, text: String, dp: Float): TextView =
        TextView(activity).apply {
            this.text = text
            textSize = 14f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, (4 * dp).toInt(), 0, 0)
        }

    private fun buildGalleryRow(
        activity: ComponentActivity,
        item: GalleryItem,
        dp: Float,
        onDelete: () -> Unit,
    ): MaterialCardView {
        val card = MaterialCardView(activity).apply {
            radius = 12 * dp
            strokeWidth = (1 * dp).toInt()
            setStrokeColor(activity.getColor(R.color.colorOutline))
            cardElevation = 0f
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = (8 * dp).toInt() }
        }
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((8 * dp).toInt(), (8 * dp).toInt(), (8 * dp).toInt(), (8 * dp).toInt())
        }
        val iv = ImageView(activity).apply {
            layoutParams = LinearLayout.LayoutParams((56 * dp).toInt(), (56 * dp).toInt()).apply {
                marginEnd = (10 * dp).toInt()
            }
            scaleType = ImageView.ScaleType.CENTER_CROP
        }
        val resolved = BeNobatApiConfig.resolveMediaUrl(item.imageUrl)
        if (!resolved.isNullOrBlank()) {
            iv.load(resolved) { crossfade(true); error(R.drawable.ic_empty_box) }
            iv.setOnClickListener { ImageViewerActivity.open(activity, resolved, item.caption ?: "گالری") }
        } else {
            iv.setImageResource(R.drawable.ic_empty_box)
        }
        val tv = TextView(activity).apply {
            text = item.caption?.takeIf { it.isNotBlank() } ?: "بدون عنوان"
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnDel = MaterialButton(activity, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "حذف"
            setTextColor(activity.getColor(R.color.colorError))
            setOnClickListener { onDelete() }
        }
        row.addView(iv)
        row.addView(tv)
        row.addView(btnDel)
        card.addView(row)
        return card
    }

    private suspend fun encodeUriToBase64(activity: ComponentActivity, uri: Uri): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                activity.contentResolver.openInputStream(uri)?.use { stream ->
                    val bmp = BitmapFactory.decodeStream(stream) ?: return@runCatching null
                    val maxDim = 1024
                    val scaled = if (bmp.width > maxDim || bmp.height > maxDim) {
                        val ratio = bmp.width.toFloat() / bmp.height.toFloat()
                        val (w, h) = if (ratio > 1) maxDim to (maxDim / ratio).toInt() else (maxDim * ratio).toInt() to maxDim
                        Bitmap.createScaledBitmap(bmp, w, h, true)
                    } else bmp
                    val baos = ByteArrayOutputStream()
                    scaled.compress(Bitmap.CompressFormat.JPEG, 85, baos)
                    Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                }
            }.getOrNull()
        }
}
