package com.santiifm.milou.data.local

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.platform.app.InstrumentationRegistry
import com.santiifm.milou.data.local.entity.ConsoleEntity
import com.santiifm.milou.data.local.entity.DownloadableFileEntity
import com.santiifm.milou.data.local.entity.ManufacturerEntity
import com.santiifm.milou.data.local.entity.PsnContentEntity
import com.santiifm.milou.data.local.entity.withRomInfo
import com.santiifm.milou.di.DatabaseModule
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The PS Vita side table ([PsnContentSchema.MIGRATION]), through the app's whole chain ([ForkMigrations.ALL]) from the
 * owner's real v4 database (`milou_db-4-thor.sql`) with rows in it, and from the exported v4 schema: every v4 row stays
 * as it was, `psn_content` is created empty, and once the app opens the database a PS Vita file keeps its licence until
 * the file goes. The versions are the migration's own, so the test holds whatever number it gets.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PsnContentMigrationTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val migration = PsnContentSchema.MIGRATION

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        MilouDatabase::class.java,
        emptyList(),
        FullPathNames(FrameworkSQLiteOpenHelperFactory()),
    )

    @Test
    fun `the app runs the migration, after the one to the version it starts from`() {
        val all = ForkMigrations.ALL.toList()
        assertTrue("in ForkMigrations.ALL", migration in all)
        assertEquals("one migration ends where it starts", 1, all.count { it.endVersion == migration.startVersion })
        assertTrue("after the one to its start version", all.indexOf(migration) > all.indexOfFirst { it.endVersion == migration.startVersion })
    }

    @Test
    fun `the Thor's v4 database keeps its rows and gets an empty psn_content`() {
        createThorV4()
        val before = dumpV4Tables()

        helper.runMigrationsAndValidate(DB_NAME, migration.endVersion, true, *ForkMigrations.ALL).use { db ->
            assertEquals("the v4 rows, untouched", before, dumpV4Tables(db))
            assertPsnContentEmpty(db)
            db.query("SELECT rowid FROM downloadable_files_fts WHERE downloadable_files_fts MATCH 'snakes'")
                .use { assertEquals("search index", 1, it.count) }
        }
    }

    @Test
    fun `a v4 database made from the exported schema migrates the same`() {
        val before = helper.createDatabase(DB_NAME, 4).use { db ->
            rows().forEach { (sql, args) -> db.execSQL(sql, args) }
            dumpV4Tables(db)
        }

        helper.runMigrationsAndValidate(DB_NAME, migration.endVersion, true, *ForkMigrations.ALL).use { db ->
            assertEquals(before, dumpV4Tables(db))
            assertPsnContentEmpty(db)
        }
    }

    @Test
    fun `after the migration a PS Vita file keeps its licence until the file goes`() = runBlocking {
        createThorV4()
        val db = DatabaseModule.provideDatabase(context)
        try {
            db.manufacturerDao().insertManufacturer(ManufacturerEntity("sony", "Sony"))
            db.consoleDao().insertConsole(ConsoleEntity(VITA, "Playstation Vita", "sony", "[]"))
            val file = DownloadableFileEntity(
                name = "", fileName = "Gravity Rush (USA).pkg", consoleId = VITA,
                downloadUrl = "http://zeus.dl.playstation.net/cdn/fake/PCSA00011.pkg", fileSize = 1_522_876_960,
                fileExtension = "pkg",
            ).withRomInfo("GAME")
            val content = PsnContentEntity(
                fileId = 0, titleId = "PCSA00011", contentId = "UP9000-PCSA00011_00-PDUSAP1648614961",
                zrif = FAKE_ZRIF, sha256 = null, requiredFw = "1.670", appVersion = "01.00",
            )
            db.psnContentDao().insertCatalog(listOf(file), listOf(listOf("USA", "Game")), listOf(content))

            val saved = db.psnContentDao().byTitleId("PCSA00011").single()
            assertEquals(FAKE_ZRIF, saved.zrif)
            assertEquals("Gravity Rush (USA).pkg", db.browseDao().byId(saved.fileId)?.fileName)
            assertEquals("the GBA game is still there", "Snakes", db.browseDao().byFileName(GBA, SNAKES)?.title)

            // A rescan clears the console's files first: their licences go with them (the foreign key).
            db.downloadableFileDao().deleteFilesByConsoleId(VITA)
            assertNull(db.psnContentDao().byFileId(saved.fileId))
            assertEquals(0, db.psnContentDao().count())
        } finally {
            db.close()
        }
    }

    /** The owner's v4 schema with [rows], where the app keeps its database. */
    private fun createThorV4() {
        val file = context.getDatabasePath(DB_NAME)
        file.parentFile!!.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            javaClass.getResourceAsStream("milou_db-4-thor.sql")!!.bufferedReader().use { it.readText() }
                .lineSequence()
                .filter { it.isNotBlank() && !it.startsWith("--") }
                .forEach { db.execSQL(it.trim().removeSuffix(";")) }
            db.version = 4
            rows().forEach { (sql, args) -> db.execSQL(sql, args) }
        }
    }

    private fun dumpV4Tables(): List<String> =
        SQLiteDatabase.openDatabase(context.getDatabasePath(DB_NAME).path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            V4_TABLES.flatMap { table -> db.rawQuery("SELECT * FROM $table ORDER BY rowid", null).use { rowsOf(table, it) } }
        }

    private fun dumpV4Tables(db: SupportSQLiteDatabase): List<String> =
        V4_TABLES.flatMap { table -> db.query("SELECT * FROM $table ORDER BY rowid").use { rowsOf(table, it) } }

    /** A table's rows, in the columns it had in v4 ([ADDED_SINCE_V4]). */
    private fun rowsOf(table: String, c: Cursor): List<String> = buildList {
        while (c.moveToNext()) {
            add(table + (0 until c.columnCount).filterNot { c.getColumnName(it) in ADDED_SINCE_V4[table].orEmpty() }
                .sortedBy { c.getColumnName(it) }
                .joinToString(prefix = ": ") { "${c.getColumnName(it)}=${c.getString(it)}" })
        }
    }

    private fun assertPsnContentEmpty(db: SupportSQLiteDatabase) {
        db.query("SELECT COUNT(*) FROM psn_content").use { c ->
            c.moveToFirst()
            assertEquals("psn_content starts empty", 0, c.getInt(0))
        }
        db.query("SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = 'psn_content'").use { c ->
            assertTrue("the title id index", c.moveToFirst() && c.getString(0) == "index_psn_content_titleId")
        }
        db.query("SELECT COUNT(*) FROM psn_dlc").use { c ->
            c.moveToFirst()
            assertEquals("psn_dlc starts empty", 0, c.getInt(0))
        }
    }

    /** A catalog entry with a tag, its library file and install, and a queued download: one row per v4 table. */
    private fun rows(): List<Pair<String, Array<Any?>>> = listOf(
        "INSERT INTO manufacturers (id, name) VALUES (?, ?)" to arrayOf("nintendo", "Nintendo"),
        "INSERT INTO consoles (id, name, manufacturerId, urls) VALUES (?, ?, ?, ?)" to
            arrayOf(GBA, "Gameboy Advance", "nintendo", "[]"),
        "INSERT INTO downloadable_files (id, name, fileName, consoleId, downloadUrl, fileSize, fileExtension, " +
            "torrentFileIndex, torrentMagnet, title, displayTitle, nameKey, regions, languages, flags, disc, " +
            "regionRank, contentType) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)" to arrayOf(
            1, "Snakes (World) (Aftermarket)", SNAKES, GBA, "magnet:?xt=urn:btih:0", 9_700, "zip", 4,
            "magnet:?xt=urn:btih:0", "Snakes", "Snakes", "snakes (world) (aftermarket)", "|World|", "", 8, 0, 1, "GAME",
        ),
        "INSERT INTO downloadable_file_tags (fileId, tag) VALUES (?, ?)" to arrayOf(1, "Aftermarket"),
        "INSERT INTO library_entries (consoleId, nameKey, path, size, modified) VALUES (?, ?, ?, ?, ?)" to
            arrayOf(GBA, "snakes (world) (aftermarket)", "/storage/emulated/0/ROMs/gba/$SNAKES", 9_700, 1_764_950_000_000),
        "INSERT INTO installs (consoleId, fileName, paths, installedAt) VALUES (?, ?, ?, ?)" to
            arrayOf(GBA, SNAKES, "/storage/emulated/0/ROMs/gba/$SNAKES", 1_764_950_000_000),
        "INSERT INTO download_queue (consoleId, fileName, addedAt, state, message) VALUES (?, ?, ?, ?, ?)" to
            arrayOf(GBA, SNAKES, 1_764_940_000_000, "QUEUED", null),
    )

    /** Reports an open helper's database by its full path, as MigrationTestHelper opens it (see MigrationHarnessTest). */
    private class FullPathNames(private val factory: SupportSQLiteOpenHelper.Factory) : SupportSQLiteOpenHelper.Factory {
        override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper {
            val helper = factory.create(configuration)
            val path = configuration.name?.let { configuration.context.getDatabasePath(it).absolutePath }
            return object : SupportSQLiteOpenHelper by helper {
                override val databaseName: String? get() = path
            }
        }
    }

    private companion object {
        const val DB_NAME = "milou_db"
        const val GBA = "nintendo_gameboy_advance"
        const val VITA = "sony_playstation_vita"
        const val SNAKES = "Snakes (World) (Aftermarket).zip"
        /** Not a licence: base64 of "fake zrif". */
        const val FAKE_ZRIF = "ZmFrZSB6cmlm"
        val V4_TABLES = listOf(
            "manufacturers", "consoles", "downloadable_files", "downloadable_file_tags", "library_entries", "installs",
            "download_queue",
        )
        /** Columns later versions added to v4's tables (v5 the queue's source, v7 an install's state, root, folder). */
        val ADDED_SINCE_V4 = mapOf("download_queue" to setOf("source"), "installs" to setOf("state", "root", "folder"))
    }
}
