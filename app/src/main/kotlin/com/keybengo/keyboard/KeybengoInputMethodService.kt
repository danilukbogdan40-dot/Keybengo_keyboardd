package com.keybengo.keyboard

import android.content.ClipboardManager
import android.content.Intent
import android.content.SharedPreferences
import android.inputmethodservice.InputMethodService
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.FrameLayout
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
    private var isEmojiPanel = false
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
        val handle = View(this).apply {
            layoutParams = FrameLayout.LayoutParams(dp(32), dp(4)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            }
            setBackgroundResource(R.drawable.top_handle)
        }
        val handleRow = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(16)
            )
            addView(handle)
        }

        val keys = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        keyboardContainer = keys

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setBackgroundColor(color(R.color.keyboard_background))
            setPadding(dp(6), dp(0), dp(6), dp(8))
            addView(handleRow)
            addView(keys)
        }

        buildKeyboard()
        return root
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        isShifted = false
        isSymbols = false
        isEmojiPanel = false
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
        keyboardContainer.addView(buildToolbarRow())
        keyboardContainer.addView(buildDivider())

        if (isEmojiPanel) {
            Emojis.ROWS.forEach { row -> keyboardContainer.addView(buildEmojiRow(row)) }
            keyboardContainer.addView(buildEmojiBottomRow())
            return
        }

        val rows = if (isSymbols) symbolRows else Languages.byCode(currentLangCode).rows
        rows.forEachIndexed { index, rowChars ->
            keyboardContainer.addView(buildLetterRow(rowChars, isLastRow = index == rows.lastIndex))
        }
        keyboardContainer.addView(buildBottomRow())
    }

    /** Допоміжна панель зверху: емодзі, вставка з буфера обміну, налаштування. */
    private fun buildToolbarRow(): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(48)
            )
        }

        row.addView(makeToolbarButton("😊") {
            isEmojiPanel = true
            buildKeyboard()
        })
        row.addView(makeToolbarButton("📋") { onClipboardPaste() })

        row.addView(
            View(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, 0, 1f)
            }
        )

        row.addView(makeToolbarButton("⚙") { onOpenSettings() })

        return row
    }

    private fun buildDivider(): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(1)
        ).apply { bottomMargin = dp(4) }
        setBackgroundColor(color(R.color.toolbar_divider))
    }

    private fun buildEmojiRow(emojis: List<String>): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        }
        for (emoji in emojis) {
            row.addView(
                makeKey(emoji, weight = 1f) {
                    currentInputConnection?.commitText(emoji, 1)
                }.apply { textSize = 20f }
            )
        }
        return row
    }

    private fun buildEmojiBottomRow(): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        }
        row.addView(makeKey("ABC", weight = 1.6f, special = true) {
            isEmojiPanel = false
            buildKeyboard()
        })
        row.addView(makeKey("Пробіл", weight = 3.4f) { onSpace() })
        row.addView(makeKey("⌫", weight = 1.2f, special = true) { onBackspace() })
        row.addView(makeKey("⏎", weight = 1.2f, special = true) { onEnter() })
        return row
    }

    private fun makeToolbarButton(label: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 17f
            minWidth = 0
            minimumWidth = 0
            minHeight = 0
            minimumHeight = 0
            setPadding(0, 0, 0, 0)
            stateListAnimator = null
            elevation = 0f
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40)).apply {
                marginStart = dp(4)
                marginEnd = dp(4)
            }
            setBackgroundResource(R.drawable.key_bg_toolbar)
            setTextColor(color(R.color.key_text_special))
            setOnClickListener {
                tapFeedback(this)
                onClick()
            }
        }
    }

    private fun onClipboardPaste() {
        val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        val clip = clipboard.primaryClip
        val text = if (clip != null && clip.itemCount > 0) clip.getItemAt(0).coerceToText(this) else null
        if (text.isNullOrEmpty()) {
            Toast.makeText(this, "Буфер обміну порожній", Toast.LENGTH_SHORT).show()
        } else {
            currentInputConnection?.commitText(text, 1)
        }
    }

    private fun onOpenSettings() {
        val intent = Intent(this, SettingsActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        startActivity(intent)
    }

    private fun buildLetterRow(chars: String, isLastRow: Boolean): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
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
            ).apply { topMargin = dp(6) }
        }

        row.addView(
            makeKey(if (isSymbols) "ABC" else "?123", weight = 1.4f, special = true) { onSymbolsToggle() }
        )
        row.addView(
            makeKey("🌐", weight = 1f, special = true, onLongClick = { onGlobeLongPress() }) { onGlobe() }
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
        onLongClick: (() -> Boolean)? = null,
        onClick: () -> Unit
    ): Button {
        return Button(this).apply {
            text = label
            isAllCaps = false
            textSize = if (special) 15f else 17f
            letterSpacing = 0f
            typeface = if (special) android.graphics.Typeface.DEFAULT_BOLD else android.graphics.Typeface.DEFAULT
            minWidth = 0
            minimumWidth = 0
            minHeight = 0
            minimumHeight = 0
            setPadding(0, 0, 0, 0)
            stateListAnimator = null
            elevation = 0f
            layoutParams = LinearLayout.LayoutParams(0, dp(52), weight).apply {
                setMargins(dp(3), dp(3), dp(3), dp(3))
            }
            setBackgroundResource(if (special) R.drawable.key_bg_special else R.drawable.key_bg)
            setTextColor(color(if (special) R.color.key_text_special else R.color.key_text))
            setOnClickListener {
                tapFeedback(this)
                onClick()
            }
            if (onLongClick != null) {
                setOnLongClickListener {
                    tapFeedback(this)
                    onLongClick()
                }
            }
        }
    }

    /** Коротка тактильна віддача при натисканні клавіші — для приємнішого друку. */
    private fun tapFeedback(view: View) {
        view.isHapticFeedbackEnabled = true
        view.performHapticFeedback(
            HapticFeedbackConstants.KEYBOARD_TAP,
            HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
        )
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
