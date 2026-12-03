package com.leon.be_nobat.helpers

import com.leon.be_nobat.domain.model.AppUpdateInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateManagerTest {

    @Test
    fun storeChannel_from_parsesAllChannelsAndDefaultsToDirect() {
        assertEquals(StoreChannel.DIRECT, StoreChannel.from("direct"))
        assertEquals(StoreChannel.BAZAAR, StoreChannel.from("BAZAAR"))
        assertEquals(StoreChannel.MYKET, StoreChannel.from("Myket"))
        assertEquals(StoreChannel.DIRECT, StoreChannel.from("unknown"))
        assertEquals(StoreChannel.DIRECT, StoreChannel.from(null))
    }

    @Test
    fun directChannel_requiresBackendUpdateAndPreservesForceFlag() {
        val updateInfo = AppUpdateInfo(
            hasUpdate = true,
            isForceUpdate = true,
            versionCode = 8,
            versionName = "1.0.8",
            releaseNotes = "تغییرات جدید",
            downloadUrl = "https://benobat.chbkn.dev/app.apk",
        )

        val plan = AppUpdateManager.resolveUpdatePlan(
            channel = StoreChannel.DIRECT,
            currentVersionCode = 6,
            storeResult = StoreUpdateCheckResult.NotApplicable,
            backendInfo = updateInfo,
        )

        assertNotNull(plan)
        assertEquals(StoreChannel.DIRECT, plan?.channel)
        assertTrue(plan!!.isForceUpdate)
        assertEquals(8, plan.versionCode)
        assertEquals("https://benobat.chbkn.dev/app.apk", plan.downloadUrl)
    }

    @Test
    fun directChannel_returnsNullWhenBackendHasNoNewerVersion() {
        val noUpdate = AppUpdateInfo(hasUpdate = false, versionCode = 8)
        val sameVersion = AppUpdateInfo(hasUpdate = true, versionCode = 6)

        assertNull(
            AppUpdateManager.resolveUpdatePlan(
                channel = StoreChannel.DIRECT,
                currentVersionCode = 6,
                storeResult = StoreUpdateCheckResult.NotApplicable,
                backendInfo = noUpdate,
            )
        )
        assertNull(
            AppUpdateManager.resolveUpdatePlan(
                channel = StoreChannel.DIRECT,
                currentVersionCode = 6,
                storeResult = StoreUpdateCheckResult.NotApplicable,
                backendInfo = sameVersion,
            )
        )
    }

    @Test
    fun storeChannel_doesNotPromptWhenStoreHasNoUpdateEvenIfBackendSaysForceUpdate() {
        val backendForce = AppUpdateInfo(
            hasUpdate = true,
            isForceUpdate = true,
            versionCode = 8,
            versionName = "1.0.8",
        )

        assertNull(
            AppUpdateManager.resolveUpdatePlan(
                channel = StoreChannel.BAZAAR,
                currentVersionCode = 6,
                storeResult = StoreUpdateCheckResult.UpToDateOrUnavailable,
                backendInfo = backendForce,
            )
        )
        assertNull(
            AppUpdateManager.resolveUpdatePlan(
                channel = StoreChannel.MYKET,
                currentVersionCode = 6,
                storeResult = StoreUpdateCheckResult.UpToDateOrUnavailable,
                backendInfo = backendForce,
            )
        )
    }

    @Test
    fun storeChannel_usesStoreAvailabilityAndReadsOnlyForceFlagFromBackend() {
        val backendForceOnly = AppUpdateInfo(
            hasUpdate = false,
            isForceUpdate = true,
            versionCode = 6,
            releaseNotes = "به‌روزرسانی مهم امنیتی",
        )

        val bazaarPlan = AppUpdateManager.resolveUpdatePlan(
            channel = StoreChannel.BAZAAR,
            currentVersionCode = 6,
            storeResult = StoreUpdateCheckResult.Available(versionCode = 7L),
            backendInfo = backendForceOnly,
        )

        assertNotNull(bazaarPlan)
        assertEquals(StoreChannel.BAZAAR, bazaarPlan?.channel)
        assertTrue(bazaarPlan!!.storeInstalled)
        assertTrue(bazaarPlan.isForceUpdate)
        assertEquals(7, bazaarPlan.versionCode)

        val myketPlan = AppUpdateManager.resolveUpdatePlan(
            channel = StoreChannel.MYKET,
            currentVersionCode = 6,
            storeResult = StoreUpdateCheckResult.Available(versionCode = 7L, releaseNotes = "رفع باگ"),
            backendInfo = null,
        )

        assertNotNull(myketPlan)
        assertEquals(StoreChannel.MYKET, myketPlan?.channel)
        assertTrue(myketPlan!!.storeInstalled)
        assertFalse(myketPlan.isForceUpdate)
        assertEquals("رفع باگ", myketPlan.releaseNotes)
    }

    @Test
    fun storeChannel_fallsBackToDirectDownloadPlanWhenStoreNotInstalled() {
        val backendUpdate = AppUpdateInfo(
            hasUpdate = true,
            isForceUpdate = true,
            versionCode = 8,
            versionName = "1.0.8",
            downloadUrl = "https://benobat.chbkn.dev/app.apk",
        )

        val plan = AppUpdateManager.resolveUpdatePlan(
            channel = StoreChannel.MYKET,
            currentVersionCode = 6,
            storeResult = StoreUpdateCheckResult.StoreNotInstalled,
            backendInfo = backendUpdate,
        )

        assertNotNull(plan)
        assertFalse(plan!!.storeInstalled)
        assertTrue(plan.isForceUpdate)
        assertEquals("https://benobat.chbkn.dev/app.apk", plan.downloadUrl)
    }
}
