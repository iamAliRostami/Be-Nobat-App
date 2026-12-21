package com.leon.be_nobat.ui.activities.auth

import android.content.Context
import android.content.Intent
import com.leon.be_nobat.data.local.TokenManager
import com.leon.be_nobat.data.remote.BeNobatApiClient
import com.leon.be_nobat.ui.activities.LoginActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/**
 * Shared logout helper used by both customer and admin surfaces.
 *
 * Calling [logoutAndRestart] clears the local session synchronously before
 * routing directly to [LoginActivity] (skipping the splash screen and
 * avoiding any race condition where [StartActivity] could read a stale token).
 * The server-side `/auth/logout` call is best-effort in the background.
 */
object LogoutHelper {
    fun logoutAndRestart(context: Context) {
        val koin = org.koin.core.context.GlobalContext.getOrNull()
        val apiClient = koin?.getOrNull<BeNobatApiClient>()
        val tokenManager = koin?.getOrNull<TokenManager>()

        // Capture current token and revoke server-side in background (best-effort).
        apiClient?.let { api ->
            CoroutineScope(Dispatchers.IO).launch {
                runCatching { api.logout() }
            }
        }

        // Clear local session before navigating so no stale token remains.
        tokenManager?.let { tm ->
            runBlocking(Dispatchers.IO) {
                runCatching { tm.clear() }
            }
        }

        val intent = Intent(context, LoginActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        context.startActivity(intent)
    }
}
