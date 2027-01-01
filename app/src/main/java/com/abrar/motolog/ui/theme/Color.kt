package com.abrar.motolog.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * MotoLog palette: neutral surfaces with a single blue accent (the Google Maps approach), so colour
 * only ever means something: blue = action or you, green/amber/red = speed and status.
 * Constant names keep their old theme prefixes only because stored settings and backups use the
 * theme enum names.
 */
object SanzoWadaPalette {
    // Dark (graphite)
    val SumiBackground = Color(0xFF131314)
    val SumiSurface = Color(0xFF1E1F20)
    val SumiSurfaceVariant = Color(0xFF2A2B2E)
    val ShironeriOnSurface = Color(0xFFE8EAED)
    val RikyuMutedText = Color(0xFFAAAEB3)
    val ShuAccent = Color(0xFF8AB4F8)
    val SumiOnAccent = Color(0xFF0B1F44)
    val ShuAccentContainer = Color(0xFF1F3354)
    val ShuOnAccentContainer = Color(0xFFD3E3FD)
    val SumiArcTrack = Color(0xFF303134)
    val AotakeArcLow = Color(0xFF81C995)
    val YamabukiArcMid = Color(0xFFFDD663)
    val ShuArcHigh = Color(0xFFF28B82)

    // Black (OLED): true black saves battery on OLED screens and looks calm at night.
    val AiBackground = Color(0xFF000000)
    val AiSurface = Color(0xFF151516)
    val AiSurfaceVariant = Color(0xFF232325)
    val KinariOnSurface = Color(0xFFE8EAED)
    val SoraMutedText = Color(0xFFA3A7AC)
    val KinchaAccent = Color(0xFF8AB4F8)
    val AiOnAccent = Color(0xFF0B1F44)
    val KinchaAccentContainer = Color(0xFF1B2D4B)
    val KinchaOnAccentContainer = Color(0xFFD3E3FD)
    val AiArcTrack = Color(0xFF2A2A2D)
    val AsagiArcLow = Color(0xFF81C995)
    val KinchaArcMid = Color(0xFFFDD663)
    val AkaneArcHigh = Color(0xFFF28B82)

    // Sunlight: maximum contrast for a phone on the handlebar at noon.
    val MatchaBackground = Color(0xFFFFFFFF)
    val MatchaSurface = Color(0xFFF1F3F4)
    val MatchaSurfaceVariant = Color(0xFFDADCE0)
    val TorinokoOnSurface = Color(0xFF000000)
    val YanagiMutedText = Color(0xFF303134)
    val MoegiAccent = Color(0xFF0B57D0)
    val MatchaOnAccent = Color(0xFFFFFFFF)
    val MoegiAccentContainer = Color(0xFFC2D7FA)
    val MoegiOnAccentContainer = Color(0xFF001A43)
    val MatchaArcTrack = Color(0xFFBDC1C6)
    val SeijiArcLow = Color(0xFF0D652D)
    val MoegiArcMid = Color(0xFFB06000)
    val KakiArcHigh = Color(0xFFB3261E)

    // Light
    val WashiBackground = Color(0xFFF1F3F4)
    val WashiSurface = Color(0xFFFFFFFF)
    val WashiSurfaceVariant = Color(0xFFE8EAED)
    val SumiInkOnSurface = Color(0xFF1F1F1F)
    val KeshizumiMutedText = Color(0xFF5F6368)
    val KachiAiAccent = Color(0xFF1A73E8)
    val WashiOnAccent = Color(0xFFFFFFFF)
    val KachiAiAccentContainer = Color(0xFFD3E3FD)
    val KachiAiOnAccentContainer = Color(0xFF041E49)
    val WashiArcTrack = Color(0xFFDADCE0)
    val HanadaArcLow = Color(0xFF188038)
    val KitsuneArcMid = Color(0xFFE37400)
    val UrushiArcHigh = Color(0xFFD93025)
}

/**
 * Semantic GPS health and rider alert colors kept consistent across every theme.
 */
object SemanticGpsColors {
    val Good = Color(0xFF34A853)
    val Warning = Color(0xFFF29900)
    val Error = Color(0xFFEA4335)
    val OnSemanticDark = Color(0xFFFFFFFF)
}
