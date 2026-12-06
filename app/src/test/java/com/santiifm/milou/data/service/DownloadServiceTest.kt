package com.santiifm.milou.data.service

import android.Manifest
import android.os.Looper
import androidx.room.Room
import com.santiifm.milou.core.install.RemovalScope
import com.santiifm.milou.data.library.FakeVitaDevice
import com.santiifm.milou.data.library.FakeVitaStorage
import com.santiifm.milou.data.library.FrontendNotifier
import com.santiifm.milou.data.library.LibraryInstaller
import com.santiifm.milou.data.library.LibraryLocator
import com.santiifm.milou.data.library.LibraryLock
import com.santiifm.milou.data.library.LibraryRemover
import com.santiifm.milou.data.library.LibraryScanner
import com.santiifm.milou.data.library.ServiceDownloads
import com.santiifm.milou.data.library.SevenZipArchives
import com.santiifm.milou.data.library.TEST_ZRIF
import com.santiifm.milou.data.library.VitaInstaller
import com.santiifm.milou.data.local.MilouDatabase
import com.santiifm.milou.data.local.dao.LibraryDao
import com.santiifm.milou.data.local.entity.ConsoleEntity
import com.santiifm.milou.data.local.entity.DownloadableFileEntity
import com.santiifm.milou.data.local.entity.InstallEntity
import com.santiifm.milou.data.local.entity.InstallFileEntity
import com.santiifm.milou.data.local.entity.ManufacturerEntity
import com.santiifm.milou.data.local.entity.PsnContentEntity
import com.santiifm.milou.data.local.entity.QueueEntity
import com.santiifm.milou.data.local.entity.leafName
import com.santiifm.milou.data.local.entity.withRomInfo
import com.santiifm.milou.data.model.DownloadStatus
import com.santiifm.milou.data.repository.ConsoleRepository
import com.santiifm.milou.data.repository.SettingsRepository
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowEnvironment

/**
 * DownloadService itself, built from its real parts over an in-memory database, with library-mode HTTP downloads from
 * a local server into a temporary ROMs folder: what it does around the queue and RangeDownload (the HTTP parts kept,
 * pruned and deleted, the progress of a resumed download, the foreground service, the concurrency setting, the discs
 * of a playlist). Torrents aren't built here: nothing in these tests may start the session.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DownloadServiceTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val app = RuntimeEnvironment.getApplication()
    private val db = Room.inMemoryDatabaseBuilder(app, MilouDatabase::class.java).allowMainThreadQueries().build()
    private val tracker = DownloadProgressTracker()
    private val settings by lazy { FakeSettings(roms) }
    private val roms by lazy { tmp.newFolder("ROMs") }
    private val partsDir get() = File(app.cacheDir, "http_data")
    private val partials by lazy { HttpPartials(partsDir) }
    private val servers = mutableListOf<FileServer>()
    private var service: DownloadService? = null
    private var torrents: TorrentDownloadService? = null
    private var remover: LibraryRemover? = null

    private val body = Random(26).nextBytes(100_000)

    @After
    fun tearDown() {
        service?.cancelAllDownloads()
        servers.forEach { it.close() }
        // The runs end once their reads return; then nothing writes to the database any more.
        waitFor("the downloads to end", timeoutMs = 5_000, failing = false) { !tracker.hasActiveDownloads() }
        Thread.sleep(200)
        db.close()
    }

    private fun server(body: ByteArray = this.body) = FileServer(body).also { servers += it }

    /** The service; its installer can have its own [installerDao] and [installerSettings] (the Stop tests'). */
    private fun service(
        installerDao: LibraryDao = db.libraryDao(),
        installerSettings: SettingsRepository = settings,
        vita: ((LibraryLocator, LibraryScanner) -> VitaInstaller)? = null,
    ): DownloadService {
        // Library mode needs the all-files grant (LibraryLocator.hasAllFilesAccess), which Environment checks against
        // the first shared storage volume: there has to be one.
        ShadowEnvironment.addExternalDir(tmp.newFolder("storage").absolutePath)
        shadowOf(app).grantPermissions(Manifest.permission.MANAGE_EXTERNAL_STORAGE)
        val consoleDao = db.consoleDao()
        val fileManager = DownloadFileManager(app, settings, ConsoleRepository(consoleDao))
        val registry = TorrentHandleRegistry(app) { error("no torrent session in these tests") }
        val locator = LibraryLocator(app, settings, consoleDao)
        val scanner = LibraryScanner(locator, consoleDao, db.libraryDao())
        val vitaInstaller = vita?.invoke(locator, scanner)
        val installer = LibraryInstaller(
            locator, installerSettings, installerDao, db.browseDao(), consoleDao, scanner, FrontendNotifier(app), LibraryLock(),
            SevenZipArchives(), vitaInstaller,
        )
        val remover = LibraryRemover(
            LibraryLock(), db.libraryDao(), consoleDao, locator, scanner, FrontendNotifier(app),
            ServiceDownloads { service!! },
        ).also { remover = it }
        return DownloadService(
            app, settings, ArchiveExtractorService(), DownloadSpeedController(settings), DownloadHttpClient(), tracker,
            fileManager, TorrentDownloadService(app, registry, TorrentProgressBridge(tracker), fileManager, tracker).also { torrents = it },
            registry, locator, installer, db.libraryDao(), db.browseDao(), remover, vitaInstaller,
        ).also { service = it }
    }

    private fun httpFile(fileName: String, url: String, size: Long, console: String = GBA, source: String = "GAME") =
        DownloadableFileEntity(name = "", fileName = fileName, consoleId = console, downloadUrl = url, fileSize = size)
            .withRomInfo(source)

    private fun catalog(vararg files: DownloadableFileEntity) = runBlocking {
        db.manufacturerDao().insertManufacturer(ManufacturerEntity("nintendo", "Nintendo"))
        db.manufacturerDao().insertManufacturer(ManufacturerEntity("sony", "Sony"))
        db.consoleDao().insertConsole(ConsoleEntity(GBA, "Game Boy Advance", "nintendo", "[]"))
        db.consoleDao().insertConsole(ConsoleEntity(PSX, "PlayStation", "sony", "[]"))
        db.downloadableFileDao().insertFiles(files.toList())
    }

    /** The queue saved by the app's last run. */
    private fun saved(file: DownloadableFileEntity, state: String, addedAt: Long) = runBlocking {
        db.libraryDao().putQueue(QueueEntity(file.consoleId, file.fileName, addedAt, state, source = file.contentType))
    }

    /** What an earlier run left of [file]'s download in the cache. */
    private fun part(file: DownloadableFileEntity, bytes: ByteArray): File =
        partials.of(file.downloadUrl, file.leafName).apply { parentFile!!.mkdirs(); writeBytes(bytes) }

    private fun shown() = tracker.getDownloads().map { "${it.fileName} ${it.source} ${it.status}" }

    private fun statusOf(file: DownloadableFileEntity) = tracker.getDownloads().single { it.key == DownloadKey.of(file) }.status

    private fun startedServices() = shadowOf(app).allStartedServices.map { it.action }

    private fun waitFor(what: String, timeoutMs: Long = 20_000, failing: Boolean = true, check: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (!check()) {
            if (System.currentTimeMillis() > end) {
                if (failing) fail("Timed out waiting for $what; the list shows ${shown()} ${tracker.getDownloads().map { it.message }}") else return
            }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
    }

    @Test
    fun `restoring prunes the parts no listed download owns, and removing an entry deletes its part`() {
        val stopped = httpFile("Stopped (USA).gba", "http://127.0.0.1:9/stopped", 100_000)
        val failed = httpFile("Failed (USA).gba", "http://127.0.0.1:9/failed", 100_000)
        catalog(stopped, failed)
        saved(stopped, DownloadQueue.STOPPED, addedAt = 1)
        saved(failed, DownloadQueue.FAILED, addedAt = 2)
        val stoppedPart = part(stopped, body.copyOf(40_000))
        val failedPart = part(failed, body.copyOf(10))
        val orphan = part(httpFile("Gone (USA).gba", "http://127.0.0.1:9/gone", 100_000), body.copyOf(5))
        val leftover = File(partsDir, "Old (USA).gba").apply { writeBytes(body.copyOf(3)) } // an older version's
        val service = service()

        runBlocking { service.restoreQueue() }
        waitFor("the prune") { !orphan.parentFile!!.exists() && !leftover.exists() }
        Thread.sleep(100)

        assertEquals(listOf("Stopped (USA).gba GAME STOPPED", "Failed (USA).gba GAME FAILED"), shown())
        assertEquals("a stopped download's part stays for Retry", 40_000L, stoppedPart.length())
        assertTrue("and a failed one's", failedPart.exists())
        assertEquals("nothing to download: no foreground service", emptyList<String>(), startedServices())

        service.deleteDownload(DownloadKey.of(stopped))
        waitFor("the removed download's part to go") { !stoppedPart.parentFile!!.exists() }
        Thread.sleep(100)
        assertTrue(failedPart.exists())
    }

    @Test
    fun `a queued download continues from its part after a restart, counts the part's bytes, and its part goes once installed`() {
        val server = server()
        val game = httpFile("Game (USA).gba", server.url, body.size.toLong())
        catalog(game)
        saved(game, DownloadQueue.QUEUED, addedAt = 1)
        val part = part(game, body.copyOf(40_000))
        val service = service()

        runBlocking { service.restoreQueue() }
        assertEquals(listOf(DownloadForegroundService.ACTION_START_SERVICE), startedServices())

        waitFor("the install") { statusOf(game) == DownloadStatus.COMPLETED }
        assertEquals(listOf("bytes=40000-"), server.requests.toList())
        assertEquals("the part's bytes count in the progress", body.size.toLong(), tracker.getDownloads().single().downloadedBytes)
        assertArrayEquals(body, File(roms, "gba/Game (USA).gba").readBytes())
        waitFor("the part to go") { !part.parentFile!!.exists() }
        waitFor("the foreground service to stop") {
            startedServices().lastOrNull() == DownloadForegroundService.ACTION_STOP_SERVICE
        }
    }

    @Test
    fun `deleting an installed download's file removes its install, and leaves the save next to it`() {
        val server = server()
        val game = httpFile("Game (USA).gba", server.url, body.size.toLong())
        catalog(game)
        val service = service()
        service.startDownload(game)
        waitFor("the install") { statusOf(game) == DownloadStatus.COMPLETED }
        val save = File(roms, "gba/Game (USA).sav").apply { writeText("save") }

        service.deleteDownload(DownloadKey.of(game), deleteFile = true)

        waitFor("the removal") { !File(roms, "gba/Game (USA).gba").exists() }
        waitFor("its record to go") { runBlocking { db.libraryDao().install(GBA, game.fileName) } == null }
        assertTrue(save.exists())
        assertEquals(emptyList<String>(), shown())
    }

    @Test
    fun `discarding a download takes it off the list and the saved queue, and deletes its part`() {
        val stopped = httpFile("Stopped (USA).gba", "http://127.0.0.1:9/stopped", 100_000)
        catalog(stopped)
        saved(stopped, DownloadQueue.STOPPED, addedAt = 1)
        val part = part(stopped, body.copyOf(40_000))
        val service = service()
        runBlocking { service.restoreQueue() }
        assertEquals(listOf("Stopped (USA).gba GAME STOPPED"), shown())

        runBlocking { service.discardDownload(DownloadKey.of(stopped)) }

        assertEquals(emptyList<String>(), shown())
        assertFalse(part.exists())
        waitFor("the saved queue to forget it") { runBlocking { db.libraryDao().allQueue() }.isEmpty() }
    }

    @Test
    fun `discarding a download deletes the torrent part that cancelling leaves`() {
        val stopped = httpFile("Stopped (USA).gba", "http://127.0.0.1:9/stopped", 100_000)
        catalog(stopped)
        val service = service()
        service.startDownload(stopped)
        // What a torrent download's start records: where libtorrent writes the file (no session in these tests).
        @Suppress("UNCHECKED_CAST")
        val infos = TorrentDownloadService::class.java.getDeclaredField("fileInfoCache").apply { isAccessible = true }
            .get(torrents) as MutableMap<DownloadKey, TorrentDownloadService.TorrentFileInfo>
        infos[DownloadKey.of(stopped)] = TorrentDownloadService.TorrentFileInfo("Pack/Stopped (USA).gba", 100_000)
        val part = File(app.cacheDir, "torrent_data/Pack/Stopped (USA).gba").apply { parentFile!!.mkdirs(); writeBytes(body.copyOf(10)) }

        runBlocking { service.discardDownload(DownloadKey.of(stopped)) }

        assertFalse(part.exists())
        assertFalse("and its folder, now empty", part.parentFile!!.exists())
    }

    @Test
    fun `a removal of the title cancels a download whose run goes on while its entry shows it finished`() {
        val server = server().apply { stallAfter = 0 }
        val game = httpFile("Flushing (USA).gba", server.url, body.size.toLong())
        catalog(game)
        val service = service()
        service.startDownload(game)
        assertTrue("the download never got to its read", server.stalled.tryAcquire(20, TimeUnit.SECONDS))
        // What a torrent's progress bridge shows once the file's last byte is in, while its run waits for the disk to
        // flush before it installs (no torrent session here: an HTTP run stands in for the torrent's).
        tracker.updateDownloadStatus(DownloadKey.of(game), DownloadStatus.COMPLETED)

        val plan = runBlocking { remover!!.plan(RemovalScope.Title(GBA, game.title)) }

        assertEquals(listOf(game.fileName), plan.cancels.map { it.fileName })
        service.cancelDownload(DownloadKey.of(game))
        server.proceed.release()
    }

    @Test
    fun `the concurrent downloads setting limits how many run, also while they wait`() {
        val slow = server().apply { stallAfter = 1_000 }
        val fast = server()
        val first = httpFile("First (USA).gba", slow.url, body.size.toLong())
        val second = httpFile("Second (USA).gba", fast.url, body.size.toLong())
        catalog(first, second)
        settings.concurrentDownloads.value = 1
        val service = service()

        service.startDownload(first)
        assertTrue("the first download never got to its read", slow.stalled.tryAcquire(20, TimeUnit.SECONDS))
        service.startDownload(second)
        Thread.sleep(DownloadQueue.START_DELAY_MS + 1_500)
        assertEquals(DownloadStatus.QUEUED, statusOf(second))
        assertEquals(emptyList<String?>(), fast.requests.toList())

        settings.concurrentDownloads.value = 2
        waitFor("the second download") { statusOf(second) == DownloadStatus.COMPLETED }
        assertEquals(DownloadStatus.DOWNLOADING, statusOf(first))

        slow.proceed.release()
        waitFor("the first download") { statusOf(first) == DownloadStatus.COMPLETED }
    }

    @Test
    fun `an HTTP download keeps to the speed limit, which Settings gives in KB per second`() {
        val body = Random(27).nextBytes(300_000)
        val server = server(body).apply { stallAfter = 1_000 }
        val game = httpFile("Slow (USA).gba", server.url, body.size.toLong())
        catalog(game)
        settings.limitSpeed.value = 100f // "100 KB/s"
        val service = service()

        service.startDownload(game)
        assertTrue("the download never got to its read", server.stalled.tryAcquire(20, TimeUnit.SECONDS))
        val released = System.nanoTime()
        server.proceed.release()
        waitFor("the install", timeoutMs = 30_000) { statusOf(game) == DownloadStatus.COMPLETED }
        val seconds = (System.nanoTime() - released) / 1e9

        // At 100 KB/s, the other 299,000 bytes take 2.9 s. The setting taken for MB/s, it only held back downloads
        // faster than 100 MB/s, and this one ended at once.
        assertTrue("took ${"%.2f".format(seconds)} s after the stall", seconds >= 1.0)
        assertArrayEquals(body, File(roms, "gba/Slow (USA).gba").readBytes())
    }

    @Test
    fun `a speed limit set during an HTTP download slows the rest of it`() {
        val body = Random(28).nextBytes(300_000)
        val server = server(body).apply { stallAfter = 1_000 }
        val game = httpFile("Limited (USA).gba", server.url, body.size.toLong())
        catalog(game)
        val service = service() // no limit when it starts

        service.startDownload(game)
        assertTrue("the download never got to its read", server.stalled.tryAcquire(20, TimeUnit.SECONDS))
        settings.limitSpeed.value = 100f // "100 KB/s", set while the download waits for the rest
        Thread.sleep(150) // for the setting to reach the download service
        val released = System.nanoTime()
        server.proceed.release()
        waitFor("the install", timeoutMs = 30_000) { statusOf(game) == DownloadStatus.COMPLETED }
        val seconds = (System.nanoTime() - released) / 1e9

        // As in the test above, the rest takes 2.9 s at 100 KB/s. With the limit it started with (none), it ended at
        // once.
        assertTrue("took ${"%.2f".format(seconds)} s after the stall", seconds >= 1.0)
        assertArrayEquals(body, File(roms, "gba/Limited (USA).gba").readBytes())
    }

    @Test
    fun `two HTTP downloads at once share the speed limit`() {
        val body = Random(29).nextBytes(200_000)
        val servers = listOf(server(body), server(body)).onEach { it.stallAfter = 1_000 }
        val games = servers.mapIndexed { i, s -> httpFile("Shared $i (USA).gba", s.url, body.size.toLong()) }
        catalog(*games.toTypedArray())
        settings.concurrentDownloads.value = 2
        settings.limitSpeed.value = 100f // "100 KB/s"
        val service = service()

        games.forEach(service::startDownload)
        servers.forEach { assertTrue("a download never got to its read", it.stalled.tryAcquire(20, TimeUnit.SECONDS)) }
        val released = System.nanoTime()
        servers.forEach { it.proceed.release() }
        waitFor("both installs", timeoutMs = 30_000) { games.all { statusOf(it) == DownloadStatus.COMPLETED } }
        val seconds = (System.nanoTime() - released) / 1e9

        // Together 398,000 bytes at 100 KB/s: 3.9 s. Each held to the whole limit, both ended after 1.9 s.
        assertTrue("took ${"%.2f".format(seconds)} s after the stall", seconds >= 3.2)
        games.forEach { assertArrayEquals(body, File(roms, "gba/${it.fileName}").readBytes()) }
    }

    @Test
    fun `a Stop during the library copy, which it can't stop, leaves the game installed and recorded`() {
        val server = server()
        val game = httpFile("Copied (USA).gba", server.url, body.size.toLong())
        catalog(game)
        lateinit var service: DownloadService
        // The copy blocks, so a Stop during it is first seen where the install records the files it wrote.
        val stopping = object : LibraryDao by db.libraryDao() {
            override suspend fun recordInstall(install: InstallEntity, files: List<InstallFileEntity>) {
                service.cancelDownload(DownloadKey.of(game))
                Thread.sleep(300) // the STOPPED that DownloadService sends after the Stop lands, as during a long copy
                db.libraryDao().recordInstall(install, files)
            }
        }
        service = service(installerDao = stopping)

        service.startDownload(game)
        waitFor("the run to end") { startedServices().lastOrNull() == DownloadForegroundService.ACTION_STOP_SERVICE }

        // The install's record was cancelled, and what the install returned dropped: the download showed STOPPED (a
        // torrent's FAILED, "...was cancelled") with the game in the library and no install row, so Remove couldn't
        // take it out again.
        assertEquals(DownloadStatus.COMPLETED, statusOf(game))
        assertEquals("Installed: gba/Copied (USA).gba", tracker.getDownloads().single().message)
        assertArrayEquals(body, File(roms, "gba/Copied (USA).gba").readBytes())
        assertTrue("recorded", runBlocking { db.libraryDao().install(GBA, "Copied (USA).gba") } != null)
        waitFor("the part to go") { !partials.of(game.downloadUrl, game.leafName).parentFile!!.exists() }
    }

    @Test
    fun `a Stop as the install begins stops the download, and its part stays for Retry`() {
        val server = server()
        val game = httpFile("Early (USA).gba", server.url, body.size.toLong())
        catalog(game)
        lateinit var service: DownloadService
        // The install reads its settings before it writes anything: the Stop comes there.
        val stopping = object : SettingsRepository by settings {
            override val keepZip: Flow<Boolean> = flow {
                service.cancelDownload(DownloadKey.of(game))
                emit(true)
            }
        }
        service = service(installerSettings = stopping)

        service.startDownload(game)
        waitFor("the run to end") { startedServices().lastOrNull() == DownloadForegroundService.ACTION_STOP_SERVICE }
        Thread.sleep(100)

        // Its part was deleted with the Stop, so Retry downloaded the whole file again.
        assertEquals(DownloadStatus.STOPPED, statusOf(game))
        assertEquals(body.size.toLong(), partials.of(game.downloadUrl, game.leafName).length())
        assertFalse(File(roms, "gba/Early (USA).gba").exists())
        assertTrue("not recorded", runBlocking { db.libraryDao().install(GBA, "Early (USA).gba") } == null)
    }

    @Test
    fun `a playlist queues each of its discs once, from the playlist's own source`() {
        val playlist = "Game (USA) (Disc 1).chd\nGame (USA) (Disc 2).chd\n".toByteArray()
        val m3uServer = server(playlist)
        val discServer = server().apply { stallAfter = 0 } // the discs wait; only their entries matter here
        val m3u = httpFile("Game (USA).m3u", m3uServer.url, playlist.size.toLong(), console = PSX, source = "RETROACHIEVEMENTS")
        val discs = listOf("GAME", "RETROACHIEVEMENTS").flatMap { source ->
            (1..2).map { httpFile("Game (USA) (Disc $it).chd", discServer.url, 100_000, console = PSX, source = source) }
        }
        catalog(m3u, *discs.toTypedArray())
        val service = service()

        service.startDownload(m3u)
        waitFor("the playlist") { statusOf(m3u) == DownloadStatus.COMPLETED }

        assertEquals(
            listOf(
                "Game (USA).m3u RETROACHIEVEMENTS COMPLETED",
                "Game (USA) (Disc 1).chd RETROACHIEVEMENTS QUEUED",
                "Game (USA) (Disc 2).chd RETROACHIEVEMENTS QUEUED",
            ),
            shown().map { it.replace("DOWNLOADING", "QUEUED") },
        )
    }

    // PS Vita (plan #26): the download is checked against NoPayStation's SHA-256 and handed to the Vita installer.

    private val vitaStorage = FakeVitaStorage()
    private val vitaDevice = FakeVitaDevice()
    private val vitaJobs by lazy { tmp.newFolder("vita") }
    private var vitaInstaller: VitaInstaller? = null

    private fun vitaService(): DownloadService = service(vita = { locator, scanner ->
        VitaInstaller(
            vitaStorage, db.psnContentDao(), db.libraryDao(), locator, scanner, FrontendNotifier(app), LibraryLock(),
            vitaDevice, vitaJobs, CoroutineScope(Job().apply { cancel() }),
        ).also { vitaInstaller = it }
    })

    /** Gravity Rush's catalog file, served by [server], with its psn_content row (the PKG's SHA-256 [sha256]). */
    private fun vitaGame(server: FileServer, sha256: String?): DownloadableFileEntity = runBlocking {
        catalog()
        db.consoleDao().insertConsole(ConsoleEntity(VITA, "Playstation Vita", "sony", "[]"))
        db.downloadableFileDao().insertFiles(listOf(httpFile("Gravity Rush (USA).pkg", server.url, body.size.toLong(), console = VITA)))
        val file = db.browseDao().queuedFile(VITA, "Gravity Rush (USA).pkg", "GAME")!!
        db.psnContentDao().insertContent(
            listOf(PsnContentEntity(file.id, "PCSA00011", "UP9000-PCSA00011_00-PDUSAP1648614961", TEST_ZRIF, sha256, null, null))
        )
        file
    }

    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    @Test
    fun `a PS Vita download is checked against its SHA-256, and goes to Vita3K, not into the library`() {
        val game = vitaGame(server(), sha256(body))
        val service = vitaService()

        service.startDownload(game)
        waitFor("the download") { statusOf(game) == DownloadStatus.COMPLETED }

        assertEquals(VitaInstaller.READY, tracker.getDownloads().single().message)
        assertEquals(listOf("Gravity Rush (USA).pkg"), runBlocking { vitaInstaller!!.jobs() }.map { it.fileName })
        assertEquals("nothing in ROMs", emptyList<File>(), roms.walk().filter { it.isFile }.toList())

        vitaDevice.packages = emptySet()
        runBlocking { vitaInstaller!!.process() }
        assertEquals("the list follows the install", "Vita3K ZX isn't installed: it installs PS Vita games", tracker.getDownloads().single().message)
    }

    @Test
    fun `a PS Vita download whose SHA-256 differs fails, and nothing goes to Vita3K`() {
        val game = vitaGame(server(), sha256(byteArrayOf(1, 2, 3)))
        val service = vitaService()

        service.startDownload(game)
        waitFor("the check to fail") { statusOf(game) == DownloadStatus.FAILED }

        assertEquals(emptyList<VitaInstaller.VitaJob>(), runBlocking { vitaInstaller!!.jobs() })
    }

    @Test
    fun `a Get of a PS Vita game Vita3K already has downloads nothing`() {
        val server = server()
        val game = vitaGame(server, sha256(body))
        vitaStorage.installed("PCSA00011")
        val service = vitaService()

        service.startDownload(game)
        waitFor("the stub") { statusOf(game) == DownloadStatus.COMPLETED }

        assertEquals("Already in Vita3K: psvita/Gravity Rush (USA).dpt", tracker.getDownloads().single().message)
        assertEquals(emptyList<String>(), server.requests.toList())
        assertEquals("[vita_game_id] PCSA00011", File(roms, "psvita/Gravity Rush (USA).dpt").readText())
    }

    @Test
    fun `deleting a PS Vita download's file drops its install, which then never goes to Vita3K`() {
        val game = vitaGame(server(), sha256(body))
        vitaStorage.grant = false
        val service = vitaService()
        service.startDownload(game)
        waitFor("the download") { statusOf(game) == DownloadStatus.COMPLETED }
        assertEquals(VitaInstaller.NEEDS_GRANT, tracker.getDownloads().single().message)
        assertEquals(listOf("UP9000-PCSA00011_00-PDUSAP1648614961.pkg"), vitaJobs.list()!!.filter { it.endsWith(".pkg") })

        service.deleteDownload(DownloadKey.of(game), deleteFile = true)
        // VitaInstaller.drop writes the job list before it deletes the staged PKG: the list empty alone raced the check.
        waitFor("the job to go, and its PKG too") {
            runBlocking { vitaInstaller!!.jobs() }.isEmpty() && vitaJobs.list()!!.none { it.endsWith(".pkg") }
        }

        vitaStorage.grant = true
        vitaDevice.inFront.value = true
        runBlocking { vitaInstaller!!.process() }
        assertEquals("nothing handed to Vita3K", emptyList<android.content.Intent>(), vitaDevice.started)
        assertTrue(vitaStorage.files.isEmpty())
    }

    @Test
    fun `a removal of a PS Vita game drops its install that waits for Vita3K`() {
        val game = vitaGame(server(), sha256(body))
        vitaStorage.grant = false
        val service = vitaService()
        service.startDownload(game)
        waitFor("the download") { statusOf(game) == DownloadStatus.COMPLETED }

        runBlocking { service.discardDownload(DownloadKey.of(game)) }

        assertEquals(emptyList<VitaInstaller.VitaJob>(), runBlocking { vitaInstaller!!.jobs() })
        assertEquals(emptyList<String>(), vitaJobs.list()!!.filter { it.endsWith(".pkg") })
    }

    private companion object {
        const val GBA = "nintendo_gameboy_advance"
        const val PSX = "sony_playstation"
        const val VITA = "sony_playstation_vita"
    }
}
