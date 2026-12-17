package com.keybengo.keyboard

import android.graphics.Color

/** Набір кольорів для одного вигляду клавіатури. */
data class KeyboardPalette(
    val background: Int,
    val keyBg: Int,
    val keyBgPressed: Int,
    val keyText: Int,
    val specialBg: Int,
    val specialBgPressed: Int,
    val specialText: Int,
    val toolbarBg: Int,
    val toolbarBgPressed: Int,
    val divider: Int,
    val handle: Int
)

object Theme {

    val DARK = KeyboardPalette(
        background = Color.parseColor("#1E1E2E"),
        keyBg = Color.parseColor("#313244"),
        keyBgPressed = Color.parseColor("#45475A"),
        keyText = Color.parseColor("#CDD6F4"),
        specialBg = Color.parseColor("#45475A"),
        specialBgPressed = Color.parseColor("#585B70"),
        specialText = Color.parseColor("#89B4FA"),
        toolbarBg = Color.parseColor("#313244"),
        toolbarBgPressed = Color.parseColor("#45475A"),
        divider = Color.parseColor("#2A2A3C"),
        handle = Color.parseColor("#45475A")
    )

    val LIGHT = KeyboardPalette(
        background = Color.parseColor("#F2F2F7"),
        keyBg = Color.parseColor("#FFFFFF"),
        keyBgPressed = Color.parseColor("#E2E2EE"),
        keyText = Color.parseColor("#1E1E2E"),
        specialBg = Color.parseColor("#E2E2EE"),
        specialBgPressed = Color.parseColor("#CCCCE0"),
        specialText = Color.parseColor("#3B6FE0"),
        toolbarBg = Color.parseColor("#FFFFFF"),
        toolbarBgPressed = Color.parseColor("#E2E2EE"),
        divider = Color.parseColor("#DDDDE6"),
        handle = Color.parseColor("#CCCCDD")
    )

    /** Веселі кольори для "Party-режиму". */
    val PARTY_COLORS = listOf(
        Color.parseColor("#F38BA8"),
        Color.parseColor("#FAB387"),
        Color.parseColor("#F9E2AF"),
        Color.parseColor("#A6E3A1"),
        Color.parseColor("#89DCEB"),
        Color.parseColor("#89B4FA"),
        Color.parseColor("#CBA6F7"),
        Color.parseColor("#F5C2E7")
    )

    val PARTY_TEXT = Color.parseColor("#1E1E2E")
}
