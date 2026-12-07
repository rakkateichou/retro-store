package com.santiifm.milou.store.stage3d.kit

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import com.santiifm.milou.store.stage3d.Tones
import kotlin.math.min
import kotlin.random.Random

/** Printed board and paper inserts at the proportions of a two-part DOS retail box. */
internal object BigBoxPrints {
    private val cream = 0xFFF1E4C8.toInt()
    private val ink = 0xFF302C28.toInt()

    private fun sheet(w: Int, h: Int, pageHeight: Float = 241f, draw: (Canvas, Paint) -> Unit): Bitmap =
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
            val canvas = Canvas(it)
            canvas.scale(w / 190f, h / pageHeight)
            draw(canvas, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        }

    private fun artFit(c: Canvas, art: Bitmap, area: RectF, p: Paint) {
        val scale = min(area.width() / art.width, area.height() / art.height)
        val dx = art.width * scale / 2
        val dy = art.height * scale / 2
        c.drawBitmap(art, null, RectF(area.centerX() - dx, area.centerY() - dy, area.centerX() + dx, area.centerY() + dy), p)
    }

    private fun title(c: Canvas, text: String, x: Float, y: Float, size: Float, color: Int, width: Int) {
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create("serif", Typeface.BOLD)
            textSize = size
            this.color = color
        }
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, p, width)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setIncludePad(false).setMaxLines(3)
            .setEllipsize(TextUtils.TruncateAt.END).build()
        c.save()
        c.translate(x, y)
        layout.draw(c)
        c.restore()
    }

    fun cover(art: Bitmap?, name: String, tones: Tones, w: Int, h: Int): Bitmap = sheet(w, h) { c, p ->
        c.drawColor(tones.back)
        if (art != null && art.width < art.height) {
            artFit(c, art, RectF(0f, 0f, 190f, 241f), p)
        } else {
            c.drawColor(cream)
            p.color = tones.back
            c.drawRect(0f, 0f, 190f, 102f, p)
            title(c, name, 11f, 10f, 19f, cream, 168)
            if (art != null) artFit(c, art, RectF(8f, 102f, 182f, 222f), p)
            p.color = ink
            p.typeface = Typeface.MONOSPACE
            p.textSize = 6.4f
            c.drawText("3½-INCH DISKETTE", 11f, 232f, p)
        }
    }

    fun booklet(name: String, tones: Tones, w: Int, h: Int): Bitmap = sheet(w, h, 114f) { c, p ->
        c.drawColor(cream)
        p.color = tones.spine
        c.drawRect(0f, 0f, 8f, 114f, p)
        c.drawRect(16f, 31f, 175f, 32f, p)
        p.color = ink
        p.typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        p.textSize = 14f
        c.drawText("PLAYER’S MANUAL", 16f, 25f, p)
        title(c, name, 16f, 38f, 15f, ink, 156)
        p.textSize = 5.6f
        c.drawText("REFERENCE & INSTALLATION", 16f, 105f, p)
        p.color = 0xFF837C70.toInt()
        for (y in listOf(24f, 81f)) c.drawRect(3f, y, 4.1f, y + 9f, p)
    }

    fun liner(w: Int, h: Int): Bitmap = sheet(w, h) { c, p ->
        c.drawColor(0xFFD3B991.toInt())
        val random = Random(72)
        p.strokeWidth = 0.4f
        p.color = 0x33836C50
        repeat(2200) {
            val x = random.nextFloat() * 190f
            val y = random.nextFloat() * 241f
            c.drawLine(x, y, x + random.nextFloat() * 1.1f, y + 0.35f, p)
        }
        p.color = 0xFFB29873.toInt()
        for (x in listOf(0f, 190f)) for (y in listOf(0f, 241f)) {
            c.drawLine(x, y, if (x == 0f) 10f else 180f, if (y == 0f) 10f else 231f, p)
        }
    }
}
