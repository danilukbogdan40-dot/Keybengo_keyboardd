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
 * Простий екран з двома кнопками: увімкнути клавіатуру в системних
 * налаштуваннях і вибрати її як поточну.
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

        val step3 = Button(this).apply {
            text = "3. Обрати мови клавіатури"
            setOnClickListener {
                startActivity(Intent(this@SettingsActivity, LanguagesActivity::class.java))
            }
        }

        val stepParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp8 }

        layout.addView(title)
        layout.addView(step1, stepParams)
        layout.addView(step2, stepParams)
        layout.addView(step3, stepParams)

        setContentView(layout)
    }
}
