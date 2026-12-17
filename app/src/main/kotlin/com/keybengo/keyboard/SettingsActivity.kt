package com.keybengo.keyboard

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

/**
 * Початковий екран: лише два кроки, які система Android вимагає робити
 * саме через системні налаштування (увімкнути клавіатуру й вибрати її).
 * Усі решта налаштувань (мови, тема, вібрація, звук тощо) — прямо на
 * клавіатурі, кнопка-шестерня в панелі зверху.
 */
class SettingsActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val dp8 = (8 * resources.displayMetrics.density).toInt()
        val dp24 = (24 * resources.displayMetrics.density).toInt()

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp24, dp24, dp24, dp24)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val title = TextView(this).apply {
            text = "Keybengo Keyboard"
            textSize = 22f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp8)
        }

        val hint = TextView(this).apply {
            text = "Усі налаштування (мови, тема, вібрація, звук) — прямо на клавіатурі: кнопка-шестерня в панелі зверху."
            textSize = 14f
            gravity = Gravity.CENTER
            alpha = 0.75f
            setPadding(0, 0, 0, dp24)
        }

        val step1 = Button(this).apply {
            text = "1. Увімкнути клавіатуру в налаштуваннях"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
            }
        }

        val step2 = Button(this).apply {
            text = "2. Вибрати Keybengo як поточну клавіатуру"
            setOnClickListener {
                val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
                imm.showInputMethodPicker()
            }
        }

        val stepParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp8 }

        layout.addView(title)
        layout.addView(hint)
        layout.addView(step1, stepParams)
        layout.addView(step2, stepParams)

        setContentView(layout)
    }
}
