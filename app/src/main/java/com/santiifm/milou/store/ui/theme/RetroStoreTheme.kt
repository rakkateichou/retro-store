package com.santiifm.milou.store.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/** The store's colours (the mockup's `--d-*` tokens): OLED black, amber accent. */
object Retro {
    val bg = Color(0xFF000000)
    val s1 = Color(0xFF0E0E11)
    val s2 = Color(0xFF17171B)
    val s3 = Color(0xFF222228)
    val line = Color(0xFF2B2B33)
    val text = Color(0xFFF4F4F6)
    val text2 = Color(0xFFA9A9B2)
    val text3 = Color(0xFF74747E)
    val accent = Color(0xFFFFB547)
    val onAccent = Color(0xFF241500)
    val ok = Color(0xFF7FE0B5)
    val focus = Color(0xFFFFFFFF)

    /** Roboto (the system face). */
    val font: FontFamily = FontFamily.Default

    val eyebrow = TextStyle(
        fontFamily = font, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.09.em, color = accent,
    )
    val shelfTitle = TextStyle(fontFamily = font, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = text)
    val caption = TextStyle(fontFamily = font, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = text)
    val small = TextStyle(fontFamily = font, fontSize = 12.sp, color = text2)
    val body = TextStyle(fontFamily = font, fontSize = 14.sp, lineHeight = 20.sp, color = text2)
    val tab = TextStyle(fontFamily = font, fontSize = 14.sp, fontWeight = FontWeight.Bold)
}

/** Where box art comes from: (console id, No-Intro name) → an image URL, or null for the designed placeholder. */
fun interface CoverSource {
    suspend fun url(consoleId: String, name: String): String?

    /** Milou r: the URL when it is already known (worked out before), at once; null when it isn't (yet). */
    fun known(consoleId: String, name: String): String? = null
}

/** Tests and previews draw placeholders; the store's activity provides the cover repository. */
val LocalCoverSource = staticCompositionLocalOf { CoverSource { _, _ -> null } }

/** Reduced motion: views jump instead of gliding (the 3D stage reads it too). */
val LocalReducedMotion = staticCompositionLocalOf { false }

@Composable
fun RetroStoreTheme(covers: CoverSource? = null, content: @Composable () -> Unit) {
    val scheme = darkColorScheme(
        primary = Retro.accent,
        onPrimary = Retro.onAccent,
        background = Retro.bg,
        onBackground = Retro.text,
        surface = Retro.s1,
        onSurface = Retro.text,
        surfaceVariant = Retro.s2,
        onSurfaceVariant = Retro.text2,
        outline = Retro.line,
    )
    MaterialTheme(colorScheme = scheme) {
        if (covers != null) CompositionLocalProvider(LocalCoverSource provides covers, content = content)
        else content()
    }
}
