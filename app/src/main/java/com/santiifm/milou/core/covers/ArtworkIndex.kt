package com.santiifm.milou.core.covers

import com.santiifm.milou.core.media.MediaKey
import java.io.File
import java.text.Normalizer
import java.util.Locale

/** Exact edition/serial first, then the title with ROM region and format tags removed. */
internal class ArtworkIndex(private val entries: Map<String, String>) {
    fun find(name: String, titleId: String? = null): String? {
        titleId?.let { entries["#" + it.uppercase(Locale.ROOT)]?.let { art -> return art } }
        SERIAL.find(name)?.let { serial -> entries["#" + serial.value.replace("-", "").uppercase(Locale.ROOT)]?.let { return it } }
        return entries[key(name)] ?: entries[titleKey(name)]
    }

    companion object {
        private val SERIAL = Regex("""(?i)(?<![a-z0-9])(?:010[0-9a-f]{13}|[a-z]{4}-?[0-9]{5})(?![a-z0-9])""")
        private val SYMBOLS = Regex("[™®©]")
        private val LATIN = Regex("""\p{IsLatin}+""")
        private val MARKS = Regex("""\p{M}+""")
        private val NON_WORD = Regex("""[^\p{L}\p{N}\p{M}]""")

        internal fun key(name: String): String {
            val text = name.lowercase(Locale.ROOT).replace(SYMBOLS, "").replace("&", "and").replace("+", "plus")
            val normalized = Normalizer.normalize(text, Normalizer.Form.NFKC)
            return LATIN.replace(normalized) { Normalizer.normalize(it.value, Normalizer.Form.NFD).replace(MARKS, "") }
                .replace(NON_WORD, "")
        }

        private fun titleKey(name: String) = key(MediaKey.display(MediaKey.title(name)))

        fun local(dir: File?): ArtworkIndex {
            val entries = HashMap<String, String>()
            if (dir?.isDirectory == true) {
                dir.walkTopDown().maxDepth(3).filter {
                    it.isFile && it.extension.lowercase(Locale.ROOT) in setOf("png", "jpg", "jpeg", "webp")
                }.sortedBy { it.path }.forEach { file ->
                    val path = file.absolutePath
                    val name = file.nameWithoutExtension
                    entries.putIfAbsent(key(name), path)
                    entries.putIfAbsent(titleKey(name), path)
                    SERIAL.find(name)?.let { entries.putIfAbsent("#" + it.value.replace("-", "").uppercase(Locale.ROOT), path) }
                }
            }
            return ArtworkIndex(entries)
        }
    }
}
