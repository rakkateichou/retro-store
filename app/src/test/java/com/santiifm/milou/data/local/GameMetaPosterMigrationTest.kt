package com.santiifm.milou.data.local

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.platform.app.InstrumentationRegistry
import com.santiifm.milou.store.meta.GameMetaPosterSchema
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The posters' version ([GameMetaPosterSchema.MIGRATION]): a game's facts stay as they were, without a poster, and the
 * imports are forgotten, so each console's file is imported again (with its posters) the next time the store needs it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GameMetaPosterMigrationTest {
    private val migration = GameMetaPosterSchema.MIGRATION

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
        assertTrue(all.indexOf(migration) > all.indexOfFirst { it.endVersion == migration.startVersion })
    }

    @Test
    fun `a game's facts stay, with no poster yet, and its console is imported again`() {
        helper.createDatabase(DB_NAME, migration.startVersion).use { db ->
            db.execSQL("INSERT INTO manufacturers (id, name) VALUES ('sony', 'Sony')")
            db.execSQL("INSERT INTO consoles (id, name, manufacturerId, urls) VALUES ('$PSP', 'Playstation Portable', 'sony', '[]')")
            db.execSQL(
                "INSERT INTO game_meta (consoleId, titleKey, lbId, genres, year, developer, publisher, players, overview, " +
                    "videoId, shots, titleShot, box, ratings) VALUES ('$PSP', 'locoroco', 7094, '|Platform|', 2006, " +
                    "'Japan Studio', 'Sony', 1, 'Blobs.', 'pFKpyScxv0k', '|s.png|', 't.png', 'b.jpg', 40)"
            )
            db.execSQL(
                "INSERT INTO game_meta_imports (consoleId, platformId, indexSha256, storeBuiltAt, imageBase, matched, " +
                    "importedAt) VALUES ('$PSP', 'psp', 'abc', 1, 'https://images.launchbox-app.com/', 1, 2)"
            )
        }

        helper.runMigrationsAndValidate(DB_NAME, migration.endVersion, true, *ForkMigrations.ALL).use { db ->
            db.query("SELECT lbId, genres, developer, box, ratings, poster FROM game_meta").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(7094L, c.getLong(0))
                assertEquals("|Platform|", c.getString(1))
                assertEquals("Japan Studio", c.getString(2))
                assertEquals("b.jpg", c.getString(3))
                assertEquals(40, c.getInt(4))
                assertNull("no poster until the next import", c.getString(5))
            }
            db.query("SELECT COUNT(*) FROM game_meta_imports").use { c ->
                c.moveToFirst()
                assertEquals("imported again at the next need", 0, c.getInt(0))
            }
        }
    }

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
        const val PSP = "sony_playstation_portable"
    }
}
