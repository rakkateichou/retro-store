package com.santiifm.milou.data.library

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.util.Log
import com.santiifm.milou.core.psn.VitaDocIds
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton

/** One thing in a folder of Vita3K's storage. [path] is its path there ([VitaDocIds]). */
data class VitaEntry(val path: String, val directory: Boolean, val size: Long)

/**
 * Milou r: Vita3K ZX's own storage, the way Retro Store reaches it: through Vita3K's DocumentsProvider, with the
 * folder grant the owner gives once (Settings > ROM library > Vita3K storage). Android 11+ keeps every app out of
 * another app's `Android/data`, all files access included, so there is no other way in (research/vita.md 2.1). Paths
 * are relative to Vita3K's `files/vita/` ([VitaDocIds]). An interface so the installer and the remover are tested
 * without Vita3K.
 */
interface VitaStorage {
    /** Whether the owner gave the grant (and it still holds). Without it nothing else here works. */
    fun granted(): Boolean

    /** The entry at [path], or null when there is none (or no grant). */
    fun stat(path: String): VitaEntry?

    /** What the folder [path] holds; null when it isn't there. */
    fun list(path: String): List<VitaEntry>?

    /** Up to [max] bytes of the file at [path]; null when it isn't there or is larger. */
    fun read(path: String, max: Int): ByteArray?

    /**
     * Writes [source] to the file [path] (replacing one there), making its folders; [onProgress] gets 0..1. Throws
     * when it can't.
     */
    @Throws(IOException::class)
    fun write(path: String, source: File, onProgress: (Float) -> Unit = {})

    /** Deletes the file or folder at [path], a folder with everything in it; true when nothing is left there. */
    fun delete(path: String): Boolean

    /** The total size of the file or folder at [path] (0 when it isn't there). */
    fun sizeOf(path: String): Long {
        val entry = stat(path) ?: return 0L
        if (!entry.directory) return entry.size
        return list(path).orEmpty().sumOf { if (it.directory) sizeOf(it.path) else it.size }
    }
}

/**
 * Milou r: the grant for Vita3K's storage: a persisted tree permission on the provider's root, `VitaRoot`. Nothing is
 * stored besides Android's own list of persisted permissions.
 */
object VitaGrant {
    /** The tree to start the folder picker at (DocumentsUI opens a root URI as the root). */
    fun initialUri(): Uri = DocumentsContract.buildRootUri(VitaDocIds.AUTHORITY, VitaDocIds.ROOT)

    /** The persisted grant, if there is one for the whole of Vita3K's storage. */
    fun tree(resolver: ContentResolver): Uri? = resolver.persistedUriPermissions
        .filter { it.isReadPermission && it.isWritePermission }
        .map { it.uri }
        .firstOrNull { isRootTree(it) }

    /** Whether [uri], a picked tree, is Vita3K's whole storage. */
    fun isRootTree(uri: Uri): Boolean = uri.authority == VitaDocIds.AUTHORITY &&
        runCatching { VitaDocIds.isRootTree(DocumentsContract.getTreeDocumentId(uri)) }.getOrDefault(false)

    /**
     * Keeps the grant of a tree the owner picked. Returns null when it is kept, or why it isn't: another folder (a
     * subfolder of Vita3K's would leave out the inbox or `ux0`), or the permission couldn't be kept.
     */
    fun accept(resolver: ContentResolver, uri: Uri): String? {
        if (!isRootTree(uri)) return "That isn't Vita3K's storage: pick \"Vita3K\" itself, not a folder in it."
        return try {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            null
        } catch (e: SecurityException) {
            "Android didn't keep the permission: ${e.message}"
        }
    }
}

/** [VitaStorage] over Vita3K ZX's DocumentsProvider and the persisted grant ([VitaGrant]). */
@Singleton
class SafVitaStorage @Inject constructor(@param:ApplicationContext private val context: Context) : VitaStorage {
    private val resolver: ContentResolver get() = context.contentResolver

    override fun granted(): Boolean = VitaGrant.tree(resolver) != null

    private fun uriOf(tree: Uri, path: String): Uri = DocumentsContract.buildDocumentUriUsingTree(tree, VitaDocIds.docId(path))

    override fun stat(path: String): VitaEntry? {
        val tree = VitaGrant.tree(resolver) ?: return null
        return query(uriOf(tree, path)) { _, mime, size -> VitaEntry(path, mime == Document.MIME_TYPE_DIR, size) }
            .firstOrNull()
    }

    override fun list(path: String): List<VitaEntry>? {
        val tree = VitaGrant.tree(resolver) ?: return null
        if (stat(path)?.directory != true) return null
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, VitaDocIds.docId(path))
        return query(children, withId = true) { id, mime, size ->
            VitaEntry(VitaDocIds.pathOf(id) ?: "${path.trim('/')}/$id", mime == Document.MIME_TYPE_DIR, size)
        }
    }

    override fun read(path: String, max: Int): ByteArray? {
        val tree = VitaGrant.tree(resolver) ?: return null
        val entry = stat(path) ?: return null
        if (entry.directory || entry.size > max) return null
        return try {
            resolver.openInputStream(uriOf(tree, path))?.use { readUpTo(it, max) }
        } catch (_: FileNotFoundException) {
            null
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't read $path: ${e.message}")
            null
        }
    }

    override fun write(path: String, source: File, onProgress: (Float) -> Unit) {
        val tree = VitaGrant.tree(resolver) ?: throw IOException("No access to Vita3K's storage")
        val parent = ensureFolder(tree, path.substringBeforeLast('/', ""))
        val name = path.substringAfterLast('/')
        if (stat(path) != null && !delete(path)) throw IOException("Couldn't replace $path in Vita3K's storage")
        val created = DocumentsContract.createDocument(resolver, uriOf(tree, parent), MIME_BINARY, name)
            ?: throw IOException("Vita3K's storage didn't make $path")
        // The provider names it as it likes ("x (1).pkg" when one is there): the file must be the one asked for.
        val createdPath = VitaDocIds.pathOf(DocumentsContract.getDocumentId(created))
        if (createdPath != path.trim('/')) {
            runCatching { DocumentsContract.deleteDocument(resolver, created) }
            throw IOException("Vita3K's storage made $createdPath for $path")
        }
        val total = source.length().coerceAtLeast(1)
        val out = resolver.openOutputStream(created, "w") ?: throw IOException("Vita3K's storage didn't open $path for writing")
        out.use { output ->
            source.inputStream().use { input ->
                val buffer = ByteArray(BUFFER)
                var done = 0L
                var reported = 0L
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    output.write(buffer, 0, n)
                    done += n
                    if (done - reported >= REPORT_EVERY) { onProgress(done.toFloat() / total); reported = done }
                }
            }
        }
        val written = stat(path)?.size ?: -1
        if (written != source.length()) throw IOException("Vita3K's storage has $written bytes of $path, not ${source.length()}")
        onProgress(1f)
    }

    override fun delete(path: String): Boolean {
        val tree = VitaGrant.tree(resolver) ?: return false
        val entry = stat(path) ?: return true
        // Deepest first: whether the provider deletes a folder that isn't empty is unknown.
        if (entry.directory) list(path).orEmpty().forEach { delete(it.path) }
        return try {
            DocumentsContract.deleteDocument(resolver, uriOf(tree, path))
            stat(path) == null
        } catch (e: FileNotFoundException) {
            true
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't delete $path: ${e.message}")
            stat(path) == null
        }
    }

    /** Makes the folder [path] and those above it as needed; returns it. */
    private fun ensureFolder(tree: Uri, path: String): String {
        val clean = path.trim('/')
        if (clean.isEmpty() || stat(clean)?.directory == true) return clean
        val parent = ensureFolder(tree, clean.substringBeforeLast('/', ""))
        DocumentsContract.createDocument(resolver, uriOf(tree, parent), Document.MIME_TYPE_DIR, clean.substringAfterLast('/'))
            ?: throw IOException("Vita3K's storage didn't make the folder $clean")
        if (stat(clean)?.directory != true) throw IOException("Vita3K's storage made no folder $clean")
        return clean
    }

    /** Rows of [uri]: (name or, [withId], document id; mime type; size). Nothing when it isn't there. */
    private fun <T> query(uri: Uri, withId: Boolean = false, row: (String, String?, Long) -> T): List<T> = try {
        val first = if (withId) Document.COLUMN_DOCUMENT_ID else Document.COLUMN_DISPLAY_NAME
        resolver.query(uri, arrayOf(first, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE), null, null, null)?.use { c ->
            buildList {
                while (c.moveToNext()) add(row(c.getString(0) ?: "", c.getString(1), if (c.isNull(2)) 0L else c.getLong(2)))
            }
        }.orEmpty()
    } catch (_: FileNotFoundException) {
        emptyList()
    } catch (e: IllegalArgumentException) {
        emptyList() // a provider that says "no such document" this way
    } catch (e: SecurityException) {
        Log.w(TAG, "No access to Vita3K's storage: ${e.message}")
        emptyList()
    }

    private fun readUpTo(input: InputStream, max: Int): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) return out.toByteArray()
            out.write(buffer, 0, n)
            if (out.size() > max) return null
        }
    }

    companion object {
        private const val TAG = "VitaStorage"
        private const val MIME_BINARY = "application/octet-stream"
        private const val BUFFER = 1 shl 20
        private const val REPORT_EVERY = 16L shl 20
    }
}
