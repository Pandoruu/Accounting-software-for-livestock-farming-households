package com.khangthuy.application.ui.common

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToLong

object Formatters {

    private val viLocale = Locale.forLanguageTag("vi-VN")
    private val commaSymbols = DecimalFormatSymbols(Locale.US).apply {
        groupingSeparator = ','
        decimalSeparator = '.'
    }
    private val integerFormatter = DecimalFormat("#,###", commaSymbols)
    private val compactDecimalFormatter = DecimalFormat("#,##0.#", commaSymbols)

    fun formatNumber(value: Long): String {
        val sign = if (value < 0) "-" else ""
        return "$sign${integerFormatter.format(abs(value))}"
    }

    fun formatInt(value: Int): String = formatNumber(value.toLong())

    fun formatVnd(amount: Long): String {
        val sign = if (amount < 0) "-" else ""
        return "$sign${integerFormatter.format(abs(amount))} đ"
    }

    fun formatSignedVnd(amount: Long): String {
        val sign = when {
            amount > 0 -> "+"
            amount < 0 -> "-"
            else -> ""
        }
        return "$sign${integerFormatter.format(abs(amount))} đ"
    }

    fun formatCompactVnd(amount: Long): String {
        val sign = if (amount < 0) "-" else ""
        val absVal = abs(amount).toDouble()
        return when {
            absVal >= 1_000_000_000.0 -> "${sign}${compactDecimalFormatter.format(absVal / 1_000_000_000.0)} tỷ"
            absVal >= 1_000_000.0 -> "${sign}${compactDecimalFormatter.format(absVal / 1_000_000.0)} tr"
            absVal >= 1_000.0 -> "${sign}${compactDecimalFormatter.format(absVal / 1_000.0)}k"
            else -> "${sign}${integerFormatter.format(abs(amount))}"
        }
    }

    /**
     * Quantities are always displayed as whole integers (never decimals) with comma grouping.
     */
    fun formatQuantity(quantity: Double): String = formatNumber(quantity.roundToLong())

    fun formatDate(epochMillis: Long): String =
        SimpleDateFormat("dd/MM/yyyy", viLocale).format(Date(epochMillis))

    fun formatShortDate(epochMillis: Long): String =
        SimpleDateFormat("dd/MM", viLocale).format(Date(epochMillis))

    fun formatDateTime(epochMillis: Long): String =
        SimpleDateFormat("HH:mm dd/MM/yyyy", viLocale).format(Date(epochMillis))

    /**
     * MaterialDatePicker returns UTC midnight epoch millis.
     * Convert that calendar date cleanly to local timezone start-of-day (00:00:00.000).
     */
    fun utcPickerMillisToLocalDayStart(
        utcMillis: Long,
        localTimeZone: TimeZone = TimeZone.getDefault()
    ): Long {
        val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = utcMillis
        }
        return Calendar.getInstance(localTimeZone).apply {
            set(Calendar.YEAR, utcCal.get(Calendar.YEAR))
            set(Calendar.MONTH, utcCal.get(Calendar.MONTH))
            set(Calendar.DAY_OF_MONTH, utcCal.get(Calendar.DAY_OF_MONTH))
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    /**
     * Converts a local timestamp to UTC midnight millis for initializing MaterialDatePicker.
     */
    fun localMillisToUtcPickerMillis(
        localMillis: Long,
        localTimeZone: TimeZone = TimeZone.getDefault()
    ): Long {
        val localCal = Calendar.getInstance(localTimeZone).apply {
            timeInMillis = localMillis
        }
        return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(Calendar.YEAR, localCal.get(Calendar.YEAR))
            set(Calendar.MONTH, localCal.get(Calendar.MONTH))
            set(Calendar.DAY_OF_MONTH, localCal.get(Calendar.DAY_OF_MONTH))
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    fun parseLongInput(raw: String?): Long {
        if (raw.isNullOrBlank()) return 0L
        val digitsOnly = raw.filter { it.isDigit() }
        return digitsOnly.toLongOrNull() ?: 0L
    }

    fun parseIntInput(raw: String?): Int = parseLongInput(raw).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
}
