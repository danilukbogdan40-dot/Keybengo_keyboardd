package com.keybengo.keyboard

import android.inputmethodservice.InputMethodService
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.LinearLayout
import androidx.core.content.ContextCompat

/**
 * Базовий сервіс клавіатури Keybengo.
 *
 * Поки що: літери (англ.), цифри/символи, Shift, Backspace, Enter, пробіл,
 * перемикач клавіатур (глобус). Тему/кольори легко міняти через colors.xml,
 * розкладки — через letterRows/symbolRows нижче.
 */
class KeybengoInputMethodService : InputMethodService() {

    private var isShifted = false
    private var isSymbols = false

    private lateinit var keyboardContainer: LinearLayout

    private val letterRows = listOf(
        "qwertyuiop",
        "asdfghjkl",
        "zxcvbnm"
    )

    private val symbolRows = listOf(
        "1234567890",
        "@#\$_&-+()/",
        "*\"':;!?,."
    )

    override fun onCreateInputView(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setBackgroundColor(color(R.color.keyboard_background))
            setPadding(dp(4), dp(6), dp(4), dp(6))
        }
        keyboardContainer = root
        buildKeyboard()
        return root
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        isShifted = false
        isSymbols = false
        if (::keyboardContainer.isInitialized) {
            buildKeyboard()
        }
    }

    private fun buildKeyboard() {
        keyboardContainer.removeAllViews()
        val rows = if (isSymbols) symbolRows else letterRows

        rows.forEachIndexed { index, rowChars ->
            keyboardContainer.addView(buildLetterRow(rowChars, isLastRow = index == rows.lastIndex))
        }
        keyboardContainer.addView(buildBottomRow())
    }

    private fun buildLetterRow(chars: String, isLastRow: Boolean): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        if (isLastRow && !isSymbols) {
            row.addView(
                makeKey(if (isShifted) "⬆" else "⇧", weight = 1.5f, special = true) { onShift() }
            )
        }

        for (ch in chars) {
            val label = charLabel(ch)
            row.addView(makeKey(label, weight = 1f) { onCharKey(label) })
        }

        if (isLastRow) {
            row.addView(makeKey("⌫", weight = 1.5f, special = true) { onBackspace() })
        }

        return row
    }

    private fun buildBottomRow(): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        row.addView(
            makeKey(if (isSymbols) "ABC" else "?123", weight = 1.4f, special = true) { onSymbolsToggle() }
        )
        row.addView(makeKey("🌐", weight = 1f, special = true) { onGlobe() })
        row.addView(makeKey("Пробіл", weight = 3.6f) { onSpace() })
        row.addView(makeKey("⏎", weight = 1.4f, special = true) { onEnter() })

        return row
    }

    private fun charLabel(ch: Char): String =
        if (!isSymbols && isShifted) ch.uppercaseChar().toString() else ch.toString()

    private fun makeKey(
        label: String,
        weight: Float = 1f,
        special: Boolean = false,
        onClick: () -> Unit
    ): Button {
        return Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 16f
            setPadding(0, 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, dp(46), weight).apply {
                setMargins(dp(2), dp(2), dp(2), dp(2))
            }
            val bg = if (special) R.color.key_background_special else R.color.key_background
            setBackgroundColor(color(bg))
            setTextColor(color(R.color.key_text))
            setOnClickListener { onClick() }
        }
    }

    private fun onCharKey(label: String) {
        currentInputConnection?.commitText(label, 1)
        if (isShifted) {
            isShifted = false
            buildKeyboard()
        }
    }

    private fun onBackspace() {
        currentInputConnection?.deleteSurroundingText(1, 0)
    }

    private fun onShift() {
        isShifted = !isShifted
        buildKeyboard()
    }

    private fun onSpace() {
        currentInputConnection?.commitText(" ", 1)
    }

    private fun onEnter() {
        currentInputConnection?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
        currentInputConnection?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
    }

    private fun onSymbolsToggle() {
        isSymbols = !isSymbols
        buildKeyboard()
    }

    private fun onGlobe() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showInputMethodPicker()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun color(resId: Int): Int = ContextCompat.getColor(this, resId)
}
