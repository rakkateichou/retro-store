package com.santiifm.milou.core.covers

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Milou r: the cover URLs already worked out, kept in a file in the app's files dir (a line per cover,
 * `key<TAB>url<TAB>saved at ms`), so the next start doesn't work them out again. Working one out needs its console's
 * libretro list read and indexed: at a cold start on the Thor that took 0.4-3 s per console before a shelf's first
 * box art could be drawn, while the art itself was 10 ms away in the image cache.
 *
 * A line lasts [maxAgeMs] (the lists' own age, so an answer is never older than the list it came from). The file is
 * read once, by [load] (on a background dispatcher: [loaded] says whether that has happened); one with a line that
 * doesn't parse (a write cut short), an expired line, a key twice or no line break at its end is rewritten clean as it
 * is read. Thread-safe.
 */
class CoverUrlCache(private val file: File, private val maxAgeMs: Long, private val clock: () -> Long = System::currentTimeMillis) {
    private val map = HashMap<String, String>()

    @Volatile
    var loaded = false
        private set

    // Whether the file ends with a line break (or is empty): a line appended after one that was cut short would join it.
    private var endsWithBreak = true

    @Synchronized
    operator fun get(key: String): String? {
        load()
        return map[key]
    }

    /** Remembers [url] for [key] and appends it to the file (nothing when it has it; a key with a tab or line break isn't kept). */
    @Synchronized
    fun put(key: String, url: String) {
        if (!fits(key) || !fits(url) || url.isEmpty()) return
        load()
        if (map[key] == url) return
        map[key] = url
        try {
            file.parentFile?.mkdirs()
            file.appendText((if (endsWithBreak) "" else "\n") + line(key, url, clock()))
            endsWithBreak = true
        } catch (e: IOException) {
            // Kept for this run only.
        }
    }

    /** Reads the file, the first time only; rewrites it clean when it isn't (see the class). Any thread but the main one. */
    @Synchronized
    fun load() {
        if (loaded) return
        try {
            if (!file.isFile) return
            val text = file.readText()
            if (text.isEmpty()) return
            endsWithBreak = text.endsWith('\n')
            var clean = endsWithBreak
            val now = clock()
            val saved = HashMap<String, Long>()
            for (l in text.split('\n').let { if (endsWithBreak) it.dropLast(1) else it }) {
                val e = parse(l)
                if (e == null || now - e.third > maxAgeMs || e.third > now || e.first in map) {
                    clean = false
                    if (e == null || now - e.third > maxAgeMs || e.third > now) continue
                }
                map[e.first] = e.second
                saved[e.first] = e.third
            }
            if (!clean) rewrite(saved)
        } catch (e: IOException) {
            // Worked out again this run.
        } finally {
            loaded = true
        }
    }

    /** Writes the file anew from what was read, through a temporary file (a kill mid-write leaves the old one). */
    private fun rewrite(saved: Map<String, Long>) {
        val tmp = File(file.path + ".tmp")
        try {
            tmp.writeText(map.entries.joinToString("") { (k, u) -> line(k, u, saved[k] ?: clock()) })
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            endsWithBreak = true
        } catch (e: IOException) {
            tmp.delete()
        }
    }

    companion object {
        /** The file's name in the files dir (its number goes up when the way covers are matched changes). */
        const val FILE = "cover-urls-1.tsv"

        private fun fits(s: String) = '\t' !in s && '\n' !in s && '\r' !in s

        fun line(key: String, url: String, at: Long) = "$key\t$url\t$at\n"

        /** A line of the file (key, url, saved at), or null when it isn't one. */
        fun parse(line: String): Triple<String, String, Long>? {
            val f = line.split('\t')
            if (f.size != 3 || f[0].isEmpty() || f[1].isEmpty()) return null
            val at = f[2].toLongOrNull() ?: return null
            return Triple(f[0], f[1], at)
        }
    }
}
