package com.leon.be_nobat.helpers

import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JalaliDateHelperTest {
    @Test
    fun `offset minutes and fractional seconds preserve the instant`() {
        val utc = JalaliDateHelper.parseIsoToCalendar("2026-12-19T21:00:00.1234567Z")!!
        val local = JalaliDateHelper.parseIsoToCalendar("2026-12-20T00:30:00.123+03:30")!!

        assertEquals(utc.timeInMillis, local.timeInMillis)
        assertEquals(20, local.get(Calendar.DAY_OF_MONTH))
        assertEquals(0, local.get(Calendar.HOUR_OF_DAY))
        assertEquals(30, local.get(Calendar.MINUTE))
        assertEquals(123, local.get(Calendar.MILLISECOND))
    }

    @Test
    fun `local dates use Tehran and malformed values are rejected`() {
        val midnight = JalaliDateHelper.parseIsoToCalendar("2026-12-20")!!
        val utc = JalaliDateHelper.parseIsoToCalendar("2026-12-19T20:30:00Z")!!
        assertEquals(utc.timeInMillis, midnight.timeInMillis)
        assertNull(JalaliDateHelper.parseIsoToCalendar("2026-02-31"))
        assertNull(JalaliDateHelper.parseIsoToCalendar("2026-12-20T14:00:00+03:30 extra"))
    }
}
