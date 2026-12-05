package com.santiifm.milou.store.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** The mockup's line icons (24 x 24, stroked in the current colour) and the logo. */
object RetroIcons {
    private fun circle(cx: Float, cy: Float, r: Float) = "M${cx - r},${cy}a$r,$r 0 1,0 ${2 * r},0a$r,$r 0 1,0 ${-2 * r},0"

    private fun line(name: String, vararg paths: String): ImageVector {
        val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        for (d in paths) {
            b.addPath(
                pathData = addPathNodes(d),
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
        return b.build()
    }

    val search = line("search", circle(10.5f, 10.5f, 6.5f), "M15.5 15.5l5 5")
    val check = line("check", "M5 12.5l4.5 4.5L19 7.5")
    val trophy = line(
        "trophy", "M7.5 4h9v5.5a4.5 4.5 0 0 1-9 0z",
        "M7.5 6H4.5v1.5a3.5 3.5 0 0 0 3.3 3.5M16.5 6h3v1.5a3.5 3.5 0 0 1-3.3 3.5M12 14v3.5M8.5 20.5h7M9.5 17.5h5",
    )
    val clock = line("clock", circle(12f, 12f, 8f), "M12 7.5V12l3 2")
    val down = line("down", "M12 4v11M7 10.5l5 5 5-5M5 20h14")
    val backspace = line("backspace", "M9 6h10.5v12H9l-5.5-6z", "M12 9.5l5 5M17 9.5l-5 5")
    val folder = line("folder", "M3.5 7V18.5h17V8.5H11.5L9.5 6h-6z")
    val file = line("file", "M6.5 3.5h7l4 4v13h-11z", "M13.5 3.5v4h4")
    val lang = line("lang", "M4 6h9M8.5 4v2M6 6c.6 3.5 3 6.5 6 8M11 6c-.8 4-3.6 7.4-7 9", "M13 20l4-9 4 9M14.5 17h5")
    val trash = line("trash", "M4 7h16M9.5 7V4.5h5V7", "M6.5 7l1 13h9l1-13", "M10 11v5.5M14 11v5.5")

    /** The store's mark: an amber tile with a cartridge. */
    val logo: ImageVector = ImageVector.Builder("logo", 24.dp, 24.dp, 24f, 24f).apply {
        addPath(addPathNodes("M7 1h10a6 6 0 0 1 6 6v10a6 6 0 0 1-6 6H7a6 6 0 0 1-6-6V7a6 6 0 0 1 6-6z"), fill = SolidColor(Retro.accent))
        addPath(
            addPathNodes("M7 6.5h10a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1h-2.2v-2.3h-1.6v2.3H10.8v-2.3H9.2v2.3H7a1 1 0 0 1-1-1v-10a1 1 0 0 1 1-1z"),
            fill = SolidColor(Retro.onAccent),
        )
        addPath(addPathNodes("M9.6 8.6h4.8a1 1 0 0 1 1 1v2.6a1 1 0 0 1-1 1H9.6a1 1 0 0 1-1-1V9.6a1 1 0 0 1 1-1z"), fill = SolidColor(Retro.accent))
    }.build()
}
