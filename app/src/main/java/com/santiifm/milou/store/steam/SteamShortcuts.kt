package com.santiifm.milou.store.steam

import android.util.Log
import java.io.File
import java.io.IOException

internal object SteamShortcuts {
    private val invalid = Regex("""[\\/:*?"<>|\p{Cntrl}]""")
    private val tag = Regex("""\[steamappid]\s+(\d+)""")

    fun sync(folder: File, installed: List<SteamGame>): List<File> {
        if (installed.isEmpty() || (!folder.isDirectory && !folder.mkdirs())) return emptyList()
        val present = folder.listFiles().orEmpty().mapNotNullTo(HashSet()) { file ->
            if (!file.extension.equals("steamappid", true) || file.length() > 1024 || !file.isFile) null
            else try { file.useLines { lines -> lines.firstNotNullOfOrNull { tag.matchEntire(it.trim())?.groupValues?.get(1)?.toIntOrNull() } } }
            catch (_: IOException) { null }
        }
        return installed.mapNotNull { game ->
            if (game.appId in present) return@mapNotNull null
            val title = game.name.replace(invalid, "_").take(55).trim().trimEnd('.').ifBlank { "Steam" }
            val plain = File(folder, "$title.steamappid")
            val file = if (plain.exists()) File(folder, "$title (${game.appId}).steamappid") else plain
            try {
                if (!file.createNewFile()) return@mapNotNull null
                try { file.writeText("[steamappid] ${game.appId}\n") }
                catch (e: IOException) { file.delete(); throw e }
                file
            } catch (e: IOException) {
                Log.w("SteamLibrary", "Could not export Steam app ${game.appId}", e)
                null
            }
        }
    }
}
