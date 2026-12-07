package com.santiifm.milou.store.stage3d

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.text.TextPaint
import android.text.TextUtils
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.request.bitmapConfig
import coil3.toBitmap
import com.google.android.filament.Texture
import com.google.android.filament.android.TextureHelper
import com.santiifm.milou.store.stage3d.kit.CasePrints
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The prints: everything printed on an object is a Bitmap drawn with android.graphics.Canvas (box art, its grey
 * download copy, spines, disc labels, placeholder covers), uploaded once as an sRGB texture with a full mip chain and
 * shared by both screens through [Store3dCore.prints].
 *
 * Drawing runs anywhere (a background dispatcher); [upload] runs on the main thread, like every Filament call.
 */
object PrintShop {
    private val main by lazy { Handler(Looper.getMainLooper()) }

    /** The store's accent (the mark on spines): the mockup's amber. */
    const val ACCENT = 0xFFFFB547.toInt()

    /**
     * Box art through the app's image loader (its disk cache), as a software bitmap no longer than [maxPx]:
     * TextureHelper can't read HARDWARE bitmaps. Null when it can't be had. The bitmap may be the loader's cached one:
     * never recycle it.
     */
    suspend fun loadArt(context: Context, url: String, maxPx: Int = 512): Bitmap? {
        val request = ImageRequest.Builder(context)
            .data(url)
            .size(maxPx)
            .allowHardware(false)
            .bitmapConfig(Bitmap.Config.ARGB_8888)
            .build()
        val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult ?: return null
        val bmp = result.image.toBitmap()
        if (bmp.config == Bitmap.Config.ARGB_8888 && max(bmp.width, bmp.height) <= maxPx) return bmp
        val k = min(1f, maxPx / max(bmp.width, bmp.height).toFloat())
        return Bitmap.createScaledBitmap(bmp, (bmp.width * k).roundToInt().coerceAtLeast(1), (bmp.height * k).roundToInt().coerceAtLeast(1), true)
            .let { if (it.config == Bitmap.Config.ARGB_8888) it else it.copy(Bitmap.Config.ARGB_8888, false) }
    }

    /**
     * [bmp] as a mipmapped SRGB8_A8 texture (main thread). The upload is asynchronous: the bitmap stays untouched
     * until it is done, then it is recycled when [recycle] is set (prints made here; never the loader's art).
     */
    fun upload(core: Store3dCore, bmp: Bitmap, recycle: Boolean): Texture {
        val engine = core.engine
        val levels = 1 + floor(ln(max(bmp.width, bmp.height).toDouble()) / ln(2.0)).toInt()
        val tex = Texture.Builder()
            .width(bmp.width)
            .height(bmp.height)
            .levels(levels)
            .sampler(Texture.Sampler.SAMPLER_2D)
            .format(Texture.InternalFormat.SRGB8_A8)
            .usage(Store3dCore.PRINT_USAGE)
            .build(engine)
        if (recycle) TextureHelper.setBitmap(engine, tex, 0, bmp, main) { bmp.recycle() }
        else TextureHelper.setBitmap(engine, tex, 0, bmp)
        tex.generateMipmaps(engine)
        return tex
    }

    /**
     * Box art as a print [wPx] x [hPx], cropped like CSS `background-size: cover`, zoomed by [zoom] and placed at
     * [fx], [fy] (d-kit.js `artHTML`).
     */
    fun cover(art: Bitmap, wPx: Int, hPx: Int, zoom: Float = 1f, fx: Float = 0.5f, fy: Float = 0.5f): Bitmap {
        val bmp = Bitmap.createBitmap(wPx, hPx, Bitmap.Config.ARGB_8888)
        val l = PrintLayout.cover(art.width.toFloat(), art.height.toFloat(), wPx.toFloat(), hPx.toFloat(), zoom, fx, fy)
        Canvas(bmp).apply {
            translate(l[0], l[1])
            scale(l[2], l[2])
            drawBitmap(art, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        }
        return bmp
    }

    /** A PC retail sleeve. The original capsule or banner fits between the foil header and catalogue strip. */
    fun pcCover(art: Bitmap, w: Int, h: Int, appId: Int?, platform: String = "STEAM", title: String? = null): Bitmap {
        val front = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(front)
        val unit = w / 100f
        c.scale(unit, unit)
        val height = h / unit
        val top = 15f
        val bottom = height - 6.5f
        val ink = 0xFF162937.toInt()
        val foil = 0xFFDFE7E5.toInt()
        val accent = 0xFF6DCFC5.toInt()
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        c.drawColor(ink)

        // Wide banners have no portrait equivalent. Extend their colours behind the complete image.
        if (art.width > art.height * 1.35f) {
            c.save()
            c.clipRect(1f, top, 99f, bottom)
            val crop = PrintLayout.cover(art.width.toFloat(), art.height.toFloat(), 98f, bottom - top)
            c.translate(1f + crop[0], top + crop[1])
            c.scale(crop[2], crop[2])
            c.drawBitmap(art, null, RectF(0f, 0f, art.width.toFloat(), art.height.toFloat()), p)
            c.drawColor(0xc8000000.toInt())
            c.restore()
        }
        val scale = min(98f / art.width, (bottom - top) / art.height)
        val x = (100f - art.width * scale) / 2
        val y = (top + bottom - art.height * scale) / 2
        c.drawBitmap(art, null, RectF(x, y, 100f - x, y + art.height * scale), p)

        // Source screenshots have no title treatment of their own. Keep the picture intact and title the jacket.
        if (platform != "STEAM" && title != null && y - top > 12f) {
            val label = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
                textSize = min(8f, (y - top) / 2.8f)
            }
            val block = android.text.StaticLayout.Builder.obtain(title, 0, title.length, label, 90)
                .setIncludePad(false).setMaxLines(2).setEllipsize(TextUtils.TruncateAt.END).build()
            c.save()
            c.translate(5f, (top + y - block.height) / 2)
            block.draw(c)
            c.restore()
        }
        // A brushed light panel with a slanted end, like a strip printed across the top of a boxed PC game.
        p.shader = LinearGradient(0f, 0f, 48f, top, intArrayOf(foil, Color.WHITE, 0xFF9DAEBA.toInt()),
            null, Shader.TileMode.CLAMP)
        c.drawPath(Path().apply {
            moveTo(0f, 0f)
            lineTo(47f, 0f)
            lineTo(38f, top - 1f)
            lineTo(0f, top - 1f)
            close()
        }, p)
        p.shader = null
        p.color = ink
        p.typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)
        p.textSize = 12.8f
        c.drawText("PC", 3.4f, 11.6f, p)
        p.color = accent
        p.strokeWidth = 0.8f
        for (i in 0..2) c.drawLine(49f + 3f * i, 1f, 42f + 3f * i, top - 2f, p)
        c.drawRect(0f, top - 1f, 100f, top, p)
        p.color = foil
        p.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        p.textAlign = Paint.Align.RIGHT
        p.textSize = 6.2f
        c.drawText(platform, 96.5f, 9.4f, p)

        p.color = 0xFF84949C.toInt()
        c.drawRect(0f, bottom, 100f, bottom + 0.45f, p)
        p.color = accent
        c.drawRect(3.4f, bottom + 2.5f, 12f, bottom + 3.7f, p)
        if (appId != null) {
            p.color = foil
            p.typeface = Typeface.MONOSPACE
            p.textSize = 3.8f
            c.drawText("NO. $appId", 96.5f, height - 1.4f, p)
        }
        return front
    }

    /** CSS `grayscale(1) brightness(.5)`: the part of a print still downloading (d-kit.css `.is-dl`). */
    fun grey(src: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val m = ColorMatrix().apply { setSaturation(0f) }
        m.postConcat(ColorMatrix().apply { setScale(0.5f, 0.5f, 0.5f, 1f) })
        Canvas(out).drawBitmap(src, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(m) })
        return out
    }

    /**
     * A printed spine (d-kit.css `.d3-sp`), [wPx] x [hPx] for a spine [spineWDp] dp wide: the game's colour as a
     * gradient across it, a dark band at the top with the format word, the title reading top to bottom in a condensed
     * face, the store's mark at the foot. [jewel]: a jewel case's back insert (`.d3-sp.j`: its own type size, a
     * shorter band).
     */
    fun spine(title: String, band: String, tones: Tones, wPx: Int, hPx: Int, spineWDp: Float, big: Boolean, jewel: Boolean = false): Bitmap {
        val bmp = Bitmap.createBitmap(wPx, hPx, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val w = wPx.toFloat(); val h = hPx.toFloat()
        val px = w / spineWDp // texture pixels per dp
        c.drawRect(0f, 0f, w, h, Paint().apply {
            shader = LinearGradient(0f, 0f, w, 0f,
                intArrayOf(tones.spine2, tones.spine, tones.spineHi, tones.spine, tones.spine2),
                floatArrayOf(0f, 0.24f, 0.5f, 0.76f, 1f), Shader.TileMode.CLAMP)
        })
        val em = PrintLayout.spineFont(spineWDp, jewel = jewel, big = big) * px
        // The band: 5.2em (a jewel's 4.4em) of 78% black, the format word at .42em, upright text turned like the title.
        val bandH = min((if (jewel) 4.4f else 5.2f) * em, h * 0.3f)
        c.drawRect(0f, 0f, w, bandH, Paint().apply { color = Color.argb(199, 0, 0, 0) })
        val bandPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(199, 255, 255, 255)
            textSize = 0.42f * em
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            letterSpacing = 0.14f
        }
        vertical(c, TextUtils.ellipsize(band, bandPaint, bandH * 0.9f, TextUtils.TruncateAt.END).toString(), w / 2, bandH / 2, bandPaint, centred = true)
        // The mark at the foot: 1em, its bottom .55em above the edge.
        val mark = em
        val markTop = h - 0.55f * em - mark
        CasePrints.mark(c, w / 2 - mark / 2, markTop, mark)
        // The title between them (margins .7em and .5em), ellipsized.
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = Color.WHITE
            textSize = em
            letterSpacing = 0f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            setShadowLayer(0.3f * em, 0f, 0f, Color.argb(89, 0, 0, 0))
        }
        val top = bandH + 0.7f * em
        val avail = markTop - 0.5f * em - top
        if (avail > em) {
            val t = TextUtils.ellipsize(title, tp, avail, TextUtils.TruncateAt.END).toString()
            vertical(c, t, w / 2, top, tp, centred = false)
        }
        return bmp
    }

    /** Text turned 90 degrees clockwise (CSS `writing-mode: vertical-rl`), from [y] down, centred on [x]. */
    private fun vertical(c: Canvas, text: String, x: Float, y: Float, p: TextPaint, centred: Boolean) {
        val fm = p.fontMetrics
        c.save()
        c.translate(x, y)
        c.rotate(90f)
        val start = if (centred) -p.measureText(text) / 2 else 0f
        c.drawText(text, start, -(fm.ascent + fm.descent) / 2, p)
        c.restore()
    }

    /**
     * A placeholder cover for a game without box art (d-kit.js `placeholder()`, d-kit.css `.d3-ph`): the game's colour
     * with a soft light and vignette, the format word on a black band at the top, the title on a dark strip at the
     * bottom.
     */
    fun placeholder(title: String, band: String, tones: Tones, wPx: Int, hPx: Int): Bitmap {
        val bmp = Bitmap.createBitmap(wPx, hPx, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val w = wPx.toFloat(); val h = hPx.toFloat()
        placeholderGround(c, w, h, tones)
        val fs = min(w * 0.15f, h * 0.13f).coerceAtLeast(3f)
        // The band: 2.3em of 80% black, the word at .44em with .16em tracking, 1em in.
        val bandH = 2.3f * fs
        c.drawRect(0f, 0f, w, bandH, Paint().apply { color = Color.argb(204, 0, 0, 0) })
        val bandPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(209, 255, 255, 255); textSize = fs * 0.44f; letterSpacing = 0.16f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        val bfm = bandPaint.fontMetrics
        c.drawText(TextUtils.ellipsize(band, bandPaint, w - 2 * fs * 0.44f, TextUtils.TruncateAt.END).toString(),
            fs * 0.44f, bandH / 2 - (bfm.ascent + bfm.descent) / 2, bandPaint)
        // The title: bold, up to 4 lines, on 50% black, padding .4em .55em .5em.
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = fs; typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        }
        val t = title.replace(" - ", ": ")
        val layout = android.text.StaticLayout.Builder.obtain(t, 0, t.length, tp, (w - fs * 1.1f).toInt().coerceAtLeast(1))
            .setLineSpacing(0f, 1.04f).setIncludePad(false).setMaxLines(4).setEllipsize(TextUtils.TruncateAt.END).build()
        val stripH = layout.height + fs * 0.9f
        c.drawRect(0f, h - stripH, w, h, Paint().apply { color = Color.argb(128, 0, 0, 0) })
        c.save()
        c.translate(fs * 0.55f, h - stripH + fs * 0.4f)
        layout.draw(c)
        c.restore()
        return bmp
    }

    /**
     * d-kit.css `.d3-ph`'s ground: linear-gradient(170deg, ph, ph2) under a soft light from the top left and a
     * vignette, never a pattern that could read as wood.
     */
    fun placeholderGround(c: Canvas, w: Float, h: Float, tones: Tones) {
        c.drawRect(0f, 0f, w, h, Paint().apply {
            shader = LinearGradient(w * 0.41f, 0f, w * 0.59f, h, tones.ph, tones.ph2, Shader.TileMode.CLAMP)
        })
        c.drawRect(0f, 0f, w, h, Paint().apply {
            shader = RadialGradient(w * 0.25f, h * 0.1f, max(w * 1.2f, h * 0.8f) * 0.62f,
                Color.argb(51, 255, 255, 255), Color.argb(0, 255, 255, 255), Shader.TileMode.CLAMP)
        })
        c.drawRect(0f, 0f, w, h, Paint().apply {
            shader = RadialGradient(w * 0.5f, h * 0.45f, max(w * 1.4f, h * 1.1f) * 0.5f,
                intArrayOf(0, 0, Color.argb(97, 0, 0, 0)), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        })
    }

    /**
     * A disc's label side (d-kit.css `.d3-dlab`): the box art cropped like the kit does for the format (CSS cover,
     * zoomed, placed), on a silver disc, cut off at the hub, with the hub's moulded ring. Square, [sizePx] wide for
     * the whole disc ([MeshData.disc] maps it over the disc's diameter).
     */
    fun discLabel(art: Bitmap?, format: KitFormat, tones: Tones, sizePx: Int, title: String = ""): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val s = sizePx.toFloat()
        val r = s / 2
        val mm = s / format.discMm // texture pixels per mm
        c.drawCircle(r, r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = SweepGradient(r, r, intArrayOf(0xFFDFE3E8.toInt(), 0xFFA2ABB9.toInt(), 0xFFECE6F2.toInt(), 0xFFB2BCCB.toInt(),
                0xFFE3E7EC.toInt(), 0xFFA5AFBE.toInt(), 0xFFDFE3E8.toInt()), null)
        })
        val rim = 1.2f * mm
        val hub = PrintLayout.hubMm(format.discMm) * mm
        val labelR = r - rim
        // The box art cropped for the format, or the round placeholder (the game's colour and its title).
        CasePrints.roundLabel(c, art, title, format, tones, r, r, labelR, hub)
        // The hub's moulding: a light ring at .64 of the hub, a dark edge at the hub.
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = max(1f, 0.02f * hub) }
        c.drawCircle(r, r, hub * 0.64f, line.apply { color = Color.argb(140, 255, 255, 255) })
        c.drawCircle(r, r, hub, line.apply { color = Color.argb(90, 0, 0, 0) })
        return bmp
    }

    /** The soft contact shadow under every object (d-kit.css `.d3-shadow`): one shared texture, alpha only. */
    fun contactShadow(size: Int = 128): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val r = size / 2f
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            // radial-gradient(closest-side, .92 to 42%, .55 at 62%, .18 at 82%, 0 at the edge)
            shader = RadialGradient(
                r, r, r,
                intArrayOf(Color.argb(235, 0, 0, 0), Color.argb(235, 0, 0, 0), Color.argb(140, 0, 0, 0), Color.argb(46, 0, 0, 0), Color.argb(0, 0, 0, 0)),
                floatArrayOf(0f, 0.42f, 0.62f, 0.82f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        Canvas(bmp).drawCircle(r, r, r, p)
        return bmp
    }
}
