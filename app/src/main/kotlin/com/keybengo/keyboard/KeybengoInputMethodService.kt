package com.keybengo.keyboard

import android.content.ClipboardManager
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.inputmethodservice.InputMethodService
import android.media.AudioAttributes
import android.media.SoundPool
import android.net.Uri
import android.text.TextUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.graphics.ColorUtils

/**
 * Сервіс клавіатури Keybengo.
 *
 * Усе — букви (за обраною мовою), цифри/символи, емодзі, історія буфера
 * обміну та всі налаштування — живе прямо в клавіатурі, без переходів у
 * інші вікна (виняток — системний вибір mp3-файлу для звуку клавіш, це
 * обмеження самого Android). Кольори/тема — Theme.kt, мови — Languages.kt.
 */
class KeybengoInputMethodService : InputMethodService() {

    companion object {
        private const val PRESET_PREFIX = "preset:"
    }

    private enum class Mode { LETTERS, SYMBOLS, EMOJI, CLIPBOARD, SETTINGS, SELECTION }

    private var mode: Mode = Mode.LETTERS
    private var isShifted = false
    private var currentLangCode: String = Languages.ALL.first().code

    private lateinit var keyboardContainer: LinearLayout
    private lateinit var rootView: LinearLayout
    private lateinit var handleView: View
    private lateinit var prefs: SharedPreferences

    private var clipboardManager: ClipboardManager? = null
    private var soundPool: SoundPool? = null
    private var soundId: Int = -1
    private var soundLoaded = false
    private var loadedSoundUri: String? = null

    private var shiftButtonRef: Button? = null
    private val letterKeyRefs = mutableListOf<Pair<Button, Char>>()
    private var partyColorCounter = 0
    private var lastSpaceAt = 0L

    private val symbolRows = listOf(
        "1234567890",
        "@#\$_&-+()/",
        "*\"':;!?,."
    )

    private val clipboardListener = ClipboardManager.OnPrimaryClipChangedListener {
        val clip = clipboardManager?.primaryClip
        if (clip != null && clip.itemCount > 0) {
            val text = clip.getItemAt(0).coerceToText(this@KeybengoInputMethodService)?.toString()
            if (!text.isNullOrBlank()) {
                ClipboardHistory.add(prefs, text)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        prefs = getSharedPreferences(Prefs.NAME, MODE_PRIVATE)
        currentLangCode = loadStartupLanguage()

        clipboardManager = (getSystemService(CLIPBOARD_SERVICE) as? ClipboardManager)?.also {
            it.addPrimaryClipChangedListener(clipboardListener)
        }

        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        soundPool = SoundPool.Builder().setMaxStreams(4).setAudioAttributes(attrs).build()
        refreshCustomSoundIfNeeded()
    }

    override fun onDestroy() {
        super.onDestroy()
        clipboardManager?.removePrimaryClipChangedListener(clipboardListener)
        soundPool?.release()
        soundPool = null
    }

    override fun onCreateInputView(): View {
        val handle = View(this).apply {
            layoutParams = FrameLayout.LayoutParams(dp(32), dp(4)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            }
        }
        handleView = handle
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
            setPadding(dp(6), 0, dp(6), dp(8))
            addView(handleRow)
            addView(keys)
        }
        rootView = root

        buildKeyboard()
        return root
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        isShifted = false
        mode = Mode.LETTERS
        refreshCustomSoundIfNeeded()
        val enabled = enabledCodes()
        if (currentLangCode !in enabled) {
            currentLangCode = enabled.first()
        }
        if (::keyboardContainer.isInitialized) {
            buildKeyboard()
        }
        maybeAutoCapitalize()
    }

    // ---------------------------------------------------------------- Мови

    private fun loadStartupLanguage(): String {
        val enabled = enabledCodes()
        val saved = prefs.getString(Prefs.KEY_CURRENT_LANGUAGE, null)
        return if (saved != null && saved in enabled) saved else enabled.first()
    }

    private fun enabledCodes(): List<String> =
        Languages.parseEnabledCodes(prefs.getString(Prefs.KEY_ENABLED_LANGUAGES, null))

    // ------------------------------------------------------------- Палітра

    private fun palette(): KeyboardPalette =
        if (prefs.getBoolean(Prefs.KEY_THEME_LIGHT, false)) Theme.LIGHT else Theme.DARK

    private fun keyHeightDp(): Int = if (prefs.getBoolean(Prefs.KEY_XL_KEYS, false)) 60 else 52

    private fun keyRadiusDp(): Float = prefs.getFloat(Prefs.KEY_KEY_RADIUS, 14f)

    private fun isGlassEffect(): Boolean = prefs.getBoolean(Prefs.KEY_GLASS_EFFECT, false)

    /** Напівпрозорий градієнт-відблиск зверху — для ефекту "рідкого скла". */
    private fun glassSheen(radiusDp: Float): GradientDrawable = GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM,
        intArrayOf(ColorUtils.setAlphaComponent(Color.WHITE, 80), Color.TRANSPARENT)
    ).apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dpF(radiusDp)
    }

    private fun pillDrawable(bg: Int, pressed: Int, radiusDp: Float = 14f): Drawable {
        val glass = isGlassEffect()
        val effectiveBg = if (glass) ColorUtils.setAlphaComponent(bg, 170) else bg
        val content = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dpF(radiusDp)
            setColor(effectiveBg)
            if (glass) setStroke(dp(1), ColorUtils.setAlphaComponent(Color.WHITE, 60))
        }
        val mask = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dpF(radiusDp)
            setColor(Color.WHITE)
        }
        val ripple = RippleDrawable(ColorStateList.valueOf(pressed), content, mask)
        if (!glass) return ripple
        return LayerDrawable(arrayOf(ripple, glassSheen(radiusDp)))
    }

    private fun ovalDrawable(bg: Int, pressed: Int): Drawable {
        val glass = isGlassEffect()
        val effectiveBg = if (glass) ColorUtils.setAlphaComponent(bg, 170) else bg
        val content = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(effectiveBg)
            if (glass) setStroke(dp(1), ColorUtils.setAlphaComponent(Color.WHITE, 60))
        }
        val mask = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.WHITE) }
        val ripple = RippleDrawable(ColorStateList.valueOf(pressed), content, mask)
        if (!glass) return ripple
        val sheen = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(ColorUtils.setAlphaComponent(Color.WHITE, 80), Color.TRANSPARENT)
        ).apply { shape = GradientDrawable.OVAL }
        return LayerDrawable(arrayOf(ripple, sheen))
    }

    // --------------------------------------------------------- Побудова UI

    private fun buildKeyboard() {
        keyboardContainer.removeAllViews()
        partyColorCounter = 0
        letterKeyRefs.clear()
        shiftButtonRef = null

        keyboardContainer.addView(buildToolbarRow())
        keyboardContainer.addView(buildDivider())

        when (mode) {
            Mode.EMOJI -> {
                Emojis.ROWS.forEach { keyboardContainer.addView(buildEmojiRow(it)) }
                keyboardContainer.addView(buildEmojiBottomRow())
            }
            Mode.CLIPBOARD -> keyboardContainer.addView(buildClipboardPanel())
            Mode.SETTINGS -> keyboardContainer.addView(buildSettingsPanel())
            Mode.SELECTION -> keyboardContainer.addView(buildSelectionPanel())
            Mode.SYMBOLS, Mode.LETTERS -> {
                if (mode == Mode.LETTERS && prefs.getBoolean(Prefs.KEY_NUMBER_ROW, false)) {
                    keyboardContainer.addView(buildNumberRow())
                }
                val rows = if (mode == Mode.SYMBOLS) symbolRows else Languages.byCode(currentLangCode).rows
                rows.forEachIndexed { index, rowChars ->
                    keyboardContainer.addView(buildLetterRow(rowChars, isLastRow = index == rows.lastIndex))
                }
                keyboardContainer.addView(buildBottomRow())
            }
        }

        applyRootColors()
    }

    private fun applyRootColors() {
        val pal = palette()
        if (::rootView.isInitialized) rootView.setBackgroundColor(pal.background)
        if (::handleView.isInitialized) {
            handleView.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dpF(3f)
                setColor(pal.handle)
            }
        }
    }

    /** Допоміжна панель зверху: емодзі, буфер обміну, налаштування (або заголовок панелі). */
    private fun buildToolbarRow(): LinearLayout {
        val pal = palette()
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(48)
            )
        }

        val isPanel = mode == Mode.EMOJI || mode == Mode.CLIPBOARD || mode == Mode.SETTINGS || mode == Mode.SELECTION
        if (isPanel) {
            row.addView(makeToolbarIconButton(R.drawable.ic_back) {
                mode = Mode.LETTERS
                buildKeyboard()
            })
            row.addView(TextView(this).apply {
                text = when (mode) {
                    Mode.EMOJI -> "Емодзі"
                    Mode.CLIPBOARD -> "Буфер обміну"
                    Mode.SETTINGS -> "Налаштування"
                    Mode.SELECTION -> "Виділення"
                    else -> ""
                }
                setTextColor(pal.keyText)
                textSize = 15f
                typeface = Typeface.DEFAULT_BOLD
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
                ).apply { marginStart = dp(8) }
            })
            if (mode == Mode.CLIPBOARD) {
                row.addView(makeToolbarIconButton(R.drawable.ic_trash) { onClearClipboard() })
            }
        } else {
            row.addView(makeToolbarIconButton(R.drawable.ic_emoji) {
                mode = Mode.EMOJI
                buildKeyboard()
            })
            row.addView(makeToolbarIconButton(R.drawable.ic_clipboard) {
                mode = Mode.CLIPBOARD
                buildKeyboard()
            })
            row.addView(makeToolbarIconButton(R.drawable.ic_select) {
                mode = Mode.SELECTION
                buildKeyboard()
            })
            row.addView(View(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            })
            row.addView(makeToolbarIconButton(R.drawable.ic_settings) {
                mode = Mode.SETTINGS
                buildKeyboard()
            })
        }

        return row
    }

    private fun buildDivider(): View {
        val pal = palette()
        return View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(1)
            ).apply { bottomMargin = dp(4) }
            setBackgroundColor(pal.divider)
        }
    }

    // ------------------------------------------------------------- Літери

    private fun buildLetterRow(chars: String, isLastRow: Boolean): LinearLayout {
        val isSymbolsMode = mode == Mode.SYMBOLS
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        }

        if (isLastRow && !isSymbolsMode) {
            val shiftBtn = makeKey(if (isShifted) "⬆" else "⇧", weight = 1.5f, special = true) { onShift() }
            shiftButtonRef = shiftBtn
            row.addView(shiftBtn)
        }

        for (ch in chars) {
            val label = charLabel(ch)
            val keyBtn = makeKey(label, weight = 1f) { onCharKey(ch) }
            if (!isSymbolsMode) letterKeyRefs.add(keyBtn to ch)
            row.addView(keyBtn)
        }

        if (isLastRow) {
            row.addView(makeKey("⌫", weight = 1.5f, special = true) { onBackspace() })
        }

        return row
    }

    /** Необовʼязковий рядок цифр над основними рядками літер (вмикається в налаштуваннях). */
    private fun buildNumberRow(): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        }
        for (digit in "1234567890") {
            row.addView(makeKey(digit.toString(), weight = 1f) {
                currentInputConnection?.commitText(digit.toString(), 1)
            })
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
            makeKey(if (mode == Mode.SYMBOLS) "ABC" else "?123", weight = 1.4f, special = true) { onSymbolsToggle() }
        )
        row.addView(
            makeIconKey(R.drawable.ic_globe, weight = 1f, onLongClick = { onGlobeLongPress() }) { onGlobe() }
        )
        row.addView(makeSpaceKey(weight = 3.6f))
        row.addView(makeKey("⏎", weight = 1.4f, special = true) { onEnter() })

        return row
    }

    private fun spaceLabel(): String {
        val custom = prefs.getString(Prefs.KEY_SPACE_LABEL, null)
        if (!custom.isNullOrBlank()) return custom
        return if (enabledCodes().size > 1) Languages.byCode(currentLangCode).displayName else "Пробіл"
    }

    /**
     * Клавіша пробілу з жестом, як у Gboard: утримуй і веди пальцем
     * вліво/вправо — пересувається курсор. Звичайний дотик і відпускання
     * без руху — вставляє пробіл.
     */
    private fun makeSpaceKey(weight: Float): Button {
        val pal = palette()
        val stepPx = dp(18).toFloat()
        var lastStepX = 0f
        var dragged = false

        val keyBtn = Button(this).apply {
            text = spaceLabel()
            isAllCaps = false
            textSize = 17f
            typeface = Typeface.DEFAULT
            minWidth = 0
            minimumWidth = 0
            minHeight = 0
            minimumHeight = 0
            setPadding(0, 0, 0, 0)
            stateListAnimator = null
            elevation = 0f
            isSoundEffectsEnabled = false
            layoutParams = LinearLayout.LayoutParams(0, dp(keyHeightDp()), weight).apply {
                setMargins(dp(3), dp(3), dp(3), dp(3))
            }
            background = pillDrawable(pal.keyBg, pal.keyBgPressed, keyRadiusDp())
            setTextColor(pal.keyText)
        }

        keyBtn.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    lastStepX = event.rawX
                    dragged = false
                    v.isPressed = true
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    var dx = event.rawX - lastStepX
                    while (dx >= stepPx) {
                        sendDpad(KeyEvent.KEYCODE_DPAD_RIGHT)
                        lastStepX += stepPx
                        dx -= stepPx
                        dragged = true
                    }
                    while (dx <= -stepPx) {
                        sendDpad(KeyEvent.KEYCODE_DPAD_LEFT)
                        lastStepX -= stepPx
                        dx += stepPx
                        dragged = true
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    v.isPressed = false
                    if (!dragged) {
                        keyFeedback(v)
                        onSpace()
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    true
                }
                else -> false
            }
        }

        return keyBtn
    }

    private fun charLabel(ch: Char): String =
        if (mode == Mode.LETTERS && isShifted) ch.uppercaseChar().toString() else ch.toString()

    /** Оновлює підписи вже існуючих кнопок замість перебудови всього дерева — швидко й без "зависань". */
    private fun updateShiftVisuals() {
        shiftButtonRef?.text = if (isShifted) "⬆" else "⇧"
        letterKeyRefs.forEach { (btn, ch) -> btn.text = charLabel(ch) }
    }

    // -------------------------------------------------------------- Емодзі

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
            mode = Mode.LETTERS
            buildKeyboard()
        })
        row.addView(makeSpaceKey(weight = 3.4f))
        row.addView(makeKey("⌫", weight = 1.2f, special = true) { onBackspace() })
        row.addView(makeKey("⏎", weight = 1.2f, special = true) { onEnter() })
        return row
    }

    // ------------------------------------------------------- Буфер обміну

    private fun buildClipboardPanel(): View {
        val pal = palette()
        val history = ClipboardHistory.load(prefs)

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        if (history.isEmpty()) {
            container.addView(TextView(this).apply {
                text = "Історія порожня.\nСкопіюй будь-який текст — він з'явиться тут."
                setTextColor(pal.keyText)
                textSize = 14f
                gravity = Gravity.CENTER
                setPadding(dp(16), dp(24), dp(16), dp(24))
            })
            return container
        }

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(190))
        }
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        history.forEach { text -> list.addView(buildClipboardItemRow(text)) }
        scroll.addView(list)
        container.addView(scroll)
        return container
    }

    private fun buildClipboardItemRow(itemText: String): LinearLayout {
        val pal = palette()
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) }
        }

        val label = TextView(this).apply {
            text = itemText
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(pal.keyText)
            textSize = 14f
            setPadding(dp(12), dp(12), dp(12), dp(12))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            background = pillDrawable(pal.keyBg, pal.keyBgPressed, 12f)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                keyFeedback(this)
                currentInputConnection?.commitText(itemText, 1)
                mode = Mode.LETTERS
                buildKeyboard()
            }
        }
        row.addView(label)

        row.addView(
            makeToolbarIconButton(R.drawable.ic_close) {
                ClipboardHistory.remove(prefs, itemText)
                buildKeyboard()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginStart = dp(8) }
            }
        )

        return row
    }

    private fun onClearClipboard() {
        ClipboardHistory.clear(prefs)
        buildKeyboard()
    }

    // --------------------------------------------------------- Виділення

    private fun buildSelectionPanel(): View {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val actionsRow1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        actionsRow1.addView(makeKey("Виділити все", weight = 1f, special = true) {
            performSelectionAction(android.R.id.selectAll)
        })
        actionsRow1.addView(makeKey("Копіювати", weight = 1f, special = true) {
            performSelectionAction(android.R.id.copy)
        })
        container.addView(actionsRow1)

        val actionsRow2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        }
        actionsRow2.addView(makeKey("Вирізати", weight = 1f, special = true) {
            performSelectionAction(android.R.id.cut)
        })
        actionsRow2.addView(makeKey("Вставити", weight = 1f, special = true) {
            performSelectionAction(android.R.id.paste)
        })
        container.addView(actionsRow2)

        val navRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        }
        navRow.addView(makeKey("◀", weight = 1f, special = true) { sendDpad(KeyEvent.KEYCODE_DPAD_LEFT) })
        navRow.addView(makeKey("▲", weight = 1f, special = true) { sendDpad(KeyEvent.KEYCODE_DPAD_UP) })
        navRow.addView(makeKey("▼", weight = 1f, special = true) { sendDpad(KeyEvent.KEYCODE_DPAD_DOWN) })
        navRow.addView(makeKey("▶", weight = 1f, special = true) { sendDpad(KeyEvent.KEYCODE_DPAD_RIGHT) })
        container.addView(navRow)

        return container
    }

    private fun performSelectionAction(actionId: Int) {
        currentInputConnection?.performContextMenuAction(actionId)
    }

    private fun sendDpad(keyCode: Int) {
        currentInputConnection?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        currentInputConnection?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    }

    // -------------------------------------------------------- Налаштування

    private fun buildSettingsPanel(): View {
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(230))
        }
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(8))
        }

        list.addView(sectionLabel("Відчуття при друці"))
        list.addView(buildToggleRow("Вібрація при натисканні", prefs.getBoolean(Prefs.KEY_VIBRATION_ENABLED, true)) { v ->
            prefs.edit().putBoolean(Prefs.KEY_VIBRATION_ENABLED, v).apply()
        })
        list.addView(buildToggleRow("Звук клавіш", prefs.getBoolean(Prefs.KEY_SOUND_ENABLED, false)) { v ->
            prefs.edit().putBoolean(Prefs.KEY_SOUND_ENABLED, v).apply()
        })
        list.addView(buildActionButton("Обрати MP3-файл для звуку клавіш") { onPickSound() })
        list.addView(buildVolumeRow())
        list.addView(buildPresetSoundRow())

        list.addView(sectionLabel("Вигляд"))
        list.addView(buildToggleRow("Світла тема", prefs.getBoolean(Prefs.KEY_THEME_LIGHT, false)) { v ->
            prefs.edit().putBoolean(Prefs.KEY_THEME_LIGHT, v).apply()
        })
        list.addView(buildToggleRow("Party-режим (різнобарвні клавіші)", prefs.getBoolean(Prefs.KEY_PARTY_MODE, false)) { v ->
            prefs.edit().putBoolean(Prefs.KEY_PARTY_MODE, v).apply()
        })
        list.addView(buildToggleRow("Великі клавіші (XL)", prefs.getBoolean(Prefs.KEY_XL_KEYS, false)) { v ->
            prefs.edit().putBoolean(Prefs.KEY_XL_KEYS, v).apply()
        })
        list.addView(buildToggleRow("Ефект рідкого скла на кнопках", prefs.getBoolean(Prefs.KEY_GLASS_EFFECT, false)) { v ->
            prefs.edit().putBoolean(Prefs.KEY_GLASS_EFFECT, v).apply()
            buildKeyboard()
        })
        list.addView(buildToggleRow("Анімація натискання кнопок", prefs.getBoolean(Prefs.KEY_PRESS_ANIMATION, true)) { v ->
            prefs.edit().putBoolean(Prefs.KEY_PRESS_ANIMATION, v).apply()
        })
        list.addView(buildRadiusRow())
        list.addView(buildSpaceLabelRow())

        list.addView(sectionLabel("Розумний друк"))
        list.addView(buildToggleRow("Велика літера на початку речення", prefs.getBoolean(Prefs.KEY_AUTO_CAPS, true)) { v ->
            prefs.edit().putBoolean(Prefs.KEY_AUTO_CAPS, v).apply()
        })
        list.addView(buildToggleRow("Крапка після подвійного пробілу", prefs.getBoolean(Prefs.KEY_DOUBLE_SPACE_PERIOD, true)) { v ->
            prefs.edit().putBoolean(Prefs.KEY_DOUBLE_SPACE_PERIOD, v).apply()
        })
        list.addView(buildToggleRow("Рядок цифр над клавіатурою", prefs.getBoolean(Prefs.KEY_NUMBER_ROW, false)) { v ->
            prefs.edit().putBoolean(Prefs.KEY_NUMBER_ROW, v).apply()
            buildKeyboard()
        })

        list.addView(sectionLabel("Фішки виділення"))
        list.addView(infoText(
            "• Кнопка \"Виділення\" на панелі зверху відкриває: Виділити все, " +
            "Копіювати, Вирізати, Вставити та стрілки переміщення курсора.\n" +
            "• Утримуй і веди пальцем по пробілу вліво/вправо — курсор рухається " +
            "без зайвих дотиків по тексту (як у Gboard).\n" +
            "• Довге утримання глобуса — швидке перемикання мови зі списку."
        ))

        list.addView(sectionLabel("Мови клавіатури"))
        val enabledSet = enabledCodes().toMutableSet()
        Languages.ALL.forEach { lang ->
            list.addView(buildToggleRow(lang.displayName, lang.code in enabledSet) { v ->
                val set = enabledCodes().toMutableList()
                if (v) {
                    if (lang.code !in set) set.add(lang.code)
                } else {
                    set.remove(lang.code)
                }
                if (set.isEmpty()) set.add(lang.code)
                val ordered = Languages.ALL.map { it.code }.filter { it in set }
                prefs.edit().putString(Prefs.KEY_ENABLED_LANGUAGES, ordered.joinToString(",")).apply()
                if (currentLangCode !in ordered) currentLangCode = ordered.first()
            })
        }

        scroll.addView(list)
        return scroll
    }

    private fun sectionLabel(title: String): TextView {
        val pal = palette()
        return TextView(this).apply {
            text = title
            setTextColor(pal.specialText)
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(2), dp(14), dp(2), dp(6))
        }
    }

    private fun buildToggleRow(title: String, checked: Boolean, onToggle: (Boolean) -> Unit): LinearLayout {
        val pal = palette()
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }

        row.addView(TextView(this).apply {
            text = title
            setTextColor(pal.keyText)
            textSize = 15f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })

        val toggleBtn = Button(this).apply {
            text = if (checked) "Увімк" else "Вимк"
            isAllCaps = false
            setTextColor(if (checked) pal.specialText else pal.keyText)
            textSize = 13f
            minWidth = 0
            minimumWidth = 0
            minHeight = 0
            minimumHeight = 0
            setPadding(dp(14), dp(8), dp(14), dp(8))
            stateListAnimator = null
            elevation = 0f
            background = pillDrawable(
                if (checked) pal.specialBg else pal.keyBg,
                if (checked) pal.specialBgPressed else pal.keyBgPressed,
                18f
            )
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(36))
        }
        toggleBtn.setOnClickListener {
            keyFeedback(toggleBtn)
            onToggle(!checked)
            buildKeyboard()
        }
        row.addView(toggleBtn)

        return row
    }

    private fun buildActionButton(title: String, onClick: () -> Unit): Button {
        val pal = palette()
        return Button(this).apply {
            text = title
            isAllCaps = false
            setTextColor(pal.specialText)
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            minWidth = 0
            minimumWidth = 0
            minHeight = 0
            minimumHeight = 0
            stateListAnimator = null
            elevation = 0f
            background = pillDrawable(pal.specialBg, pal.specialBgPressed, 14f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(44)
            ).apply { topMargin = dp(4); bottomMargin = dp(8) }
            setOnClickListener {
                keyFeedback(this)
                onClick()
            }
        }
    }

    private fun onPickSound() {
        val intent = Intent(this, SoundPickerActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        startActivity(intent)
    }

    private fun buildVolumeRow(): LinearLayout {
        val pal = palette()
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        row.addView(TextView(this).apply {
            text = "Гучність звуку клавіш"
            setTextColor(pal.keyText)
            textSize = 15f
        })
        val seek = SeekBar(this).apply {
            max = 100
            progress = (prefs.getFloat(Prefs.KEY_SOUND_VOLUME, 0.7f) * 100).toInt()
            progressTintList = ColorStateList.valueOf(pal.specialBg)
            thumbTintList = ColorStateList.valueOf(pal.specialBg)
        }
        seek.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, value: Int, fromUser: Boolean) {
                if (fromUser) prefs.edit().putFloat(Prefs.KEY_SOUND_VOLUME, value / 100f).apply()
            }
            override fun onStartTrackingTouch(sb: SeekBar) {}
            override fun onStopTrackingTouch(sb: SeekBar) {}
        })
        row.addView(seek)
        return row
    }

    private fun buildRadiusRow(): LinearLayout {
        val pal = palette()
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        row.addView(TextView(this).apply {
            text = "Форма кнопок (заокруглення)"
            setTextColor(pal.keyText)
            textSize = 15f
        })
        val seek = SeekBar(this).apply {
            max = 26
            progress = keyRadiusDp().toInt().coerceIn(0, 26)
            progressTintList = ColorStateList.valueOf(pal.specialBg)
            thumbTintList = ColorStateList.valueOf(pal.specialBg)
        }
        seek.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, value: Int, fromUser: Boolean) {
                if (fromUser) prefs.edit().putFloat(Prefs.KEY_KEY_RADIUS, value.toFloat()).apply()
            }
            override fun onStartTrackingTouch(sb: SeekBar) {}
            override fun onStopTrackingTouch(sb: SeekBar) {
                mode = Mode.SETTINGS
                buildKeyboard()
            }
        })
        row.addView(seek)
        return row
    }

    private fun buildPresetSoundRow(): LinearLayout {
        val pal = palette()
        val label = TextView(this).apply {
            text = "Готові приємні звуки клавіш"
            setTextColor(pal.keyText)
            textSize = 15f
            setPadding(0, 0, 0, dp(6))
        }
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        wrap.addView(label)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val presets = listOf("Мʼякий" to "soft", "Пружний" to "pop", "Друкарська машинка" to "type")
        presets.forEach { (title, key) ->
            val btn = Button(this).apply {
                text = title
                isAllCaps = false
                textSize = 12f
                setTextColor(pal.specialText)
                minWidth = 0; minimumWidth = 0; minHeight = 0; minimumHeight = 0
                setPadding(dp(8), dp(8), dp(8), dp(8))
                stateListAnimator = null
                elevation = 0f
                background = pillDrawable(pal.specialBg, pal.specialBgPressed, 14f)
                layoutParams = LinearLayout.LayoutParams(0, dp(40), 1f).apply {
                    marginEnd = dp(6)
                }
                setOnClickListener {
                    keyFeedback(this)
                    prefs.edit()
                        .putString(Prefs.KEY_SOUND_URI, PRESET_PREFIX + key)
                        .putBoolean(Prefs.KEY_SOUND_ENABLED, true)
                        .apply()
                    refreshCustomSoundIfNeeded()
                    Toast.makeText(this@KeybengoInputMethodService, "Звук увімкнено: $title", Toast.LENGTH_SHORT).show()
                }
            }
            row.addView(btn)
        }
        wrap.addView(row)
        return wrap
    }

    private fun buildSpaceLabelRow(): LinearLayout {
        val pal = palette()
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        row.addView(TextView(this).apply {
            text = "Свій напис на пробілі (діє для всіх мов)"
            setTextColor(pal.keyText)
            textSize = 15f
            setPadding(0, 0, 0, dp(6))
        })
        val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val input = EditText(this).apply {
            hint = "Напр.: Keybengo"
            setText(prefs.getString(Prefs.KEY_SPACE_LABEL, "") ?: "")
            setTextColor(pal.keyText)
            setHintTextColor(ColorUtils.setAlphaComponent(pal.keyText, 140))
            textSize = 14f
            isSingleLine = true
            background = pillDrawable(pal.keyBg, pal.keyBgPressed, 14f)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            layoutParams = LinearLayout.LayoutParams(0, dp(40), 1f).apply { marginEnd = dp(6) }
        }
        val save = Button(this).apply {
            text = "ОК"
            isAllCaps = false
            setTextColor(pal.specialText)
            minWidth = 0; minimumWidth = 0; minHeight = 0; minimumHeight = 0
            stateListAnimator = null
            elevation = 0f
            background = pillDrawable(pal.specialBg, pal.specialBgPressed, 14f)
            layoutParams = LinearLayout.LayoutParams(dp(56), dp(40)).apply { marginEnd = dp(6) }
            setOnClickListener {
                keyFeedback(this)
                val value = input.text?.toString()?.trim().orEmpty()
                prefs.edit().putString(Prefs.KEY_SPACE_LABEL, if (value.isEmpty()) null else value).apply()
                Toast.makeText(this@KeybengoInputMethodService, "Збережено", Toast.LENGTH_SHORT).show()
                buildKeyboard()
            }
        }
        val reset = Button(this).apply {
            text = "Скинути"
            isAllCaps = false
            textSize = 13f
            setTextColor(pal.keyText)
            minWidth = 0; minimumWidth = 0; minHeight = 0; minimumHeight = 0
            stateListAnimator = null
            elevation = 0f
            background = pillDrawable(pal.keyBg, pal.keyBgPressed, 14f)
            layoutParams = LinearLayout.LayoutParams(dp(78), dp(40))
            setOnClickListener {
                keyFeedback(this)
                prefs.edit().remove(Prefs.KEY_SPACE_LABEL).apply()
                input.setText("")
                Toast.makeText(this@KeybengoInputMethodService, "Скинуто", Toast.LENGTH_SHORT).show()
                buildKeyboard()
            }
        }
        line.addView(input)
        line.addView(save)
        line.addView(reset)
        row.addView(line)
        return row
    }

    private fun infoText(text: String): TextView {
        val pal = palette()
        return TextView(this).apply {
            this.text = text
            setTextColor(ColorUtils.setAlphaComponent(pal.keyText, 210))
            textSize = 12.5f
            setLineSpacing(dp(2).toFloat(), 1f)
            setPadding(dp(2), 0, dp(2), dp(10))
        }
    }

    // ---------------------------------------------------------- Клавіші UI

    private fun makeKey(
        label: String,
        weight: Float = 1f,
        special: Boolean = false,
        onLongClick: (() -> Boolean)? = null,
        onClick: () -> Unit
    ): Button {
        val pal = palette()
        val partyMode = !special && mode == Mode.LETTERS && prefs.getBoolean(Prefs.KEY_PARTY_MODE, false)

        val bg: Int
        val bgPressed: Int
        val textColor: Int
        if (partyMode) {
            val c = Theme.PARTY_COLORS[partyColorCounter % Theme.PARTY_COLORS.size]
            partyColorCounter++
            bg = c
            bgPressed = ColorUtils.blendARGB(c, Color.BLACK, 0.15f)
            textColor = Theme.PARTY_TEXT
        } else if (special) {
            bg = pal.specialBg
            bgPressed = pal.specialBgPressed
            textColor = pal.specialText
        } else {
            bg = pal.keyBg
            bgPressed = pal.keyBgPressed
            textColor = pal.keyText
        }

        return Button(this).apply {
            text = label
            isAllCaps = false
            textSize = if (special) 15f else 17f
            typeface = if (special) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            minWidth = 0
            minimumWidth = 0
            minHeight = 0
            minimumHeight = 0
            setPadding(0, 0, 0, 0)
            stateListAnimator = null
            elevation = 0f
            layoutParams = LinearLayout.LayoutParams(0, dp(keyHeightDp()), weight).apply {
                setMargins(dp(3), dp(3), dp(3), dp(3))
            }
            background = pillDrawable(bg, bgPressed, keyRadiusDp())
            setTextColor(textColor)
        }.also { bindTap(it, onLongClick, onClick) }
    }

    private fun makeIconKey(
        iconRes: Int,
        weight: Float = 1f,
        special: Boolean = true,
        onLongClick: (() -> Boolean)? = null,
        onClick: () -> Unit
    ): ImageButton {
        val pal = palette()
        val bg = if (special) pal.specialBg else pal.keyBg
        val bgPressed = if (special) pal.specialBgPressed else pal.keyBgPressed
        val tint = if (special) pal.specialText else pal.keyText

        return ImageButton(this).apply {
            setImageResource(iconRes)
            imageTintList = ColorStateList.valueOf(tint)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            val pad = dp(14)
            setPadding(pad, pad, pad, pad)
            minimumWidth = 0
            minimumHeight = 0
            stateListAnimator = null
            elevation = 0f
            layoutParams = LinearLayout.LayoutParams(0, dp(keyHeightDp()), weight).apply {
                setMargins(dp(3), dp(3), dp(3), dp(3))
            }
            background = pillDrawable(bg, bgPressed, keyRadiusDp())
        }.also { bindTap(it, onLongClick, onClick) }
    }

    private fun makeToolbarIconButton(iconRes: Int, onClick: () -> Unit): ImageButton {
        val pal = palette()
        return ImageButton(this).apply {
            setImageResource(iconRes)
            imageTintList = ColorStateList.valueOf(pal.specialText)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            val pad = dp(9)
            setPadding(pad, pad, pad, pad)
            minimumWidth = 0
            minimumHeight = 0
            stateListAnimator = null
            elevation = 0f
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40)).apply {
                marginStart = dp(4)
                marginEnd = dp(4)
            }
            background = ovalDrawable(pal.toolbarBg, pal.toolbarBgPressed)
        }.also { bindTap(it, null, onClick) }
    }

    /**
     * Прив'язує дію до клавіші. Якщо немає довгого натискання — реагуємо
     * одразу на дотик (ACTION_DOWN), а не на відпускання: це надійніше і
     * швидше при швидкому наборі, ніж стандартний onClickListener.
     */
    private fun bindTap(view: View, onLongClick: (() -> Boolean)?, onClick: () -> Unit) {
        if (onLongClick != null) {
            view.setOnClickListener {
                keyFeedback(view)
                onClick()
            }
            view.setOnLongClickListener {
                keyFeedback(view)
                onLongClick()
            }
            return
        }
        view.isSoundEffectsEnabled = false
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    animateKeyPress(v, pressed = true)
                    keyFeedback(v)
                    onClick()
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    animateKeyPress(v, pressed = false)
                    true
                }
                else -> false
            }
        }
    }

    /** Легка анімація "натискання" кнопки — вмикається/вимикається в налаштуваннях. */
    private fun animateKeyPress(view: View, pressed: Boolean) {
        if (!prefs.getBoolean(Prefs.KEY_PRESS_ANIMATION, true)) return
        view.animate().cancel()
        view.animate()
            .scaleX(if (pressed) 0.9f else 1f)
            .scaleY(if (pressed) 0.9f else 1f)
            .setDuration(70)
            .start()
    }

    /** Вібро- та звуковий відгук при натисканні — залежно від налаштувань користувача. */
    private fun keyFeedback(view: View) {
        if (prefs.getBoolean(Prefs.KEY_VIBRATION_ENABLED, true)) {
            view.isHapticFeedbackEnabled = true
            view.performHapticFeedback(
                HapticFeedbackConstants.KEYBOARD_TAP,
                HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
            )
        }
        if (prefs.getBoolean(Prefs.KEY_SOUND_ENABLED, false) && soundLoaded && soundId != -1) {
            val volume = prefs.getFloat(Prefs.KEY_SOUND_VOLUME, 0.7f)
            soundPool?.play(soundId, volume, volume, 1, 0, 1f)
        }
    }

    // ------------------------------------------------------------- Дії

    private fun onCharKey(ch: Char) {
        currentInputConnection?.commitText(charLabel(ch), 1)
        if (isShifted) {
            isShifted = false
            updateShiftVisuals()
        }
    }

    private fun onBackspace() {
        currentInputConnection?.deleteSurroundingText(1, 0)
        maybeAutoCapitalize()
    }

    private fun onShift() {
        isShifted = !isShifted
        updateShiftVisuals()
    }

    /**
     * Пробіл. Якщо увімкнено "крапка після подвійного пробілу" — швидкий
     * повторний дотик по пробілу замінює попередній пробіл на ". " (як у Gboard).
     */
    private fun onSpace() {
        val ic = currentInputConnection
        if (prefs.getBoolean(Prefs.KEY_DOUBLE_SPACE_PERIOD, true)) {
            val now = System.currentTimeMillis()
            val before = ic?.getTextBeforeCursor(1, 0)?.toString()
            if (before == " " && now - lastSpaceAt in 1..600) {
                ic.deleteSurroundingText(1, 0)
                ic.commitText(". ", 1)
                lastSpaceAt = 0L
                maybeAutoCapitalize()
                return
            }
            lastSpaceAt = now
        }
        ic?.commitText(" ", 1)
        maybeAutoCapitalize()
    }

    private fun onEnter() {
        currentInputConnection?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
        currentInputConnection?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
        maybeAutoCapitalize()
    }

    /** Автоматична велика літера на початку речення (після "." "!" "?", нового рядка або на самому початку). */
    private fun maybeAutoCapitalize() {
        if (!prefs.getBoolean(Prefs.KEY_AUTO_CAPS, true)) return
        if (mode != Mode.LETTERS) return
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(4, 0)?.toString() ?: ""
        val trimmed = before.trimEnd(' ')
        val shouldCap = trimmed.isEmpty() || trimmed.last() == '.' || trimmed.last() == '!' ||
            trimmed.last() == '?' || trimmed.last() == '\n'
        if (shouldCap != isShifted) {
            isShifted = shouldCap
            updateShiftVisuals()
        }
    }

    private fun onSymbolsToggle() {
        mode = if (mode == Mode.SYMBOLS) Mode.LETTERS else Mode.SYMBOLS
        buildKeyboard()
    }

    /** Коротке натискання на глобус: перемкнутись на наступну увімкнену мову. */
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
        buildKeyboard()
        Toast.makeText(this, Languages.byCode(currentLangCode).displayName, Toast.LENGTH_SHORT).show()
    }

    /** Довге натискання на глобус: системний вибір клавіатури (інші застосунки-клавіатури). */
    private fun onGlobeLongPress(): Boolean {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showInputMethodPicker()
        return true
    }

    // ------------------------------------------------------------ Звук mp3

    private fun refreshCustomSoundIfNeeded() {
        val uriStr = prefs.getString(Prefs.KEY_SOUND_URI, null)
        if (uriStr != loadedSoundUri) {
            loadedSoundUri = uriStr
            loadCustomSound(uriStr)
        }
    }

    private fun loadCustomSound(uriStr: String?) {
        soundLoaded = false
        soundId = -1
        if (uriStr.isNullOrEmpty()) return

        if (uriStr.startsWith(PRESET_PREFIX)) {
            val resId = presetSoundRes(uriStr.removePrefix(PRESET_PREFIX)) ?: return
            val id = soundPool?.load(this, resId, 1) ?: -1
            soundId = id
            soundLoaded = id != -1
            return
        }

        try {
            val uri = Uri.parse(uriStr)
            contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                val id = soundPool?.load(afd, 1) ?: -1
                soundId = id
                soundLoaded = id != -1
            }
        } catch (e: Exception) {
            soundLoaded = false
            soundId = -1
        }
    }

    private fun presetSoundRes(name: String): Int? = when (name) {
        "soft" -> R.raw.click_soft
        "pop" -> R.raw.click_pop
        "type" -> R.raw.click_type
        else -> null
    }

    // ------------------------------------------------------------- Утиліти

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun dpF(value: Float): Float = value * resources.displayMetrics.density
}
