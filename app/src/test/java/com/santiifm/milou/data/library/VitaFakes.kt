package com.santiifm.milou.data.library

import android.content.Intent
import com.santiifm.milou.core.psn.ParamSfo
import com.santiifm.milou.core.psn.Vita3k
import com.santiifm.milou.core.psn.VitaDocIds
import com.santiifm.milou.data.local.entity.DownloadableFileEntity
import com.santiifm.milou.data.local.entity.PsnContentEntity
import com.santiifm.milou.data.local.entity.PsnDlcEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException

/** Vita3K's storage in memory: files by path (relative to `files/vita/`), folders implied by them or made. */
class FakeVitaStorage(var grant: Boolean = true) : VitaStorage {
    val files = sortedMapOf<String, ByteArray>()
    private val dirs = sortedSetOf<String>()
    /** What [delete] was asked to delete. */
    val deleted = mutableListOf<String>()
    /** Paths [delete] fails on. */
    val stuck = mutableSetOf<String>()

    fun put(path: String, bytes: ByteArray) {
        files[path] = bytes
        var parent = path.substringBeforeLast('/', "")
        while (parent.isNotEmpty()) {
            dirs += parent
            parent = parent.substringBeforeLast('/', "")
        }
    }

    /** What Vita3K leaves of an installed title: its param.sfo and an eboot.bin of [eboot] bytes. */
    fun installed(titleId: String, eboot: Int = 100) {
        put(VitaDocIds.paramSfo(titleId), ParamSfo.build(mapOf("TITLE_ID" to titleId, "TITLE" to "Game", "CATEGORY" to "gd")))
        put(VitaDocIds.eboot(titleId), ByteArray(eboot))
    }

    override fun granted() = grant

    override fun stat(path: String): VitaEntry? {
        if (!grant) return null
        val p = path.trim('/')
        files[p]?.let { return VitaEntry(p, false, it.size.toLong()) }
        return if (p in dirs) VitaEntry(p, true, 0) else null
    }

    override fun list(path: String): List<VitaEntry>? {
        val p = path.trim('/')
        if (stat(p)?.directory != true) return null
        val children = (files.keys + dirs).filter { it.substringBeforeLast('/', "") == p }
        return children.map { stat(it)!! }
    }

    override fun read(path: String, max: Int): ByteArray? = stat(path)?.let { files[path.trim('/')] }?.takeIf { it.size <= max }

    override fun write(path: String, source: File, onProgress: (Float) -> Unit) {
        if (!grant) throw IOException("No access to Vita3K's storage")
        put(path.trim('/'), source.readBytes())
    }

    override fun delete(path: String): Boolean {
        if (!grant) return false
        val p = path.trim('/')
        deleted += p
        if (p in stuck) return false
        files.keys.removeAll { it == p || it.startsWith("$p/") }
        dirs.removeAll { it == p || it.startsWith("$p/") }
        return true
    }
}

/** The device as [VitaInstaller] sees it: whether the app is in front, Vita3K ZX installed, the starts it made. */
class FakeVitaDevice : VitaDevice {
    override val inFront = MutableStateFlow(false)
    var packages = setOf(Vita3k.ZX)
    val started = mutableListOf<Intent>()
    var free = Long.MAX_VALUE

    override fun installed() = packages

    override fun start(intent: Intent) {
        synchronized(started) { started += intent }
    }

    override val storageRoot = "/storage/emulated/0"

    override fun freeSpace() = free
}

/** A PS Vita catalog file in the kit's database, with its `psn_content` row. */
fun LibraryTestKit.vitaCatalog(
    fileName: String = "Gravity Rush (USA).pkg",
    titleId: String = "PCSA00011",
    contentId: String = "UP9000-PCSA00011_00-PDUSAP1648614961",
    sha256: String? = null,
    size: Long = 16,
): DownloadableFileEntity {
    val file = catalog(VITA_CONSOLE, fileName, size)
    runBlocking { db.psnContentDao().insertContent(listOf(PsnContentEntity(file.id, titleId, contentId, TEST_ZRIF, sha256, null, null))) }
    return file
}

/** A DLC of the kit's PS Vita game in `psn_dlc`, as the DLC list's scrape leaves it. */
fun LibraryTestKit.vitaDlc(
    contentId: String = "UP9000-PCSA00011_00-GRAVITYDLC000001",
    titleId: String = "PCSA00011",
    name: String = "Costume Pack",
    sha256: String? = null,
    size: Long = 16,
    zrif: String = TEST_DLC_ZRIF,
): PsnDlcEntity {
    val row = PsnDlcEntity(VITA_CONSOLE, contentId, titleId, name, "http://127.0.0.1:9/$contentId.pkg", size, sha256, zrif)
    runBlocking { db.psnContentDao().insertDlc(listOf(row)) }
    return row
}

/** A [VitaInstaller] over the kit's library, [storage] and [device], keeping its jobs in [dir]. */
fun LibraryTestKit.vitaInstaller(
    storage: VitaStorage,
    device: VitaDevice,
    dir: File,
    scope: CoroutineScope,
    pollMs: Long = 3_600_000,
    clock: () -> Long = System::currentTimeMillis,
) = VitaInstaller(
    storage, db.psnContentDao(), db.libraryDao(), locator, scanner, FrontendNotifier(app), lock, device, dir, scope,
    pollMs = pollMs, clock = clock,
)

const val VITA_CONSOLE = "sony_playstation_vita"

/** A made-up zRIF of a DLC: another licence than its game's. */
const val TEST_DLC_ZRIF = "KO5ifR1dQ+eHBlxxxxTESTDLCZRIFxxxxBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB=="

/** A made-up zRIF: what must never be logged or written anywhere but Vita3K's start intent. */
const val TEST_ZRIF = "KO5ifR1dQ+eHBlxxxxTESTZRIFxxxxAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=="

