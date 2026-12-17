package com.keybengo.keyboard

/**
 * Один набір мовних розкладок (тільки літерні ряди; цифри/символи спільні
 * для всіх мов і описані в сервісі окремо).
 */
data class KeyboardLanguage(
    val code: String,
    val displayName: String,
    val rows: List<String>
)

object Languages {

    val ALL: List<KeyboardLanguage> = listOf(
        KeyboardLanguage(
            code = "en",
            displayName = "English",
            rows = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
        ),
        KeyboardLanguage(
            code = "uk",
            displayName = "Українська",
            rows = listOf("йцукенгшщзхї", "фівапролджє", "ячсмитьбю")
        ),
        KeyboardLanguage(
            code = "ru",
            displayName = "Русский",
            rows = listOf("йцукенгшщзхъ", "фывапролджэ", "ячсмитьбю")
        ),
        KeyboardLanguage(
            code = "de",
            displayName = "Deutsch",
            rows = listOf("qwertzuiopü", "asdfghjklöä", "yxcvbnm")
        ),
        KeyboardLanguage(
            code = "fr",
            displayName = "Français",
            rows = listOf("azertyuiop", "qsdfghjklm", "wxcvbn")
        ),
        KeyboardLanguage(
            code = "es",
            displayName = "Español",
            rows = listOf("qwertyuiop", "asdfghjklñ", "zxcvbnm")
        ),
        KeyboardLanguage(
            code = "pl",
            displayName = "Polski",
            rows = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
        )
    )

    const val DEFAULT_ENABLED = "en,uk"

    fun byCode(code: String): KeyboardLanguage =
        ALL.find { it.code == code } ?: ALL.first()

    fun parseEnabledCodes(stored: String?): List<String> {
        val codes = (stored ?: DEFAULT_ENABLED)
            .split(",")
            .map { it.trim() }
            .filter { code -> ALL.any { it.code == code } }
        return codes.ifEmpty { listOf(ALL.first().code) }
    }
}
