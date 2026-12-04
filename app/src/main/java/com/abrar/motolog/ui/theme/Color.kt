package com.abrar.motolog.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Palette pigments curated from Sanzo Wada's "A Dictionary of Color Combinations".
 * Deliberately excludes pure #000000 and #FFFFFF for sunlight and OLED balance.
 */
object SanzoWadaPalette {
    // 1. Sumi & Shu (墨と朱 — Ink & Vermilion)
    val SumiBackground = Color(0xFF16161A)
    val SumiSurface = Color(0xFF202026)
    val SumiSurfaceVariant = Color(0xFF2C2B33)
    val ShironeriOnSurface = Color(0xFFEFECE4)
    val RikyuMutedText = Color(0xFFB3AEA4)
    val ShuAccent = Color(0xFFEB674B)
    val SumiOnAccent = Color(0xFF18171B)
    val ShuAccentContainer = Color(0xFF42211B)
    val ShuOnAccentContainer = Color(0xFFF3DDD8)
    val SumiArcTrack = Color(0xFF33323B)
    val AotakeArcLow = Color(0xFF7EA38F)
    val YamabukiArcMid = Color(0xFFDDA13B)
    val ShuArcHigh = Color(0xFFEC684C)

    // 2. Ai & Kincha (藍と金茶 — Indigo & Burnished Gold)
    val AiBackground = Color(0xFF121926)
    val AiSurface = Color(0xFF1B2436)
    val AiSurfaceVariant = Color(0xFF26324A)
    val KinariOnSurface = Color(0xFFEDEBE2)
    val SoraMutedText = Color(0xFFA6B3C8)
    val KinchaAccent = Color(0xFFDCA437)
    val AiOnAccent = Color(0xFF141B29)
    val KinchaAccentContainer = Color(0xFF3A2E19)
    val KinchaOnAccentContainer = Color(0xFFF3E6CE)
    val AiArcTrack = Color(0xFF2D3A54)
    val AsagiArcLow = Color(0xFF6E97BF)
    val KinchaArcMid = Color(0xFFDDA437)
    val AkaneArcHigh = Color(0xFFE36B52)

    // 3. Matcha (抹茶 — Deep Ceremonial Green)
    val MatchaBackground = Color(0xFF121B15)
    val MatchaSurface = Color(0xFF1B281F)
    val MatchaSurfaceVariant = Color(0xFF26362B)
    val TorinokoOnSurface = Color(0xFFECEBE0)
    val YanagiMutedText = Color(0xFFA5B6A8)
    val MoegiAccent = Color(0xFF95BC58)
    val MatchaOnAccent = Color(0xFF131D16)
    val MoegiAccentContainer = Color(0xFF283A1E)
    val MoegiOnAccentContainer = Color(0xFFE6EFE0)
    val MatchaArcTrack = Color(0xFF2D3F33)
    val SeijiArcLow = Color(0xFF6DA68E)
    val MoegiArcMid = Color(0xFF9AC05A)
    val KakiArcHigh = Color(0xFFDF7A47)

    // 4. Washi (和紙 — Warm Paper Daylight, sunlight-readable)
    val WashiBackground = Color(0xFFEBE4D5)
    val WashiSurface = Color(0xFFF4EFE4)
    val WashiSurfaceVariant = Color(0xFFDFD7C6)
    val SumiInkOnSurface = Color(0xFF1D1B18)
    val KeshizumiMutedText = Color(0xFF524D45)
    val KachiAiAccent = Color(0xFF244B6E)
    val WashiOnAccent = Color(0xFFF3EEE3)
    val KachiAiAccentContainer = Color(0xFFD4DFEA)
    val KachiAiOnAccentContainer = Color(0xFF172A3D)
    val WashiArcTrack = Color(0xFFC9C0AE)
    val HanadaArcLow = Color(0xFF326690)
    val KitsuneArcMid = Color(0xFF935B0E)
    val UrushiArcHigh = Color(0xFFBA3823)
}

/**
 * Semantic GPS health and rider alert colors kept consistent across every theme.
 */
object SemanticGpsColors {
    val Good = Color(0xFF3A8F56)
    val Warning = Color(0xFFBE7612)
    val Error = Color(0xFFCC4439)
    val OnSemanticDark = Color(0xFFEFECE4)
}
