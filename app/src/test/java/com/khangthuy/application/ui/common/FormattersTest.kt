package com.khangthuy.application.ui.common

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class FormattersTest {

    @Test
    fun formatVnd_usesCommaEvery3Digits() {
        assertEquals("0 đ", Formatters.formatVnd(0L))
        assertEquals("25,000 đ", Formatters.formatVnd(25_000L))
        assertEquals("1,500,000 đ", Formatters.formatVnd(1_500_000L))
        assertEquals("-350,000 đ", Formatters.formatVnd(-350_000L))
    }

    @Test
    fun formatSignedVnd_addsExplicitSignWithCommas() {
        assertEquals("+500,000 đ", Formatters.formatSignedVnd(500_000L))
        assertEquals("-200,000 đ", Formatters.formatSignedVnd(-200_000L))
        assertEquals("0 đ", Formatters.formatSignedVnd(0L))
    }

    @Test
    fun formatQuantity_neverDisplaysDecimals() {
        assertEquals("1", Formatters.formatQuantity(1.0))
        assertEquals("13", Formatters.formatQuantity(12.6))
        assertEquals("1,200", Formatters.formatQuantity(1200.0))
    }

    @Test
    fun parseInputs_handlesCommaSeparatorsSafely() {
        assertEquals(1_500_000L, Formatters.parseLongInput("1,500,000"))
        assertEquals(250_000L, Formatters.parseLongInput("250.000"))
        assertEquals(0L, Formatters.parseLongInput(""))
        assertEquals(45, Formatters.parseIntInput("45"))
    }

    @Test
    fun utcPickerConversion_preservesExactCalendarDayInVietnamTimezone() {
        val vnTz = TimeZone.getTimeZone("Asia/Ho_Chi_Minh")
        val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(2026, Calendar.DECEMBER, 26, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val localStart = Formatters.utcPickerMillisToLocalDayStart(utcCal.timeInMillis, vnTz)
        val localCal = Calendar.getInstance(vnTz).apply { timeInMillis = localStart }
        assertEquals(2026, localCal.get(Calendar.YEAR))
        assertEquals(Calendar.DECEMBER, localCal.get(Calendar.MONTH))
        assertEquals(26, localCal.get(Calendar.DAY_OF_MONTH))
        assertEquals(0, localCal.get(Calendar.HOUR_OF_DAY))
    }
}
