package com.example.moneymatterconnector.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Colors that Material's scheme does not have: money in/out and status. */
data class ExtendedColors(
    val income: Color,
    val expense: Color,
    val success: Color,
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
)

private val LightExtended = ExtendedColors(
    income = Color(0xFF1B6D2F),
    expense = Color(0xFFA33A2B),
    success = Color(0xFF2E7D32),
    warning = Color(0xFF8A5A00),
    onWarning = Color(0xFFFFFFFF),
    warningContainer = Color(0xFFFFDEA8),
    onWarningContainer = Color(0xFF2B1B00),
)

private val DarkExtended = ExtendedColors(
    income = Color(0xFF8CD997),
    expense = Color(0xFFFFB4A6),
    success = Color(0xFF9BD6A0),
    warning = Color(0xFFF7BD48),
    onWarning = Color(0xFF412D00),
    warningContainer = Color(0xFF5E4200),
    onWarningContainer = Color(0xFFFFDEA8),
)

internal fun extendedColorsFor(darkTheme: Boolean): ExtendedColors = if (darkTheme) DarkExtended else LightExtended

val LocalExtendedColors = staticCompositionLocalOf { LightExtended }

/** Semantic colors for the current theme: `extendedColors.income`, `extendedColors.expense`, and so on. */
val extendedColors: ExtendedColors
    @Composable
    @ReadOnlyComposable
    get() = LocalExtendedColors.current
