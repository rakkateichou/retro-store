package com.santiifm.milou.store.stage3d.stage

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The shelves' props ([PropKind]) drawn with android.graphics.Canvas at [scale] pixels per dp, [PropKind.w] x
 * [PropKind.h] dp, the foot at the bottom edge: little pixel characters on acrylic stands, cards and signs of a small
 * game shop, desk toys. All original drawings; [variant] picks the words and colours. Stored through [Unfilm] like the
 * room's other prints, so they show in the colours drawn here.
 */
object PropArt {
    fun draw(kind: PropKind, variant: Int, scale: Float): Bitmap {
        val bmp = Bitmap.createBitmap(max(1, ceil(kind.w * scale).toInt()), max(1, ceil(kind.h * scale).toInt()), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.scale(scale, scale)
        val v = ((variant % ShelfProps.VARIANTS) + ShelfProps.VARIANTS) % ShelfProps.VARIANTS
        when (kind) {
            PropKind.ROBOT -> standee(c, kind, ROBOT, ROBOT_INK[v % ROBOT_INK.size])
            PropKind.SLIME -> standee(c, kind, SLIME, SLIME_INK[v % SLIME_INK.size])
            PropKind.ROCKET -> standee(c, kind, ROCKET, ROCKET_INK)
            PropKind.CACTUS -> standee(c, kind, CACTUS, CACTUS_INK[v % CACTUS_INK.size])
            PropKind.STAFF_PICK -> staffPick(c, kind, v)
            PropKind.PRICE -> price(c, kind, v)
            PropKind.NEON -> neon(c, kind, v)
            PropKind.LAVA_LAMP -> lavaLamp(c, kind, v)
            PropKind.ARCADE_STICK -> arcadeStick(c, kind, v)
            PropKind.CRT -> crt(c, kind, v)
            PropKind.KEYCHAINS -> keychains(c, kind, v)
        }
        return Unfilm.apply(bmp)
    }

    // ---------- acrylic standees of pixel sprites ----------

    /** A sprite (rows of [ink] keys, '.' clear) cut out of acrylic with a white border, on a clear stand. */
    private fun standee(c: Canvas, k: PropKind, rows: List<String>, ink: Map<Char, Int>) {
        val cols = rows.maxOf { it.length }
        val base = 7f
        val border = 2.6f
        val cell = min((k.w - 2 * border) / cols, (k.h - base - 2 * border + 1f) / rows.size)
        val sw = cols * cell
        val sh = rows.size * cell
        val ox = (k.w - sw) / 2
        val oy = k.h - base - sh - border + 1.5f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        // The die-cut: every pixel grown by the border, white, with a soft shadow under the whole.
        p.color = 0x55000000
        p.maskFilter = BlurMaskFilter(2f, BlurMaskFilter.Blur.NORMAL)
        pixels(rows) { x, y, _ -> c.drawRoundRect(ox + x * cell - border + 0.8f, oy + y * cell - border + 1.4f, ox + (x + 1) * cell + border + 0.8f, oy + (y + 1) * cell + border + 1.4f, border, border, p) }
        p.maskFilter = null
        p.color = 0xFFF3F1EC.toInt()
        pixels(rows) { x, y, _ -> c.drawRoundRect(ox + x * cell - border, oy + y * cell - border, ox + (x + 1) * cell + border, oy + (y + 1) * cell + border, border, border, p) }
        // The print.
        pixels(rows) { x, y, ch ->
            p.color = ink[ch] ?: return@pixels
            c.drawRect(ox + x * cell - 0.05f, oy + y * cell - 0.05f, ox + (x + 1) * cell + 0.05f, oy + (y + 1) * cell + 0.05f, p)
        }
        // The acrylic's shine across it (only on the acrylic: the bitmap holds nothing else yet).
        p.shader = LinearGradient(ox, oy, ox + sw, oy + sh, intArrayOf(0x30FFFFFF, 0x00FFFFFF, 0x00FFFFFF, 0x18FFFFFF), floatArrayOf(0f, 0.35f, 0.7f, 1f), Shader.TileMode.CLAMP)
        p.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
        c.drawRect(ox - border, oy - border, ox + sw + border, oy + sh + border, p)
        p.xfermode = null
        p.shader = null
        clearBase(c, k.w / 2, k.h, min(k.w - 4f, max(sw * 0.8f, 30f)), base)
    }

    private inline fun pixels(rows: List<String>, f: (Int, Int, Char) -> Unit) {
        rows.forEachIndexed { y, row -> row.forEachIndexed { x, ch -> if (ch != '.') f(x, y, ch) } }
    }

    /** A clear acrylic block a standee or a card stands in: its top lit, its front edge catching the light. */
    private fun clearBase(c: Canvas, cx: Float, bottom: Float, w: Float, h: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val r = RectF(cx - w / 2, bottom - h, cx + w / 2, bottom)
        p.color = 0x50000000
        p.maskFilter = BlurMaskFilter(1.6f, BlurMaskFilter.Blur.NORMAL)
        c.drawRoundRect(RectF(r.left + 1f, r.top + 2f, r.right + 1f, r.bottom + 0.5f), 2f, 2f, p)
        p.maskFilter = null
        p.shader = LinearGradient(0f, r.top, 0f, r.bottom, intArrayOf(0xB0DDE8F0.toInt(), 0x70A8B8C4, 0x90C8D6E0.toInt()), null, Shader.TileMode.CLAMP)
        c.drawRoundRect(r, 2f, 2f, p)
        p.shader = null
        p.color = 0xD0FFFFFF.toInt()
        c.drawRect(r.left + 1.5f, r.top + 0.6f, r.right - 1.5f, r.top + 1.4f, p)
    }

    // ---------- the shop's cards and signs ----------

    /** A folded card, "STAFF PICK" over a line in someone's hand, a few stars. */
    private fun staffPick(c: Canvas, k: PropKind, v: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        c.save()
        c.rotate(if (v % 2 == 0) -2.5f else 2f, k.w / 2, k.h)
        val r = RectF(3f, 4f, k.w - 3f, k.h - 1f)
        shadowUnder(c, r, 2f)
        p.color = 0xFFF4EBD6.toInt()
        c.drawRect(r, p)
        // The fold at the top, a shade darker.
        p.color = 0xFFE2D5B8.toInt()
        c.drawRect(r.left, r.top, r.right, r.top + 2f, p)
        p.color = STAFF_RED[v % STAFF_RED.size]
        c.drawRect(r.left, r.top + 2f, r.right, r.top + 16f, p)
        val t = text(8.6f, 0xFFFFFFFF.toInt(), Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD))
        t.letterSpacing = 0.06f
        center(c, "STAFF PICK", r.centerX(), r.top + 12.4f, t, r.width() - 6f)
        val hand = text(9.4f, 0xFF1D2C6B.toInt(), Typeface.create("casual", Typeface.BOLD))
        val words = STAFF_WORDS[v % STAFF_WORDS.size].split('\n')
        words.forEachIndexed { i, w -> center(c, w, r.centerX(), r.top + 28f + i * 10.5f, hand, r.width() - 6f) }
        star(c, r.left + 6f, r.bottom - 6f, 3.2f, 0xFFF2B33A.toInt())
        star(c, r.right - 7f, r.bottom - 7f, 2.6f, 0xFFF2B33A.toInt())
        c.restore()
    }

    /** A fluorescent star cut from card, a price in marker, in a clear stand. */
    private fun price(c: Canvas, k: PropKind, v: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val cx = k.w / 2
        val cy = (k.h - 6f) / 2 + 1f
        val outer = min(k.w, k.h - 6f) / 2 - 1f
        val path = Path()
        val n = 14
        for (i in 0 until n * 2) {
            val a = -PI / 2 + i * PI / n
            val rr = if (i % 2 == 0) outer else outer * 0.8f
            val x = cx + (rr * cos(a)).toFloat()
            val y = cy + (rr * sin(a)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        c.save()
        c.rotate(if (v % 2 == 0) -8f else 6f, cx, cy)
        p.color = 0x60000000
        p.maskFilter = BlurMaskFilter(2f, BlurMaskFilter.Blur.NORMAL)
        c.save(); c.translate(0.8f, 1.6f); c.drawPath(path, p); c.restore()
        p.maskFilter = null
        p.color = PRICE_CARD[v % PRICE_CARD.size]
        c.drawPath(path, p)
        val lines = PRICE_WORDS[v % PRICE_WORDS.size].split('\n')
        val marker = text(if (lines.size > 1) 11.5f else 13f, 0xFF16161A.toInt(), Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD))
        val lh = marker.textSize * 1.02f
        val top = cy - lh * lines.size / 2 + lh * 0.78f
        lines.forEachIndexed { i, s -> center(c, s, cx, top + i * lh, marker, outer * 1.5f) }
        c.restore()
        clearBase(c, cx, k.h, 26f, 6f)
    }

    /** A tiny neon sign: a word in glass tube on a black box, its glow round it. */
    private fun neon(c: Canvas, k: PropKind, v: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val box = RectF(4f, 6f, k.w - 4f, k.h - 2f)
        shadowUnder(c, box, 3f)
        p.shader = LinearGradient(0f, box.top, 0f, box.bottom, 0xFF1C1C22.toInt(), 0xFF0C0C10.toInt(), Shader.TileMode.CLAMP)
        c.drawRoundRect(box, 3f, 3f, p)
        p.shader = null
        val tube = NEON_TUBE[v % NEON_TUBE.size]
        val word = NEON_WORDS[v % NEON_WORDS.size]
        val t = text(17f, tube, Typeface.create("cursive", Typeface.BOLD))
        val fit = min(1f, (box.width() - 10f) / t.measureText(word))
        t.textSize *= fit
        val y = box.centerY() + t.textSize * 0.34f
        // Glow, then the tube, then its hot core.
        t.style = Paint.Style.STROKE
        t.strokeWidth = 3.2f
        t.maskFilter = BlurMaskFilter(4f, BlurMaskFilter.Blur.NORMAL)
        t.alpha = 0xD0
        center(c, word, box.centerX(), y, t, Float.MAX_VALUE)
        t.maskFilter = null
        t.alpha = 0xFF
        t.strokeWidth = 1.6f
        center(c, word, box.centerX(), y, t, Float.MAX_VALUE)
        t.color = 0xFFFFF4FA.toInt()
        t.strokeWidth = 0.6f
        center(c, word, box.centerX(), y, t, Float.MAX_VALUE)
        // The two little feet.
        p.color = 0xFF2A2A30.toInt()
        c.drawRect(box.left + 6f, box.bottom - 0.5f, box.left + 12f, k.h, p)
        c.drawRect(box.right - 12f, box.bottom - 0.5f, box.right - 6f, k.h, p)
    }

    /** A lava lamp: a metal cone, a tapered glass of glowing wax, a cap. */
    private fun lavaLamp(c: Canvas, k: PropKind, v: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val (liquid, wax) = LAVA[v % LAVA.size]
        val cx = k.w / 2
        val glassTop = 16f
        val glassBottom = k.h - 24f
        // The cap.
        metal(c, Path().apply { moveTo(cx - 5f, 6f); lineTo(cx + 5f, 6f); lineTo(cx + 7f, glassTop); lineTo(cx - 7f, glassTop); close() }, 6f, glassTop)
        // The glass.
        val glass = Path().apply {
            moveTo(cx - 7f, glassTop); lineTo(cx + 7f, glassTop)
            quadTo(cx + 12.5f, (glassTop + glassBottom) / 2 + 6f, cx + 9f, glassBottom)
            lineTo(cx - 9f, glassBottom)
            quadTo(cx - 12.5f, (glassTop + glassBottom) / 2 + 6f, cx - 7f, glassTop)
            close()
        }
        p.shader = LinearGradient(0f, glassTop, 0f, glassBottom, liquid, wax, Shader.TileMode.CLAMP)
        c.drawPath(glass, p)
        p.shader = null
        c.save()
        c.clipPath(glass)
        p.color = wax
        p.maskFilter = BlurMaskFilter(0.8f, BlurMaskFilter.Blur.NORMAL)
        c.drawOval(cx - 4f, glassTop + 8f, cx + 2.5f, glassTop + 17f, p)
        c.drawOval(cx - 1f, glassTop + 24f, cx + 6f, glassTop + 33f, p)
        c.drawOval(cx - 8f, glassBottom - 9f, cx + 8f, glassBottom + 4f, p)
        p.maskFilter = null
        // The glass's highlight.
        p.color = 0x55FFFFFF
        c.drawRect(cx - 6f, glassTop + 3f, cx - 4.6f, glassBottom - 4f, p)
        c.restore()
        // The base.
        metal(c, Path().apply { moveTo(cx - 9f, glassBottom); lineTo(cx + 9f, glassBottom); lineTo(cx + 12.5f, k.h - 1f); lineTo(cx - 12.5f, k.h - 1f); close() }, glassBottom, k.h)
    }

    /** An arcade stick: a black box with a printed panel, a ball-top lever and two buttons. */
    private fun arcadeStick(c: Canvas, k: PropKind, v: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val box = RectF(2f, k.h - 26f, k.w - 2f, k.h - 1f)
        shadowUnder(c, box, 2.5f)
        // The lever behind the box's top edge.
        p.color = 0xFFB8BCC4.toInt()
        c.drawRect(14.2f, k.h - 46f, 16.8f, box.top + 3f, p)
        val ball = STICK_BALL[v % STICK_BALL.size]
        p.shader = RadialGradient(13.2f, k.h - 51f, 8f, intArrayOf(lighten(ball, 0.45f), ball, darken(ball, 0.45f)), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(15.5f, k.h - 48.5f, 6.5f, p)
        p.shader = null
        // Two buttons peeking over the top edge.
        val b1 = STICK_BUTTONS[v % STICK_BUTTONS.size]
        for ((i, x) in listOf(36f, 49f).withIndex()) {
            p.color = darken(if (i == 0) b1 else ball, 0.35f)
            c.drawRoundRect(x - 5f, box.top - 3f, x + 5f, box.top + 2f, 2f, 2f, p)
            p.color = if (i == 0) b1 else ball
            c.drawOval(x - 5f, box.top - 5.5f, x + 5f, box.top - 0.5f, p)
        }
        // The box: a lit top edge, the front with its art stripe.
        p.shader = LinearGradient(0f, box.top, 0f, box.bottom, 0xFF2A2A31.toInt(), 0xFF111115.toInt(), Shader.TileMode.CLAMP)
        c.drawRoundRect(box, 3f, 3f, p)
        p.shader = null
        p.color = 0xFF3C3C45.toInt()
        c.drawRect(box.left + 2f, box.top + 1f, box.right - 2f, box.top + 2.2f, p)
        p.color = STICK_STRIPE[v % STICK_STRIPE.size]
        c.drawRect(box.left, box.top + 9f, box.right, box.top + 13f, p)
        p.color = 0xFF9EA1A8.toInt()
        c.drawCircle(box.right - 7f, box.bottom - 6f, 1.5f, p)
        c.drawCircle(box.right - 12f, box.bottom - 6f, 1.5f, p)
    }

    /** A little CRT: a plastic body, a curved screen with scanlines and a title screen, a knob or two, rabbit ears. */
    private fun crt(c: Canvas, k: PropKind, v: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val body = RectF(3f, 14f, k.w - 3f, k.h - 4f)
        // Rabbit ears.
        p.color = 0xFF9EA2AA.toInt()
        p.strokeWidth = 1.2f
        c.drawLine(k.w / 2, body.top + 1f, k.w / 2 - 15f, 1.5f, p)
        c.drawLine(k.w / 2, body.top + 1f, k.w / 2 + 19f, 4f, p)
        p.color = 0xFF2A2A30.toInt()
        c.drawOval(k.w / 2 - 6f, body.top - 3f, k.w / 2 + 6f, body.top + 2f, p)
        shadowUnder(c, body, 3f)
        val shell = CRT_SHELL[v % CRT_SHELL.size]
        p.shader = LinearGradient(0f, body.top, 0f, body.bottom, lighten(shell, 0.12f), darken(shell, 0.18f), Shader.TileMode.CLAMP)
        c.drawRoundRect(body, 6f, 6f, p)
        p.shader = null
        // Feet.
        p.color = darken(shell, 0.5f)
        c.drawRect(body.left + 7f, body.bottom - 1f, body.left + 14f, k.h, p)
        c.drawRect(body.right - 14f, body.bottom - 1f, body.right - 7f, k.h, p)
        // The screen.
        val scr = RectF(body.left + 5f, body.top + 5f, body.right - 16f, body.bottom - 5f)
        p.color = 0xFF0A0A0C.toInt()
        c.drawRoundRect(RectF(scr.left - 1.5f, scr.top - 1.5f, scr.right + 1.5f, scr.bottom + 1.5f), 6f, 6f, p)
        val glow = CRT_SCREEN[v % CRT_SCREEN.size]
        p.shader = RadialGradient(scr.centerX(), scr.centerY(), scr.width() * 0.7f, intArrayOf(lighten(glow, 0.25f), glow, darken(glow, 0.55f)), floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
        c.drawRoundRect(scr, 5f, 5f, p)
        p.shader = null
        c.save()
        c.clipRect(scr)
        // A title screen: a few blocky letters and "PRESS START".
        val title = text(7.2f, 0xFFFFE27A.toInt(), Typeface.create(Typeface.MONOSPACE, Typeface.BOLD))
        center(c, CRT_TITLES[v % CRT_TITLES.size], scr.centerX(), scr.centerY() - 1f, title, scr.width() - 4f)
        val small = text(4.2f, 0xFFFFFFFF.toInt(), Typeface.create(Typeface.MONOSPACE, Typeface.BOLD))
        center(c, "PRESS START", scr.centerX(), scr.centerY() + 8f, small, scr.width() - 4f)
        p.color = 0x33000000
        var y = scr.top
        while (y < scr.bottom) { c.drawRect(scr.left, y, scr.right, y + 0.6f, p); y += 1.4f }
        p.color = 0x26FFFFFF
        c.drawOval(scr.left + 2f, scr.top + 1.5f, scr.left + scr.width() * 0.55f, scr.top + 7f, p)
        c.restore()
        // Knobs and the speaker grille on the right.
        val kx = body.right - 8.5f
        p.color = darken(shell, 0.55f)
        c.drawCircle(kx, body.top + 10f, 3.2f, p)
        c.drawCircle(kx, body.top + 19f, 2.4f, p)
        p.color = darken(shell, 0.35f)
        var gy = body.top + 26f
        while (gy < body.bottom - 5f) { c.drawRect(kx - 3.5f, gy, kx + 3.5f, gy + 0.9f, p); gy += 2.4f }
    }

    /** A peg stand of acrylic keychains: a pixel heart, a star and a little cartridge, each on its ring. */
    private fun keychains(c: Canvas, k: PropKind, v: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        // The stand: a crossbar on two posts, a foot under each.
        p.color = 0xFF2B2B31.toInt()
        c.drawRect(3f, 6f, 5.6f, k.h - 4f, p)
        c.drawRect(k.w - 5.6f, 6f, k.w - 3f, k.h - 4f, p)
        c.drawRect(2f, 5f, k.w - 2f, 8f, p)
        p.color = 0xFF4A4A52.toInt()
        c.drawRect(2f, 5f, k.w - 2f, 5.8f, p)
        c.drawRect(0f, k.h - 4f, 9f, k.h, p)
        c.drawRect(k.w - 9f, k.h - 4f, k.w, k.h, p)
        val charms = listOf(HEART to HEART_INK[v % HEART_INK.size], STAR to STAR_INK, CART to CART_INK[v % CART_INK.size])
        val step = (k.w - 8f) / 4
        val tilt = listOf(-6f, 4f, 8f)
        charms.forEachIndexed { i, (rows, ink) ->
            val x = 4f + step * (1 + (i + v) % 3)
            val len = 5f + ((i * 5 + v * 3) % 9)
            // The ring and its chain.
            p.style = Paint.Style.STROKE
            p.strokeWidth = 0.9f
            p.color = 0xFFC9CCD2.toInt()
            c.drawCircle(x, 10.5f, 2.2f, p)
            c.drawLine(x, 12.7f, x, 12.7f + len, p)
            p.style = Paint.Style.FILL
            c.save()
            c.rotate(tilt[i], x, 12.7f + len)
            val cell = 1.9f
            val cw = rows.maxOf { it.length } * cell
            charm(c, rows, ink, x - cw / 2, 12.7f + len + 1.5f, cell)
            c.restore()
        }
    }

    private fun charm(c: Canvas, rows: List<String>, ink: Map<Char, Int>, ox: Float, oy: Float, cell: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val b = 1.6f
        p.color = 0xCCF4F6FA.toInt()
        pixels(rows) { x, y, _ -> c.drawRoundRect(ox + x * cell - b, oy + y * cell - b, ox + (x + 1) * cell + b, oy + (y + 1) * cell + b, b, b, p) }
        pixels(rows) { x, y, ch ->
            p.color = ink[ch] ?: return@pixels
            c.drawRect(ox + x * cell, oy + y * cell, ox + (x + 1) * cell + 0.05f, oy + (y + 1) * cell + 0.05f, p)
        }
    }

    // ---------- helpers ----------

    private fun text(size: Float, color: Int, face: Typeface): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        this.color = color
        typeface = face
    }

    /** [s] centred on [cx] with its baseline at [y], squeezed to [maxW] if it is wider. */
    private fun center(c: Canvas, s: String, cx: Float, y: Float, p: Paint, maxW: Float) {
        val w = p.measureText(s)
        if (w > maxW) {
            c.save()
            c.scale(maxW / w, 1f, cx, y)
            c.drawText(s, cx - w / 2, y, p)
            c.restore()
        } else c.drawText(s, cx - w / 2, y, p)
    }

    private fun shadowUnder(c: Canvas, r: RectF, blur: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = 0x66000000
        p.maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL)
        c.drawRoundRect(RectF(r.left + 1f, r.top + 1.5f, r.right + 1f, r.bottom + 0.5f), 3f, 3f, p)
    }

    private fun metal(c: Canvas, path: Path, top: Float, bottom: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, top, 0f, bottom, intArrayOf(0xFFB9BDC6.toInt(), 0xFF6C7079.toInt(), 0xFF3A3D44.toInt()), null, Shader.TileMode.CLAMP)
        c.drawPath(path, p)
    }

    private fun star(c: Canvas, cx: Float, cy: Float, r: Float, color: Int) {
        val path = Path()
        for (i in 0 until 10) {
            val a = -PI / 2 + i * PI / 5
            val rr = if (i % 2 == 0) r else r * 0.45f
            val x = cx + (rr * cos(a)).toFloat()
            val y = cy + (rr * sin(a)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        c.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
    }

    private fun lighten(c: Int, k: Float): Int = mix(c, 0xFFFFFFFF.toInt(), k)
    private fun darken(c: Int, k: Float): Int = mix(c, 0xFF000000.toInt(), k)

    private fun mix(a: Int, b: Int, k: Float): Int {
        fun ch(s: Int) = ((((a shr s) and 0xFF) * (1 - k) + ((b shr s) and 0xFF) * k).toInt().coerceIn(0, 255)) shl s
        return (a and 0xFF000000.toInt()) or ch(16) or ch(8) or ch(0)
    }

    // ---------- the sprites ----------

    private val ROBOT = listOf(
        ".....aa.....",
        "......a.....",
        "..gggggggg..",
        "..gwwggwwg..",
        "..gwkggwkg..",
        "..gggggggg..",
        "..ggmmmmgg..",
        "..gggggggg..",
        "....dddd....",
        ".bbbbbbbbbb.",
        "gbbyybbrrbbg",
        "gbbbbbbbbbbg",
        "gbbbbbbbbbbg",
        "..bb....bb..",
        "..dd....dd..",
    )
    private val ROBOT_INK = listOf(
        mapOf('a' to 0xFFE04848.toInt(), 'g' to 0xFFB9C0C9.toInt(), 'w' to 0xFFFFFFFF.toInt(), 'k' to 0xFF1C2230.toInt(), 'm' to 0xFF3A4150.toInt(), 'd' to 0xFF5A626E.toInt(), 'b' to 0xFF3E7BD8.toInt(), 'y' to 0xFFFFD04A.toInt(), 'r' to 0xFFE04848.toInt()),
        mapOf('a' to 0xFF5BD06A.toInt(), 'g' to 0xFFE7DCC6.toInt(), 'w' to 0xFFFFFFFF.toInt(), 'k' to 0xFF2A1F14.toInt(), 'm' to 0xFF5B4A38.toInt(), 'd' to 0xFF7A6A55.toInt(), 'b' to 0xFFE0763A.toInt(), 'y' to 0xFF5BD06A.toInt(), 'r' to 0xFFFFF1A8.toInt()),
        mapOf('a' to 0xFFFF7AC8.toInt(), 'g' to 0xFF8FD3D0.toInt(), 'w' to 0xFFFFFFFF.toInt(), 'k' to 0xFF173235.toInt(), 'm' to 0xFF2A5A5C.toInt(), 'd' to 0xFF3B6E70.toInt(), 'b' to 0xFF7C5CD6.toInt(), 'y' to 0xFFFF7AC8.toInt(), 'r' to 0xFFFFD04A.toInt()),
    )

    private val SLIME = listOf(
        "......gg......",
        "....gggggg....",
        "...gggggggggg.",
        "..ghhgggggggg.",
        ".ghggggggggggg",
        ".ggwwgggggwwgg",
        "gggwkgggggwkgg",
        "gggggggmgggggg",
        "ggggggmmmggggg",
        "gggggggggggggg",
        ".dddddddddddd.",
    )
    private val SLIME_INK = listOf(
        mapOf('g' to 0xFF5BCB5E.toInt(), 'h' to 0xFFC4F5B8.toInt(), 'w' to 0xFFFFFFFF.toInt(), 'k' to 0xFF173A1C.toInt(), 'm' to 0xFF1F5226.toInt(), 'd' to 0xFF368C3E.toInt()),
        mapOf('g' to 0xFF5AA8F0.toInt(), 'h' to 0xFFD2ECFF.toInt(), 'w' to 0xFFFFFFFF.toInt(), 'k' to 0xFF13284A.toInt(), 'm' to 0xFF1C3F72.toInt(), 'd' to 0xFF3473B8.toInt()),
        mapOf('g' to 0xFFF080B8.toInt(), 'h' to 0xFFFFDDEE.toInt(), 'w' to 0xFFFFFFFF.toInt(), 'k' to 0xFF4A1530.toInt(), 'm' to 0xFF7A2550.toInt(), 'd' to 0xFFC05088.toInt()),
    )

    private val ROCKET = listOf(
        "....r....",
        "...rrr...",
        "...www...",
        "..wwwww..",
        "..wbbbw..",
        "..wbcbw..",
        "..wbbbw..",
        "..wwwww..",
        "..wwwww..",
        "..wrrrw..",
        "..wwwww..",
        ".rwwwwwr.",
        "rrwwwwwrr",
        "rr.www.rr",
        "r..ooo..r",
        "...oyo...",
        "...yyy...",
        "....y....",
    )
    private val ROCKET_INK = mapOf(
        'r' to 0xFFE0483C.toInt(), 'w' to 0xFFEDEFF3.toInt(), 'b' to 0xFF2E5FAA.toInt(), 'c' to 0xFF9FD2FF.toInt(),
        'o' to 0xFFFF8A2A.toInt(), 'y' to 0xFFFFD84A.toInt(),
    )

    private val CACTUS = listOf(
        "....ff....",
        "...gggg...",
        "...gggg.gg",
        "gg.gLgg.gg",
        "gg.gggggg.",
        ".ggggLgg..",
        "...gggg...",
        "...gLgg...",
        "...gggg...",
        ".PPPPPPPP.",
        ".pppppppp.",
        "..pppppp..",
        "..pppppp..",
        "...pppp...",
    )
    private val CACTUS_INK = listOf(
        mapOf('f' to 0xFFFF6FA8.toInt(), 'g' to 0xFF4FA35A.toInt(), 'L' to 0xFF9AD98A.toInt(), 'P' to 0xFFE48A5A.toInt(), 'p' to 0xFFC4683C.toInt()),
        mapOf('f' to 0xFFFFD04A.toInt(), 'g' to 0xFF3F9378.toInt(), 'L' to 0xFF8FD8BC.toInt(), 'P' to 0xFF6C8CF0.toInt(), 'p' to 0xFF4A66C8.toInt()),
    )

    private val HEART = listOf(".rr.rr.", "rwrrrrr", "rrrrrrr", ".rrrrr.", "..rrr..", "...r...")
    private val HEART_INK = listOf(
        mapOf('r' to 0xFFE6404F.toInt(), 'w' to 0xFFFFC2C8.toInt()),
        mapOf('r' to 0xFF7B5CF0.toInt(), 'w' to 0xFFD8CCFF.toInt()),
    )
    private val STAR = listOf("...y...", "..yyy..", "yyyyyyy", ".yyyyy.", "..yyy..", ".yy.yy.", "y.....y")
    private val STAR_INK = mapOf('y' to 0xFFFFC93A.toInt())
    private val CART = listOf("sssssss", "sllllls", "sllllls", "sllllls", "sssssss", "s.s.s.s")
    private val CART_INK = listOf(
        mapOf('s' to 0xFF8E9098.toInt(), 'l' to 0xFF3FA0E0.toInt()),
        mapOf('s' to 0xFF3A3A42.toInt(), 'l' to 0xFFE0703F.toInt()),
    )

    // ---------- words and colours ----------

    private val STAFF_RED = listOf(0xFFD6453D.toInt(), 0xFF2F6BC6.toInt(), 0xFF2E8A55.toInt())
    private val STAFF_WORDS = listOf("a must\nplay!", "trust me\non this", "hidden\ngem", "10/10\nwould replay", "all-time\nfave")
    private val PRICE_CARD = listOf(0xFFC6F23A.toInt(), 0xFFFF9A2E.toInt(), 0xFFFF6FB0.toInt(), 0xFF5CE1F0.toInt(), 0xFFFFE34A.toInt())
    private val PRICE_WORDS = listOf("2 FOR\n\$10", "USED\n\$4.99", "SALE!", "TRADE\nIN!", "\$1\nOFF")
    private val NEON_TUBE = listOf(0xFFFF4FA8.toInt(), 0xFF4FE0FF.toInt(), 0xFFFFB347.toInt(), 0xFF8CFF6A.toInt(), 0xFFB57CFF.toInt())
    private val NEON_WORDS = listOf("Play", "Game On", "1UP", "Open", "Hi-Score")
    private val LAVA = listOf(
        0xFFB8301E.toInt() to 0xFFFFA23A.toInt(),
        0xFF3A1E8C.toInt() to 0xFFFF6FD8.toInt(),
        0xFF0F5C6E.toInt() to 0xFF7CFFB8.toInt(),
    )
    private val STICK_BALL = listOf(0xFFE0383A.toInt(), 0xFF3A7CE0.toInt(), 0xFFF0C23A.toInt(), 0xFF35B860.toInt(), 0xFFEDEDED.toInt())
    private val STICK_BUTTONS = listOf(0xFF3A7CE0.toInt(), 0xFFF0C23A.toInt(), 0xFFE0383A.toInt(), 0xFFE0383A.toInt(), 0xFF35B860.toInt())
    private val STICK_STRIPE = listOf(0xFFFF8A2A.toInt(), 0xFF4FE0FF.toInt(), 0xFFFF4FA8.toInt(), 0xFFC6F23A.toInt(), 0xFFFFE34A.toInt())
    private val CRT_SHELL = listOf(0xFFD9D2C3.toInt(), 0xFF3A3A40.toInt(), 0xFFE08A3A.toInt(), 0xFF8FB8D0.toInt(), 0xFFD9D2C3.toInt())
    private val CRT_SCREEN = listOf(0xFF2A3E9C.toInt(), 0xFF1E6A4A.toInt(), 0xFF5A2A8C.toInt(), 0xFF2A3E9C.toInt(), 0xFF8C2A3A.toInt())
    private val CRT_TITLES = listOf("STAR QUEST", "GO KART GO", "PIXEL KNIGHT", "SKY DASH", "BLOCK DROP")
}
