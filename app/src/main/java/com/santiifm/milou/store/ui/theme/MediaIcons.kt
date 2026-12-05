package com.santiifm.milou.store.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** The media strip's and the viewer's icons, in [RetroIcons]' style (24 x 24, white, tinted where they are drawn). */
object MediaIcons {
    private fun icon(name: String, fill: List<String> = emptyList(), stroke: List<String> = emptyList()): ImageVector {
        val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        for (d in fill) b.addPath(pathData = addPathNodes(d), fill = SolidColor(Color.White))
        for (d in stroke) {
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

    val play = icon("play", fill = listOf("M8 5.2v13.6a.8.8 0 0 0 1.2.7l10.6-6.8a.8.8 0 0 0 0-1.4L9.2 4.5A.8.8 0 0 0 8 5.2z"))
    val pause = icon("pause", fill = listOf("M6.5 5h3.5v14H6.5z", "M14 5h3.5v14H14z"))
    val back = icon("back", stroke = listOf("M4 12a8 8 0 1 0 2.4-5.7", "M4 4v4.5h4.5"), fill = listOf())
    val forward = icon("forward", stroke = listOf("M20 12a8 8 0 1 1-2.4-5.7", "M20 4v4.5h-4.5"))
    val sound = icon("sound", fill = listOf("M4 9h3.5L12 5v14l-4.5-4H4z"), stroke = listOf("M15.5 9a4 4 0 0 1 0 6", "M18 6.5a7.5 7.5 0 0 1 0 11"))
    val muted = icon("muted", fill = listOf("M4 9h3.5L12 5v14l-4.5-4H4z"), stroke = listOf("M16 9.5l5 5", "M21 9.5l-5 5"))
    val close = icon("close", stroke = listOf("M6 6l12 12", "M18 6L6 18"))
}
