package com.leon.be_nobat.notifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanExpiryNoticeHelperTest {
    @Test
    fun notifies_once_per_day_when_within_warning_window() {
        assertTrue(PlanExpiryNoticeHelper.shouldNotifyToday(null, "2026-12-06", isPlanExpired = false, daysUntilExpiration = 5))
        assertTrue(PlanExpiryNoticeHelper.shouldNotifyToday("2026-12-05", "2026-12-06", isPlanExpired = false, daysUntilExpiration = 0))
        assertFalse(PlanExpiryNoticeHelper.shouldNotifyToday("2026-12-06", "2026-12-06", isPlanExpired = false, daysUntilExpiration = 5))
        assertFalse(PlanExpiryNoticeHelper.shouldNotifyToday(null, "2026-12-06", isPlanExpired = false, daysUntilExpiration = 10))
        assertFalse(PlanExpiryNoticeHelper.shouldNotifyToday(null, "2026-12-06", isPlanExpired = true, daysUntilExpiration = 0))
    }

    @Test
    fun builds_persian_notification_text_for_last_day_and_remaining_days() {
        val (title0, body0) = PlanExpiryNoticeHelper.buildNotificationText("پرستیژ", 0)
        assertTrue(title0.contains("اشتراک"))
        assertTrue(body0.contains("امروز"))
        assertTrue(body0.contains("پرستیژ"))

        val (_, body3) = PlanExpiryNoticeHelper.buildNotificationText("پرستیژ", 3)
        assertTrue(body3.contains("۳ روز") || body3.contains("3 روز"))
        assertTrue(body3.contains("پرستیژ"))
    }
}
