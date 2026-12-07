package com.santiifm.milou.store.stage3d

import com.santiifm.milou.store.stage3d.kit.CartKind
import com.santiifm.milou.store.stage3d.kit.KitShapes
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** How an object is built (d-kit.js FMT `kind`): a keep case, a CD jewel case or a loose cartridge. */
enum class ObjectKind { KEEP, JEWEL, CART, BOX }

/** What a case holds (d-kit.js FMT `med`). */
enum class MediumKind { DISC, UMD, CARD, NONE }

/** The colour of a disc's data side (d-kit.js FMT `data`, d-kit.css `.d3-ddat.d-*`): its base and its sheen. */
enum class DiscData(val argb: Int, val sheen: IntArray, val hub: Int, val gdRing: Boolean = false) {
    // The sheen: two spectral bands across the disc, as the light catches its data (the print is a conic gradient;
    // [DiscSheen] turns it with the light).
    BLACK(0xFF1A1A1E.toInt(), bands(0xFF0B0B0E.toInt(), 0xFF3A2440.toInt(), 0xFF3A3424.toInt(), 0xFF1E3A34.toInt(), 0xFF22304A.toInt(), 0xFF34264A.toInt()), 0xFF4A4B52.toInt()),
    BLUE(0xFF3A4A86.toInt(), bands(0xFF2A3592.toInt(), 0xFF8B5FD6.toInt(), 0xFF5F8BEB.toInt(), 0xFF4FD0D6.toInt(), 0xFF6F7FE0.toInt(), 0xFFB06FD6.toInt()), 0xFF9AA1C4.toInt()),
    SILVER(0xFFC4C8D0.toInt(), bands(0xFFD6DBE2.toInt(), 0xFFFF9AB0.toInt(), 0xFFFFD877.toInt(), 0xFF97F0B8.toInt(), 0xFF86CCFF.toInt(), 0xFFB894FF.toInt()), 0xFFCFD3DA.toInt()),
    GD(0xFF9DA3AE.toInt(), bands(0xFFC9CED6.toInt(), 0xFFF094A8.toInt(), 0xFFF0CC74.toInt(), 0xFF92E2B0.toInt(), 0xFF84C2F0.toInt(), 0xFFAE90F0.toInt()), 0xFFCFD3DA.toInt(), gdRing = true),
}

/** A disc's sheen round its data side: its [base], then a band of the spectrum ([spectrum]), twice, opposite. */
private fun bands(base: Int, vararg spectrum: Int): IntArray {
    val half = intArrayOf(base, base, base) + spectrum + intArrayOf(base, base)
    return half + half
}

/**
 * A game card (d-kit.js `buildCard`, `SHAPES.CARD`; PS Vita from research/vita.md): its size in mm [w] x [h] x [t],
 * the label on its front ([label]: x, y, w, h in mm, the box art's crop and the download fill), the grip lines above
 * it ([grip], or null), the gold contacts on its back ([pins] of them along the bottom), and the shell colours.
 */
enum class CardKind(
    val w: Float, val h: Float, val t: Float,
    val label: FloatArray, val grip: FloatArray?, val pins: Int,
    val top: Int, val bottom: Int,
) {
    FLOPPY(90f, 94f, 3.3f, floatArrayOf(5f, 40f, 80f, 47f), null, 0, 0xFF363941.toInt(), 0xFF22262A.toInt()),
    DS(35f, 33f, 3.8f, floatArrayOf(2f, 7.5f, 31f, 24f), floatArrayOf(3f, 1.4f, 26f, 4f), 8, 0xFF4C4D55.toInt(), 0xFF2C2D33.toInt()),
    N3DS(35f, 33f, 3.8f, floatArrayOf(2f, 7.5f, 31f, 24f), floatArrayOf(3f, 1.4f, 26f, 4f), 8, 0xFF3C3D44.toInt(), 0xFF1F2025.toInt()),

    /** PS Vita: about 22 x 30 mm, an SD-card-like outline with one chamfered corner (size, corner, thickness unverified). */
    VITA(22f, 30f, 2f, floatArrayOf(1.5f, 6f, 19f, 22f), null, 9, 0xFF2E3036.toInt(), 0xFF1A1B1F.toInt()),

    /**
     * PC Engine HuCard / TurboChip: a credit-card-like 53 x 84 x 2 mm card (ConsoleMods' table), stood up with its
     * contacts along the bottom, the label over most of its face. Its white plastic and the label's size are a first
     * guess (unverified).
     */
    HUCARD(53f, 84f, 2f, floatArrayOf(3f, 3f, 47f, 66f), null, 38, 0xFFEDEBE6.toInt(), 0xFFD2CFC8.toInt()),

    /**
     * Nintendo Switch: the game card, 21 x 31 x 3.3 mm (Wikipedia), dark grey, the label over most of its face and a
     * chamfered corner as an SD card's (which corner, and the label's size, unverified).
     */
    SWITCH(21f, 31f, 3.3f, floatArrayOf(1.5f, 5f, 18f, 24f), null, 17, 0xFF34353B.toInt(), 0xFF1D1E22.toInt()),
}

/**
 * One physical format of the kit (d-kit.js FMT, millimetres): its outside [w] x [h] x [d], shell colour, corner
 * radius, medium, the word printed on its spine and back, and how the box art is cropped for the medium's label
 * ([cropZoom] over CSS `cover`, [cropX] / [cropY] as background-position fractions). [light]: white plastic (3DS),
 * whose inside is lit grey; [card]: which game card a CARD case holds; [cart]: a cartridge's outline and face.
 */
data class KitFormat(
    val key: String,
    val kind: ObjectKind,
    val w: Float,
    val h: Float,
    val d: Float,
    val shell: Int,
    val radius: Float,
    val medium: MediumKind,
    val discMm: Float = 0f,
    val data: DiscData = DiscData.SILVER,
    val band: String,
    val cropZoom: Float = 1f,
    val cropX: Float = 0.5f,
    val cropY: Float = 0.5f,
    val light: Boolean = false,
    val card: CardKind? = null,
    val cart: CartKind? = null,
) {
    /** dp per mm when the object fits inside [boxW] x [boxH] dp (d-kit.js `D3.px({fit})`). */
    fun fit(boxW: Float, boxH: Float): Float = min(boxW / w, boxH / h)

    /** dp per mm for a front [heightDp] tall (d-kit.js `D3.px({h})`). */
    fun forHeight(heightDp: Float): Float = heightDp / h

    /**
     * dp per mm on a mixed shelf whose PS2 case is [caseH] dp tall (d-kit.js `D3.px({mix})`): smaller formats shrink
     * less than in reality (190 / their longer side, to the power .45), so a GBA cartridge stays recognisable next to
     * a DVD case, and a cartridge's label never prints smaller than a third of [caseH].
     */
    fun mix(caseH: Float): Float {
        val p = (caseH / 190f) * (190f / max(w, h)).pow(0.45f)
        val label = cart?.label ?: return p
        return max(p, caseH * 0.33f / label[3])
    }

    /** The object's size in dp at [px] dp per mm (d-kit.js `D3.dims`: depth at least 2.5 dp). */
    fun dims(px: Float) = Dims(w * px, h * px, max(2.5f, d * px), px)

    /** The medium's width in mm (d-kit.js `medSize()`, for the shadow it casts on the tray floor). */
    val mediumMm: Float
        get() = when (medium) {
            MediumKind.DISC -> discMm
            MediumKind.UMD -> KitShapes.UMD_W
            MediumKind.CARD -> (card ?: CardKind.DS).w
            MediumKind.NONE -> 0f
        }

    data class Dims(val w: Float, val h: Float, val d: Float, val px: Float)
}

/**
 * The kit's formats: d-kit.js FMT's keep and jewel cases with their media and its cartridges, plus the ones the
 * mockup doesn't have: PS Vita (research/vita.md), Sega CD (a CD jewel case, as PS1 and Dreamcast), Wii, Saturn, the
 * PC Engine's HuCard case, and the Game Boy, Game Boy Color, Master System and Game Gear cartridges.
 */
object KitFormats {
    /** The word a cartridge's placeholder would print (cartridges print no band: d-kit's label is title only). */
    private const val CART_BAND = "CARTRIDGE"

    val PSP = KitFormat("PSP", ObjectKind.KEEP, 105f, 180f, 14f, 0xFF22242B.toInt(), 4f, MediumKind.UMD,
        band = "UMD", cropZoom = 1.3f, cropX = .5f, cropY = .64f)
    val PS1 = KitFormat("PS1", ObjectKind.JEWEL, 142f, 125f, 10f, 0xFF0B0B0D.toInt(), 0f, MediumKind.DISC, 120f,
        DiscData.BLACK, "CD-ROM", 1.32f, .96f, .46f)
    val PS2 = KitFormat("PS2", ObjectKind.KEEP, 135f, 190f, 14f, 0xFF0C0C0F.toInt(), 5f, MediumKind.DISC, 120f,
        DiscData.BLUE, "DVD-ROM", 1.16f, .5f, .64f)
    val GC = KitFormat("GC", ObjectKind.KEEP, 135f, 190f, 14f, 0xFF0E0E12.toInt(), 5f, MediumKind.DISC, 80f,
        DiscData.SILVER, "DISC", 1.16f, .5f, .66f)
    val DC = KitFormat("DC", ObjectKind.JEWEL, 142f, 125f, 10f, 0xFF17181C.toInt(), 0f, MediumKind.DISC, 120f,
        DiscData.GD, "DISC", 1.3f, .96f, .5f)

    /**
     * Sega CD (not in the mockup): a standard CD jewel case with a silver CD. The label crop keeps the top banner of
     * the box scans off the disc (a first guess, for the owner to look at in the kit viewer).
     */
    val SCD = KitFormat("SCD", ObjectKind.JEWEL, 142f, 125f, 10f, 0xFF121317.toInt(), 0f, MediumKind.DISC, 120f,
        DiscData.SILVER, "CD-ROM", 1.3f, .5f, .62f)

    // The DS/3DS box scans are 1.11:1, so the case is a little wider than tall (137 x 124).
    val NDS = KitFormat("NDS", ObjectKind.KEEP, 137f, 124f, 14f, 0xFF2C2E35.toInt(), 5f, MediumKind.CARD,
        band = "GAME CARD", cropZoom = 1.3f, cropX = .96f, cropY = .40f, card = CardKind.DS)
    val N3DS = KitFormat("3DS", ObjectKind.KEEP, 137f, 124f, 14f, 0xFFE6E8EB.toInt(), 5f, MediumKind.CARD,
        band = "GAME CARD", cropZoom = 1.22f, cropX = .5f, cropY = .34f, light = true, card = CardKind.N3DS)

    /**
     * PS Vita (research/vita.md): a small keep case, 105 x 135 x 12 mm, in translucent blue plastic (drawn opaque:
     * the mockup's rgba(30, 79, 156, .82) over the dark room), with a 22 x 30 mm card. Dimensions, tint and crop are
     * unverified; the owner looks at it in the kit viewer.
     */
    val VITA = KitFormat("VITA", ObjectKind.KEEP, 105f, 135f, 12f, 0xFF1B4382.toInt(), 4f, MediumKind.CARD,
        band = "GAME CARD", cropZoom = 1.25f, cropX = .5f, cropY = .40f, card = CardKind.VITA)
    // The Steam capsule sits in a charcoal PC keep case with room for its printed header and catalogue strip.
    val PC = KitFormat("PC", ObjectKind.KEEP, 135f, 222f, 17f, 0xFF303D49.toInt(), 3f, MediumKind.DISC,
        discMm = 120f, band = "PC", cropZoom = 1.1f)
    // A two-piece paperboard carton. The 190 × 241 mm face follows the 1990 Monkey Island DOS box.
    val PC_FLOPPY = KitFormat("PC-FD", ObjectKind.BOX, 190f, 241f, 42f, 0xFFCFB38A.toInt(), 0f,
        MediumKind.CARD, band = "PC", card = CardKind.FLOPPY)
    val GENERIC = KitFormat("X", ObjectKind.KEEP, 135f, 190f, 14f, 0xFF111114.toInt(), 5f, MediumKind.DISC, 120f,
        DiscData.SILVER, "DISC", 1.1f, .5f, .5f)

    // Cartridges (d-kit.js FMT; crop: the label's crop leans to the top of the box, where the game's logo is).
    val SNES = KitFormat("SNES", ObjectKind.CART, 135f, 105f, 20f, 0xFF8F8D97.toInt(), 0f, MediumKind.NONE,
        band = CART_BAND, cropZoom = 1.08f, cropX = .5f, cropY = .22f, cart = CartKind.SNES)
    val NES = KitFormat("NES", ObjectKind.CART, 120f, 133f, 17f, 0xFFA4A4A7.toInt(), 0f, MediumKind.NONE,
        band = CART_BAND, cropZoom = 1f, cropX = .5f, cropY = .04f, cart = CartKind.NES)
    val N64 = KitFormat("N64", ObjectKind.CART, 116f, 75f, 18f, 0xFF76787E.toInt(), 0f, MediumKind.NONE,
        band = CART_BAND, cropZoom = 1f, cropX = .5f, cropY = .64f, cart = CartKind.N64)
    val MD = KitFormat("MD", ObjectKind.CART, 110f, 135f, 17f, 0xFF161618.toInt(), 0f, MediumKind.NONE,
        band = CART_BAND, cropZoom = 1.22f, cropX = .96f, cropY = .44f, cart = CartKind.MD)
    val GBA = KitFormat("GBA", ObjectKind.CART, 57f, 35f, 8f, 0xFF5E5F69.toInt(), 0f, MediumKind.NONE,
        band = CART_BAND, cropZoom = 1.14f, cropX = 1f, cropY = .05f, cart = CartKind.GBA)

    /**
     * Game Boy (not in the mockup): the grey Game Pak, 57 x 65.5 x 7.5 mm, the power lock's notch in its top right
     * corner. Size from Wikipedia ("Game Boy Game Pak"); the face, colour and crop are a first guess (unverified).
     */
    val GB = KitFormat("GB", ObjectKind.CART, 57f, 65.5f, 7.5f, 0xFFA3A2A8.toInt(), 0f, MediumKind.NONE,
        band = CART_BAND, cropZoom = 1.1f, cropX = .5f, cropY = .4f, cart = CartKind.GB)

    /**
     * Game Boy Color (not in the mockup): the Game Pak in the black of most colour games (the dual-mode ones, which
     * keep the notch; the clear Color-only ones have none). Unverified, as [GB].
     */
    val GBC = KitFormat("GBC", ObjectKind.CART, 57f, 65.5f, 7.5f, 0xFF232428.toInt(), 0f, MediumKind.NONE,
        band = CART_BAND, cropZoom = 1.1f, cropX = .5f, cropY = .4f, cart = CartKind.GB)

    /**
     * Master System (not in the mockup): a wide black cartridge, 108 x 69 x 16 mm (ConsoleMods' table, one source),
     * the label on its upper part. Face and crop are a first guess (unverified).
     */
    val SMS = KitFormat("SMS", ObjectKind.CART, 108f, 69f, 16f, 0xFF19191B.toInt(), 0f, MediumKind.NONE,
        band = CART_BAND, cart = CartKind.SMS)

    /**
     * Wii (not in the mockup): the white DVD-size keep case, 135 x 190 x 14 mm, with a 12 cm silver disc. The libretro
     * box scans are 0.71:1, the keep case's front.
     */
    val WII = KitFormat("WII", ObjectKind.KEEP, 135f, 190f, 14f, 0xFFF1F2F4.toInt(), 5f, MediumKind.DISC, 120f,
        DiscData.SILVER, "Wii", 1.16f, .5f, .64f, light = true)

    /**
     * Saturn (not in the mockup): the North American long box, a tall black jewel-style case with a silver CD. Sized
     * from its box scans (0.59:1, USA; Europe's are 0.65, Japan's square jewel cases about 1) at the jewel case's 142 mm
     * width less a little: 140 x 237 x 14 mm, unverified against a real case.
     */
    val SAT = KitFormat("SAT", ObjectKind.JEWEL, 140f, 237f, 14f, 0xFF101113.toInt(), 0f, MediumKind.DISC, 120f,
        DiscData.SILVER, "CD-ROM", 1.3f, .5f, .5f)

    /**
     * PC Engine / TurboGrafx-16 (not in the mockup): a HuCard ([CardKind.HUCARD]) in a CD-jewel-size clamshell, as the
     * TurboChips and the Japanese HuCards came (their box scans are square, as a jewel case's insert). Unverified.
     */
    val PCE = KitFormat("PCE", ObjectKind.JEWEL, 142f, 125f, 10f, 0xFF141518.toInt(), 0f, MediumKind.CARD,
        band = "HuCARD", cropZoom = 1.2f, cropX = .5f, cropY = .4f, card = CardKind.HUCARD)

    /**
     * PC Engine CD / TurboGrafx-CD (not in the mockup): the CD-ROM² games came in standard CD jewel cases (their box
     * scans are the jewel case's square insert; the American TurboGrafx-CD cases were larger, and fewer), with a silver
     * CD. Crop as the Sega CD's, a first guess (unverified).
     */
    val PCECD = KitFormat("PCECD", ObjectKind.JEWEL, 142f, 125f, 10f, 0xFF131417.toInt(), 0f, MediumKind.DISC, 120f,
        DiscData.SILVER, "CD-ROM²", 1.3f, .5f, .6f)

    /**
     * Game Gear (not in the mockup): the black cartridge, about 68 x 53 x 8.5 mm, its label over the upper part of the
     * face and grip lines below it. Size, face and crop are a first guess (unverified).
     */
    val GG = KitFormat("GG", ObjectKind.CART, 68f, 53f, 8.5f, 0xFF1A1A1D.toInt(), 0f, MediumKind.NONE,
        band = CART_BAND, cropZoom = 1.1f, cropX = .5f, cropY = .35f, cart = CartKind.GG)

    /**
     * Nintendo Switch (not in the mockup): the red keep case, 105 x 170 x 11 mm, with its game card
     * ([CardKind.SWITCH]); LaunchBox's box fronts are its shape (0.62). Depth, red and crop unverified.
     */
    val NSW = KitFormat("NSW", ObjectKind.KEEP, 105f, 170f, 11f, 0xFFB8141C.toInt(), 4f, MediumKind.CARD,
        band = "GAME CARD", cropZoom = 1.25f, cropX = .5f, cropY = .5f, card = CardKind.SWITCH)

    val CASES = listOf(PSP, PS1, PS2, GC, DC, SCD, NDS, N3DS, VITA, WII, SAT, PCE, PCECD, NSW, PC, PC_FLOPPY, GENERIC)
    val CARTS = listOf(SNES, NES, N64, MD, GBA, GB, GBC, SMS, GG)
    val ALL = CASES + CARTS

    fun of(key: String?): KitFormat = ALL.firstOrNull { it.key == key } ?: GENERIC
}
