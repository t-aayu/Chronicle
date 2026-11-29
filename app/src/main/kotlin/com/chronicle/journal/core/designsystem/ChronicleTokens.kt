package com.chronicle.journal.core.designsystem

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * Centralised design tokens for Chronicle — Officer's Journal.
 * Ensures consistent spacing, shapes, elevation, motion, icon sizes,
 * and accessible touch-target dimensions across all feature screens.
 */
object ChronicleSpacing {
    val xxs = 4.dp
    val xs = 8.dp
    val sm = 12.dp
    val md = 16.dp
    val lg = 24.dp
    val xl = 32.dp
    val xxl = 48.dp
}

object ChronicleElevation {
    val flat = 0.dp
    val subtle = 1.dp
    val card = 2.dp
    val overlay = 6.dp
}

object ChronicleMotion {
    const val FAST_MS = 150
    const val STANDARD_MS = 250
    const val EMPHASIZED_MS = 350
    const val REDUCED_MS = 0
}

object ChronicleDimensions {
    val minTouchTarget = 48.dp
    val iconSmall = 18.dp
    val iconMedium = 24.dp
    val iconLarge = 32.dp
    val maxReadingColumnWidth = 680.dp
}

val ChronicleShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp),
)
