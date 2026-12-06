package com.santiifm.milou.store.stage3d.stage

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.santiifm.milou.store.stage3d.Tones
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * What hangs round the shelves ([WallDecor]), drawn with android.graphics.Canvas at [scale] pixels per dp: posters on
 * the back wall (a game's poster or flyer, or its box art printed as one), taped or pinned up and a little worn, and
 * keychains of little original pixel charms. Stored through [Unfilm] like the room's other prints, so they show in the
 * colours drawn here.
 */
object WallArt {
    /**
     * A poster [w] x [h] dp hanging [tilt] degrees askew, its soft shadow on the wall round it: [picture] (a poster or a
     * flyer) on paper, or without one [box] art and [title] printed as a shop's poster in the game's [tones]. [variant]:
     * how it is put up (tape at two corners, at four, or pins) and how worn it is. The bitmap is the tilted poster's box
     * plus [MARGIN] all round; its middle is the poster's.
     */
    fun poster(picture: Bitmap?, box: Bitmap?, title: String, tones: Tones, w: Float, h: Float, tilt: Float, variant: Int, scale: Float): Bitmap {
        val a = abs(tilt) * PI.toFloat() / 180f
        val bw = w * cos(a) + h * sin(a) + 2 * MARGIN
        val bh = w * sin(a) + h * cos(a) + 2 * MARGIN
        val bmp = Bitmap.createBitmap(max(1, ceil(bw * scale).toInt()), max(1, ceil(bh * scale).toInt()), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.scale(scale, scale)
        c.translate(bw / 2, bh / 2)
        c.rotate(tilt)
        c.translate(-w / 2, -h / 2)
        val v = ((variant % WallDecor.VARIANTS) + WallDecor.VARIANTS) % WallDecor.VARIANTS
        val paper = RectF(0f, 0f, w, h)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        // Its shadow on the wall: it stands off the wall a little where it isn't stuck down.
        p.color = 0x8A000000.toInt()
        p.maskFilter = BlurMaskFilter(2.6f, BlurMaskFilter.Blur.NORMAL)
        c.drawRect(paper.left + 1f, paper.top + 2f, paper.right + 1.6f, paper.bottom + 2.8f, p)
        p.maskFilter = null
        p.color = PAPER[v % PAPER.size]
        c.drawRect(paper, p)
        if (picture != null) printed(c, picture, w, h, v) else shopPoster(c, box, title, tones, w, h, v)
        wear(c, w, h, v)
        putUp(c, w, h, v)
        return Unfilm.apply(bmp)
    }

    /** A poster or flyer on its paper: a thin white border, or none; a picture far from the paper's shape fits inside it. */
    private fun printed(c: Canvas, pic: Bitmap, w: Float, h: Float, v: Int) {
        val border = if (v % 3 == 0) 0.5f else 2.2f
        val inner = RectF(border, border, w - border, h - border)
        val shape = pic.width.toFloat() / pic.height
        val want = inner.width() / inner.height()
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        if (shape / want in 0.8f..1.25f) {
            // Cover: a little of its edges goes.
            val src = if (shape > want) {
                val sw = pic.height * want
                Rect(((pic.width - sw) / 2).toInt(), 0, ((pic.width + sw) / 2).toInt(), pic.height)
            } else {
                val sh = pic.width / want
                Rect(0, ((pic.height - sh) / 2).toInt(), pic.width, ((pic.height + sh) / 2).toInt())
            }
            c.drawBitmap(pic, src, inner, paint)
        } else {
            // A two-page spread or a narrow ad: whole, on the paper, a little above the middle.
            val s = min(inner.width() / pic.width, inner.height() / pic.height)
            val dw = pic.width * s
            val dh = pic.height * s
            val l = inner.left + (inner.width() - dw) / 2
            val t = inner.top + (inner.height() - dh) * 0.4f
            c.drawBitmap(pic, null, RectF(l, t, l + dw, t + dh), paint)
        }
    }

    /** No poster to be had: the game's box art on a field of its colours, its name and a line under it, as a shop prints. */
    private fun shopPoster(c: Canvas, box: Bitmap?, title: String, tones: Tones, w: Float, h: Float, v: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val field = RectF(1.6f, 1.6f, w - 1.6f, h - 1.6f)
        p.shader = LinearGradient(0f, field.top, 0f, field.bottom, darken(tones.ph, 0.25f), darken(tones.ph2, 0.55f), Shader.TileMode.CLAMP)
        c.drawRect(field, p)
        p.shader = RadialGradient(w / 2, h * 0.36f, w * 0.7f, 0x40FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
        c.drawRect(field, p)
        p.shader = null
        val bandTop = h * 0.74f
        if (box != null) {
            val room = RectF(field.left + 6f, field.top + 6f, field.right - 6f, bandTop - 4f)
            val s = min(room.width() / box.width, room.height() / box.height)
            val dw = box.width * s
            val dh = box.height * s
            val r = RectF(room.centerX() - dw / 2, room.centerY() - dh / 2, room.centerX() + dw / 2, room.centerY() + dh / 2)
            p.color = 0x90000000.toInt()
            p.maskFilter = BlurMaskFilter(2.4f, BlurMaskFilter.Blur.NORMAL)
            c.drawRect(r.left + 0.8f, r.top + 1.6f, r.right + 0.8f, r.bottom + 1.6f, p)
            p.maskFilter = null
            c.drawBitmap(box, null, r, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        }
        // The band: the name in two lines at most, the line under it in the accent.
        p.color = 0xE0101014.toInt()
        c.drawRect(field.left, bandTop, field.right, field.bottom, p)
        val accent = ACCENT[v % ACCENT.size]
        p.color = accent
        c.drawRect(field.left, bandTop, field.right, bandTop + 1.2f, p)
        val t = text(9.5f, 0xFFF4F1EA.toInt(), Typeface.create("sans-serif-condensed", Typeface.BOLD))
        val maxW = field.width() - 6f
        val lines = lines(title.uppercase(), t, maxW, 2)
        val tag = text(5.6f, accent, Typeface.create("sans-serif-condensed", Typeface.BOLD)).apply { letterSpacing = 0.12f }
        val lineH = t.textSize * 1.02f
        // The line under it sits on the band's foot; the name in the middle of what is left.
        val tagY = field.bottom - 2.6f
        val room = tagY - tag.textSize - 1.2f - (bandTop + 1.2f)
        var y = bandTop + 1.2f + (room - lines.size * lineH) / 2 + t.textSize * 0.86f
        for (line in lines) {
            center(c, line, w / 2, y, t, maxW)
            y += lineH
        }
        center(c, TAGS[v % TAGS.size], w / 2, tagY, tag, maxW)
    }

    /** Time on a shop's wall: yellowed a little, darker at its edges, folded once or twice, a corner turned. */
    private fun wear(c: Canvas, w: Float, h: Float, v: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = AGE[v % AGE.size]
        c.drawRect(0f, 0f, w, h, p)
        p.color = 0
        p.shader = RadialGradient(w / 2, h / 2, max(w, h) * 0.72f, intArrayOf(0x00000000, 0x00000000, 0x3A1A1008), floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = null
        // Folds: it came in a magazine, or folded in a box of stock.
        if (v % 2 == 0) crease(c, 0f, h * 0.5f, w, h * 0.5f)
        if (v % 4 == 0) crease(c, w * 0.5f, 0f, w * 0.5f, h)
        if (v % 3 == 1) {
            // A corner turned over: the paper's back shows, a little shadow under it.
            val k = 7f
            val path = Path().apply { moveTo(w - k, h); lineTo(w, h - k); lineTo(w - k, h - k); close() }
            p.color = 0x55000000
            p.maskFilter = BlurMaskFilter(1.2f, BlurMaskFilter.Blur.NORMAL)
            c.drawPath(path, p)
            p.maskFilter = null
            val cut = Path().apply { moveTo(w - k, h); lineTo(w, h); lineTo(w, h - k); close() }
            p.color = WALL
            c.drawPath(cut, p)
            p.color = 0xFFD9D0BC.toInt()
            c.drawPath(path, p)
        }
    }

    private fun crease(c: Canvas, x0: Float, y0: Float, x1: Float, y1: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 0.5f; style = Paint.Style.STROKE }
        val dx = if (x0 == x1) 0.45f else 0f
        val dy = if (y0 == y1) 0.45f else 0f
        p.color = 0x30FFFFFF
        c.drawLine(x0 - dx, y0 - dy, x1 - dx, y1 - dy, p)
        p.color = 0x2C000000
        c.drawLine(x0 + dx, y0 + dy, x1 + dx, y1 + dy, p)
    }

    /** How it is up: tape over its top corners, over all four, or a pin in each top corner. */
    private fun putUp(c: Canvas, w: Float, h: Float, v: Int) {
        when (v % 3) {
            0 -> { tape(c, 2.5f, 1.5f, -38f); tape(c, w - 2.5f, 1.5f, 38f) }
            1 -> { tape(c, 2.5f, 1.5f, -38f); tape(c, w - 2.5f, 1.5f, 38f); tape(c, 2.5f, h - 1.5f, 38f); tape(c, w - 2.5f, h - 1.5f, -38f) }
            else -> { pin(c, 4.5f, 4.5f, PINS[v % PINS.size]); pin(c, w - 4.5f, 4.5f, PINS[(v + 1) % PINS.size]) }
        }
    }

    private fun tape(c: Canvas, x: Float, y: Float, angle: Float) {
        c.save()
        c.rotate(angle, x, y)
        val r = RectF(x - 7.5f, y - 2.6f, x + 7.5f, y + 2.6f)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = 0x24000000
        c.drawRect(r.left + 0.3f, r.top + 0.5f, r.right + 0.3f, r.bottom + 0.5f, p)
        p.color = 0xA8EDE6CF.toInt()
        c.drawRect(r, p)
        // Its torn ends.
        p.color = 0x40FFFFFF
        c.drawRect(r.left, r.top, r.left + 0.6f, r.bottom, p)
        c.drawRect(r.right - 0.6f, r.top, r.right, r.bottom, p)
        c.restore()
    }

    private fun pin(c: Canvas, x: Float, y: Float, color: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = 0x70000000
        p.maskFilter = BlurMaskFilter(1f, BlurMaskFilter.Blur.NORMAL)
        c.drawCircle(x + 0.9f, y + 1.3f, 2.3f, p)
        p.maskFilter = null
        p.shader = RadialGradient(x - 0.7f, y - 0.8f, 2.6f, lighten(color, 0.45f), darken(color, 0.25f), Shader.TileMode.CLAMP)
        c.drawCircle(x, y, 2.2f, p)
        p.shader = null
        p.color = 0xB0FFFFFF.toInt()
        c.drawCircle(x - 0.7f, y - 0.8f, 0.55f, p)
    }

    /**
     * A keychain [WallDecor.KEY_W] wide and [WallDecor.KEY_BASE] + [drop] dp tall: a screw eye at its top (in the
     * plank's lip), a chain, a split ring, and a little pixel [kind] in clear acrylic hanging from it.
     */
    fun keychain(kind: CharmKind, variant: Int, drop: Float, scale: Float): Bitmap {
        val w = WallDecor.KEY_W
        val h = WallDecor.KEY_BASE + drop
        val bmp = Bitmap.createBitmap(max(1, ceil(w * scale).toInt()), max(1, ceil(h * scale).toInt()), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.scale(scale, scale)
        val v = ((variant % WallDecor.VARIANTS) + WallDecor.VARIANTS) % WallDecor.VARIANTS
        val cx = w / 2
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.style = Paint.Style.STROKE
        // The screw eye.
        p.strokeWidth = 0.9f
        p.color = 0xFF8C9098.toInt()
        c.drawCircle(cx, 2.4f, 1.6f, p)
        // The chain: links one way and the other.
        val chainTop = 4.2f
        val chainEnd = chainTop + drop + 2.2f
        p.strokeWidth = 0.55f
        var y = chainTop
        var flat = true
        while (y < chainEnd - 0.4f) {
            p.color = if (flat) 0xFFA9ADB5.toInt() else 0xFF787C84.toInt()
            if (flat) c.drawOval(cx - 0.75f, y, cx + 0.75f, y + 1.9f, p) else c.drawLine(cx, y, cx, y + 1.9f, p)
            y += 1.45f
            flat = !flat
        }
        // The split ring.
        val ringR = 2.5f
        val ringY = chainEnd + ringR
        p.strokeWidth = 0.85f
        p.color = 0xFFB3B7BF.toInt()
        c.drawCircle(cx, ringY, ringR, p)
        p.color = 0xFF7D818A.toInt()
        p.strokeWidth = 0.4f
        c.drawArc(cx - ringR, ringY - ringR, cx + ringR, ringY + ringR, 20f, 120f, false, p)
        p.style = Paint.Style.FILL
        // The charm, its little hole on the ring, turned a touch the way it last swung.
        val (rows, ink) = sprite(kind, v)
        val cols = rows.maxOf { it.length }
        val top = ringY + ringR + 0.6f
        val room = min(CHARM, h - top - 1.6f)
        val cell = min(2f, min(room / cols, room / rows.size))
        val cw = cols * cell
        c.save()
        c.rotate(SWING[v % SWING.size], cx, ringY)
        charm(c, rows, ink, cx - cw / 2, top + 1.6f, cell)
        c.restore()
        return Unfilm.apply(bmp)
    }

    private fun sprite(kind: CharmKind, v: Int): Pair<List<String>, Map<Char, Int>> = when (kind) {
        CharmKind.ROBOT -> ROBOT to ROBOT_INK[v % ROBOT_INK.size]
        CharmKind.SLIME -> SLIME to SLIME_INK[v % SLIME_INK.size]
        CharmKind.ROCKET -> ROCKET to ROCKET_INK
        CharmKind.CACTUS -> CACTUS to CACTUS_INK[v % CACTUS_INK.size]
        CharmKind.HEART -> HEART to HEART_INK[v % HEART_INK.size]
        CharmKind.STAR -> STAR to STAR_INK
        CharmKind.CART -> CART to CART_INK[v % CART_INK.size]
    }

    private inline fun pixels(rows: List<String>, f: (Int, Int, Char) -> Unit) {
        rows.forEachIndexed { y, row -> row.forEachIndexed { x, ch -> if (ch != '.') f(x, y, ch) } }
    }

    /** A sprite cut out of clear acrylic: its pixels grown by a border, then printed, a little shine across it. */
    private fun charm(c: Canvas, rows: List<String>, ink: Map<Char, Int>, ox: Float, oy: Float, cell: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        // The clear acrylic round the pixels: a thin, faintly grey edge (an opaque white one outshone the charm).
        val b = 1.05f
        p.color = 0x50000000
        p.maskFilter = BlurMaskFilter(1f, BlurMaskFilter.Blur.NORMAL)
        pixels(rows) { x, y, _ -> c.drawRect(ox + x * cell - b + 0.5f, oy + y * cell - b + 0.9f, ox + (x + 1) * cell + b + 0.5f, oy + (y + 1) * cell + b + 0.9f, p) }
        p.maskFilter = null
        p.color = ACRYLIC
        pixels(rows) { x, y, _ -> c.drawRoundRect(ox + x * cell - b, oy + y * cell - b, ox + (x + 1) * cell + b, oy + (y + 1) * cell + b, b, b, p) }
        // The hole it hangs by.
        val cols = rows.maxOf { it.length }
        p.color = ACRYLIC
        c.drawCircle(ox + cols * cell / 2, oy - b - 0.6f, 1.3f, p)
        p.color = 0xFF3A3A40.toInt()
        c.drawCircle(ox + cols * cell / 2, oy - b - 0.6f, 0.5f, p)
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

    /** [s] in [max] lines at most of [maxW], by words; the last one cut with an ellipsis when it doesn't all fit. */
    private fun lines(s: String, p: Paint, maxW: Float, max: Int): List<String> {
        val out = ArrayList<String>()
        var line = ""
        val words = s.split(' ').filter { it.isNotEmpty() }
        var i = 0
        while (i < words.size) {
            val next = if (line.isEmpty()) words[i] else "$line ${words[i]}"
            if (p.measureText(next) <= maxW || line.isEmpty()) {
                line = next
                i++
            } else {
                out += line
                line = ""
                if (out.size == max) break
            }
        }
        if (out.size < max && line.isNotEmpty()) out += line
        else if (i < words.size && out.isNotEmpty()) out[out.size - 1] = out.last().trimEnd() + "…"
        return out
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

    private fun lighten(c: Int, k: Float): Int = mix(c, 0xFFFFFFFF.toInt(), k)
    private fun darken(c: Int, k: Float): Int = mix(c, 0xFF000000.toInt(), k)

    private fun mix(a: Int, b: Int, k: Float): Int {
        fun ch(s: Int) = ((((a shr s) and 0xFF) * (1 - k) + ((b shr s) and 0xFF) * k).toInt().coerceIn(0, 255)) shl s
        return (a and 0xFF000000.toInt()) or ch(16) or ch(8) or ch(0)
    }

    /** Room round a poster's print for its shadow and its tape. */
    const val MARGIN = 6f

    /** The largest a charm is drawn (dp). */
    private const val CHARM = 18f

    /** The back wall's colour behind a turned corner (StageSet.backMesh, about where posters hang). */
    private const val WALL = 0xFF140E09.toInt()

    private val PAPER = listOf(0xFFF1ECE0.toInt(), 0xFFEDE5D2.toInt(), 0xFFF4F1EA.toInt())
    private val AGE = listOf(0x14B07A30, 0x22A8742E, 0x0CB07A30, 0x1C9A6A2A, 0x10B07A30, 0x26A06A28)
    private val ACCENT = listOf(0xFFFFC93A.toInt(), 0xFF4FE0FF.toInt(), 0xFFFF5A7A.toInt(), 0xFF8CFF6A.toInt(), 0xFFFF9A2E.toInt(), 0xFFB57CFF.toInt())
    private val TAGS = listOf("OUT NOW", "NOW AVAILABLE", "IN STORES NOW", "AVAILABLE TODAY", "PLAY IT NOW", "NEW RELEASE")
    private val PINS = listOf(0xFFE0403A.toInt(), 0xFF3A7CE0.toInt(), 0xFFF0C23A.toInt(), 0xFF35B860.toInt(), 0xFFE8E8E8.toInt(), 0xFFB05CE0.toInt())
    private val SWING = listOf(-5f, 3f, 7f, -2f, 0f, -7f)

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

    /** The charm's acrylic: clear, faintly grey, so the pixels show through rather than a white sticker. */
    private const val ACRYLIC = 0x8CD3D8E0.toInt()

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

}
