package com.santiifm.milou.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.platform.app.InstrumentationRegistry
import com.santiifm.milou.data.local.entity.InstallEntity
import com.santiifm.milou.di.DatabaseModule
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Install ownership ([InstallFilesSchema.MIGRATION]), through the whole chain from the owner's real v4 database
 * (`milou_db-4-thor.sql`) with rows in it: each install's `paths` becomes one `install_files` row per line, the
 * installs get their journal state, and the rest of the database stays as it was. The versions come from the
 * migration, so renumbering it renumbers this test.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class InstallFilesMigrationTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val version = InstallFilesSchema.MIGRATION.endVersion

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        MilouDatabase::class.java,
        emptyList(),
        FullPathNames(FrameworkSQLiteOpenHelperFactory()),
    )

    @Test
    fun `the Thor's v4 database splits each install's paths into its files`() {
        createThorV4()
        val before = dumpOldTables()

        helper.runMigrationsAndValidate(DB_NAME, version, true, *ForkMigrations.ALL).use { db ->
            assertEquals("the rows from before, untouched", before, dumpOldTables(db))
            assertEquals(
                listOf(
                    "$PSP|Dante's Inferno (USA).zip|$ROMS/psp/Dante's Inferno (USA).iso|${ROMS.lowercase()}/psp/dante's inferno (usa).iso|0|ROM|0",
                    "$PSX|Final Fantasy VII (USA) (Disc 2).7z|$ROMS/psx/Final Fantasy VII (USA)/Final Fantasy VII (USA) (Disc 2).cue|" +
                        "${ROMS.lowercase()}/psx/final fantasy vii (usa)/final fantasy vii (usa) (disc 2).cue|0|ROM|0",
                    "$PSX|Final Fantasy VII (USA) (Disc 2).7z|$ROMS/psx/Final Fantasy VII (USA)/Final Fantasy VII (USA) (Disc 2).bin|" +
                        "${ROMS.lowercase()}/psx/final fantasy vii (usa)/final fantasy vii (usa) (disc 2).bin|0|ROM|0",
                    "$PSX|Final Fantasy VII (USA) (Disc 2).7z|$ROMS/psx/Final Fantasy VII (USA).m3u|" +
                        "${ROMS.lowercase()}/psx/final fantasy vii (usa).m3u|0|PLAYLIST|0",
                    "$PSX|[BIOS] PlayStation (USA).zip|$ROMS/bios/scph1001.bin|${ROMS.lowercase()}/bios/scph1001.bin|0|BIOS|0",
                ).sorted(),
                rows(db, "SELECT consoleId, fileName, path, pathKey, size, kind, preexisting FROM install_files").sorted(),
            )
            assertEquals(
                "the installs are installed, root and folder unknown",
                List(3) { "INSTALLED||null" },
                rows(db, "SELECT state, root, folder FROM installs"),
            )
        }
    }

    @Test
    fun `the app reads the migrated install's files`() = runBlocking {
        createThorV4()
        val db = DatabaseModule.provideDatabase(context)
        try {
            val dao = db.libraryDao()
            assertEquals(
                3, dao.installFiles(PSX, "Final Fantasy VII (USA) (Disc 2).7z").size,
            )
            assertEquals(InstallEntity.INSTALLED, dao.install(PSP, "Dante's Inferno (USA).zip")?.state)
            assertEquals(
                "a path's claims, whatever its case",
                listOf("[BIOS] PlayStation (USA).zip"),
                dao.claims(listOf("$ROMS/bios/SCPH1001.BIN".lowercase())).map { it.fileName },
            )
        } finally {
            db.close()
        }
    }

    /** The owner's v4 schema with [fixture] rows, where the app keeps its database. */
    private fun createThorV4() {
        val file = context.getDatabasePath(DB_NAME)
        file.parentFile!!.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            javaClass.getResourceAsStream("milou_db-4-thor.sql")!!.bufferedReader().use { it.readText() }
                .lineSequence()
                .filter { it.isNotBlank() && !it.startsWith("--") }
                .forEach { db.execSQL(it.trim().removeSuffix(";")) }
            db.version = 4
            fixture().forEach { (sql, args) -> db.execSQL(sql, args) }
        }
    }

    /** The owner's three kinds of install, a catalog file, a library entry and a queued download. */
    private fun fixture(): List<Pair<String, Array<Any?>>> = listOf(
        "INSERT INTO manufacturers (id, name) VALUES (?, ?)" to arrayOf("sony", "Sony"),
        "INSERT INTO consoles (id, name, manufacturerId, urls) VALUES (?, ?, ?, ?)" to arrayOf(PSX, "PlayStation", "sony", "[]"),
        "INSERT INTO consoles (id, name, manufacturerId, urls) VALUES (?, ?, ?, ?)" to arrayOf(PSP, "PSP", "sony", "[]"),
        "INSERT INTO downloadable_files (id, name, fileName, consoleId, downloadUrl, fileSize, fileExtension, title, " +
            "nameKey) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)" to arrayOf(
            1, "Dante's Inferno (USA)", "Dante's Inferno (USA).zip", PSP, "magnet:?xt=urn:btih:0", 1_812_725_760,
            "zip", "Dante's Inferno", "dante's inferno (usa)",
        ),
        "INSERT INTO library_entries (consoleId, nameKey, path, size, modified) VALUES (?, ?, ?, ?, ?)" to
            arrayOf(PSP, "dante's inferno (usa)", "$ROMS/psp/Dante's Inferno (USA).iso", 1_812_725_760, 1L),
        // The Thor's one install, as it is there.
        "INSERT INTO installs (consoleId, fileName, paths, installedAt) VALUES (?, ?, ?, ?)" to
            arrayOf(PSP, "Dante's Inferno (USA).zip", "$ROMS/psp/Dante's Inferno (USA).iso", 2L),
        // A disc of a multi-disc game: its tracks and the playlist it rewrote, one path per line.
        "INSERT INTO installs (consoleId, fileName, paths, installedAt) VALUES (?, ?, ?, ?)" to arrayOf(
            PSX, "Final Fantasy VII (USA) (Disc 2).7z",
            "$ROMS/psx/Final Fantasy VII (USA)/Final Fantasy VII (USA) (Disc 2).cue\n" +
                "$ROMS/psx/Final Fantasy VII (USA)/Final Fantasy VII (USA) (Disc 2).bin\n" +
                "$ROMS/psx/Final Fantasy VII (USA).m3u\n",
            3L,
        ),
        "INSERT INTO installs (consoleId, fileName, paths, installedAt) VALUES (?, ?, ?, ?)" to
            arrayOf(PSX, "[BIOS] PlayStation (USA).zip", "$ROMS/bios/scph1001.bin", 4L),
        "INSERT INTO download_queue (consoleId, fileName, addedAt, state, message) VALUES (?, ?, ?, ?, ?)" to
            arrayOf(PSX, "Final Fantasy VII (USA) (Disc 3).7z", 5L, "QUEUED", null),
    )

    private fun dumpOldTables(): List<String> =
        SQLiteDatabase.openDatabase(context.getDatabasePath(DB_NAME).path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            OLD_TABLES.flatMap { (table, columns) ->
                db.rawQuery("SELECT $columns FROM $table ORDER BY rowid", null).use { c ->
                    buildList { while (c.moveToNext()) add(table + (0 until c.columnCount).joinToString(prefix = ": ") { (c.getString(it) ?: "null") }) }
                }
            }
        }

    private fun dumpOldTables(db: SupportSQLiteDatabase): List<String> =
        OLD_TABLES.flatMap { (table, columns) ->
            db.query("SELECT $columns FROM $table ORDER BY rowid").use { c ->
                buildList { while (c.moveToNext()) add(table + (0 until c.columnCount).joinToString(prefix = ": ") { (c.getString(it) ?: "null") }) }
            }
        }

    private fun rows(db: SupportSQLiteDatabase, sql: String): List<String> = db.query(sql).use { c ->
        buildList { while (c.moveToNext()) add((0 until c.columnCount).joinToString("|") { (c.getString(it) ?: "null") }) }
    }

    /** See [MigrationHarnessTest]: MigrationTestHelper opens the database by its full path. */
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
        const val PSX = "sony_playstation"
        const val PSP = "sony_playstation_portable"
        const val ROMS = "/storage/emulated/0/ROMs"

        /** The v4 tables and the columns they had then. */
        val OLD_TABLES = listOf(
            "manufacturers" to "*",
            "consoles" to "*",
            "downloadable_files" to "id, name, fileName, consoleId, fileSize, title, nameKey",
            "library_entries" to "*",
            "installs" to "consoleId, fileName, paths, installedAt",
            "download_queue" to "consoleId, fileName, addedAt, state, message",
        )
    }
}
