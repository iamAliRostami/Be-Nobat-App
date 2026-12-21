package com.leon.be_nobat.helpers

import android.app.Activity
import android.app.DownloadManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.view.LayoutInflater
import android.view.View
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.RequiresApi
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.leon.be_nobat.BuildConfig
import com.leon.be_nobat.R
import com.leon.be_nobat.data.remote.BeNobatApiClient
import com.leon.be_nobat.domain.model.AppUpdateInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class UpdatePromptPlan(
    val channel: StoreChannel,
    val versionCode: Int,
    val versionName: String,
    val releaseNotes: String,
    val isForceUpdate: Boolean,
    val downloadUrl: String,
    val storePackageName: String,
    val storeInstalled: Boolean,
)

object AppUpdateManager {

    private var hasCheckedInThisSession = false

    fun checkForUpdate(
        activity: Activity,
        apiClient: BeNobatApiClient,
        scope: CoroutineScope,
        forceCheck: Boolean = false,
        onUpdateNotAvailable: (() -> Unit)? = null,
    ) {
        if (!forceCheck && hasCheckedInThisSession) {
            return
        }

        val currentVersionCode = BuildConfig.VERSION_CODE
        val channel = StoreChannel.from(BuildConfig.STORE_CHANNEL)

        scope.launch {
            val plan = when (channel) {
                StoreChannel.DIRECT -> {
                    val backendInfo = apiClient.checkAppUpdate(currentVersionCode, channel.id).getOrNull()
                    resolveUpdatePlan(
                        channel = channel,
                        currentVersionCode = currentVersionCode,
                        storeResult = StoreUpdateCheckResult.NotApplicable,
                        backendInfo = backendInfo,
                    )
                }

                StoreChannel.BAZAAR, StoreChannel.MYKET -> {
                    when (val storeResult = StoreUpdateChecker.checkStoreUpdate(activity, channel, currentVersionCode)) {
                        is StoreUpdateCheckResult.Available -> {
                            // در نسخه‌های استور، وجود آپدیت از خود استور استعلام می‌شود و بک‌اند فقط برای اجباری بودن بررسی می‌گردد.
                            val backendInfo = apiClient.checkAppUpdate(currentVersionCode, channel.id).getOrNull()
                            resolveUpdatePlan(
                                channel = channel,
                                currentVersionCode = currentVersionCode,
                                storeResult = storeResult,
                                backendInfo = backendInfo,
                            )
                        }

                        StoreUpdateCheckResult.StoreNotInstalled -> {
                            val backendInfo = apiClient.checkAppUpdate(currentVersionCode, channel.id).getOrNull()
                            resolveUpdatePlan(
                                channel = channel,
                                currentVersionCode = currentVersionCode,
                                storeResult = storeResult,
                                backendInfo = backendInfo,
                            )
                        }

                        StoreUpdateCheckResult.UpToDateOrUnavailable,
                        StoreUpdateCheckResult.NotApplicable -> null
                    }
                }
            }

            hasCheckedInThisSession = true
            if (plan != null) {
                showUpdateDialog(activity, plan)
            } else {
                onUpdateNotAvailable?.invoke()
            }
        }
    }

    internal fun resolveUpdatePlan(
        channel: StoreChannel,
        currentVersionCode: Int,
        storeResult: StoreUpdateCheckResult,
        backendInfo: AppUpdateInfo?,
    ): UpdatePromptPlan? {
        return when (channel) {
            StoreChannel.DIRECT -> {
                if (backendInfo == null || !backendInfo.hasUpdate || backendInfo.versionCode <= currentVersionCode) {
                    return null
                }
                UpdatePromptPlan(
                    channel = channel,
                    versionCode = backendInfo.versionCode,
                    versionName = backendInfo.versionName,
                    releaseNotes = backendInfo.releaseNotes,
                    isForceUpdate = backendInfo.isForceUpdate,
                    downloadUrl = backendInfo.downloadUrl,
                    storePackageName = "",
                    storeInstalled = false,
                )
            }

            StoreChannel.BAZAAR, StoreChannel.MYKET -> {
                when (storeResult) {
                    is StoreUpdateCheckResult.Available -> {
                        val storeVersion = storeResult.versionCode.toInt()
                        val matchingBackendVersionName = if (
                            backendInfo != null &&
                            backendInfo.versionCode == storeVersion &&
                            backendInfo.versionName.isNotBlank()
                        ) {
                            backendInfo.versionName
                        } else {
                            ""
                        }
                        val defaultStoreNotes = if (channel == StoreChannel.BAZAAR) {
                            "نسخه جدید در کافه‌بازار منتشر شده است."
                        } else {
                            "نسخه جدید در مایکت منتشر شده است."
                        }
                        val notes = storeResult.releaseNotes?.takeIf { it.isNotBlank() }
                            ?: backendInfo?.releaseNotes?.takeIf { it.isNotBlank() }
                            ?: defaultStoreNotes
                        val targetPackage = if (channel == StoreChannel.BAZAAR) {
                            backendInfo?.bazaarPackageName?.takeIf { it.isNotBlank() } ?: BuildConfig.APPLICATION_ID
                        } else {
                            backendInfo?.myketPackageName?.takeIf { it.isNotBlank() } ?: BuildConfig.APPLICATION_ID
                        }

                        UpdatePromptPlan(
                            channel = channel,
                            versionCode = storeVersion,
                            versionName = matchingBackendVersionName,
                            releaseNotes = notes,
                            isForceUpdate = backendInfo?.isForceUpdate == true,
                            downloadUrl = backendInfo?.downloadUrl.orEmpty(),
                            storePackageName = targetPackage,
                            storeInstalled = true,
                        )
                    }

                    StoreUpdateCheckResult.StoreNotInstalled -> {
                        if (backendInfo == null || !backendInfo.hasUpdate || backendInfo.versionCode <= currentVersionCode) {
                            return null
                        }
                        val targetPackage = if (channel == StoreChannel.BAZAAR) {
                            backendInfo.bazaarPackageName.takeIf { it.isNotBlank() } ?: BuildConfig.APPLICATION_ID
                        } else {
                            backendInfo.myketPackageName.takeIf { it.isNotBlank() } ?: BuildConfig.APPLICATION_ID
                        }
                        UpdatePromptPlan(
                            channel = channel,
                            versionCode = backendInfo.versionCode,
                            versionName = backendInfo.versionName,
                            releaseNotes = backendInfo.releaseNotes,
                            isForceUpdate = backendInfo.isForceUpdate,
                            downloadUrl = backendInfo.downloadUrl,
                            storePackageName = targetPackage,
                            storeInstalled = false,
                        )
                    }

                    StoreUpdateCheckResult.UpToDateOrUnavailable,
                    StoreUpdateCheckResult.NotApplicable -> null
                }
            }
        }
    }

    private fun showUpdateDialog(activity: Activity, plan: UpdatePromptPlan) {
        if (activity.isFinishing || activity.isDestroyed) return

        val view = LayoutInflater.from(activity).inflate(R.layout.dialog_app_update, null)
        val tvVersion = view.findViewById<TextView>(R.id.tvUpdateVersion)
        val tvNotes = view.findViewById<TextView>(R.id.tvReleaseNotes)
        val btnBazaar = view.findViewById<MaterialButton>(R.id.btnUpdateBazaar)
        val btnMyket = view.findViewById<MaterialButton>(R.id.btnUpdateMyket)
        val btnDirect = view.findViewById<MaterialButton>(R.id.btnUpdateDirect)
        val btnLater = view.findViewById<MaterialButton>(R.id.btnUpdateLater)
        val layoutProgress = view.findViewById<View>(R.id.layoutDownloadProgress)
        val tvDownloadStatus = view.findViewById<TextView>(R.id.tvDownloadStatus)
        val progressBar = view.findViewById<ProgressBar>(R.id.progressBarDownload)
        val layoutActions = view.findViewById<View>(R.id.layoutActionButtons)

        tvVersion.text = if (plan.versionName.isNotBlank()) {
            "نسخه ${plan.versionName} (کد ${plan.versionCode})"
        } else {
            "نسخه جدید (کد ${plan.versionCode})"
        }
        tvNotes.text = if (plan.releaseNotes.isNotBlank()) {
            plan.releaseNotes
        } else {
            "بهبود عملکرد و ارتقای پایداری سامانه"
        }

        val dialog = MaterialAlertDialogBuilder(activity)
            .setView(view)
            .setCancelable(!plan.isForceUpdate)
            .create()

        if (plan.isForceUpdate) {
            btnLater.visibility = View.GONE
            dialog.setCanceledOnTouchOutside(false)
        } else {
            btnLater.visibility = View.VISIBLE
            btnLater.setOnClickListener {
                dialog.dismiss()
            }
        }

        val startDirectDownload = {
            if (plan.downloadUrl.isBlank()) {
                Toast.makeText(activity, "لینک دانلود مستقیم در حال حاضر در دسترس نیست.", Toast.LENGTH_LONG).show()
            } else {
                layoutProgress.visibility = View.VISIBLE
                layoutActions.visibility = View.GONE
                dialog.setCancelable(false)

                downloadApk(
                    activity = activity,
                    downloadUrl = plan.downloadUrl,
                    versionName = plan.versionName.ifBlank { plan.versionCode.toString() },
                    onProgress = { percent ->
                        activity.runOnUiThread {
                            if (percent >= 0) {
                                progressBar.isIndeterminate = false
                                progressBar.progress = percent
                                tvDownloadStatus.text = "در حال دانلود فایل به‌روزرسانی ($percent%)..."
                            } else {
                                progressBar.isIndeterminate = true
                                tvDownloadStatus.text = "در حال برقراری ارتباط و دانلود..."
                            }
                        }
                    },
                    onSuccess = { savedLocation ->
                        activity.runOnUiThread {
                            if (!activity.isFinishing && !activity.isDestroyed) {
                                dialog.dismiss()
                                showDownloadCompletedDialog(
                                    activity = activity,
                                    versionName = plan.versionName.ifBlank { plan.versionCode.toString() },
                                    savedLocation = savedLocation,
                                    isForceUpdate = plan.isForceUpdate,
                                )
                            }
                        }
                    },
                    onError = { message ->
                        activity.runOnUiThread {
                            layoutProgress.visibility = View.GONE
                            layoutActions.visibility = View.VISIBLE
                            dialog.setCancelable(!plan.isForceUpdate)
                            Toast.makeText(activity, "خطا در دانلود فایل: $message", Toast.LENGTH_LONG).show()
                        }
                    }
                )
            }
        }

        when (plan.channel) {
            StoreChannel.DIRECT -> {
                btnBazaar.visibility = View.GONE
                btnMyket.visibility = View.GONE
                btnDirect.visibility = View.VISIBLE
                btnDirect.setOnClickListener { startDirectDownload() }
            }

            StoreChannel.BAZAAR -> {
                btnBazaar.visibility = View.VISIBLE
                btnMyket.visibility = View.GONE
                btnDirect.visibility = View.GONE
                btnBazaar.setOnClickListener {
                    if (plan.storeInstalled && openBazaarApp(activity, plan.storePackageName)) {
                        if (!plan.isForceUpdate) {
                            dialog.dismiss()
                        }
                    } else {
                        confirmDirectFallback(
                            activity = activity,
                            storeName = "کافه‌بازار",
                            onConfirm = startDirectDownload,
                        )
                    }
                }
            }

            StoreChannel.MYKET -> {
                btnBazaar.visibility = View.GONE
                btnMyket.visibility = View.VISIBLE
                btnDirect.visibility = View.GONE
                btnMyket.setOnClickListener {
                    if (plan.storeInstalled && openMyketApp(activity, plan.storePackageName)) {
                        if (!plan.isForceUpdate) {
                            dialog.dismiss()
                        }
                    } else {
                        confirmDirectFallback(
                            activity = activity,
                            storeName = "مایکت",
                            onConfirm = startDirectDownload,
                        )
                    }
                }
            }
        }

        dialog.show()
    }

    private fun confirmDirectFallback(
        activity: Activity,
        storeName: String,
        onConfirm: () -> Unit,
    ) {
        if (activity.isFinishing || activity.isDestroyed) return

        MaterialAlertDialogBuilder(activity)
            .setTitle("$storeName نصب نیست")
            .setMessage("برنامهٔ $storeName روی دستگاه شما نصب نیست. آیا مایل هستید نسخهٔ جدید به‌صورت مستقیم دانلود شود؟")
            .setPositiveButton("تایید و دانلود مستقیم") { _, _ ->
                onConfirm()
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun openBazaarApp(context: Context, packageName: String): Boolean {
        val targetPackage = if (packageName.isNotBlank()) packageName else context.packageName
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                data = Uri.parse("bazaar://details?id=$targetPackage")
                setPackage(StoreUpdateChecker.BAZAAR_PACKAGE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    private fun openMyketApp(context: Context, packageName: String): Boolean {
        val targetPackage = if (packageName.isNotBlank()) packageName else context.packageName
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                data = Uri.parse("myket://details?id=$targetPackage")
                setPackage(StoreUpdateChecker.MYKET_PACKAGE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    private fun openConnectionWithRedirects(
        initialUrl: String,
        maxRedirects: Int = 10,
    ): HttpURLConnection {
        var currentUrl = initialUrl.trim()
        var redirectCount = 0

        while (true) {
            val url = URL(currentUrl)
            val connection = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 30000
                instanceFollowRedirects = false
                setRequestProperty("Accept-Encoding", "identity")
            }
            connection.connect()

            val code = connection.responseCode
            val isRedirect = code == HttpURLConnection.HTTP_MOVED_PERM ||
                code == HttpURLConnection.HTTP_MOVED_TEMP ||
                code == HttpURLConnection.HTTP_SEE_OTHER ||
                code == 307 ||
                code == 308

            if (!isRedirect) {
                return connection
            }

            val location = connection.getHeaderField("Location")
            connection.disconnect()

            if (location.isNullOrBlank()) {
                throw IllegalStateException("سرور کد $code را بدون آدرس مقصد برگرداند.")
            }
            if (redirectCount >= maxRedirects) {
                throw IllegalStateException("تعداد تغییر مسیرهای سرور بیش از حد مجاز است.")
            }

            // پشتیبانی از آدرس‌های نسبی و مطلق (شامل تغییر پروتکل http به https)
            currentUrl = URL(url, location.trim()).toString()
            redirectCount++
        }
    }

    private fun downloadApk(
        activity: Activity,
        downloadUrl: String,
        versionName: String,
        onProgress: (Int) -> Unit,
        onSuccess: (String) -> Unit,
        onError: (String) -> Unit,
    ) {
        CoroutineScope(Dispatchers.IO).launch {
            var connection: HttpURLConnection? = null
            try {
                if (downloadUrl.isBlank()) {
                    withContext(Dispatchers.Main) {
                        onError("آدرس دانلود معتبر نیست.")
                    }
                    return@launch
                }

                connection = openConnectionWithRedirects(downloadUrl)

                if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                    val code = connection.responseCode
                    withContext(Dispatchers.Main) {
                        onError("سرور کد $code را برگرداند.")
                    }
                    return@launch
                }

                val fileLength = connection.contentLength
                val fileName = "BeNobat-v${versionName.trim().ifBlank { "latest" }}.apk"

                val savedLocation = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    saveToDownloadsMediaStore(activity, connection, fileName, fileLength, onProgress)
                } else {
                    saveToLegacyDownloads(activity, connection, fileName, fileLength, onProgress)
                }

                withContext(Dispatchers.Main) {
                    onSuccess(savedLocation)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    onError(e.message ?: "خطای ناشناخته")
                }
            } finally {
                connection?.disconnect()
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun saveToDownloadsMediaStore(
        context: Context,
        connection: HttpURLConnection,
        fileName: String,
        fileLength: Int,
        onProgress: (Int) -> Unit,
    ): String {
        val resolver = context.contentResolver
        val contentValues = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/vnd.android.package-archive")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }

        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, contentValues)
            ?: throw IllegalStateException("امکان ایجاد فایل در پوشه دانلودها وجود ندارد.")

        try {
            resolver.openOutputStream(uri)?.use { output ->
                copyStreamWithProgress(connection, output, fileLength, onProgress)
            } ?: throw IllegalStateException("خطا در باز کردن مسیر ذخیره‌سازی.")

            contentValues.clear()
            contentValues.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, contentValues, null, null)

            return "پوشه دانلودها (Download/$fileName)"
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }

    private fun saveToLegacyDownloads(
        context: Context,
        connection: HttpURLConnection,
        fileName: String,
        fileLength: Int,
        onProgress: (Int) -> Unit,
    ): String {
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.cacheDir
        if (!dir.exists()) dir.mkdirs()
        val apkFile = File(dir, fileName)
        if (apkFile.exists()) {
            apkFile.delete()
        }

        FileOutputStream(apkFile).use { output ->
            copyStreamWithProgress(connection, output, fileLength, onProgress)
        }

        return apkFile.absolutePath
    }

    private fun copyStreamWithProgress(
        connection: HttpURLConnection,
        output: java.io.OutputStream,
        fileLength: Int,
        onProgress: (Int) -> Unit,
    ) {
        connection.inputStream.use { input ->
            val data = ByteArray(DEFAULT_BUFFER_SIZE)
            var total = 0L
            var lastProgress = if (fileLength > 0) 0 else -1
            onProgress(lastProgress)
            var count: Int
            while (input.read(data).also { count = it } != -1) {
                output.write(data, 0, count)
                total += count
                if (fileLength > 0) {
                    val progress = (total * 100 / fileLength).coerceAtMost(100).toInt()
                    if (progress != lastProgress) {
                        onProgress(progress)
                        lastProgress = progress
                    }
                }
            }
            output.flush()
        }
    }

    private fun showDownloadCompletedDialog(
        activity: Activity,
        versionName: String,
        savedLocation: String,
        isForceUpdate: Boolean = false,
    ) {
        if (activity.isFinishing || activity.isDestroyed) return

        val builder = MaterialAlertDialogBuilder(activity)
            .setTitle("فایل به‌روزرسانی آماده نصب است")
            .setMessage(
                "توجه: فایل فقط دانلود شده و برنامه هنوز نصب نشده است!\n\n" +
                    "فایل نصبی نسخه $versionName در مسیر زیر ذخیره شد:\n" +
                    "$savedLocation\n\n" +
                    "برای تکمیل به‌روزرسانی، دکمه «باز کردن دانلودها و نصب» را بزنید، سپس در لیست دانلودها روی فایل جدید بزنید و گزینه نصب (Install) را انتخاب کنید.",
            )
            .setCancelable(!isForceUpdate)
            .setPositiveButton("باز کردن دانلودها و نصب") { _, _ ->
                try {
                    val intent = Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    activity.startActivity(intent)
                } catch (_: Exception) {
                    Toast.makeText(
                        activity,
                        "لطفاً از طریق فایل منیجر گوشی به پوشه دانلودها (Downloads) بروید و فایل APK را نصب کنید.",
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }

        if (!isForceUpdate) {
            builder.setNegativeButton("بعداً نصب می‌کنم", null)
        }

        builder.show()
    }
}
