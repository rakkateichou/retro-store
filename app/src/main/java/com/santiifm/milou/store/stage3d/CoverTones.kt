package com.santiifm.milou.store.stage3d

import android.content.Context
import com.santiifm.milou.store.meta.CoverColorCache
import com.santiifm.milou.store.meta.CoverColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File

/**
 * The box art colours the store's 3D objects are built in, on both screens (the top screen's shelves and pages, the
 * bottom screen's turntable): one [CoverColorCache] for the process, on `cover-colors.tsv`, so a game has the same
 * spine, back and placeholders on both screens and in the next session, and each cover is looked at once.
 *
 * The file is read off the main thread ([load]); until then [tones] gives the made-up tones and reads nothing.
 */
class CoverTones internal constructor(private val cache: CoverColorCache) {
    /** Whether the file has been read. */
    @Volatile
    var ready = false
        private set

    /** Reads the file (not on the main thread; once). */
    fun load() {
        cache.load()
        ready = true
    }

    /** The colours known for [consoleId]'s cover [coverName]; null until the file is read or the cover looked at. */
    fun colorsOf(consoleId: String, coverName: String): CoverColors? = if (ready) cache[key(consoleId, coverName)] else null

    /** The tones of the game [id] ([title]) whose cover is [consoleId]'s [coverName]: its cover's when known. */
    fun tones(id: String, title: String, consoleId: String, coverName: String): Tones =
        colorsOf(consoleId, coverName).let { Tones.of(id, title, it?.vivid, it?.average) }

    /** The cover's colours: the ones known, or [read] from its art now (off the main thread) and kept. */
    fun learn(consoleId: String, coverName: String, read: () -> CoverColors?): CoverColors? =
        cache.getOrPut(key(consoleId, coverName), read)

    companion object {
        /** A cover's line in the file: the console and the cover's name (no tabs or line breaks). */
        fun key(consoleId: String, coverName: String): String = "$consoleId/$coverName".replace('\t', ' ').replace('\n', ' ')

        private var shared: CoverTones? = null

        /** The process's (main thread); the first call starts reading the file on IO. */
        fun of(context: Context): CoverTones = shared ?: CoverTones(
            CoverColorCache(File(context.applicationContext.filesDir, CoverColorCache.FILE)),
        ).also { tones ->
            shared = tones
            CoroutineScope(Dispatchers.IO).launch { tones.load() }
        }
    }
}
