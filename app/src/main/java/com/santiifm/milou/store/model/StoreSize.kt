package com.santiifm.milou.store.model

import java.util.Locale

/** Sizes as the store shows them, in decimal units like a console's store: Final Fantasy VII (USA) is "1.38 GB". */
object StoreSize {
    fun text(bytes: Long): String {
        val b = bytes.coerceAtLeast(0)
        return when {
            b >= 10_000_000_000L -> String.format(Locale.US, "%.0f GB", b / 1e9)
            b >= 1_000_000_000L -> String.format(Locale.US, "%.2f GB", b / 1e9)
            b >= 1_000_000L -> String.format(Locale.US, "%.0f MB", b / 1e6)
            else -> String.format(Locale.US, "%d KB", maxOf(1L, Math.round(b / 1e3)))
        }
    }
}
