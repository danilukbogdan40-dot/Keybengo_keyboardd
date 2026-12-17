package com.keybengo.keyboard

import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

/**
 * Екран вибору мов клавіатури (чекбокси). Зміни зберігаються одразу —
 * кнопка 🌐 на клавіатурі перемикає тільки між тут обраними мовами.
 */
class LanguagesActivity : AppCompatActivity() {

    private lateinit var checkBoxes: Map<String, CheckBox>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences(Prefs.NAME, MODE_PRIVATE)
        val enabled = Languages.parseEnabledCodes(prefs.getString(Prefs.KEY_ENABLED_LANGUAGES, null)).toSet()

        val dp16 = (16 * resources.displayMetrics.density).toInt()

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp16, dp16, dp16, dp16)
        }

        val title = TextView(this).apply {
            text = "Обери мови клавіатури"
            textSize = 20f
            setPadding(0, 0, 0, dp16)
        }
        content.addView(title)

        val boxes = mutableMapOf<String, CheckBox>()
        for (lang in Languages.ALL) {
            val box = CheckBox(this).apply {
                text = lang.displayName
                isChecked = lang.code in enabled
                textSize = 17f
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                setOnClickListener { onLanguageToggled(prefs) }
            }
            boxes[lang.code] = box
            content.addView(box)
        }
        checkBoxes = boxes

        val hint = TextView(this).apply {
            text = "На клавіатурі натисни 🌐, щоб перемкнутись між обраними мовами."
            textSize = 13f
            setPadding(0, dp16, 0, 0)
            alpha = 0.7f
        }
        content.addView(hint)

        val scroll = ScrollView(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            addView(content)
        }

        setContentView(scroll)
    }

    private fun onLanguageToggled(prefs: android.content.SharedPreferences) {
        val selected = checkBoxes.filterValues { it.isChecked }.keys

        if (selected.isEmpty()) {
            // Хоча б одна мова має залишатись увімкненою.
            val lastUnchecked = checkBoxes.entries.firstOrNull { !it.value.isChecked }
            lastUnchecked?.value?.isChecked = true
            Toast.makeText(this, "Залиш хоча б одну мову", Toast.LENGTH_SHORT).show()
            return
        }

        val orderedSelected = Languages.ALL.map { it.code }.filter { it in selected }
        prefs.edit().putString(Prefs.KEY_ENABLED_LANGUAGES, orderedSelected.joinToString(",")).apply()
    }
}
