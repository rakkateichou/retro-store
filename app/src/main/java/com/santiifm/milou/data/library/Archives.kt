package com.santiifm.milou.data.library

import android.util.Log
import com.santiifm.milou.core.install.ArchiveEntry
import net.sf.sevenzipjbinding.ExtractAskMode
import net.sf.sevenzipjbinding.ExtractOperationResult
import net.sf.sevenzipjbinding.IArchiveExtractCallback
import net.sf.sevenzipjbinding.IInArchive
import net.sf.sevenzipjbinding.IInStream
import net.sf.sevenzipjbinding.ISeekableStream
import net.sf.sevenzipjbinding.ISequentialOutStream
import net.sf.sevenzipjbinding.PropID
import net.sf.sevenzipjbinding.SevenZip
import net.sf.sevenzipjbinding.SevenZipException
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import javax.inject.Inject
import javax.inject.Singleton

/** One file inside an archive, and its index there (what [Archives.extract] takes). */
class ArchiveItem(val index: Int, val entry: ArchiveEntry)

/**
 * Milou r: reading downloaded archives for [LibraryInstaller]. 7-Zip ([SevenZipArchives]) in the app; its native
 * library is Android's, so the installer's JVM tests read plain zips instead.
 */
interface Archives {
    /** The archive's files (not its folders), or null when it can't be opened. */
    fun list(source: File): List<ArchiveItem>?

    /**
     * Extracts the items in [targets] (item index -> file), each through a temporary name next to it, so a frontend
     * never sees half a ROM. Returns the files written; when one fails, deletes them and throws.
     */
    fun extract(source: File, targets: Map<Int, File>, onProgress: (Float) -> Unit): List<File>
}

/** [Archives] through 7-Zip-JBinding (zip, 7z, rar...), seeking in the file without copying it. */
@Singleton
class SevenZipArchives @Inject constructor() : Archives {
    override fun list(source: File): List<ArchiveItem>? = try {
        withArchive(source) { archive ->
            (0 until archive.numberOfItems).mapNotNull { i ->
                val folder = archive.getProperty(i, PropID.IS_FOLDER) as? Boolean ?: false
                if (folder) return@mapNotNull null
                val path = ((archive.getProperty(i, PropID.PATH) as? String) ?: "file_$i").replace('\\', '/')
                val size = (archive.getProperty(i, PropID.SIZE) as? Long) ?: 0L
                ArchiveItem(i, ArchiveEntry(path, size))
            }
        }
    } catch (e: Throwable) {
        Log.e(TAG, "Could not list ${source.name}: ${e.message}")
        null
    }

    override fun extract(source: File, targets: Map<Int, File>, onProgress: (Float) -> Unit): List<File> {
        val done = ArrayList<File>()
        val failures = ArrayList<String>()
        withArchive(source) { archive ->
            archive.extract(targets.keys.sorted().toIntArray(), false, object : IArchiveExtractCallback {
                private var out: OutputStream? = null
                private var tmp: File? = null
                private var target: File? = null
                private var total = 1L

                override fun getStream(index: Int, extractAskMode: ExtractAskMode): ISequentialOutStream? {
                    if (extractAskMode != ExtractAskMode.EXTRACT) return null
                    val t = targets[index] ?: return null
                    t.parentFile?.mkdirs()
                    val tf = File(t.parentFile, ".${t.name}.milou-tmp")
                    val stream = BufferedOutputStream(FileOutputStream(tf), BUFFER)
                    out = stream
                    tmp = tf
                    target = t
                    return ISequentialOutStream { data -> stream.write(data); data.size }
                }

                override fun prepareOperation(extractAskMode: ExtractAskMode) {}

                override fun setOperationResult(extractOperationResult: ExtractOperationResult) {
                    try { out?.close() } catch (_: Exception) {}
                    val tf = tmp
                    val t = target
                    if (tf != null && t != null) {
                        if (extractOperationResult == ExtractOperationResult.OK) {
                            if (t.exists()) t.delete()
                            if (tf.renameTo(t)) done += t else failures += t.name
                        } else {
                            failures += "${t.name} ($extractOperationResult)"
                        }
                        if (tf.exists()) tf.delete()
                    }
                    out = null; tmp = null; target = null
                }

                override fun setTotal(total: Long) { this.total = total.coerceAtLeast(1) }
                override fun setCompleted(complete: Long) { onProgress(complete.toFloat() / total) }
            })
        }
        if (failures.isNotEmpty()) {
            done.forEach { it.delete() }
            throw IllegalStateException("Extraction failed: ${failures.joinToString()}")
        }
        return done
    }

    private fun <T> withArchive(source: File, block: (IInArchive) -> T): T =
        FileInputStream(source).use { fis ->
            SevenZip.openInArchive(null, ChannelInStream(fis.channel)).use { archive -> block(archive) }
        }

    /** Lets 7-Zip seek through a file without copying it. */
    private class ChannelInStream(private val channel: FileChannel) : IInStream {
        private val size = channel.size()
        override fun read(data: ByteArray): Int {
            val n = channel.read(ByteBuffer.wrap(data))
            return if (n == -1) 0 else n
        }

        override fun seek(offset: Long, seekOrigin: Int): Long {
            val pos = when (seekOrigin) {
                ISeekableStream.SEEK_SET -> offset
                ISeekableStream.SEEK_CUR -> channel.position() + offset
                ISeekableStream.SEEK_END -> size + offset
                else -> throw SevenZipException("Unknown seek origin: $seekOrigin")
            }
            channel.position(pos)
            return channel.position()
        }

        override fun close() {}
    }

    private companion object {
        const val TAG = "LibraryInstaller"
        const val BUFFER = 1 shl 20
    }
}
