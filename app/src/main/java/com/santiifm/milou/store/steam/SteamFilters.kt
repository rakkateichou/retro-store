package com.santiifm.milou.store.steam

import android.content.Context
import com.santiifm.milou.store.StorePrefs
import dagger.hilt.android.qualifiers.ApplicationContext
import java.nio.ByteBuffer
import javax.inject.Inject
import javax.inject.Singleton

/** Each sorted record from tools/steam-filters is a four-byte ID, one flag byte and a two-byte year. */
internal class SteamListings(bytes: ByteArray) {
    private val data = ByteBuffer.wrap(bytes)
    private val ids = IntArray(bytes.size / RECORD_BYTES) { data.getInt(it * RECORD_BYTES) }

    operator fun get(appId: Int): SteamListing? {
        val index = ids.binarySearch(appId)
        if (index < 0) return null
        val offset = index * RECORD_BYTES + Int.SIZE_BYTES
        return SteamListing(data.get(offset).toInt(), data.getShort(offset + 1).toInt().takeIf { it > 0 })
    }

    private companion object {
        const val RECORD_BYTES = Int.SIZE_BYTES + Byte.SIZE_BYTES + Short.SIZE_BYTES
    }
}

internal data class SteamListing(val flags: Int, val year: Int?)

@Singleton
class SteamVisibility @Inject constructor(@ApplicationContext context: Context, prefs: StorePrefs) {
    val filters = prefs.steamFilters
    internal val listings by lazy {
        context.assets.open("steam/listings.bin").use { SteamListings(it.readBytes()) }
    }

    fun recommends(consoleId: String, titleKey: String): Boolean {
        if (consoleId != SteamLibrary.PLATFORM) return true
        val id = titleKey.toIntOrNull() ?: return true
        return filters.value.allows(listings[id]?.flags ?: 0)
    }
}

enum class SteamFilter(val flag: Int, val key: String) {
    HIGH_REQUIREMENTS(1, "steam_hide_demanding"),
    MULTIPLAYER_ONLY(2, "steam_hide_multiplayer"),
}

data class SteamFilters(val hidden: Set<SteamFilter> = SteamFilter.entries.toSet()) {
    private val mask = hidden.fold(0) { flags, filter -> flags or filter.flag }
    fun allows(flags: Int): Boolean = (flags and mask) == 0
    fun show(game: SteamGame, flags: Int): Boolean = game.installed || allows(flags)
    fun with(filter: SteamFilter, on: Boolean) = SteamFilters(if (on) hidden + filter else hidden - filter)
}
