package com.santiifm.milou.store.ui

/**
 * Milou r: a long text cut to what a few lines can show before it is measured. A Text with maxLines still shapes
 * every character it is given: a game's description of a few thousand characters took 6-22 ms of the main thread
 * to measure, on every game the cursor passed. Cut at [maxChars] (at the word before it), the Text's own ellipsis
 * still ends it where its lines run out, as long as [maxChars] is more than they hold. Pure.
 */
object TextClip {
    /** [text] if it is at most [maxChars] long, else its words up to there and an ellipsis. */
    fun words(text: String, maxChars: Int): String {
        if (text.length <= maxChars) return text
        val cut = text.lastIndexOf(' ', maxChars).takeIf { it > maxChars / 2 } ?: maxChars
        return text.substring(0, cut).trimEnd(' ', ',', ';', ':', '-') + "…"
    }

    /** About how many characters a line of body text holds on the widest column the store has (a margin over it). */
    const val LINE_CHARS = 110
}
