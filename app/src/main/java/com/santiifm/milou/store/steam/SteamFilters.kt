package com.santiifm.milou.store.steam

import java.nio.ByteBuffer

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

enum class SteamFilter(val flag: Int, val key: String) {
    HIGH_REQUIREMENTS(1, "steam_hide_demanding"),
    MULTIPLAYER_ONLY(2, "steam_hide_multiplayer"),
}

data class SteamFilters(val hidden: Set<SteamFilter> = SteamFilter.entries.toSet()) {
    private val mask = hidden.fold(0) { flags, filter -> flags or filter.flag }
    fun show(game: SteamGame, flags: Int): Boolean = game.installed || (flags and mask) == 0
    fun with(filter: SteamFilter, on: Boolean) = SteamFilters(if (on) hidden + filter else hidden - filter)
}
