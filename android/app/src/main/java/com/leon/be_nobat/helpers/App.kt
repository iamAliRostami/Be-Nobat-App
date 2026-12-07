package com.leon.be_nobat.helpers

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import com.leon.be_nobat.data.local.ThemeManager
import com.leon.be_nobat.di.module.localStorageModule
import com.leon.be_nobat.di.module.networkModule
import com.leon.be_nobat.di.module.repositoryModule
import com.leon.be_nobat.di.module.useCaseModule
import com.leon.be_nobat.di.module.viewModelModule
import android.app.Activity
import android.os.Bundle
import android.view.ViewTreeObserver
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.koin.android.ext.android.get
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.context.startKoin
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.SvgDecoder
import java.io.IOException
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI

const val PREFERENCES_NAME = "setting_prefs"

class App : Application(), ImageLoaderFactory {
    companion object {
        const val TAG = "BeNobat"
        const val API_TAG = "BeNobat.Api"
    }

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val startupFinished = CompletableDeferred<Unit>()
    val isStartupReady: Boolean get() = startupFinished.isCompleted

    suspend fun awaitStartup() = startupFinished.await()

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .components {
                add(SvgDecoder.Factory())
            }
            .crossfade(true)
            .build()
    }

    override fun onCreate() {
        super.onCreate()

        // Bypass any global or emulator HTTP/SOCKS proxy for local development hosts
        try {
            val systemDefault = ProxySelector.getDefault()
            ProxySelector.setDefault(object : ProxySelector() {
                override fun select(uri: URI?): List<Proxy> {
                    val host = uri?.host.orEmpty().lowercase()
                    if (host == "10.0.2.2" || host == "127.0.0.1" || host == "localhost") {
                        return listOf(Proxy.NO_PROXY)
                    }
                    return systemDefault?.select(uri) ?: listOf(Proxy.NO_PROXY)
                }

                override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: IOException?) {
                    systemDefault?.connectFailed(uri, sa, ioe)
                }
            })
        } catch (_: Exception) {}

        startKoin {
            androidLogger()
            androidContext(this@App)
            modules(
                listOf(
                    localStorageModule,
                    networkModule,
                    repositoryModule,
                    useCaseModule,
                    viewModelModule,
                )
            )
        }
        // Gate drawing for every cold-start entry point, including notifications and restored activities.
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, state: Bundle?) {
                if (isStartupReady) return
                val decor = activity.window.decorView
                decor.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
                    override fun onPreDraw(): Boolean {
                        if (!isStartupReady) return false
                        if (decor.viewTreeObserver.isAlive) decor.viewTreeObserver.removeOnPreDrawListener(this)
                        return true
                    }
                })
            }
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
        applicationScope.launch {
            try {
                val preferences: ThemeManager = get()
                val appearance = preferences.readStartupAppearance()
                AppLocaleManager.currentLanguage = appearance.language
                AppCompatDelegate.setDefaultNightMode(appearance.themeMode)
                val current = AppCompatDelegate.getApplicationLocales()
                if (current.isEmpty || current.get(0)?.language != appearance.language) {
                    AppCompatDelegate.setApplicationLocales(
                        androidx.core.os.LocaleListCompat.forLanguageTags(appearance.language)
                    )
                }
            } finally {
                startupFinished.complete(Unit)
            }
        }
        get<com.leon.be_nobat.notifications.AppointmentNotificationMonitor>().start(this)
    }
}
