package com.leon.be_nobat.notifications

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.leon.be_nobat.BuildConfig
import com.leon.be_nobat.domain.model.ManagementAppointment

object AppointmentSms {
    fun send(context: Context, appointment: ManagementAppointment): String = DeviceSms.send(
        context, appointment.customerPhoneNumber, AppointmentMessages.body(appointment), "وضعیت ذخیره شد")

    fun sendRescheduled(context: Context, appointment: ManagementAppointment): String = DeviceSms.send(
        context, appointment.customerPhoneNumber, AppointmentMessages.rescheduledBody(appointment), "نوبت جابجا شد")
}

/** Reusable SMS app handoff. Sensitive message bodies are never logged or persisted here. */
object DeviceSms {
    fun send(context: Context, phoneNumber: String?, body: String, successPrefix: String): String {
        if (BuildConfig.DEMO_MODE) return "$successPrefix؛ در نسخهٔ دمو پیامک واقعی ارسال نمی‌شود."
        val phone = AppointmentMessages.phone(phoneNumber)
            ?: return "$successPrefix؛ شمارهٔ کاربر برای ارسال پیامک معتبر نیست."
        val intent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.fromParts("smsto", phone, null)
            putExtra("sms_body", body)
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            "$successPrefix؛ برنامهٔ پیامک برای ارسال باز شد."
        } catch (_: ActivityNotFoundException) {
            "$successPrefix؛ برنامهٔ پیامک روی این دستگاه پیدا نشد."
        } catch (_: Exception) {
            "$successPrefix؛ باز کردن برنامهٔ پیامک انجام نشد."
        }
    }
}
