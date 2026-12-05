package com.santiifm.milou.data.local

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.platform.app.InstrumentationRegistry
import com.santiifm.milou.di.DatabaseModule
import com.santiifm.milou.store.meta.GameMetaEntity
import com.santiifm.milou.store.meta.GameMetaImportEntity
import com.santiifm.milou.store.meta.GameMetaSchema
import com.santiifm.milou.store.meta.VideoCheckEntity
import com.santiifm.milou.store.model.GameKey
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
 * The game facts' version ([GameMetaSchema.MIGRATION]), from the owner's real v4 database (`milou_db-4-thor.sql`) with
 * rows in it, through every migration before it in [ForkMigrations.ALL]: every row of every table stays as it was,
 * the new tables are created empty, and the app opens the result and can use them. The version numbers come from the
 * migration itself, so renumbering it changes nothing here.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GameMetaMigrationTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val migration = GameMetaSchema.MIGRATION

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        MilouDatabase::class.java,
        emptyList(),
        FullPathNames(FrameworkSQLiteOpenHelperFactory()),
    )

    @Test
    fun `every row survives and the new tables start empty`() {
        createThorV4()
        val before = ForkMigrations.ALL.filter { it.endVersion <= migration.startVersion }.toTypedArray()
        val atStart = helper.runMigrationsAndValidate(DB_NAME, migration.startVersion, true, *before).use { db ->
            db.execSQL(
                "INSERT INTO store_games (consoleId, titleKey, title, displayTitle, defaultFileId, defaultRegions, " +
                    "defaultSize, regionRank, versionCount, fileCount, otherCount, hasAchievements, regionGroup, sortKey, " +
                    "searchDisplay, searchTitle) " +
                    "VALUES ('$GBA', 'snakes', 'Snakes', 'Snakes', 1, '|World|', 9700, 1, 1, 1, 0, 0, 0, 'snakes', 'snakes', 'snakes')"
            )
            db.execSQL(
                "INSERT INTO store_builds (consoleId, fileCount, maxFileId, rules, builtAt, gameCount) VALUES ('$GBA', 1, 1, 1, 5, 1)"
            )
            dump(db)
        }
        for (row in listOf("downloadable_files: ", "library_entries: ", "installs: ", "download_queue: ", "store_games: ")) {
            assertTrue("the fixture has a $row row", atStart.any { it.startsWith(row) })
        }

        helper.runMigrationsAndValidate(DB_NAME, migration.endVersion, true, migration).use { db ->
            assertEquals(atStart, dump(db).filterNot { row -> GameMetaSchema.TABLES.any { row.startsWith("$it: ") } })
            for (table in GameMetaSchema.TABLES) {
                db.query("SELECT COUNT(*) FROM $table").use { c -> c.moveToFirst(); assertEquals(table, 0, c.getInt(0)) }
            }
        }
    }

    @Test
    fun `the app opens the migrated database and its new tables work`() = runBlocking {
        createThorV4()
        val db = DatabaseModule.provideDatabase(context)
        try {
            assertEquals("Game Boy Advance", db.consoleDao().getConsoleById(GBA)?.name)
            assertEquals("Snakes", db.browseDao().byFileName(GBA, FILE)?.title)
            assertEquals(listOf(FILE), db.libraryDao().pendingQueue().map { it.fileName })

            val dao = db.gameMetaDao()
            dao.replaceConsole(
                GBA,
                listOf(GameMetaEntity(GBA, "snakes", 42, "|Puzzle|", 2004, "Dev", null, 1, "Eat.", "abcdefghijk", "|s.png|", "t.png", null)),
                GameMetaImportEntity(GBA, "gba", "sha", 5, "https://img/", 1, 6),
            )
            val meta = dao.meta(GBA, "snakes")!!.toMeta()
            assertEquals(GameKey(GBA, "snakes"), meta.key)
            assertEquals(listOf("Puzzle"), meta.genres)
            assertEquals(listOf("https://img/s.png"), meta.shots)
            assertEquals("https://img/t.png", meta.titleShot)

            dao.putVideoCheck(VideoCheckEntity("abcdefghijk", playable = false, checkedAt = 7))
            assertEquals(false, dao.videoCheck("abcdefghijk")?.playable)

            db.consoleDao().deleteConsoleById(GBA)
            assertNull("a console's facts go with it", dao.meta(GBA, "snakes"))
            assertNull(dao.importOf(GBA))
        } finally {
            db.close()
        }
    }

    @Test
    fun `the migration starts where the one before it ends, and the ones after it reach the app's version`() {
        val all = ForkMigrations.ALL
        val at = all.indexOf(migration)
        assertTrue("listed in ForkMigrations.ALL", at > 0)
        assertEquals(all[at - 1].endVersion, migration.startVersion)
        for ((one, next) in all.drop(at).zipWithNext()) {
            assertEquals("the next starts at ${one.endVersion}", one.endVersion, next.startVersion)
        }
        val room = Room.inMemoryDatabaseBuilder(context, MilouDatabase::class.java).build()
        try {
            assertEquals(room.openHelper.readableDatabase.version, all.last().endVersion)
        } finally {
            room.close()
        }
    }

    /** The owner's v4 schema with one row in each v4 table, where the app keeps its database. */
    private fun createThorV4() {
        val file = context.getDatabasePath(DB_NAME)
        file.parentFile!!.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            javaClass.getResourceAsStream("milou_db-4-thor.sql")!!.bufferedReader().use { it.readText() }
                .lineSequence()
                .filter { it.isNotBlank() && !it.startsWith("--") }
                .forEach { db.execSQL(it.trim().removeSuffix(";")) }
            db.version = 4
            db.execSQL("INSERT INTO manufacturers (id, name) VALUES ('nintendo', 'Nintendo')")
            db.execSQL("INSERT INTO consoles (id, name, manufacturerId, urls) VALUES ('$GBA', 'Game Boy Advance', 'nintendo', '[]')")
            db.execSQL(
                "INSERT INTO downloadable_files (id, name, fileName, consoleId, downloadUrl, fileSize, fileExtension, " +
                    "torrentFileIndex, torrentMagnet, title, displayTitle, nameKey, regions, languages, flags, disc, " +
                    "regionRank, contentType) VALUES (1, 'Snakes (World) (Aftermarket)', ?, '$GBA', 'magnet:?xt=urn:btih:0', " +
                    "9700, 'zip', 4, 'magnet:?xt=urn:btih:0', 'Snakes', 'Snakes', ?, '|World|', '', 8, 0, 1, 'GAME')",
                arrayOf<Any?>(FILE, NAME_KEY),
            )
            db.execSQL("INSERT INTO downloadable_file_tags (fileId, tag) VALUES (1, 'Aftermarket')")
            db.execSQL(
                "INSERT INTO library_entries (consoleId, nameKey, path, size, modified) VALUES ('$GBA', ?, ?, 9700, 1)",
                arrayOf<Any?>(NAME_KEY, PATH),
            )
            db.execSQL("INSERT INTO installs (consoleId, fileName, paths, installedAt) VALUES ('$GBA', ?, ?, 2)", arrayOf<Any?>(FILE, PATH))
            db.execSQL(
                "INSERT INTO download_queue (consoleId, fileName, addedAt, state, message) VALUES ('$GBA', ?, 3, 'QUEUED', NULL)",
                arrayOf<Any?>(FILE),
            )
        }
    }

    /** Every row of every table but Room's own, as "table: column=value, ..." in sorted order. */
    private fun dump(db: SupportSQLiteDatabase): List<String> {
        val tables = db.query(
            "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT IN ('room_master_table', 'android_metadata') ORDER BY name"
        ).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
        return tables.flatMap { table -> db.query("SELECT * FROM `$table`").use { c -> rows(table, c) } }.sorted()
    }

    private fun rows(table: String, c: Cursor): List<String> = buildList {
        while (c.moveToNext()) {
            add((0 until c.columnCount).sortedBy { c.getColumnName(it) }.joinToString(prefix = "$table: ") { i ->
                val value = when (c.getType(i)) {
                    Cursor.FIELD_TYPE_BLOB -> c.getBlob(i).joinToString("") { "%02x".format(it) }
                    Cursor.FIELD_TYPE_NULL -> "null"
                    else -> c.getString(i)
                }
                "${c.getColumnName(i)}=$value"
            })
        }
    }

    /**
     * Reports an open helper's database by its full path, as MigrationTestHelper opens it (see MigrationHarnessTest:
     * androidx.sqlite only accepts that when the part after the last '/' is the name, never so on Windows).
     */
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
        const val FILE = "Snakes (World) (Aftermarket).zip"
        const val NAME_KEY = "snakes (world) (aftermarket)"
        const val PATH = "/storage/emulated/0/ROMs/gba/Snakes (World) (Aftermarket).zip"
    }
}
