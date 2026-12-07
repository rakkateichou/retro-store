package com.santiifm.milou.store.model

import com.santiifm.milou.core.platform.PlatformCatalog
import com.santiifm.milou.store.stage3d.KitFormat
import com.santiifm.milou.store.stage3d.KitFormats

/**
 * The physical object a console's games are on the shelves (the 3D kit's formats, by library platform): a PSP game is
 * a UMD case, a SNES game a cartridge. Consoles the kit has no object for get the generic keep case.
 */
object ObjectFormat {
    private val BY_PLATFORM = mapOf(
        "psp" to KitFormats.PSP, "psx" to KitFormats.PS1, "ps2" to KitFormats.PS2, "gc" to KitFormats.GC,
        "dreamcast" to KitFormats.DC, "segacd" to KitFormats.SCD, "nds" to KitFormats.NDS, "n3ds" to KitFormats.N3DS,
        "psvita" to KitFormats.VITA, "snes" to KitFormats.SNES, "nes" to KitFormats.NES, "n64" to KitFormats.N64,
        "genesis" to KitFormats.MD, "gba" to KitFormats.GBA, "gb" to KitFormats.GB, "gbc" to KitFormats.GBC,
        "mastersystem" to KitFormats.SMS, "wii" to KitFormats.WII, "saturn" to KitFormats.SAT,
        "pcengine" to KitFormats.PCE, "pcenginecd" to KitFormats.PCECD, "gamegear" to KitFormats.GG,
        "switch" to KitFormats.NSW, "dos" to KitFormats.PC, "windows" to KitFormats.PC,
    )

    fun of(consoleId: String): KitFormat =
        if (consoleId == "steam") KitFormats.PC
        else PlatformCatalog.forConsole(consoleId)?.let { BY_PLATFORM[it.id] } ?: KitFormats.GENERIC

    /** Pixel-art consoles: their screenshots scale without smoothing (the mockup's PIXEL set, plus the Game Boys). */
    fun of(item: StoreItem, facts: GameMeta): KitFormat {
        val base = of(item.consoleId)
        return if (base == KitFormats.PC && PcMedia.floppy(item.parts.full, facts)) KitFormats.PC_FLOPPY else base
    }

    fun isPixelArt(consoleId: String): Boolean =
        PlatformCatalog.forConsole(consoleId)?.id in setOf("snes", "nes", "gba", "gb", "gbc", "genesis", "mastersystem", "nds", "gamegear", "pcengine", "pcenginecd")

    /** The console's short name for small labels ("PSP", "SNES"), or its id's last word. */
    fun shortName(consoleId: String): String =
        PlatformCatalog.forConsole(consoleId)?.shortName ?: consoleId.substringAfterLast('_').uppercase()

    /** The console's name for eyebrows ("PlayStation Portable"). */
    fun displayName(consoleId: String): String =
        PlatformCatalog.forConsole(consoleId)?.displayName ?: consoleId.substringAfterLast('_').replaceFirstChar { it.uppercase() }

    /** The ES-DE folder the console's games go to ("psp"), for "ROMs/psp". */
    fun folder(consoleId: String): String? = PlatformCatalog.forConsole(consoleId)?.id
}
