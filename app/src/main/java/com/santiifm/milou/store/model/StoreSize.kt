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

    /**
     * "120 MB of 1.38 GB" would read as two numbers to compare: [done] is in [total]'s unit, so a download shows
     * "0.12 GB of 1.38 GB", and a small one "3 KB of 10 KB" (never "0 MB of 10 KB").
     */
    fun progress(done: Long, total: Long): String {
        val t = total.coerceAtLeast(0)
        val d = done.coerceAtLeast(0)
        val (divisor, format, unit) = when {
            t >= 10_000_000_000L -> Triple(1e9, "%.0f", "GB")
            t >= 1_000_000_000L -> Triple(1e9, "%.2f", "GB")
            t >= 1_000_000L -> Triple(1e6, "%.0f", "MB")
            else -> Triple(1e3, "%.0f", "KB")
        }
        return "${String.format(Locale.US, format, d / divisor)} $unit of ${text(t)}"
    }
}
