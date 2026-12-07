package com.santiifm.milou.store.state

/**
 * Settings > About: where the store's data and media come from, the app it grew from, and its music, each track
 * credited as `assets/music/CREDITS.txt` credits it (with the note of what was changed, which CC BY asks for).
 */
object Credits {
    val SOURCES = listOf(
        Credit(
            "LaunchBox Games Database", "gamesdb.launchbox-app.com",
            listOf("Game facts, gameplay screenshots, title screens, box fronts and video links."),
        ),
        Credit("YouTube", "youtube.com", listOf("Trailers and gameplay videos, played from YouTube.")),
        Credit("libretro-thumbnails", "github.com/libretro-thumbnails", listOf("Box art.")),
        Credit("Willow Bough (1887)", "William Morris · The Metropolitan Museum of Art",
            listOf("Library wallpaper. Cropped to one repeat from the museum’s public-domain scan (Open Access, CC0).",
                "metmuseum.org/art/collection/search/384022")),
        Credit("Milou", "santiifm, github.com/santiifm/milou", listOf("The app Retro Store is built on.")),
    )

    /** The sources, then the music as [creditsTxt] (CREDITS.txt) credits it. */
    fun of(creditsTxt: String): List<Credit> = SOURCES + music(creditsTxt)

    /**
     * CREDITS.txt's blocks (split at blank lines): its heading and note as "Background music", then one credit per
     * track block (a block that starts with the track's file name; its next line is `"Title" ... - Author`).
     */
    fun music(creditsTxt: String): List<Credit> {
        val blocks = creditsTxt.replace("\r\n", "\n").split(Regex("\n\\s*\n"))
            .map { b -> b.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.all { c -> c == '=' } } }
            .filter { it.isNotEmpty() }
        val out = ArrayList<Credit>()
        val note = blocks.takeWhile { !isTrack(it) }.flatten()
        if (note.isNotEmpty()) out += Credit(note.first(), "", note.drop(1))
        for (block in blocks.filter(::isTrack)) {
            val m = TITLE.find(block.getOrNull(1).orEmpty())
            out += if (m == null) Credit(block.first(), "", block.drop(1))
            else Credit(m.groupValues[1], m.groupValues[3].trim(), listOfNotNull(m.groupValues[2].trim().ifEmpty { null }) + block.drop(2))
        }
        return out
    }

    private fun isTrack(block: List<String>) = block.first().endsWith(".ogg")

    /** `"Bossa Nova" (file "8bit Bossa.mp3") - Joth`: the title, what follows it, the author. */
    private val TITLE = Regex("""^"([^"]+)"(.*?) - (.+)$""")
}
