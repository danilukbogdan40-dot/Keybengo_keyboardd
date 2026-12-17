package com.keybengo.keyboard

import android.content.SharedPreferences
import org.json.JSONArray

/**
 * Проста історія буфера обміну (як у Gboard): останні скопійовані тексти,
 * збережені у вигляді JSON-масиву в SharedPreferences.
 */
object ClipboardHistory {

    private const val MAX_ITEMS = 20
    private const val MAX_ITEM_LENGTH = 2000

    fun load(prefs: SharedPreferences): List<String> {
        val raw = prefs.getString(Prefs.KEY_CLIPBOARD_HISTORY, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).map { array.getString(it) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun save(prefs: SharedPreferences, items: List<String>) {
        val array = JSONArray()
        items.forEach { array.put(it) }
        prefs.edit().putString(Prefs.KEY_CLIPBOARD_HISTORY, array.toString()).apply()
    }

    fun add(prefs: SharedPreferences, text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        val clipped = if (trimmed.length > MAX_ITEM_LENGTH) trimmed.substring(0, MAX_ITEM_LENGTH) else trimmed

        val current = load(prefs).toMutableList()
        current.remove(clipped)
        current.add(0, clipped)
        while (current.size > MAX_ITEMS) {
            current.removeAt(current.lastIndex)
        }
        save(prefs, current)
    }

    fun remove(prefs: SharedPreferences, text: String) {
        val current = load(prefs).toMutableList()
        current.remove(text)
        save(prefs, current)
    }

    fun clear(prefs: SharedPreferences) {
        save(prefs, emptyList())
    }
}
