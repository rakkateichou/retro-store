package com.santiifm.milou.store.stage3d.stage

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import com.santiifm.milou.store.model.StoreSize
import com.santiifm.milou.store.stage.SceneTile
import com.santiifm.milou.store.stage3d.GameObject3d
import com.santiifm.milou.store.stage3d.PrintLayout
import com.santiifm.milou.store.stage3d.Tones
import com.santiifm.milou.store.state.ActionState
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Filament's Filmic tone mapper (Narkowicz's fit of ACES), which every pixel of a screen goes through, unlit ones too,
 * and its inverse: the stage's flat prints (text, the featured cards, the page's backdrop) are stored through
 * [inverse] and drawn with the gain [GAIN], so the screen shows the colours they were drawn in (white text stays
 * white, the dark room stays as dark as the mockup's).
 */
object Unfilm {
    private const val A = 2.51f
    private const val B = 0.03f
    private const val C = 2.43f
    private const val D = 0.59f
    private const val E = 0.14f

    fun filmic(x: Float): Float = x * (A * x + B) / (x * (C * x + D) + E)

    /** The linear value the tone mapper turns into [y] (0..1). */
    fun inverse(y: Float): Float {
        val v = y.coerceIn(0f, 1f)
        val a = A - v * C
        val b = B - v * D
        val c = -v * E
        return (-b + sqrt(b * b - 4 * a * c)) / (2 * a)
    }

    /** What a material multiplies an unfilmed print by: the inverse of white. */
    val GAIN: Float = inverse(1f)

    fun srgbToLinear(c: Float): Float = if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)

    fun linearToSrgb(c: Float): Float = if (c <= 0.0031308f) c * 12.92f else 1.055f * c.pow(1f / 2.4f) - 0.055f

    /** An sRGB channel (0..255) as an unlit print stores it. */
    val LUT: IntArray = IntArray(256) { v -> (linearToSrgb(inverse(srgbToLinear(v / 255f)) / GAIN) * 255f).roundToInt().coerceIn(0, 255) }

    /** An sRGB channel (0..255) as the screen shows a stored one (an SRGB8 texture, times [GAIN], tone mapped). */
    fun shown(stored: Int): Int =
        (linearToSrgb(filmic(srgbToLinear(stored / 255f) * GAIN).coerceIn(0f, 1f)) * 255f).roundToInt()

    /** [argb] (unpremultiplied) as stored. */
    fun pixel(argb: Int): Int =
        (argb and 0xFF000000.toInt()) or (LUT[(argb shr 16) and 0xFF] shl 16) or (LUT[(argb shr 8) and 0xFF] shl 8) or LUT[argb and 0xFF]

    /** Runs [bmp] (mutable, ARGB_8888) through [pixel], in place. */
    fun apply(bmp: Bitmap): Bitmap {
        val w = bmp.width
        val row = IntArray(w)
        for (y in 0 until bmp.height) {
            bmp.getPixels(row, 0, w, 0, y, w, 1)
            for (x in 0 until w) row[x] = pixel(row[x])
            bmp.setPixels(row, 0, w, 0, y, w, 1)
        }
        return bmp
    }

    /** A linear factor for a plain unlit colour [argb] (sRGB) at [alpha]: shown as [argb]. */
    fun factor(argb: Int, alpha: Float = ((argb ushr 24) and 0xFF) / 255f): FloatArray = floatArrayOf(
        inverse(srgbToLinear(((argb shr 16) and 0xFF) / 255f)),
        inverse(srgbToLinear(((argb shr 8) and 0xFF) / 255f)),
        inverse(srgbToLinear((argb and 0xFF) / 255f)),
        alpha,
    )
}

/**
 * The stage's flat prints, drawn with android.graphics.Canvas at [scale] pixels per dp (dir-d.css): the titles under
 * objects, a shelf's title, the focused game's caption, a console's cubby, a featured card, a page's backdrop. Each
 * has [PAD] dp of room round it for its text shadow; the caller places it that much up and left.
 */
object UiPrints {
    const val PAD = 6f

    const val TEXT = 0xFFF4F4F6.toInt()
    const val TEXT2 = 0xFFA9A9B2.toInt()
    const val ACCENT = 0xFFFFB547.toInt()
    private const val ON_ACCENT = 0xFF241500.toInt()
    private const val S2 = 0xFF17171B.toInt()
    private const val COUNT = 0xFF8E8E98.toInt()
    private const val TITLE = 0xADFFFFFF.toInt()

    private fun paint(sizeDp: Float, scale: Float, color: Int, weight: Int, shadow: Float = 6f): TextPaint =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = sizeDp * scale
            this.color = color
            typeface = Typeface.create(Typeface.DEFAULT, weight, false)
            if (shadow > 0f) setShadowLayer(shadow * scale / 2f, 0f, scale, 0xFF000000.toInt())
        }

    private fun layout(text: String, p: TextPaint, widthPx: Int, lines: Int): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, p, max(1, widthPx))
            .setMaxLines(lines)
            .setEllipsize(TextUtils.TruncateAt.END)
            .setLineSpacing(0f, 1f)
            .setIncludePad(false)
            .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE)
            .build() // line height follows the font: close to the mockup's at these sizes

    private fun canvasFor(wDp: Float, hDp: Float, scale: Float): Pair<Bitmap, Canvas> {
        val bmp = Bitmap.createBitmap(max(1, ceil((wDp + 2 * PAD) * scale).toInt()), max(1, ceil((hDp + 2 * PAD) * scale).toInt()), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.translate(PAD * scale, PAD * scale)
        return bmp to c
    }

    /** dir-d.css `.d-lab`: the title (13 dp, [ObjLabel.titleLines] lines at most) and the lines under it (12 dp). */
    fun label(l: ObjLabel, focused: Boolean, scale: Float): Bitmap {
        val wPx = (l.width * scale).toInt()
        val title = layout(l.title, paint(13f, scale, if (focused) TEXT else TEXT2, if (focused) 600 else 500), wPx, l.titleLines)
        val subs = l.sub.map { layout(it, paint(12f, scale, TEXT2, 400), wPx, 1) }
        val h = (title.height + subs.sumOf { it.height + (2 * scale).toInt() }) / scale
        val (bmp, c) = canvasFor(l.width, h, scale)
        title.draw(c)
        c.translate(0f, title.height.toFloat())
        for (s in subs) { c.translate(0f, 2 * scale); s.draw(c); c.translate(0f, s.height.toFloat()) }
        return Unfilm.apply(bmp)
    }

    /** The height in dp a label takes (for where it stands). */
    fun labelHeight(bmp: Bitmap, scale: Float): Float = bmp.height / scale - 2 * PAD

    /** dir-d.css `.d-rt`: a shelf's title (18 dp) and its count (13 dp), brighter on the focused shelf. */
    fun rowTitle(title: String, count: Int?, active: Boolean, scale: Float): Bitmap {
        val t = paint(18f, scale, if (active) TEXT else TITLE, 600, 8f)
        val n = paint(13f, scale, COUNT, 500, 8f)
        val tw = t.measureText(title)
        val countText = count?.toString()
        val nw = countText?.let { n.measureText(it) + 9 * scale } ?: 0f
        val (bmp, c) = canvasFor((tw + nw) / scale, 22f, scale)
        val base = 17f * scale
        c.drawText(title, 0f, base, t)
        if (countText != null) c.drawText(countText, tw + 9 * scale, base, n)
        return Unfilm.apply(bmp)
    }

    /** dir-d.css `.d-cap`: the focused game's title (14 dp, 600) and the line after it (13 dp), 380 dp at most. */
    fun caption(cap: Caption, scale: Float): Bitmap {
        val b = paint(14f, scale, TEXT, 600)
        val s = paint(13f, scale, TEXT2, 400)
        val max = 380f * scale
        val subW = if (cap.sub.isEmpty()) 0f else s.measureText(cap.sub) + 9 * scale
        val title = TextUtils.ellipsize(cap.title, b, max(40f * scale, max - subW), TextUtils.TruncateAt.END).toString()
        val tw = b.measureText(title)
        val sub = if (cap.sub.isEmpty()) "" else TextUtils.ellipsize(cap.sub, s, max(0f, max - tw - 9 * scale), TextUtils.TruncateAt.END).toString()
        val w = tw + if (sub.isEmpty()) 0f else s.measureText(sub) + 9 * scale
        val (bmp, c) = canvasFor(w / scale, 20f, scale)
        val base = 15f * scale
        c.drawText(title, 0f, base, b)
        if (sub.isNotEmpty()) c.drawText(sub, tw + 9 * scale, base, s)
        return Unfilm.apply(bmp)
    }

    /**
     * Milou r: a label-maker tag on a Library plank's lip ([com.santiifm.milou.store.stage.LibraryShelf]): [text]
     * embossed in white on a strip of tape ([TAPES], by [tone]), stuck on [tilt] degrees askew; [TAG_H] dp tall.
     */
    fun tag(text: String, tone: Int, tilt: Float, scale: Float): Bitmap {
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = TAG_TEXT
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            letterSpacing = 0.14f
        }
        val w = p.measureText(text) + 2 * TAG_PAD
        val h = TAG_H
        val rise = kotlin.math.abs(kotlin.math.sin(Math.toRadians(tilt.toDouble()))).toFloat() * w
        val (bmp, c) = canvasFor(w, h + rise, scale)
        c.scale(scale, scale)
        c.translate(0f, rise / 2)
        c.rotate(tilt, w / 2, h / 2)
        val tape = TAPES[Math.floorMod(tone, TAPES.size)]
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, 0f, h, GameObject3d.mixWhite(tape, 0.12f), GameObject3d.mixBlack(tape, 0.2f), Shader.TileMode.CLAMP)
        }
        c.drawRoundRect(0f, 0f, w, h, 1.4f, 1.4f, fill)
        val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x40FFFFFF; strokeWidth = 0.45f }
        c.drawLine(1.2f, 0.5f, w - 1.2f, 0.5f, edge)
        // Embossed: each letter's raised edge throws a shadow under it.
        val base = h / 2 + TAG_TEXT * 0.36f
        p.color = 0x73000000
        c.drawText(text, TAG_PAD, base + 0.5f, p)
        p.color = 0xF0F2F1EB.toInt()
        c.drawText(text, TAG_PAD, base, p)
        return Unfilm.apply(bmp)
    }

    const val TAG_H = 11f
    const val TAG_TEXT = 7.6f
    const val TAG_PAD = 4.5f

    /** Label tape: black, red, blue, green. */
    val TAPES = intArrayOf(0xFF1E1E21.toInt(), 0xFFB42A22.toInt(), 0xFF1D4F9E.toInt(), 0xFF1F6E3E.toInt())

    /** dir-d.css `.d-s-head`: a line over a world (15 dp, 600). */
    fun heading(text: String, scale: Float): Bitmap {
        val p = paint(15f, scale, TEXT2, 600, 0f)
        val (bmp, c) = canvasFor(p.measureText(text) / scale, 20f, scale)
        c.drawText(text, 0f, 15f * scale, p)
        return Unfilm.apply(bmp)
    }

    /** The empty state of a world ("No downloads"), centred where it is placed. */
    fun empty(text: String, scale: Float): Bitmap {
        val p = paint(16f, scale, TEXT2, 500, 0f)
        val (bmp, c) = canvasFor(p.measureText(text) / scale, 22f, scale)
        c.drawText(text, 0f, 16f * scale, p)
        return Unfilm.apply(bmp)
    }

    /** dir-d.css `.d-tile-bg`: a console's cubby, its name (16 dp bold, 96 dp wide) and how many games it has. */
    fun tile(tile: SceneTile, w: Float, h: Float, scale: Float): Bitmap {
        val (bmp, c) = canvasFor(w, h, scale)
        val r = RectF(0f, 0f, w * scale, h * scale)
        val rad = 14f * scale
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, 0f, r.bottom, 0xFF1C140D.toInt(), 0xFF0E0906.toInt(), Shader.TileMode.CLAMP)
        }
        c.drawRoundRect(r, rad, rad, fill)
        fill.shader = RadialGradient(r.centerX(), 0f, r.width() * 0.9f, 0x1AFFBA70, 0x00FFBA70, Shader.TileMode.CLAMP)
        c.drawRoundRect(r, rad, rad, fill)
        // inset 0 12px 20px rgba(0,0,0,.55): the top in the shelf's shade.
        fill.shader = LinearGradient(0f, 0f, 0f, 22f * scale, 0x8C000000.toInt(), 0x00000000, Shader.TileMode.CLAMP)
        c.drawRoundRect(r, rad, rad, fill)
        val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = scale; color = 0x12FFFFFF }
        c.drawRoundRect(RectF(r.left + scale / 2, r.top + scale / 2, r.right - scale / 2, r.bottom - scale / 2), rad, rad, edge)
        c.translate(15f * scale, 13f * scale)
        val name = tileName(tile.name, scale)
        name.draw(c)
        c.translate(0f, name.height + 3f * scale)
        c.drawText("${tile.count} games", 0f, 12f * scale, paint(13f, scale, TEXT2, 400))
        return Unfilm.apply(bmp)
    }

    /**
     * A cubby's name, wrapped at [TILE_NAME_W] in [TILE_NAME] dp bold, three lines at most. A word wider than that
     * ("TurboGrafx-16", "Entertainment") would break in the middle, so the name is set smaller until its widest word
     * fits, [TILE_NAME_MIN] dp at the least.
     */
    fun tileName(name: String, scale: Float): StaticLayout {
        val p = paint(TILE_NAME, scale, TEXT, 700)
        val widest = name.split(' ').maxOf { p.measureText(it) } / scale
        if (widest > TILE_NAME_W) p.textSize = max(TILE_NAME_MIN, TILE_NAME * TILE_NAME_W / widest * 0.97f) * scale
        return layout(name, p, (TILE_NAME_W * scale).toInt(), 3)
    }

    const val TILE_NAME = 16f
    const val TILE_NAME_MIN = 11f
    const val TILE_NAME_W = 96f

    /**
     * dir-d.css `.d-pg-bg`: a game page's backdrop, [shot] (an in-game screenshot) behind the page's scrims, or without
     * one the box [art] blurred, saturated and darkened (`blur(46px) saturate(1.6) brightness(.62)`) under a tinted
     * scrim; [tones] alone when there is neither. The shot shows at [shotShape] (width over height,
     * [com.santiifm.milou.store.model.ScreenShape.shot]; 0: its own), a TV console's at 4:3 whatever its pixel count.
     */
    fun backdrop(shot: Bitmap?, art: Bitmap?, tones: Tones, w: Float, h: Float, scale: Float, shotShape: Float = 0f): Bitmap {
        val wp = max(1, (w * scale).roundToInt())
        val hp = max(1, (h * scale).roundToInt())
        val bmp = Bitmap.createBitmap(wp, hp, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val r = RectF(0f, 0f, wp.toFloat(), hp.toFloat())
        c.drawColor(0xFF000000.toInt())
        val src = shot ?: art
        if (src != null) {
            val tinted = shot == null
            val base = if (tinted) Bitmap.createScaledBitmap(src, max(1, src.width / 46), max(1, src.height / 46), true) else src
            val shape = if (shot != null && shotShape > 0f) shotShape else base.width.toFloat() / base.height
            val fit = PrintShop2.coverCrop(base, wp, hp, shape)
            if (tinted) base.recycle()
            val m = ColorMatrix()
            if (tinted) {
                m.setSaturation(1.6f)
                m.postConcat(ColorMatrix().apply { setScale(0.62f, 0.62f, 0.62f, 1f) })
            }
            c.drawBitmap(fit, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(m) })
            fit.recycle()
        } else {
            c.drawRect(r, Paint().apply { shader = LinearGradient(0f, 0f, r.right, r.bottom, tones.ph, tones.ph2, Shader.TileMode.CLAMP) })
        }
        // .d-gp-scrim: dark under the text column on the right and along the bottom, the game's side lighter.
        val p = Paint()
        p.shader = LinearGradient(0f, 0f, r.right, 0f,
            intArrayOf(0x8C000000.toInt(), 0x66000000, 0xD9000000.toInt(), 0xF2000000.toInt()),
            floatArrayOf(0f, 0.3f, 0.52f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(r, p)
        p.shader = LinearGradient(0f, r.bottom, 0f, r.bottom * 0.45f, 0xCC000000.toInt(), 0x00000000, Shader.TileMode.CLAMP)
        c.drawRect(r, p)
        return Unfilm.apply(bmp)
    }

    /** A soft dark ellipse for under a page's object (its floor). */
    fun blob(wPx: Int, hPx: Int): Bitmap {
        val bmp = Bitmap.createBitmap(max(1, wPx), max(1, hPx), Bitmap.Config.ARGB_8888)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x99000000.toInt(); maskFilter = BlurMaskFilter(min(wPx, hPx) / 4f, BlurMaskFilter.Blur.NORMAL) }
        Canvas(bmp).drawOval(RectF(wPx * 0.15f, hPx * 0.25f, wPx * 0.85f, hPx * 0.75f), p)
        return bmp
    }
}

/** CSS `object-fit: cover` of a whole bitmap into a new one [w] x [h] (the caller recycles it). */
internal object PrintShop2 {
    fun coverCrop(src: Bitmap, w: Int, h: Int, shape: Float = src.width.toFloat() / src.height): Bitmap {
        val out = Bitmap.createBitmap(max(1, w), max(1, h), Bitmap.Config.ARGB_8888)
        // [src] as it shows: [shape] wide over its height (a TV console's shot is stretched to 4:3), then cover-cropped.
        val sw = src.height * shape
        val l = PrintLayout.cover(sw, src.height.toFloat(), w.toFloat(), h.toFloat(), 1f, 0.5f, 0.5f)
        Canvas(out).apply {
            translate(l[0], l[1])
            scale(l[2] * sw / src.width, l[2])
            drawBitmap(src, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        }
        return out
    }
}
