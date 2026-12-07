package com.santiifm.milou.store.abandonware

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AbandonwarePagesTest {
    private fun fileRow(title: String, slug: String) = """
        <div class="game-downloads__platform"><span class="game-downloads__platform-title">$title</span>
        <a class="game-downloads__platform-download" href="/download/$slug" data-file-size="128"></a></div>"""

    @Test fun `files and screenshots follow the selected edition`() {
        val doc = Jsoup.parse("""
            <script type="application/ld+json">{"@type":"VideoGame","operatingSystem":"DOS","author":{"name":"DOS Studio"},"genre":"Puzzle"}</script>
            <script>const platformGalleries = {"DOS":{"items":[{"src":"/media/dos.png"}]},"Windows":{"items":[{"src":"/media/win.png"}]}};</script>
            <details class="game-metadatas__accordion"><summary class="game-metadatas__accordion-header">
            <span class="game-metadatas__label">Windows</span></summary><div class="game-metadatas__line">
            <span class="game-metadatas__label">Developer</span><span>Port Studio</span></div></details>
            <div id="downloads_dos">${fileRow("Floppy", "dos")}</div><div id="downloads_windows">${fileRow("CD", "win")}</div>
            <div id="extras_windows">${fileRow("Patch", "patch")}</div>
        """)
        val windows = AbandonwarePages.parse(doc, "Windows")
        assertEquals("Port Studio", windows.developer)
        assertEquals(listOf("Puzzle"), windows.genres)
        assertEquals(listOf(AbandonwareCatalog.HOST + "/media/win.png"), windows.shots)
        assertEquals(listOf(ClassicDownload("CD", AbandonwareCatalog.HOST + "/download/win", 128)), windows.downloads)
        assertEquals("DOS Studio", AbandonwarePages.parse(doc, "DOS").developer)
    }

    @Test fun `a Windows listing can publish its only description in the page head`() {
        val doc = Jsoup.parse("""<meta name="description" content="A Windows hidden-object game.">
            <script type="application/ld+json">{"@type":"VideoGame","operatingSystem":"Windows"}</script>""")
        assertEquals("A Windows hidden-object game.", AbandonwarePages.parse(doc, "Windows").description)
        assertEquals(null, AbandonwarePages.parse(doc, "DOS").description)
    }

    @Test fun `purchase and extra links stay on the source page`() {
        val doc = Jsoup.parse("""<script type="application/ld+json">{"@type":"VideoGame"}</script>
            <a href="https://example.com/shop">Buy</a><div id="extras_dos">${fileRow("Manual", "manual")}</div>""")
        assertTrue(AbandonwarePages.parse(doc, "DOS").downloads.isEmpty())
    }
}
