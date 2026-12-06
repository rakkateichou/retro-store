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
 * label, sometimes a name in marker, and sometimes a note left in the box (a sticky note, a shop's receipt, a page of
 * codes, a strip of tape with an owner's name, an index card of best times). Drawn over the kit's prints; the words
 * are made up. [of] is pure; the draw functions paint on a print's canvas.
 */
object Wear {
    enum class Note { STICKY, RECEIPT, CODES, TAPE, SCORES }

    /** What [of] gives a game: its [note] (null: none), how scuffed its label is (0..1), a [marker] name or none. */
    data class Spec(val seed: Int, val note: Note?, val scuff: Float, val marker: String?, val noteVariant: Int)

    fun of(title: String): Spec {
        val seed = title.hashCode() * 0x2C1B3C6D + 0x297A2D39
        val r = Random(seed)
        val note = if (r.nextFloat() < NOTE_CHANCE) Note.entries[r.nextInt(Note.entries.size)] else null
        val scuff = if (r.nextFloat() < 0.25f) 0f else 0.25f + 0.75f * r.nextFloat()
        val marker = if (r.nextFloat() < MARKER_CHANCE) NAMES[r.nextInt(NAMES.size)] else null
        return Spec(seed, note, scuff, marker, r.nextInt(1000))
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
        val arcs = (s.scuff * 14).toInt()
        repeat(arcs) {
            val rr = hole + (r - hole) * (0.15f + 0.8f * rnd.nextFloat())
            val start = rnd.nextFloat() * 360f
            val sweep = 10f + rnd.nextFloat() * 50f
            p.strokeWidth = max(0.6f, mm * (0.08f + 0.1f * rnd.nextFloat()))
            p.color = if (rnd.nextBoolean()) 0x58FFFFFF else 0x3A000000
            c.drawArc(cx - rr, cy - rr, cx + rr, cy + rr, start, sweep, false, p)
        }
        straight(c, p, rnd, (s.scuff * 4).toInt(), cx - r, cy - r, cx + r, cy + r, mm)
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

    /** Wear on a rectangular label ([bmp] whole): scuffs, a worn top corner, the owner's name in marker if it has one. */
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
        straight(c, p, rnd, (s.scuff * 9).toInt(), 0f, 0f, w, h, mm)
        if (s.scuff > 0.5f) {
            // A corner rubbed pale where fingers pull it out.
            p.style = Paint.Style.FILL
            val right = rnd.nextBoolean()
            val x = if (right) w else 0f
            p.shader = android.graphics.RadialGradient(x, 0f, min(w, h) * 0.22f * s.scuff, 0x70FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h, p)
            p.shader = null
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
            p.strokeWidth = max(0.6f, mm * (0.06f + 0.08f * rnd.nextFloat()))
            p.color = if (rnd.nextInt(3) == 0) 0x2A000000 else 0x38FFFFFF
            c.drawLine(x, y, x + cos(a) * len, y + sin(a) * len, p)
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
            "       \$${9 + v % 21}.99",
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
