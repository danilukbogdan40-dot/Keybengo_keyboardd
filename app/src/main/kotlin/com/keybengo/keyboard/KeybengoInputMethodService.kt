package com.keybengo.keyboard

import android.content.SharedPreferences
import android.inputmethodservice.InputMethodService
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Toast
import androidx.core.content.ContextCompat

/**
 * Базовий сервіс клавіатури Keybengo.
 *
 * Літери (залежно від обраної мови), цифри/символи, Shift, Backspace, Enter,
 * пробіл, перемикач мов (глобус, як у Gboard): коротке натискання перемикає
 * між увімкненими мовами, довге — відкриває системний вибір клавіатур.
 * Теми/кольори — у colors.xml, список мов і розкладки — у Languages.kt.
 */
class KeybengoInputMethodService : InputMethodService() {

    private var isShifted = false
    private var isSymbols = false
    private var currentLangCode: String = Languages.ALL.first().code

    private lateinit var keyboardContainer: LinearLayout
    private lateinit var prefs: SharedPreferences

    private val symbolRows = listOf(
        "1234567890",
        "@#\$_&-+()/",
        "*\"':;!?,."
    )

    override fun onCreate() {
        super.onCreate()
        prefs = getSharedPreferences(Prefs.NAME, MODE_PRIVATE)
        currentLangCode = loadStartupLanguage()
    }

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
        // Мову могли змінити в налаштуваннях, поки клавіатура була закрита.
        val enabled = enabledCodes()
        if (currentLangCode !in enabled) {
            currentLangCode = enabled.first()
        }
        if (::keyboardContainer.isInitialized) {
            buildKeyboard()
        }
    }

    private fun loadStartupLanguage(): String {
        val enabled = enabledCodes()
        val saved = prefs.getString(Prefs.KEY_CURRENT_LANGUAGE, null)
        return if (saved != null && saved in enabled) saved else enabled.first()
    }

    private fun enabledCodes(): List<String> =
        Languages.parseEnabledCodes(prefs.getString(Prefs.KEY_ENABLED_LANGUAGES, null))

    private fun buildKeyboard() {
        keyboardContainer.removeAllViews()
        val rows = if (isSymbols) symbolRows else Languages.byCode(currentLangCode).rows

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
        row.addView(
            makeKey("🌐", weight = 1f, special = true, onClick = { onGlobe() }, onLongClick = { onGlobeLongPress() })
        )
        row.addView(makeKey(spaceLabel(), weight = 3.6f) { onSpace() })
        row.addView(makeKey("⏎", weight = 1.4f, special = true) { onEnter() })

        return row
    }

    private fun spaceLabel(): String =
        if (enabledCodes().size > 1) Languages.byCode(currentLangCode).displayName else "Пробіл"

    private fun charLabel(ch: Char): String =
        if (!isSymbols && isShifted) ch.uppercaseChar().toString() else ch.toString()

    private fun makeKey(
        label: String,
        weight: Float = 1f,
        special: Boolean = false,
        onClick: () -> Unit,
        onLongClick: (() -> Boolean)? = null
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
            if (onLongClick != null) {
                setOnLongClickListener { onLongClick() }
            }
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

    /** Коротке натискання на 🌐: перемкнутись на наступну увімкнену мову. */
    private fun onGlobe() {
        val enabled = enabledCodes()
        if (enabled.size <= 1) {
            Toast.makeText(this, "Додай ще мови в налаштуваннях Keybengo", Toast.LENGTH_SHORT).show()
            return
        }
        val currentIndex = enabled.indexOf(currentLangCode).coerceAtLeast(0)
        currentLangCode = enabled[(currentIndex + 1) % enabled.size]
        prefs.edit().putString(Prefs.KEY_CURRENT_LANGUAGE, currentLangCode).apply()
        isShifted = false
        isSymbols = false
        buildKeyboard()
        Toast.makeText(this, Languages.byCode(currentLangCode).displayName, Toast.LENGTH_SHORT).show()
    }

    /** Довге натискання на 🌐: системний вибір клавіатури (інші застосунки-клавіатури). */
    private fun onGlobeLongPress(): Boolean {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showInputMethodPicker()
        return true
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun color(resId: Int): Int = ContextCompat.getColor(this, resId)
}
