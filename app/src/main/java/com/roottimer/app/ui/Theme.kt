package com.roottimer.app.ui

import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color

val Bg = Color(0xFF07090D)
val Surface1 = Color(0xFF10141B)
val Surface2 = Color(0xFF171D27)
val Border = Color(0xFF212936)
val Accent = Color(0xFF34D399)        // emerald
val AccentDim = Color(0xFF10B981)
val AccentSoft = Color(0x1F34D399)
val OnAccent = Color(0xFF042617)
val Sky = Color(0xFF38BDF8)           // local ADB (Shizuku-free)
val SkySoft = Color(0x1F38BDF8)
val TextPrimary = Color(0xFFECF2F8)
val TextSecondary = Color(0xFF8B98A8)
val TextMuted = Color(0xFF5D6A7A)
val Danger = Color(0xFFF87171)
val DangerSoft = Color(0x1FF87171)
val Warn = Color(0xFFFBBF24)
val WarnSoft = Color(0x1FFBBF24)
val Term = Color(0xFF090C11)

val RootTimerColors = darkColorScheme(
    primary = Accent,
    onPrimary = OnAccent,
    primaryContainer = Color(0xFF103224),
    onPrimaryContainer = Accent,
    secondary = Sky,
    onSecondary = Color(0xFF06202E),
    background = Bg,
    onBackground = TextPrimary,
    surface = Surface1,
    onSurface = TextPrimary,
    surfaceVariant = Surface2,
    onSurfaceVariant = TextSecondary,
    outline = Border,
    error = Danger,
    onError = Color(0xFF2A0A0A),
)
