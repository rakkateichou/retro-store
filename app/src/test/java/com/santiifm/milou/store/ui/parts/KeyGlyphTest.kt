package com.santiifm.milou.store.ui.parts

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A glyph's label is laid out centred both ways in its pill: no font padding, its line box trimmed to one em. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class KeyGlyphTest {
    @get:Rule
    val compose = createComposeRule()

    private fun layoutOf(label: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(label).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(results)
        return results.single()
    }

    @Test
    fun `the label has no font padding and a line box of one em, centred on the text`() {
        compose.setContent { KeyGlyph("Y") }

        val style = layoutOf("Y").layoutInput.style
        assertEquals(false, style.platformStyle?.paragraphStyle?.includeFontPadding)
        assertEquals(LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both), style.lineHeightStyle)
        assertEquals(style.fontSize, style.lineHeight)
        assertEquals(TextAlign.Center, style.textAlign)
    }

    @Test
    fun `a pill's label (L1) is laid out the same way`() {
        compose.setContent { KeyGlyph("L1") }

        val style = layoutOf("L1").layoutInput.style
        assertEquals(false, style.platformStyle?.paragraphStyle?.includeFontPadding)
        assertEquals(11.sp, style.lineHeight)
    }
}
