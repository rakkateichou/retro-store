package com.santiifm.milou.store.stage3d.kit

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.santiifm.milou.store.stage3d.PrintShop

/** Plastic moulding and the writable paper label. The metalwork is a separate lit mesh. */
internal object FloppyPrint {
    fun draw(width: Int, height: Int, title: String? = null, grey: Boolean = false): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bitmap)
        c.scale(width / 90f, height / 94f)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
        p.shader = LinearGradient(0f, 0f, 85f, 95f, 0xff42454a.toInt(), 0xff23262a.toInt(), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, 90f, 94f, p)
        p.shader = null
        // Recess behind the moving shutter and write-protect tab.
        p.color = 0xff16181b.toInt()
        c.drawRoundRect(RectF(18f, -1f, 77.8f, 31.4f), 1f, 1f, p)
        c.drawRect(4f, 85f, 10f, 91f, p)
        c.drawRect(80f, 85f, 86f, 91f, p)
        p.color = 0xff62666b.toInt()
        c.drawRect(4.4f, 87.5f, 9.6f, 90.6f, p)
        if (title == null) {
            p.color = 0xff131619.toInt()
            c.drawCircle(45f, 48.2f, 13.6f, p)
            p.color = 0xff3a3d41.toInt()
            c.drawRoundRect(RectF(17f, 65f, 73f, 86f), 1.5f, 1.5f, p)
            for (x in listOf(5f, 85f)) c.drawCircle(x, 36f, 1.2f, p)
        } else {
            p.color = 0xff111519.toInt()
            c.drawRoundRect(RectF(4.4f, 38.5f, 85.8f, 84.7f), 1.8f, 1.8f, p)
            p.color = 0xffe2ddc9.toInt()
            c.drawRoundRect(RectF(5.5f, 39.5f, 84.5f, 83.5f), 1.1f, 1.1f, p)
            p.color = listOf(0xffa64c32, 0xff327574, 0xff506989, 0xff805575)[Math.floorMod(title.hashCode(), 4)].toInt()
            c.drawRect(5.6f, 40.8f, 84.4f, 47f, p)
            p.color = Color.WHITE
            p.typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            p.textSize = 3.6f
            c.drawText("3½″", 8f, 45.2f, p)
            p.textAlign = Paint.Align.RIGHT
            c.drawText("DISK  1", 82f, 45.2f, p)
            p.textAlign = Paint.Align.LEFT
            p.color = 0xffadb2a7.toInt()
            for (y in listOf(60f, 69f, 78f)) c.drawRect(9f, y, 81f, y + 0.3f, p)
            p.color = 0xff273950.toInt()
            p.typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD_ITALIC)
            p.textSize = 6.4f
            val words = title.split(' ')
            val lines = mutableListOf("")
            for (word in words) {
                val joined = (lines.last() + " " + word).trim()
                if (lines.last().isNotEmpty() && p.measureText(joined) > 71f && lines.size == 1) lines.add(word)
                else lines[lines.lastIndex] = joined
            }
            for ((index, line) in lines.withIndex()) {
                p.textScaleX = (71f / p.measureText(line).coerceAtLeast(1f)).coerceAtMost(1f)
                c.drawText(line, 9f, 59f + index * 9f, p)
                p.textScaleX = 1f
            }
            p.color = 0xff85898b.toInt()
            c.drawPath(Path().apply { moveTo(6f, 13f); lineTo(9f, 8f); lineTo(12f, 13f); close() }, p)
        }
        return if (grey) PrintShop.grey(bitmap).also { bitmap.recycle() } else bitmap
    }
}
