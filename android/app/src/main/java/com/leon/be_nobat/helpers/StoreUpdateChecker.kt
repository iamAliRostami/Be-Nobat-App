package com.leon.be_nobat.helpers

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import com.farsitel.bazaar.IUpdateCheckService
import com.myket.api.IMyketDeveloperApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

enum class StoreChannel(val id: String) {
    DIRECT("direct"),
    BAZAAR("bazaar"),
    MYKET("myket");

    companion object {
        fun from(raw: String?): StoreChannel {
            return entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: DIRECT
        }
    }
}

sealed interface StoreUpdateCheckResult {
    data object NotApplicable : StoreUpdateCheckResult
    data object StoreNotInstalled : StoreUpdateCheckResult
    data class Available(
        val versionCode: Long,
        val releaseNotes: String? = null,
    ) : StoreUpdateCheckResult
    data object UpToDateOrUnavailable : StoreUpdateCheckResult
}

/**
 * Queries Cafe Bazaar or Myket directly on-device via their AIDL update-check services
 * so store flavors only prompt when the update has actually been published on that store.
 */
object StoreUpdateChecker {

    const val BAZAAR_PACKAGE = "com.farsitel.bazaar"
    const val MYKET_PACKAGE = "ir.mservices.market"

    private const val BAZAAR_UPDATE_ACTION = "com.farsitel.bazaar.service.UpdateCheckService.BIND"
    private const val MYKET_API_ACTION = "ir.mservices.market.MyketDeveloperApiService.BIND"
    private const val MYKET_API_VERSION = 3
    private const val MYKET_RESPONSE_OK = 0
    private const val MYKET_KEY_RESPONSE_CODE = "RESPONSE_CODE"
    private const val MYKET_KEY_UPDATE_AVAILABLE = "RESPONSE_APP_UPDATE_AVAILABLE"
    private const val MYKET_KEY_UPDATE_DESCRIPTION = "RESPONSE_APP_UPDATE_DESCRIPTION"
    private const val MYKET_KEY_VERSION_CODE = "RESPONSE_APP_VERSION_CODE"

    private const val SERVICE_TIMEOUT_MS = 5_000L

    fun isPackageInstalled(context: Context, packageName: String): Boolean {
        return try {
            val pm = context.packageManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, 0)
            }
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    suspend fun checkStoreUpdate(
        context: Context,
        channel: StoreChannel,
        currentVersionCode: Int,
    ): StoreUpdateCheckResult {
        val appContext = context.applicationContext
        return when (channel) {
            StoreChannel.DIRECT -> StoreUpdateCheckResult.NotApplicable
            StoreChannel.BAZAAR -> checkBazaar(appContext, currentVersionCode)
            StoreChannel.MYKET -> checkMyket(appContext, currentVersionCode)
        }
    }

    private suspend fun checkBazaar(
        context: Context,
        currentVersionCode: Int,
    ): StoreUpdateCheckResult {
        if (!isPackageInstalled(context, BAZAAR_PACKAGE)) {
            return StoreUpdateCheckResult.StoreNotInstalled
        }

        val intent = Intent(BAZAAR_UPDATE_ACTION).apply {
            setPackage(BAZAAR_PACKAGE)
        }

        val remoteVersion = bindAndQuery(context, intent) { binder ->
            val service = IUpdateCheckService.Stub.asInterface(binder)
            service.getVersionCode(context.packageName)
        }

        return if (remoteVersion != null && remoteVersion > 0L && remoteVersion > currentVersionCode.toLong()) {
            StoreUpdateCheckResult.Available(versionCode = remoteVersion)
        } else {
            StoreUpdateCheckResult.UpToDateOrUnavailable
        }
    }

    private suspend fun checkMyket(
        context: Context,
        currentVersionCode: Int,
    ): StoreUpdateCheckResult {
        if (!isPackageInstalled(context, MYKET_PACKAGE)) {
            return StoreUpdateCheckResult.StoreNotInstalled
        }

        val intent = Intent(MYKET_API_ACTION).apply {
            setPackage(MYKET_PACKAGE)
        }

        val result = bindAndQuery(context, intent) { binder ->
            val api = IMyketDeveloperApi.Stub.asInterface(binder)
            if (api.isDeveloperApiSupported(MYKET_API_VERSION) != MYKET_RESPONSE_OK) {
                return@bindAndQuery StoreUpdateCheckResult.UpToDateOrUnavailable
            }

            val bundle = api.getAppUpdateState(MYKET_API_VERSION, context.packageName)
            val responseCode = bundle.getInt(MYKET_KEY_RESPONSE_CODE, -1)
            val isAvailable = bundle.getBoolean(MYKET_KEY_UPDATE_AVAILABLE, false)
            val storeVersionCode = bundle.getInt(MYKET_KEY_VERSION_CODE, 0)
            val description = bundle.getString(MYKET_KEY_UPDATE_DESCRIPTION)

            if (responseCode == MYKET_RESPONSE_OK &&
                isAvailable &&
                (storeVersionCode <= 0 || storeVersionCode > currentVersionCode)
            ) {
                val effectiveVersion = if (storeVersionCode > 0) {
                    storeVersionCode.toLong()
                } else {
                    currentVersionCode.toLong() + 1L
                }
                StoreUpdateCheckResult.Available(
                    versionCode = effectiveVersion,
                    releaseNotes = description,
                )
            } else {
                StoreUpdateCheckResult.UpToDateOrUnavailable
            }
        }

        return result ?: StoreUpdateCheckResult.UpToDateOrUnavailable
    }

    private suspend fun <T> bindAndQuery(
        context: Context,
        intent: Intent,
        query: (IBinder) -> T,
    ): T? {
        return withTimeoutOrNull(SERVICE_TIMEOUT_MS) {
            val binder = connectService(context, intent) ?: return@withTimeoutOrNull null
            try {
                withContext(Dispatchers.IO) {
                    runCatching { query(binder.binder) }.getOrNull()
                }
            } finally {
                runCatching { context.unbindService(binder.connection) }
            }
        }
    }

    private class BoundBinder(
        val binder: IBinder,
        val connection: ServiceConnection,
    )

    private suspend fun connectService(
        context: Context,
        intent: Intent,
    ): BoundBinder? = suspendCancellableCoroutine { cont ->
        val completed = AtomicBoolean(false)

        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, service: IBinder) {
                if (completed.compareAndSet(false, true)) {
                    cont.resume(BoundBinder(service, this))
                }
            }

            override fun onServiceDisconnected(name: ComponentName) {
                if (completed.compareAndSet(false, true)) {
                    cont.resume(null)
                }
            }
        }

        cont.invokeOnCancellation {
            runCatching { context.unbindService(connection) }
        }

        val bound = runCatching {
            context.bindService(intent, connection, Context.BIND_AUTO_CREATE)
        }.getOrDefault(false)

        if (!bound && completed.compareAndSet(false, true)) {
            runCatching { context.unbindService(connection) }
            cont.resume(null)
        }
    }
}
