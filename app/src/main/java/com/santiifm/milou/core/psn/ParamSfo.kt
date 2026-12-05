package com.santiifm.milou.core.psn

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Milou r: a PS Vita `param.sfo` (pure Kotlin): what an installed app is, read from `ux0/app/<TID>/sce_sys/param.sfo`
 * once Vita3K has installed it. The format: the magic `\0PSF`, a version, the key table's and the data table's offsets
 * and the number of entries; then 16 bytes per entry (key offset u16, format u16, length u32, max length u32, data
 * offset u32), all little-endian. Formats: 0x0004 and 0x0204 are UTF-8 (the first without a terminating zero), 0x0404
 * an int32.
 */
class ParamSfo private constructor(private val values: Map<String, Any>) {
    val titleId: String? get() = string("TITLE_ID")
    val title: String? get() = string("TITLE")
    val category: String? get() = string("CATEGORY")
    val contentId: String? get() = string("CONTENT_ID")
    val appVersion: String? get() = string("APP_VER")

    fun string(key: String): String? = values[key] as? String
    fun int(key: String): Int? = values[key] as? Int
    val keys: Set<String> get() = values.keys

    companion object {
        private const val MAGIC = 0x46535000 // "\0PSF" read little-endian
        private const val HEADER = 20
        private const val ENTRY = 16
        private const val UTF8_SPECIAL = 0x0004
        private const val UTF8 = 0x0204
        private const val INT32 = 0x0404

        /** A param.sfo is small; this is far more than any. */
        const val MAX_BYTES = 64 * 1024

        /** Reads [bytes]; null when they aren't a param.sfo, or one cut short. */
        fun parse(bytes: ByteArray): ParamSfo? = try {
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            if (bytes.size < HEADER || buf.getInt(0) != MAGIC) null else {
                val keyTable = buf.getInt(8)
                val dataTable = buf.getInt(12)
                val count = buf.getInt(16)
                if (count < 0 || count > 1024 || HEADER + count.toLong() * ENTRY > bytes.size) null else {
                    val values = LinkedHashMap<String, Any>()
                    for (i in 0 until count) {
                        val at = HEADER + i * ENTRY
                        val keyAt = keyTable + (buf.getShort(at).toInt() and 0xffff)
                        val format = buf.getShort(at + 2).toInt() and 0xffff
                        val length = buf.getInt(at + 4)
                        val dataAt = dataTable + buf.getInt(at + 12)
                        if (keyAt !in bytes.indices || dataAt < 0 || length < 0 || dataAt.toLong() + length > bytes.size) return null
                        val key = cString(bytes, keyAt)
                        values[key] = when (format) {
                            INT32 -> if (length < 4) return null else buf.getInt(dataAt)
                            UTF8, UTF8_SPECIAL -> String(bytes, dataAt, length, Charsets.UTF_8).trimEnd('\u0000')
                            else -> continue
                        }
                    }
                    ParamSfo(values)
                }
            }
        } catch (_: IndexOutOfBoundsException) {
            null
        }

        private fun cString(bytes: ByteArray, from: Int): String {
            var end = from
            while (end < bytes.size && bytes[end] != 0.toByte()) end++
            return String(bytes, from, end - from, Charsets.UTF_8)
        }

        /** A param.sfo of [entries] (strings as UTF-8, ints as int32), as Sony's tools lay one out: for tests. */
        fun build(entries: Map<String, Any>): ByteArray {
            val sorted = entries.toSortedMap()
            val keys = java.io.ByteArrayOutputStream()
            val data = java.io.ByteArrayOutputStream()
            val table = ByteBuffer.allocate(sorted.size * ENTRY).order(ByteOrder.LITTLE_ENDIAN)
            for ((key, value) in sorted) {
                val keyOffset = keys.size()
                keys.write(key.toByteArray(Charsets.UTF_8)); keys.write(0)
                val bytes = when (value) {
                    is Int -> ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(value).array()
                    else -> value.toString().toByteArray(Charsets.UTF_8) + 0
                }
                val max = (bytes.size + 3) / 4 * 4
                table.putShort(keyOffset.toShort()).putShort((if (value is Int) INT32 else UTF8).toShort())
                    .putInt(bytes.size).putInt(max).putInt(data.size())
                data.write(bytes); data.write(ByteArray(max - bytes.size))
            }
            while (keys.size() % 4 != 0) keys.write(0)
            val keyTable = HEADER + table.capacity()
            val header = ByteBuffer.allocate(HEADER).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(MAGIC).putInt(0x0101).putInt(keyTable).putInt(keyTable + keys.size()).putInt(sorted.size)
            return header.array() + table.array() + keys.toByteArray() + data.toByteArray()
        }
    }
}
