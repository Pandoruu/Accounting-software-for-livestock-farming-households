package com.khangthuy.application.ui.common

import android.text.Editable
import android.text.TextWatcher
import android.widget.EditText

/**
 * Formats integer numeric input live with commas every 3 digits (e.g. 1500000 -> 1,500,000)
 * while maintaining natural cursor placement and disallowing fractional decimals.
 */
class ThousandsSeparatorTextWatcher(
    private val editText: EditText,
    private val onValueChanged: ((Long) -> Unit)? = null
) : TextWatcher {

    private var isFormatting = false

    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit

    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit

    override fun afterTextChanged(s: Editable?) {
        if (isFormatting || s == null) return
        val raw = s.toString()
        val digits = raw.filter { it.isDigit() }

        val formatted = if (digits.isEmpty()) {
            ""
        } else {
            val parsed = digits.toLongOrNull() ?: 0L
            Formatters.formatNumber(parsed)
        }

        if (formatted != raw) {
            isFormatting = true
            val cursorFromEnd = raw.length - editText.selectionEnd.coerceIn(0, raw.length)
            editText.setText(formatted)
            val newCursor = (formatted.length - cursorFromEnd).coerceIn(0, formatted.length)
            editText.setSelection(newCursor)
            isFormatting = false
        }

        onValueChanged?.invoke(digits.toLongOrNull() ?: 0L)
    }
}

fun EditText.attachCommaNumberFormatter(onValueChanged: ((Long) -> Unit)? = null): ThousandsSeparatorTextWatcher {
    val watcher = ThousandsSeparatorTextWatcher(this, onValueChanged)
    addTextChangedListener(watcher)
    return watcher
}
