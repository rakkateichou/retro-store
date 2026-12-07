package com.santiifm.milou.core.platform

/** How a downloaded archive should end up in the library. */
enum class ArchivePolicy {
    /** Unpack it: the platform's emulators can't read archives (disc systems, 3DS, PSP...). */
    EXTRACT,
    /** Keep a .zip as it is when it holds a single ROM: RetroArch and most standalone emulators read zips. */
    KEEP_ZIP,
    /**
     * Nothing goes into the platform's folder: the emulator installs the download into its own storage (PS Vita:
     * Vita3K installs a PKG with its licence), and the folder gets only a stub the frontend launches it by.
     */
    EMULATOR_INSTALL,
}

/**
 * A folder of an ES-DE style ROM library (`ROMs/<id>/`). The ids are ES-DE's, which Cocoon uses for its platforms
 * too (with `genesis` rather than `megadrive`).
 */
data class Platform(
    /** ES-DE / Cocoon platform id, which is also the folder name under the ROMs root. */
    val id: String,
    val displayName: String,
    /** libretro-thumbnails system name ("Nintendo - Game Boy Advance"), null when there is none. */
    val libretroSystem: String?,
    val archivePolicy: ArchivePolicy,
    /** Disc-based: multi-disc games get an .m3u playlist. */
    val discBased: Boolean = false,
    /** Short label for placeholders ("GBA"). */
    val shortName: String = id.uppercase(),
)

object PlatformCatalog {
    val GB = Platform("gb", "Game Boy", "Nintendo - Game Boy", ArchivePolicy.KEEP_ZIP, shortName = "GB")
    val GBC = Platform("gbc", "Game Boy Color", "Nintendo - Game Boy Color", ArchivePolicy.KEEP_ZIP, shortName = "GBC")
    val GBA = Platform("gba", "Game Boy Advance", "Nintendo - Game Boy Advance", ArchivePolicy.KEEP_ZIP, shortName = "GBA")
    val NES = Platform("nes", "Nintendo Entertainment System", "Nintendo - Nintendo Entertainment System", ArchivePolicy.KEEP_ZIP, shortName = "NES")
    val SNES = Platform("snes", "Super Nintendo", "Nintendo - Super Nintendo Entertainment System", ArchivePolicy.KEEP_ZIP, shortName = "SNES")
    val N64 = Platform("n64", "Nintendo 64", "Nintendo - Nintendo 64", ArchivePolicy.EXTRACT, shortName = "N64")
    val NDS = Platform("nds", "Nintendo DS", "Nintendo - Nintendo DS", ArchivePolicy.EXTRACT, shortName = "NDS")
    val N3DS = Platform("n3ds", "Nintendo 3DS", "Nintendo - Nintendo 3DS", ArchivePolicy.EXTRACT, shortName = "3DS")
    val GC = Platform("gc", "GameCube", "Nintendo - GameCube", ArchivePolicy.EXTRACT, discBased = true, shortName = "GC")
    val WII = Platform("wii", "Wii", "Nintendo - Wii", ArchivePolicy.EXTRACT, discBased = true, shortName = "WII")
    val SWITCH = Platform("switch", "Nintendo Switch", null, ArchivePolicy.EXTRACT, shortName = "NSW")
    val PSX = Platform("psx", "PlayStation", "Sony - PlayStation", ArchivePolicy.EXTRACT, discBased = true, shortName = "PS1")
    val PS2 = Platform("ps2", "PlayStation 2", "Sony - PlayStation 2", ArchivePolicy.EXTRACT, discBased = true, shortName = "PS2")
    val PSP = Platform("psp", "PlayStation Portable", "Sony - PlayStation Portable", ArchivePolicy.EXTRACT, shortName = "PSP")
    val MASTER_SYSTEM = Platform("mastersystem", "Master System", "Sega - Master System - Mark III", ArchivePolicy.KEEP_ZIP, shortName = "SMS")
    val GENESIS = Platform("genesis", "Genesis / Mega Drive", "Sega - Mega Drive - Genesis", ArchivePolicy.KEEP_ZIP, shortName = "MD")
    val GAME_GEAR = Platform("gamegear", "Game Gear", "Sega - Game Gear", ArchivePolicy.KEEP_ZIP, shortName = "GG")
    val SEGA_CD = Platform("segacd", "Sega CD", "Sega - Mega-CD - Sega CD", ArchivePolicy.EXTRACT, discBased = true, shortName = "SCD")
    val SEGA_32X = Platform("sega32x", "Sega 32X", "Sega - 32X", ArchivePolicy.KEEP_ZIP, shortName = "32X")
    val SATURN = Platform("saturn", "Saturn", "Sega - Saturn", ArchivePolicy.EXTRACT, discBased = true, shortName = "SAT")
    val DREAMCAST = Platform("dreamcast", "Dreamcast", "Sega - Dreamcast", ArchivePolicy.EXTRACT, discBased = true, shortName = "DC")
    val PC_ENGINE = Platform("pcengine", "PC Engine / TurboGrafx-16", "NEC - PC Engine - TurboGrafx 16", ArchivePolicy.KEEP_ZIP, shortName = "PCE")
    /** The CD-ROM² games: a folder of their own in ES-DE (and Cocoon), discs that need the System Card BIOS. */
    val PC_ENGINE_CD = Platform("pcenginecd", "PC Engine CD / TurboGrafx-CD", "NEC - PC Engine CD - TurboGrafx-CD", ArchivePolicy.EXTRACT, discBased = true, shortName = "PCE CD")
    val ATARI_2600 = Platform("atari2600", "Atari 2600", "Atari - 2600", ArchivePolicy.KEEP_ZIP, shortName = "2600")
    val NGP = Platform("ngp", "Neo Geo Pocket", "SNK - Neo Geo Pocket", ArchivePolicy.KEEP_ZIP, shortName = "NGP")
    val NGPC = Platform("ngpc", "Neo Geo Pocket Color", "SNK - Neo Geo Pocket Color", ArchivePolicy.KEEP_ZIP, shortName = "NGPC")
    val WONDERSWAN = Platform("wonderswan", "WonderSwan", "Bandai - WonderSwan", ArchivePolicy.KEEP_ZIP, shortName = "WS")
    val WONDERSWAN_COLOR = Platform("wonderswancolor", "WonderSwan Color", "Bandai - WonderSwan Color", ArchivePolicy.KEEP_ZIP, shortName = "WSC")
    val VIRTUAL_BOY = Platform("virtualboy", "Virtual Boy", "Nintendo - Virtual Boy", ArchivePolicy.KEEP_ZIP, shortName = "VB")
    /** Games are PKGs installed into Vita3K, launched from a `.dpt` stub in `ROMs/psvita` (research/vita.md). */
    val PSVITA = Platform("psvita", "PlayStation Vita", "Sony - PlayStation Vita", ArchivePolicy.EMULATOR_INSTALL, shortName = "VITA")

    val DOS = Platform("dos", "MS-DOS", "DOS", ArchivePolicy.KEEP_ZIP, shortName = "DOS")
    val WINDOWS = Platform("windows", "Windows", null, ArchivePolicy.KEEP_ZIP, shortName = "WIN")

    val ALL = listOf(
        GB, GBC, GBA, NES, SNES, N64, NDS, N3DS, GC, WII, SWITCH, PSX, PS2, PSP, MASTER_SYSTEM, GENESIS, GAME_GEAR,
        SEGA_CD, SEGA_32X, SATURN, DREAMCAST, PC_ENGINE, PC_ENGINE_CD, ATARI_2600, NGP, NGPC, WONDERSWAN, WONDERSWAN_COLOR, VIRTUAL_BOY,
        PSVITA, DOS, WINDOWS,
    )
    private val BY_ID = ALL.associateBy { it.id }

    /** milou's console ids (consoles.json: `<manufacturer>_<console>`) for the consoles it ships with. */
    private val BY_CONSOLE_ID = mapOf(
        "abandonware_dos" to DOS, "abandonware_windows" to WINDOWS,
        "nintendo_gameboy" to GB,
        "nintendo_gameboy_color" to GBC,
        "nintendo_gameboy_advance" to GBA,
        "nintendo_nintendo_entertainment_system" to NES,
        "nintendo_super_nintendo_entertainment_system" to SNES,
        "nintendo_nintendo_64" to N64,
        "nintendo_nintendo_ds" to NDS,
        "nintendo_nintendo_3ds" to N3DS,
        "nintendo_gamecube" to GC,
        "sony_playstation" to PSX,
        "sony_playstation_2" to PS2,
        "sony_playstation_portable" to PSP,
        "sega_master_system" to MASTER_SYSTEM,
        "sega_genesis" to GENESIS,
        "sega_cd" to SEGA_CD,
        "sega_dreamcast" to DREAMCAST,
        "sony_playstation_vita" to PSVITA,
        // The fork's (consoles_r.json).
        "nintendo_wii" to WII,
        "nintendo_switch" to SWITCH,
        "sega_saturn" to SATURN,
        "sega_game_gear" to GAME_GEAR,
        "nec_pc_engine" to PC_ENGINE,
        "nec_pc_engine_cd" to PC_ENGINE_CD,
    )

    /**
     * Names people give consoles they add themselves, normalized (lowercase, letters and digits only), mapped to
     * platforms. Checked against the console's id without the manufacturer prefix and against its display name.
     */
    private val ALIASES: Map<String, Platform> = buildMap {
        fun add(p: Platform, vararg names: String) = names.forEach { put(it, p) }
        add(GB, "gameboy", "gb", "nintendogameboy")
        add(GBC, "gameboycolor", "gbc", "nintendogameboycolor")
        add(GBA, "gameboyadvance", "gba", "nintendogameboyadvance")
        add(NES, "nes", "nintendoentertainmentsystem", "famicom", "nintendonintendoentertainmentsystem")
        add(SNES, "snes", "supernintendo", "supernintendoentertainmentsystem", "superfamicom", "sfc")
        add(N64, "n64", "nintendo64")
        add(NDS, "nds", "ds", "nintendods")
        add(N3DS, "3ds", "n3ds", "nintendo3ds", "new3ds")
        add(GC, "gc", "gamecube", "ngc", "nintendogamecube")
        add(WII, "wii", "nintendowii")
        add(SWITCH, "switch", "nintendoswitch", "nsw")
        add(PSX, "psx", "ps1", "playstation", "playstation1", "sonyplaystation")
        add(PS2, "ps2", "playstation2", "sonyplaystation2")
        add(PSP, "psp", "playstationportable", "sonyplaystationportable")
        add(MASTER_SYSTEM, "mastersystem", "sms", "segamastersystem", "mark3", "markiii")
        add(GENESIS, "genesis", "megadrive", "md", "segagenesis", "segamegadrive", "megadrivegenesis")
        add(GAME_GEAR, "gamegear", "gg", "segagamegear")
        add(SEGA_CD, "segacd", "megacd", "cd", "scd")
        add(SEGA_32X, "32x", "sega32x")
        add(SATURN, "saturn", "segasaturn")
        add(DREAMCAST, "dreamcast", "dc", "segadreamcast")
        add(PC_ENGINE, "pcengine", "turbografx16", "tg16", "pce")
        add(PC_ENGINE_CD, "pcenginecd", "turbografxcd", "tgcd", "pcecd", "cdrom2", "supercdrom2", "turboduo")
        add(ATARI_2600, "atari2600", "2600")
        add(NGP, "neogeopocket", "ngp")
        add(NGPC, "neogeopocketcolor", "ngpc")
        add(WONDERSWAN, "wonderswan", "ws")
        add(WONDERSWAN_COLOR, "wonderswancolor", "wsc")
        add(VIRTUAL_BOY, "virtualboy", "vb")
        add(PSVITA, "psvita", "vita", "psv", "playstationvita", "sonyplaystationvita", "sonyvita")
    }

    fun byId(id: String): Platform? = BY_ID[id.lowercase()]

    /**
     * The library platform for a milou console, or null when there is none (e.g. the "proper romsets" packs).
     * [override] is a platform id the user picked for that console, which wins.
     */
    fun forConsole(consoleId: String, consoleName: String? = null, override: String? = null): Platform? {
        override?.let { o -> byId(o)?.let { return it } ?: return Platform(o, o, null, ArchivePolicy.EXTRACT) }
        BY_CONSOLE_ID[consoleId]?.let { return it }
        val withoutManufacturer = consoleId.substringAfter('_', consoleId)
        for (candidate in listOfNotNull(withoutManufacturer, consoleName, consoleId)) {
            ALIASES[normalize(candidate)]?.let { return it }
        }
        return null
    }

    private fun normalize(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    /**
     * Milou r: the LaunchBox Games Database's names (`<Platform>` in its Metadata.xml) of each library platform, by
     * platform id. The store's media index has one file per platform listed here, built from the games of these
     * LaunchBox platforms (`tools/media-index`, which compiles this file; the app fetches a console's file by its
     * platform's id). PSP minis are a platform of their own in LaunchBox. Another platform gets an index once its
     * LaunchBox name is added here.
     */
    val LAUNCHBOX: Map<String, List<String>> = mapOf(
        "gb" to listOf("Nintendo Game Boy"),
        "gbc" to listOf("Nintendo Game Boy Color"),
        "gba" to listOf("Nintendo Game Boy Advance"),
        "nes" to listOf("Nintendo Entertainment System"),
        "snes" to listOf("Super Nintendo Entertainment System"),
        "n64" to listOf("Nintendo 64"),
        "nds" to listOf("Nintendo DS"),
        "n3ds" to listOf("Nintendo 3DS"),
        "gc" to listOf("Nintendo GameCube"),
        "psx" to listOf("Sony Playstation"),
        "ps2" to listOf("Sony Playstation 2"),
        "psp" to listOf("Sony PSP", "Sony PSP Minis"),
        "psvita" to listOf("Sony Playstation Vita"),
        "mastersystem" to listOf("Sega Master System"),
        "genesis" to listOf("Sega Genesis"),
        "segacd" to listOf("Sega CD"),
        "dreamcast" to listOf("Sega Dreamcast"),
        "wii" to listOf("Nintendo Wii"),
        "saturn" to listOf("Sega Saturn"),
        "gamegear" to listOf("Sega Game Gear"),
        "pcengine" to listOf("NEC TurboGrafx-16"),
        "pcenginecd" to listOf("NEC TurboGrafx-CD"),
        "switch" to listOf("Nintendo Switch"),
    )

    /** The LaunchBox platforms of [platform] ([LAUNCHBOX]); empty when it has no media index. */
    fun launchBoxNames(platform: Platform): List<String> = LAUNCHBOX[platform.id].orEmpty()
}
