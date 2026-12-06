package com.santiifm.milou.core.covers

import com.santiifm.milou.core.naming.RomName
import org.junit.Assert.assertEquals
import org.junit.Test
import java.text.Normalizer
import java.util.Locale

/** The thumbnail list's index takes its titles by the quick paths; they must say what the full ones said. */
class ThumbnailIndexFastPathTest {
    private val names = listOf(
        "Chrono Trigger (USA)", "[BIOS] PlayStation (USA) (v3.0)", "Grim Adventures of Billy & Mandy, The (USA)",
        "Pokémon - Edición Esmeralda (Spain)", "007 - From Russia with Love (Asia) (En)", "Final Fantasy VII (USA) (Disc 1)",
        "Tetris  -  (World)", "(Proto)", "Super Mario Bros. 3 [T+Fre]", "Æon Flux (USA)", "Ōkami (Japan)",
        "Name: Sub*title? <Deluxe> | \"Edition\"", "Dragon Quest V - Tenkuu no Hanayome (Japan) (Rev 1) (Alt 2)",
        "Mega Man X3 (Europe) (En,Fr,De)", "Sonic & Knuckles + Sonic the Hedgehog 3 (World)", "a", "  The  ", "-",
        "Wario Land II (USA, Europe) (SGB Enhanced) (GB Compatible)", "Zelda no Densetsu - Kamigami no Triforce (Japan)",
    )

    // What looseTitle did before (Normalizer and regexes on every title).
    private fun looseBefore(title: String): String {
        val plain = Normalizer.normalize(title, Normalizer.Form.NFD).replace(Regex("""\p{Mn}+"""), "").lowercase(Locale.ROOT)
        return plain.split(Regex("""[^a-z0-9]+""")).filter { it.isNotEmpty() && it !in setOf("the", "and", "a", "an") }.joinToString("")
    }

    @Test
    fun `a name's title, loose title and thumbnail name are what the full parse gave`() {
        for (n in names) {
            val file = "$n.x"
            assertEquals(n, RomName.parse(file).title, RomName.title(file))
            val title = RomName.parse(file).title
            assertEquals(n, looseBefore(title), LibretroThumbnails.looseTitle(title))
            assertEquals(n, Regex("""[&*/:`<>?\|"]""").replace(n, "_"), LibretroThumbnails.thumbnailName(n))
        }
    }
}
