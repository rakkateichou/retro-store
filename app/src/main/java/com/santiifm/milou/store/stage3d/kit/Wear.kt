package com.santiifm.milou.store.stage3d.kit

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * A used game's history, the same every time for the same game: scratches and scuffs on its disc's or cartridge's
 * label (a cartridge's label sometimes torn at the corner fingers pull it by), a case's sleeve rubbed pale and nicked
 * at its edges, its spine faded by the sun, often a shop's sticker on its front (a price, a red USED dot, or what is
 * left of one peeled off), a disc's data side scratched, sometimes a name in marker, and sometimes a note left in the
 * box (a sticky note, a shop's receipt, a page of codes, a strip of tape with an owner's name, an index card of best
 * times). Drawn over the kit's prints at sizes in millimetres, so they read at a shelf's scale as well as up close;
 * the words are made up. [of] and [dataWear] are pure; the draw functions paint on a print's canvas.
 */
object Wear {
    enum class Note { STICKY, RECEIPT, CODES, TAPE, SCORES }

    /** A shop's sticker on a case's front: a price tag, a red USED dot, or the paper and glue left of one peeled off. */
    enum class Sticker { PRICE, USED, RESIDUE }

    /**
     * What [of] gives a game: its [note] (null: none), how worn it is (0..1: its labels, its case's sleeve and spine), a
     * [marker] name or none, a [sticker] on its case's front or none, in [corner] (0, 3 top right; 1 bottom right; 2
     * bottom left).
     */
    data class Spec(
        val seed: Int,
        val note: Note?,
        val scuff: Float,
        val marker: String?,
        val noteVariant: Int,
        val sticker: Sticker? = null,
        val corner: Int = 0,
    ) {
        /** What it cost used, in dollars (and 99 cents): its price sticker's and its receipt's. */
        val dollars: Int get() = priceOf(noteVariant)
    }

    fun of(title: String): Spec {
        val seed = title.hashCode() * 0x2C1B3C6D + 0x297A2D39
        val r = Random(seed)
        val note = if (r.nextFloat() < NOTE_CHANCE) Note.entries[r.nextInt(Note.entries.size)] else null
        val scuff = if (r.nextFloat() < CLEAN_CHANCE) 0f else 0.25f + 0.75f * r.nextFloat()
        val marker = if (r.nextFloat() < MARKER_CHANCE) NAMES[r.nextInt(NAMES.size)] else null
        val variant = r.nextInt(1000)
        val st = r.nextFloat()
        val sticker = when {
            st < PRICE_CHANCE -> Sticker.PRICE
            st < PRICE_CHANCE + USED_CHANCE -> Sticker.USED
            st < PRICE_CHANCE + USED_CHANCE + RESIDUE_CHANCE -> Sticker.RESIDUE
            else -> null
        }
        return Spec(seed, note, scuff, marker, variant, sticker, r.nextInt(4))
    }

    /**
     * How scratched the data side of game [gameId]'s disc is: 0 (clean) to [DATA_WEARS]. A disc's data side is a print
     * every game of its format shares ([com.santiifm.milou.store.stage3d.ObjectPrints.shared]), so its wear comes in
     * these few steps. Pure.
     */
    fun dataWear(gameId: String): Int {
        val r = Random(gameId.hashCode() xor 0xDA7A)
        return if (r.nextFloat() < DATA_CLEAN_CHANCE) 0 else 1 + r.nextInt(DATA_WEARS)
    }

    // ---------- labels ----------

    /**
     * Wear on a round label centred at ([cx], [cy]), [r] across, of [mm] pixels per millimetre: fine arcs round the
     * centre (a disc's scratches run along its spin), a few straight scuffs, and the owner's name in marker if it has
     * one. Only where the label already has paint.
     */
    fun round(bmp: Bitmap, s: Spec, cx: Float, cy: Float, r: Float, hole: Float, mm: Float) {
        if (s.scuff <= 0f && s.marker == null) return
        val c = Canvas(bmp)
        val rnd = Random(s.seed xor 0x51ED)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
        }
        if (s.scuff > 0f) {
            repeat(LABEL_ARCS_MIN + (s.scuff * LABEL_ARCS).toInt()) {
                val rr = hole + (r - hole) * (0.12f + 0.85f * rnd.nextFloat())
                val start = rnd.nextFloat() * 360f
                val sweep = 12f + rnd.nextFloat() * 70f
                p.strokeWidth = max(0.8f, mm * (0.1f + 0.18f * rnd.nextFloat()))
                p.color = if (rnd.nextInt(3) != 0) 0x80FFFFFF.toInt() else 0x50000000
                c.drawArc(cx - rr, cy - rr, cx + rr, cy + rr, start, sweep, false, p)
            }
            // A deep one or two, through the paint to the silver.
            if (s.scuff > 0.6f) repeat(1 + rnd.nextInt(2)) {
                val rr = hole + (r - hole) * (0.3f + 0.6f * rnd.nextFloat())
                p.strokeWidth = max(1.2f, mm * 0.32f)
                p.color = 0xC0E8EAF0.toInt()
                c.drawArc(cx - rr, cy - rr, cx + rr, cy + rr, rnd.nextFloat() * 360f, 40f + rnd.nextFloat() * 80f, false, p)
            }
            straight(c, p, rnd, (s.scuff * 8).toInt(), cx - r, cy - r, cx + r, cy + r, mm)
            chips(c, rnd, (s.scuff * 14).toInt(), mm) { val a = rnd.nextFloat() * 2 * PI.toFloat(); val d = hole + (r - hole) * (0.1f + 0.88f * rnd.nextFloat()); floatArrayOf(cx + cos(a) * d, cy + sin(a) * d) }
        }
        s.marker?.let { name ->
            val t = marker(r * 0.2f, MARKER_INKS[s.noteVariant % MARKER_INKS.size])
            t.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
            c.save()
            c.rotate(-12f + rnd.nextFloat() * 24f, cx, cy)
            val w = t.measureText(name)
            c.drawText(name, cx - w / 2, cy + hole + (r - hole) * 0.62f, t)
            c.restore()
        }
    }

    /**
     * Wear on a rectangular label ([bmp] whole, [mm] pixels per millimetre): scuffs, nicks along its edges, a top corner
     * rubbed pale where fingers pull it out (a worn one torn there, the white paper under the print showing), the
     * owner's name in marker if it has one.
     */
    fun rect(bmp: Bitmap, s: Spec, mm: Float) {
        if (s.scuff <= 0f && s.marker == null) return
        val c = Canvas(bmp)
        val w = bmp.width.toFloat()
        val h = bmp.height.toFloat()
        val rnd = Random(s.seed xor 0x7A11)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
        }
        if (s.scuff > 0f) {
            straight(c, p, rnd, LABEL_SCUFFS_MIN + (s.scuff * LABEL_SCUFFS).toInt(), 0f, 0f, w, h, mm)
            edges(c, rnd, (s.scuff * 14).toInt(), w, h, mm)
            chips(c, rnd, (s.scuff * 8).toInt(), mm) { floatArrayOf(w * rnd.nextFloat(), h * rnd.nextFloat()) }
        }
        if (s.scuff > 0.45f) {
            p.style = Paint.Style.FILL
            val right = rnd.nextBoolean()
            val x = if (right) w else 0f
            p.shader = android.graphics.RadialGradient(x, 0f, min(w, h) * 0.32f * s.scuff, 0xA0FFFFFF.toInt(), 0x00FFFFFF, Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h, p)
            p.shader = null
            if (s.scuff > TORN_AT) torn(c, rnd, x, right, min(w, h) * (0.1f + 0.08f * rnd.nextFloat()), mm)
        }
        s.marker?.let { name ->
            val t = marker(min(w, h) * 0.16f, MARKER_INKS[s.noteVariant % MARKER_INKS.size])
            t.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
            c.save()
            c.rotate(-8f + rnd.nextFloat() * 10f, w / 2, h)
            c.drawText(name, w * (0.08f + 0.3f * rnd.nextFloat()), h * 0.93f, t)
            c.restore()
        }
    }

    private fun straight(c: Canvas, p: Paint, rnd: Random, n: Int, l: Float, t: Float, r: Float, b: Float, mm: Float) {
        repeat(n) {
            val x = l + (r - l) * rnd.nextFloat()
            val y = t + (b - t) * rnd.nextFloat()
            val a = rnd.nextFloat() * PI.toFloat()
            val len = (r - l) * (0.05f + 0.18f * rnd.nextFloat())
            p.strokeWidth = max(0.8f, mm * (0.08f + 0.14f * rnd.nextFloat()))
            p.color = if (rnd.nextInt(3) == 0) 0x48000000 else 0x6EFFFFFF
            c.drawLine(x, y, x + cos(a) * len, y + sin(a) * len, p)
        }
    }

    /** [n] nicks worn pale along the edges of a print [w] x [h] (more on its long edges, as they are longer). */
    private fun edges(c: Canvas, rnd: Random, n: Int, w: Float, h: Float, mm: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP) }
        repeat(n) {
            val len = mm * (0.6f + 2.6f * rnd.nextFloat())
            val deep = max(1f, mm * (0.2f + 0.5f * rnd.nextFloat()))
            p.color = if (rnd.nextInt(4) == 0) 0xB0FFFFFF.toInt() else 0x80FFFFFF.toInt()
            // A point along the outline, its sides as long as they are.
            var at = rnd.nextFloat() * 2 * (w + h)
            when {
                at < w -> c.drawRect(at, 0f, at + len, deep, p)
                at < w + h -> { at -= w; c.drawRect(w - deep, at, w, at + len, p) }
                at < 2 * w + h -> { at -= w + h; c.drawRect(at, h - deep, at + len, h, p) }
                else -> { at -= 2 * w + h; c.drawRect(0f, at, deep, at + len, p) }
            }
        }
    }

    /** [n] specks where the print has chipped off, at the points [at] picks. */
    private fun chips(c: Canvas, rnd: Random, n: Int, mm: Float, at: () -> FloatArray) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP) }
        repeat(n) {
            val xy = at()
            p.color = if (rnd.nextBoolean()) 0x9AFFFFFF.toInt() else 0x70FFFFFF
            c.drawCircle(xy[0], xy[1], max(0.7f, mm * (0.12f + 0.3f * rnd.nextFloat())), p)
        }
    }

    /** A label's top corner (at [x]: its [right] one or left) torn off, [size] pixels: the white paper under the print. */
    private fun torn(c: Canvas, rnd: Random, x: Float, right: Boolean, size: Float, mm: Float) {
        val dir = if (right) -1f else 1f
        val path = Path().apply {
            moveTo(x, 0f)
            lineTo(x + dir * size, 0f)
            // A ragged tear back down to the side.
            val steps = 5
            for (i in 1 until steps) {
                val t = i / steps.toFloat()
                val j = (rnd.nextFloat() - 0.5f) * size * 0.22f
                lineTo(x + dir * size * (1 - t) + j, size * t + j)
            }
            lineTo(x, size * (0.8f + 0.4f * rnd.nextFloat()))
            close()
        }
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP); color = PAPER }
        c.drawPath(path, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = max(0.8f, mm * 0.12f)
        p.color = 0x40000000
        c.drawPath(path, p)
    }

    // ---------- cases ----------

    /**
     * Wear on a case's front ([bmp] its cover print, [mm] pixels per millimetre): its sleeve's plastic rubbed by
     * shelves and bags (pale hairlines, more at its edges, nicks along them) and its shop [Spec.sticker].
     */
    fun cover(bmp: Bitmap, s: Spec, mm: Float) {
        if (s.scuff <= 0f && s.sticker == null) return
        val c = Canvas(bmp)
        val w = bmp.width.toFloat()
        val h = bmp.height.toFloat()
        val rnd = Random(s.seed xor 0xC0FE)
        if (s.scuff > 0f) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
            }
            repeat(COVER_SCUFFS_MIN + (s.scuff * COVER_SCUFFS).toInt()) {
                // Nearer the edges, where it is held and slid out; most of them across, as it slides off a shelf.
                val ex = rnd.nextFloat().let { if (rnd.nextBoolean()) it * it else 1 - it * it }
                val x = w * ex
                val y = h * rnd.nextFloat()
                val a = if (rnd.nextInt(4) == 0) rnd.nextFloat() * PI.toFloat() else (rnd.nextFloat() - 0.5f) * 0.5f
                val len = w * (0.03f + 0.14f * rnd.nextFloat())
                p.strokeWidth = max(0.8f, mm * (0.05f + 0.1f * rnd.nextFloat()))
                p.color = if (rnd.nextInt(3) == 0) 0x64FFFFFF else 0x44FFFFFF
                c.drawLine(x, y, x + cos(a) * len, y + sin(a) * len, p)
            }
            edges(c, rnd, (s.scuff * 26).toInt(), w, h, mm)
            if (s.scuff > 0.7f) {
                // A haze rubbed into the sleeve where a thumb holds it.
                val right = rnd.nextBoolean()
                p.style = Paint.Style.FILL
                p.shader = android.graphics.RadialGradient(if (right) w * 0.92f else w * 0.08f, h * (0.35f + 0.3f * rnd.nextFloat()), mm * 22f,
                    0x34FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
                c.drawRect(0f, 0f, w, h, p)
                p.shader = null
            }
        }
        s.sticker?.let { sticker(c, s, it, rnd, w, h, mm) }
    }

    /** Wear on a case's spine ([bmp] its print, [mm] pixels per millimetre): nicks along its edges, faded by the sun. */
    fun spine(bmp: Bitmap, s: Spec, mm: Float) {
        if (s.scuff <= 0f) return
        val c = Canvas(bmp)
        val w = bmp.width.toFloat()
        val h = bmp.height.toFloat()
        val rnd = Random(s.seed xor 0x5713)
        edges(c, rnd, (s.scuff * 18).toInt(), w, h, mm)
        if (s.scuff > FADED_AT) {
            c.drawRect(0f, 0f, w, h, Paint().apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
                shader = LinearGradient(0f, 0f, 0f, h, 0x3CF4ECD8, 0x1CF4ECD8, Shader.TileMode.CLAMP)
            })
        }
    }

    /** Where a sticker [sw] x [sh] goes on a front [w] x [h], [m] in from its edges, in the spec's corner. */
    private fun stickerAt(s: Spec, w: Float, h: Float, sw: Float, sh: Float, m: Float): RectF {
        val x = if (s.corner == 2) m else w - m - sw
        // Under the format's band at the top; above the foot.
        val y = if (s.corner == 1 || s.corner == 2) h - m - sh else min(h * 0.17f, h - m - sh)
        return RectF(x, y, x + sw, y + sh)
    }

    private fun sticker(c: Canvas, s: Spec, kind: Sticker, rnd: Random, w: Float, h: Float, mm: Float) {
        val m = mm * 5f
        c.save()
        when (kind) {
            Sticker.PRICE -> {
                val r = stickerAt(s, w, h, mm * PRICE_W, mm * PRICE_H, m)
                c.rotate(-5f + rnd.nextFloat() * 10f, r.centerX(), r.centerY())
                shadow(c, r, mm * 0.8f, mm)
                val paper = PRICE_PAPERS[s.noteVariant % PRICE_PAPERS.size]
                c.drawRoundRect(r, mm * 1.2f, mm * 1.2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = paper })
                // A gloss across it, and the line it was torn off the roll along.
                c.drawRoundRect(r, mm * 1.2f, mm * 1.2f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(r.left, r.top, r.left, r.bottom, 0x30FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
                })
                val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1C1C22.toInt(); typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD) }
                ink.textSize = r.height() * 0.28f
                fit(c, "USED", r.left + r.width() * 0.08f, r.top + r.height() * 0.34f, r.width() * 0.4f, ink)
                ink.textSize = r.height() * 0.5f
                val price = "\$${s.dollars}.99"
                fit(c, price, r.left + r.width() * 0.08f, r.top + r.height() * 0.84f, r.width() * 0.84f, ink)
                // A corner lifting off: its paler underside.
                val k = r.height() * 0.32f
                c.drawPath(Path().apply { moveTo(r.right, r.bottom - k); lineTo(r.right, r.bottom); lineTo(r.right - k, r.bottom); close() },
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x66FFFFFF })
            }
            Sticker.USED -> {
                val d = mm * USED_D
                val r = stickerAt(s, w, h, d, d, m)
                c.rotate(-15f + rnd.nextFloat() * 30f, r.centerX(), r.centerY())
                shadow(c, r, d / 2, mm)
                c.drawOval(r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFD8312B.toInt() })
                c.drawCircle(r.centerX(), r.centerY(), d * 0.42f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE; strokeWidth = max(0.8f, mm * 0.35f); color = 0xCCFFFFFF.toInt()
                })
                val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xFFFFFFFF.toInt(); typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD); textSize = d * 0.34f
                }
                val tw = min(ink.measureText("USED"), d * 0.7f)
                fit(c, "USED", r.centerX() - tw / 2, r.centerY() + d * 0.12f, d * 0.7f, ink)
            }
            Sticker.RESIDUE -> {
                val r = stickerAt(s, w, h, mm * PRICE_W, mm * PRICE_H, m)
                c.rotate(-5f + rnd.nextFloat() * 10f, r.centerX(), r.centerY())
                // Where it was: the glue's film, gone grey with dust, its outline darker; then the paper left in
                // shreds along its edges.
                c.drawRoundRect(r, mm * 1.2f, mm * 1.2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x5CC8C0B0 })
                c.drawRoundRect(r, mm * 1.2f, mm * 1.2f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE; strokeWidth = max(1f, mm * 0.6f); color = 0x50201A10
                    maskFilter = BlurMaskFilter(max(1f, mm * 0.4f), BlurMaskFilter.Blur.NORMAL)
                })
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xF0ECE6D8.toInt() }
                repeat(3 + rnd.nextInt(3)) {
                    // On an edge of it, as a peeled sticker tears.
                    val onSide = rnd.nextBoolean()
                    val cx = if (onSide) (if (rnd.nextBoolean()) r.left else r.right) else r.left + r.width() * rnd.nextFloat()
                    val cy = if (onSide) r.top + r.height() * rnd.nextFloat() else (if (rnd.nextBoolean()) r.top else r.bottom)
                    val rad = r.height() * (0.15f + 0.25f * rnd.nextFloat())
                    val path = Path()
                    val n = 9
                    for (i in 0 until n) {
                        val a = i * 2 * PI.toFloat() / n
                        val q = rad * (0.5f + 0.6f * rnd.nextFloat())
                        val px = (cx + cos(a) * q).coerceIn(r.left, r.right)
                        val py = (cy + sin(a) * q).coerceIn(r.top, r.bottom)
                        if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                    }
                    path.close()
                    c.drawPath(path, p)
                }
            }
        }
        c.restore()
    }

    /** A sticker's soft shadow under [r] (rounded [rad]). */
    private fun shadow(c: Canvas, r: RectF, rad: Float, mm: Float) {
        c.drawRoundRect(r.left + mm * 0.3f, r.top + mm * 0.4f, r.right + mm * 0.3f, r.bottom + mm * 0.4f, rad, rad, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x50000000
            maskFilter = BlurMaskFilter(max(1f, mm * 0.5f), BlurMaskFilter.Blur.NORMAL)
        })
    }

    // ---------- a disc's data side ----------

    /**
     * Scratches on a disc's data side ([bmp] its print, the disc [r] round its centre, [hole] its hub's clear ring),
     * [level] of [DATA_WEARS] ([dataWear]), [mm] pixels per millimetre: fine bright lines along its spin, a few dull
     * ones across, and a smudge's haze. The same for the same level.
     */
    fun data(bmp: Bitmap, level: Int, r: Float, hole: Float, mm: Float) {
        if (level <= 0) return
        val c = Canvas(bmp)
        val cx = bmp.width / 2f
        val cy = bmp.height / 2f
        val rnd = Random(0xDA7A + level * 7919)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
        }
        repeat(level * DATA_ARCS) {
            val rr = hole + (r - hole) * (0.05f + 0.93f * rnd.nextFloat())
            p.strokeWidth = max(0.8f, mm * (0.08f + 0.16f * rnd.nextFloat()))
            p.color = if (rnd.nextInt(4) == 0) 0x40000000 else 0x90FFFFFF.toInt()
            c.drawArc(cx - rr, cy - rr, cx + rr, cy + rr, rnd.nextFloat() * 360f, 15f + rnd.nextFloat() * 90f, false, p)
        }
        if (level >= 2) {
            // A smudge: a pale ring of haze part way out.
            val rr = hole + (r - hole) * (0.3f + 0.4f * rnd.nextFloat())
            p.strokeWidth = (r - hole) * 0.25f
            p.color = 0x22FFFFFF
            p.maskFilter = BlurMaskFilter(max(1f, mm * 2f), BlurMaskFilter.Blur.NORMAL)
            c.drawCircle(cx, cy, rr, p)
            p.maskFilter = null
        }
    }

    private fun marker(size: Float, ink: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        color = ink
        typeface = Typeface.create("casual", Typeface.BOLD)
    }

    // ---------- notes left in the box ----------

    /**
     * The note left in a box ([Spec.note]) on the inside of its lid, over the manual's area [man] (pixels), [mm]
     * pixels per millimetre of the lid.
     */
    fun note(c: Canvas, s: Spec, man: RectF, mm: Float) {
        val note = s.note ?: return
        val rnd = Random(s.seed xor 0x6E07)
        val v = s.noteVariant
        c.save()
        when (note) {
            Note.STICKY -> {
                val side = min(man.width(), man.height()) * 0.5f
                val x = man.left + (man.width() - side) * (0.2f + 0.6f * rnd.nextFloat())
                val y = man.top + (man.height() - side) * (0.1f + 0.5f * rnd.nextFloat())
                c.rotate(-9f + rnd.nextFloat() * 18f, x + side / 2, y + side / 2)
                val r = RectF(x, y, x + side, y + side)
                paper(c, r, STICKY[v % STICKY.size], curl = true)
                // The glue strip along the top, a shade deeper.
                c.drawRect(r.left, r.top, r.right, r.top + side * 0.12f, Paint().apply { color = 0x14000000 })
                hand(c, STICKY_WORDS[v % STICKY_WORDS.size], r, side * 0.14f, 0xFF1B2A6E.toInt())
            }
            Note.RECEIPT -> {
                val w = man.width() * 0.42f
                val h = man.height() * 0.62f
                val x = man.left + (man.width() - w) * (0.15f + 0.7f * rnd.nextFloat())
                val y = man.top + (man.height() - h) * rnd.nextFloat()
                c.rotate(-7f + rnd.nextFloat() * 14f, x + w / 2, y + h / 2)
                val r = RectF(x, y, x + w, y + h)
                paper(c, r, 0xFFF2F0EA.toInt(), curl = false)
                receipt(c, r, v)
            }
            Note.CODES -> {
                val w = man.width() * 0.62f
                val h = man.height() * 0.5f
                val x = man.left + (man.width() - w) * (0.2f + 0.6f * rnd.nextFloat())
                val y = man.top + (man.height() - h) * (0.2f + 0.6f * rnd.nextFloat())
                c.rotate(-5f + rnd.nextFloat() * 10f, x + w / 2, y + h / 2)
                val r = RectF(x, y, x + w, y + h)
                paper(c, r, 0xFFF7F6F0.toInt(), curl = false)
                // Ruled lines, a margin, a torn top edge.
                val line = Paint().apply { color = 0x553E7BD8; strokeWidth = max(1f, mm * 0.12f) }
                var ly = r.top + h * 0.2f
                while (ly < r.bottom - 2f) { c.drawLine(r.left, ly, r.right, ly, line); ly += h * 0.15f }
                c.drawLine(r.left + w * 0.12f, r.top, r.left + w * 0.12f, r.bottom, Paint().apply { color = 0x66E04848; strokeWidth = max(1f, mm * 0.12f) })
                val lines = CODES[v % CODES.size]
                val t = hand(min(h * 0.12f, w * 0.11f), 0xFF1B2A6E.toInt())
                lines.forEachIndexed { i, s2 -> fit(c, s2, r.left + w * 0.16f, r.top + h * 0.18f + i * h * 0.15f, w * 0.8f, t) }
            }
            Note.TAPE -> {
                val w = man.width() * 0.66f
                val h = man.height() * 0.11f
                val x = man.left + (man.width() - w) * (0.2f + 0.6f * rnd.nextFloat())
                val y = man.top + man.height() * (0.2f + 0.6f * rnd.nextFloat())
                c.rotate(-6f + rnd.nextFloat() * 12f, x + w / 2, y + h / 2)
                val r = RectF(x, y, x + w, y + h)
                paper(c, r, 0xE8E9DDB8.toInt(), curl = false, torn = true)
                val t = marker(h * 0.62f, 0xFF15151A.toInt())
                val text = "PROPERTY OF " + NAMES[v % NAMES.size].uppercase()
                val tw = min(t.measureText(text), w * 0.9f)
                c.save()
                c.scale(tw / t.measureText(text), 1f, r.centerX(), r.centerY())
                c.drawText(text, r.centerX() - t.measureText(text) / 2, r.centerY() + h * 0.22f, t)
                c.restore()
            }
            Note.SCORES -> {
                val w = man.width() * 0.66f
                val h = w * 0.62f
                val x = man.left + (man.width() - w) * (0.2f + 0.6f * rnd.nextFloat())
                val y = man.top + (man.height() - h) * (0.2f + 0.6f * rnd.nextFloat())
                c.rotate(-6f + rnd.nextFloat() * 12f, x + w / 2, y + h / 2)
                val r = RectF(x, y, x + w, y + h)
                paper(c, r, 0xFFFBFAF4.toInt(), curl = false)
                c.drawLine(r.left, r.top + h * 0.24f, r.right, r.top + h * 0.24f, Paint().apply { color = 0x88E04848.toInt(); strokeWidth = max(1f, mm * 0.14f) })
                val t = hand(h * 0.13f, 0xFF15151A.toInt())
                fit(c, SCORE_HEADS[v % SCORE_HEADS.size], r.left + w * 0.07f, r.top + h * 0.19f, w * 0.86f, t)
                val rows = 4
                val rr = Random(s.seed xor 0x5C0)
                repeat(rows) { i ->
                    val score = if (v % 2 == 0) "%d:%02d.%02d".format(1 + rr.nextInt(2), rr.nextInt(60), rr.nextInt(100)) else "%,d".format((rows - i) * (8000 + rr.nextInt(4000)) * 10)
                    val who = INITIALS[(v + i * 3) % INITIALS.size]
                    val ly = r.top + h * (0.4f + i * 0.17f)
                    fit(c, "${i + 1}. $who", r.left + w * 0.07f, ly, w * 0.4f, t)
                    val sw = min(t.measureText(score), w * 0.44f)
                    fit(c, score, r.right - w * 0.07f - sw, ly, w * 0.44f, t)
                }
            }
        }
        c.restore()
    }

    /** A sheet of paper: a soft shadow under it, the sheet, a slight curl of light toward one corner. */
    private fun paper(c: Canvas, r: RectF, color: Int, curl: Boolean, torn: Boolean = false) {
        val sh = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = 0x70000000
            maskFilter = BlurMaskFilter(max(1f, r.width() * 0.03f), BlurMaskFilter.Blur.NORMAL)
        }
        c.drawRect(r.left + r.width() * 0.02f, r.top + r.width() * 0.03f, r.right + r.width() * 0.02f, r.bottom + r.width() * 0.03f, sh)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        if (torn) {
            // Tape's ends torn across.
            val path = Path()
            val n = 6
            path.moveTo(r.left, r.top)
            path.lineTo(r.right, r.top)
            for (i in 0..n) path.lineTo(r.right - (if (i % 2 == 0) 0f else r.height() * 0.12f), r.top + r.height() * i / n)
            path.lineTo(r.left, r.bottom)
            for (i in n downTo 0) path.lineTo(r.left + (if (i % 2 == 0) 0f else r.height() * 0.12f), r.top + r.height() * i / n)
            path.close()
            c.drawPath(path, p)
        } else c.drawRect(r, p)
        if (curl) {
            p.shader = LinearGradient(r.right, r.bottom, r.right - r.width() * 0.35f, r.bottom - r.height() * 0.35f, 0x26000000, 0x00000000, Shader.TileMode.CLAMP)
            c.drawRect(r, p)
            p.shader = null
        }
    }

    /** [text]'s lines in someone's hand, fitted into [r]. */
    private fun hand(c: Canvas, text: String, r: RectF, size: Float, ink: Int) {
        val t = hand(size, ink)
        val lines = text.split('\n')
        val lh = size * 1.18f
        val top = r.centerY() - lh * lines.size / 2 + size * 0.85f
        lines.forEachIndexed { i, s ->
            val w = t.measureText(s)
            val k = min(1f, r.width() * 0.86f / w)
            c.save()
            c.scale(k, 1f, r.centerX(), 0f)
            c.drawText(s, r.centerX() - w / 2, top + i * lh, t)
            c.restore()
        }
    }

    /** [s] from ([x], [y]) (its baseline), squeezed across to [maxW] if it is wider. */
    private fun fit(c: Canvas, s: String, x: Float, y: Float, maxW: Float, t: Paint) {
        val w = t.measureText(s)
        if (w <= maxW) { c.drawText(s, x, y, t); return }
        c.save()
        c.scale(maxW / w, 1f, x, y)
        c.drawText(s, x, y, t)
        c.restore()
    }

    private fun hand(size: Float, ink: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        color = ink
        typeface = Typeface.create("casual", Typeface.NORMAL)
    }

    private fun priceOf(variant: Int) = 9 + variant % 21

    private fun receipt(c: Canvas, r: RectF, v: Int) {
        val t = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF55555C.toInt()
            typeface = Typeface.MONOSPACE
            textSize = r.width() * 0.085f
        }
        val lines = listOf(
            "RETRO STORE",
            "#0${42 + v % 50}  REG 2",
            "",
            "USED GAME",
            "       \$${priceOf(v)}.99",
            "TRADE CREDIT",
            "       -\$${2 + v % 6}.00",
            "",
            "THANK YOU!",
            "%02d/%02d/%02d".format(1 + v % 12, 1 + v % 28, 1 + v % 9),
        )
        val lh = r.height() / (lines.size + 1.5f)
        lines.forEachIndexed { i, s ->
            val w = t.measureText(s)
            val k = min(1f, r.width() * 0.9f / max(1f, w))
            c.save()
            c.scale(k, 1f, r.centerX(), 0f)
            c.drawText(s, if (i == 0 || i == 8) r.centerX() - w / 2 else r.left + r.width() * 0.08f / k, r.top + lh * (i + 1.4f), t)
            c.restore()
        }
    }

    /** How often a box has a note in it, and a label a name in marker. */
    const val NOTE_CHANCE = 0.4f
    const val MARKER_CHANCE = 0.15f

    /** How often a game is (nearly) as new: no scuffs at all. */
    const val CLEAN_CHANCE = 0.12f

    /** How often a case's front has each sticker. */
    const val PRICE_CHANCE = 0.24f
    const val USED_CHANCE = 0.1f
    const val RESIDUE_CHANCE = 0.14f

    /** How often a disc's data side is clean, and its scratched steps. */
    const val DATA_CLEAN_CHANCE = 0.3f
    const val DATA_WEARS = 3
    private const val DATA_ARCS = 14

    /** A label's scratches and scuffs: at least the min, and up to that many more as it is worn. */
    private const val LABEL_ARCS_MIN = 6
    private const val LABEL_ARCS = 30
    private const val LABEL_SCUFFS_MIN = 4
    private const val LABEL_SCUFFS = 20
    private const val COVER_SCUFFS_MIN = 4
    private const val COVER_SCUFFS = 18

    /** How worn a label is torn at its corner, and a spine faded. */
    const val TORN_AT = 0.8f
    const val FADED_AT = 0.7f

    /** A price sticker's size and a USED dot's (mm). */
    const val PRICE_W = 28f
    const val PRICE_H = 14f
    const val USED_D = 19f

    private const val PAPER = 0xFFE9E4D6.toInt()
    private val PRICE_PAPERS = listOf(0xFFF6F3EA.toInt(), 0xFFFFA040.toInt(), 0xFFFFE15A.toInt(), 0xFFB5F06A.toInt(), 0xFFFF8FB8.toInt())

    private val NAMES = listOf("Alex", "Jamie", "Sam", "Robin", "Casey", "Max", "Jordan", "Riley", "Taylor", "Kim")
    private val INITIALS = listOf("AAA", "JMS", "KIM", "RJ", "MAX", "SAM", "ACE", "LOL", "ZZZ", "BOB")
    private val MARKER_INKS = listOf(0xD0161616.toInt(), 0xC81E3A8A.toInt(), 0xC8B01E2A.toInt())
    private val STICKY = listOf(0xFFFFF07A.toInt(), 0xFFFFB0CF.toInt(), 0xFFB8F0A0.toInt(), 0xFFA8DCFF.toInt(), 0xFFFFC98A.toInt())
    private val STICKY_WORDS = listOf(
        "beat it\n6/14/03!!",
        "slot 2 = mine\nDON'T\noverwrite",
        "boss is weak\nto ice",
        "give this\nback Sam!",
        "secret door\nbehind the\nwaterfall",
        "100% except\n1 star >:(",
        "lent to Robin\nsummer '04",
        "best game\never",
    )
    private val CODES = listOf(
        listOf("CODES:", "lvl 4 - 2817", "lives: L L R A", "warp: hold Z"),
        listOf("passwords", "W2 - BXQ7", "W3 - TRMN", "W4 - 9KDF"),
        listOf("cheats!!", "all cars: ↑↑↓B", "big heads: L+R", "moon jump X X"),
    )
    private val SCORE_HEADS = listOf("BEST TIMES", "HIGH SCORES", "TIME TRIALS", "TOP 4")
}
