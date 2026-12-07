package com.leon.be_nobat.notifications

import com.leon.be_nobat.helpers.PersianUtils

object PlanExpiryNoticeHelper {
    const val WARNING_DAYS_THRESHOLD = 7

    fun shouldNotifyToday(
        lastNotifiedIsoDate: String?,
        todayIsoDate: String,
        isPlanExpired: Boolean,
        daysUntilExpiration: Int?,
    ): Boolean {
        if (isPlanExpired || daysUntilExpiration == null) return false
        if (daysUntilExpiration !in 0..WARNING_DAYS_THRESHOLD) return false
        return lastNotifiedIsoDate != todayIsoDate
    }

    fun buildNotificationText(businessName: String, daysLeft: Int): Pair<String, String> {
        val title = "هشدار پایان اشتراک کسب‌وکار"
        val body = if (daysLeft <= 0) {
            "اشتراک کسب‌وکار «$businessName» امروز به پایان می‌رسد. لطفاً نسبت به تمدید آن اقدام کنید."
        } else {
            "تنها ${PersianUtils.toPersianDigits(daysLeft)} روز تا پایان اشتراک کسب‌وکار «$businessName» باقی مانده است. لطفاً نسبت به تمدید آن اقدام کنید."
        }
        return title to body
    }
}
