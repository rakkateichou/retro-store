package com.santiifm.milou.core.library

import java.util.Locale

/**
 * Milou r: which files in a console's library folder are games (pure Kotlin).
 *
 * Emulators keep their own files in the ROM folders on the Thor: Azahar's whole user folder is `ROMs/n3ds/` (`nand/`,
 * `sdmc/`, save states in `states/`), PPSSPP's memory stick is `ROMs/psp/PSP/`, and melonDS writes
 * `WarioWare - D.I.Y. (USA).sav` and `.ml1` next to the `.nds`. Counted as library files, a save state named after a
 * game kept that game "in library" after the game itself was gone. So a file counts only when it has one of its platform's ROM extensions, and a save,
 * save state, cheat or patch never counts ([isSaveOrState] wins).
 *
 * The extensions are ES-DE's for Android (`resources/systems/android/es_systems.xml`, the ES-DE project), by ES-DE
 * platform folder, plus `.m3u` everywhere and the `.dpt` stubs Cocoon launches Vita3K games from. Only the app's own
 * platforms are listed: a folder without a list (one of ES-DE's many others a console is mapped to, `lynx`, `3do`, or
 * a folder of the owner's own) takes any file that isn't a save or plainly not a game ([NOT_GAMES]), so a removal
 * there takes only the catalog's kinds of file (RemovalInput.titleExtensions).
 */
object RomExtensions {
    /** ES-DE's extensions for Android, by platform folder, in lower case without the dot. */
    private val BY_PLATFORM: Map<String, Set<String>> = mapOf(
        "atari2600" to "7z a26 bin zip",
        "dos" to "7z bat com conf cue dosz exe img iso zip bin gz rar",
        // ES-DE shortcuts and the original My Abandonware PC installers and archives kept in this folder.
        "windows" to "amazon desktop epic gog pcgame steam 7z bin exe gz img iso msi rar zip",
        "dreamcast" to "7z cdi chd cue dat elf gdi iso lst m3u zip",
        "gamegear" to "68k 7z bin bms chd col cue gen gg iso m3u md mdx rom sg sgd smd sms zip",
        "gb" to "7z bs cgb dmg gb gbc gbx sfc sgb smc zip",
        "gba" to "7z agb bin cgb dmg gb gba gbc gbx sgb zip",
        "gbc" to "7z bs cgb dmg gb gbc gbx sfc sgb smc zip",
        "gc" to "7z ciso dff dol elf gcm gcz iso json m3u rvz tgc wad wbfs wia zip",
        "genesis" to "32x 68k 7z bin bms chd cue gen gg iso m3u md mdx sg sgd smd sms zip",
        "mastersystem" to "68k 7z bin bms chd col cue gen gg iso m3u md mdx rom sg sgd smd sms zip",
        "megadrive" to "32x 68k 7z bin bms chd cue gen gg iso m3u md mdx sg sgd smd sms zip",
        "n3ds" to "3ds 3dsx 7z app axf cci cxi elf z3dsx zcci zcxi zip",
        "n64" to "7z app bin d64 n64 ndd u1 v64 z64 zip",
        "nds" to "7z app bin dsi ids nds zip",
        "nes" to "3dsen 7z fds nes unf unif zip",
        "ngp" to "7z ngc ngp ngpc npc zip",
        "ngpc" to "7z ngc ngp ngpc npc zip",
        "pcengine" to "7z ccd chd cue img iso m3u pce rom sgx toc zip",
        "pcenginecd" to "7z bin ccd chd cue img iso m3u pce sgx toc zip",
        "ps2" to "bin chd ciso cso dump elf gz img iso isz m3u mdf ngr nrg",
        "psp" to "7z chd cso elf iso pbp prx zip",
        "psvita" to "psvita dpt",
        "psx" to "7z bin cbn ccd chd cue ecm exe img iso m3u mdf mds minipsf pbp psexe psf toc z zip znx",
        "saturn" to "7z bin ccd chd cue iso m3u mds toc zip",
        "sega32x" to "32x 68k 7z bin chd cue gen iso m3u md smd sms zip",
        "segacd" to "68k 7z bin bms chd cue gen gg iso m3u md mdx sg sgd smd sms zip",
        "snes" to "7z bin bml bs bsx dx2 fig gd3 gd7 mgd sfc smc st swc zip",
        "switch" to "nca nro nso nsp xci",
        "virtualboy" to "7z bin vb vboy zip",
        "wii" to "7z ciso dff dol elf gcm gcz iso json m3u rvz tgc wad wbfs wia zip",
        "wonderswan" to "7z pc2 ws zip",
        "wonderswancolor" to "7z pc2 ws wsc zip",
    ).mapValues { (_, list) -> list.split(' ').toSet() + "m3u" }

    /**
     * Saves, save states, memory cards, cheats and soft patches, as emulators name them after the game: `.sav .srm`,
     * melonDS `.ml1`-`.ml9`, mGBA `.ss0`-`.ss9`, RetroArch `.state`, `.state1`, `.state.auto`, DeSmuME `.dsv .dss`,
     * `.sps`, Azahar `.cst`, PPSSPP `.ppst`, memory cards `.mcr .mcd .mc .gci`, `.cht`, `.ips .bps .ups .xdelta`; and
     * the cartridge saves of consoles beyond the lists: `.eep .sra .fla .mpk` (N64, Lynx), `.rtc` (Game Boy clocks),
     * `.brm .bkr` (Sega CD, Genesis), MAME's `.nv .hi`.
     */
    private val SAVE_OR_STATE = Regex(
        """\.(sav|srm|ml[1-9]|ss[0-9]|state\w*|state\.auto|dsv|dss|sps|cst|ppst|mcr|mcd|mc|gci|cht|ips|bps|ups|xdelta|eep|sra|fla|mpk|rtc|brm|bkr|nv|hi)$"""
    )

    /** In a folder without a list: files that are plainly not games (what the scanner used to skip, but saves). */
    private val NOT_GAMES = setOf("txt", "nfo", "xml", "png", "jpg", "jpeg", "webp", "cfg", "ini", "tmp", "log")

    /** The ROM extensions of an ES-DE platform folder, or null when it isn't one of the listed ones. */
    fun of(platformId: String): Set<String>? = BY_PLATFORM[platformId.lowercase(Locale.ROOT)]

    /** A save, save state, memory card, cheat or patch: never a game, and never deleted with one. */
    fun isSaveOrState(fileName: String): Boolean = SAVE_OR_STATE.containsMatchIn(fileName.lowercase(Locale.ROOT))

    /** Whether [fileName] is a game file (ROM, disc image, playlist) in the library folder of [platformId]. */
    fun isRom(platformId: String, fileName: String): Boolean {
        if (isSaveOrState(fileName)) return false
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (ext.isEmpty() || fileName.startsWith(".")) return false
        val known = of(platformId) ?: return ext !in NOT_GAMES
        return ext in known
    }
}
