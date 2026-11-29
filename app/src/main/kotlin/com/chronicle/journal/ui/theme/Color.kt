package com.chronicle.journal.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Approved Chronicle — Officer's Journal visual palette.
 * Book-inspired tones designed for calm, long-form reading and writing.
 */
object ChroniclePalette {
    val ForestGreen = Color(0xFF263E35)
    val MutedBronze = Color(0xFFB59A70)
    val WarmIvory = Color(0xFFF4F0E7)
    val DarkForest = Color(0xFF141C18)
    val SageGreen = Color(0xFF819E8B)
    val Parchment = Color(0xFFD2C4AF)
}

// Light Theme Tokens
val primaryLight = ChroniclePalette.ForestGreen
val onPrimaryLight = Color(0xFFF9F7F2)
val primaryContainerLight = Color(0xFFD6E5DD)
val onPrimaryContainerLight = Color(0xFF13221C)

val secondaryLight = ChroniclePalette.MutedBronze
val onSecondaryLight = Color(0xFF221A0E)
val secondaryContainerLight = ChroniclePalette.Parchment
val onSecondaryContainerLight = Color(0xFF2D2315)

val tertiaryLight = ChroniclePalette.SageGreen
val onTertiaryLight = Color(0xFF102017)
val tertiaryContainerLight = Color(0xFFDAE8DF)
val onTertiaryContainerLight = Color(0xFF182A20)

val backgroundLight = ChroniclePalette.WarmIvory
val onBackgroundLight = ChroniclePalette.DarkForest
val surfaceLight = ChroniclePalette.WarmIvory
val onSurfaceLight = ChroniclePalette.DarkForest
val surfaceVariantLight = Color(0xFFE7E0D3)
val onSurfaceVariantLight = Color(0xFF3E4742)
val outlineLight = Color(0xFF707872)
val outlineVariantLight = ChroniclePalette.Parchment

val errorLight = Color(0xFF9E2A2B)
val onErrorLight = Color(0xFFFFFFFF)
val errorContainerLight = Color(0xFFFADAD9)
val onErrorContainerLight = Color(0xFF410002)

// Dark Theme Tokens
val primaryDark = ChroniclePalette.SageGreen
val onPrimaryDark = Color(0xFF0E1D15)
val primaryContainerDark = ChroniclePalette.ForestGreen
val onPrimaryContainerDark = ChroniclePalette.WarmIvory

val secondaryDark = ChroniclePalette.MutedBronze
val onSecondaryDark = Color(0xFF221A0E)
val secondaryContainerDark = Color(0xFF473A26)
val onSecondaryContainerDark = ChroniclePalette.Parchment

val tertiaryDark = ChroniclePalette.Parchment
val onTertiaryDark = Color(0xFF241D13)
val tertiaryContainerDark = Color(0xFF3A3022)
val onTertiaryContainerDark = ChroniclePalette.WarmIvory

val backgroundDark = ChroniclePalette.DarkForest
val onBackgroundDark = ChroniclePalette.WarmIvory
val surfaceDark = ChroniclePalette.DarkForest
val onSurfaceDark = ChroniclePalette.WarmIvory
val surfaceVariantDark = Color(0xFF1E2924)
val onSurfaceVariantDark = Color(0xFFC4CEC7)
val outlineDark = Color(0xFF6B7870)
val outlineVariantDark = Color(0xFF2D3B34)

val errorDark = Color(0xFFFFB4AB)
val onErrorDark = Color(0xFF690005)
val errorContainerDark = Color(0xFF7A1C1D)
val onErrorContainerDark = Color(0xFFFFDAD6)
