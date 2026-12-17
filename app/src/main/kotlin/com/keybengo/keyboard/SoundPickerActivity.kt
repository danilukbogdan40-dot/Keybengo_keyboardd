package com.keybengo.keyboard

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast

/**
 * Невидима активність-"місток": відкриває системний вибір файлів (SAF),
 * щоб користувач обрав mp3 для звуку клавіш, зберігає постійний дозвіл
 * на читання файлу і одразу закривається.
 */
class SoundPickerActivity : Activity() {

    private val requestCode = 4242

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "audio/*"
        }
        try {
            startActivityForResult(intent, requestCode)
        } catch (e: Exception) {
            Toast.makeText(this, "Не вдалося відкрити вибір файлів", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri: Uri? = data?.data
        if (resultCode == RESULT_OK && uri != null) {
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (e: Exception) {
                // Деякі джерела не підтримують постійний дозвіл — звук тоді
                // працюватиме лише до перезапуску клавіатури, це не критично.
            }
            getSharedPreferences(Prefs.NAME, MODE_PRIVATE)
                .edit()
                .putString(Prefs.KEY_SOUND_URI, uri.toString())
                .putBoolean(Prefs.KEY_SOUND_ENABLED, true)
                .apply()
            Toast.makeText(this, "Звук клавіш обрано ✓", Toast.LENGTH_SHORT).show()
        }
        finish()
    }
}
