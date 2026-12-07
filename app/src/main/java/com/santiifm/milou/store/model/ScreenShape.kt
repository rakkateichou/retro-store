package com.santiifm.milou.store.model

import com.santiifm.milou.core.platform.PlatformCatalog

/**
 * The shape a console's screenshots show at, width over height (two-screen handhelds: both screens, one over the
 * other).
 *
 * A TV console's picture filled a 4:3 television whatever its pixel count: the SNES's 256 x 224, the Genesis's
 * 320 x 224 and a PS2's 640 x 448 or PAL 640 x 512 all showed at 4:3, so a raw capture shown pixel for pixel looks
 * squashed or stretched. Its shots show at 4:3, or 16:9 when the capture is that wide (a widescreen game, a capture
 * already corrected). A handheld's pixels are square: its shots show at their own shape (the media index has DS and
 * 3DS shots of one screen and of both).
 */
object ScreenShape {
    private val HANDHELD = mapOf(
        "gb" to 160f / 144, "gbc" to 160f / 144, "gba" to 240f / 160, "psp" to 480f / 272, "psvita" to 960f / 544, "switch" to 1280f / 720,
        "nds" to 256f / 384, "n3ds" to 400f / 480, "gamegear" to 160f / 144, "ngp" to 160f / 152, "ngpc" to 160f / 152,
        "wonderswan" to 224f / 144, "wonderswancolor" to 224f / 144, "lynx" to 160f / 102,
    )

    const val TV = 4f / 3
    const val WIDE = 16f / 9

    private fun platform(consoleId: String) = PlatformCatalog.forConsole(consoleId)?.id

    /** Whether [consoleId] is a handheld (its shots have square pixels). */
    fun handheld(consoleId: String): Boolean = platform(consoleId) in HANDHELD

    /** The shape a shot is expected to have before it has loaded: a handheld's screen, or a television's 4:3. */
    fun of(consoleId: String): Float = if (consoleId == "steam") WIDE else platform(consoleId)?.let { HANDHELD[it] } ?: TV

    /** The shape a [w] x [h] px shot of [consoleId] shows at. */
    fun shot(consoleId: String, w: Int, h: Int): Float {
        if (w <= 0 || h <= 0) return of(consoleId)
        val own = w.toFloat() / h
        if (consoleId == "steam" || handheld(consoleId)) return own
        // Between 4:3 and 16:9 (1.56): the wider one. A PS2 capture at 640 x 224 (one field) is still 4:3.
        return if (own >= (TV + WIDE) / 2 && own < 2.2f) WIDE else TV
    }
}
