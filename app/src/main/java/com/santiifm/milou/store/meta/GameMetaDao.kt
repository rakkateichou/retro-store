package com.santiifm.milou.store.meta

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.santiifm.milou.store.model.GameKey
import kotlinx.coroutines.flow.Flow

/** Milou r: the store games' LaunchBox facts and media ([GameMetaEntity]), and the video checks ([VideoCheck]). */
@Dao
interface GameMetaDao {
    // Importing ([MediaRepository])

    @Query("SELECT titleKey, title FROM store_games WHERE consoleId = :consoleId")
    suspend fun storeTitles(consoleId: String): List<StoreTitle>

    @Query("SELECT builtAt FROM store_builds WHERE consoleId = :consoleId")
    suspend fun storeBuiltAt(consoleId: String): Long?

    @Query("SELECT * FROM game_meta_imports WHERE consoleId = :consoleId")
    suspend fun importOf(consoleId: String): GameMetaImportEntity?

    @Query("DELETE FROM game_meta WHERE consoleId = :consoleId")
    suspend fun deleteMeta(consoleId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMeta(rows: List<GameMetaEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putImport(import: GameMetaImportEntity)

    /** A console's rows and their import record, all at once. */
    @Transaction
    suspend fun replaceConsole(consoleId: String, rows: List<GameMetaEntity>, import: GameMetaImportEntity) {
        deleteMeta(consoleId)
        if (rows.isNotEmpty()) insertMeta(rows)
        putImport(import)
    }

    @Query("SELECT * FROM game_meta WHERE consoleId = :consoleId")
    suspend fun rows(consoleId: String): List<GameMetaEntity>

    // Reading

    @Query("SELECT p.titleId FROM store_games g JOIN psn_content p ON p.fileId = g.defaultFileId " +
        "WHERE g.consoleId = :consoleId AND g.titleKey = COALESCE((SELECT k.titleKey FROM store_game_keys k " +
        "WHERE k.consoleId = :consoleId AND k.nameKey = :titleKey), :titleKey)")
    suspend fun coverTitleId(consoleId: String, titleKey: String): String?

    @Query("SELECT m.*, i.imageBase FROM game_meta m JOIN game_meta_imports i ON i.consoleId = m.consoleId $WHERE_GAME")
    suspend fun meta(consoleId: String, titleKey: String): GameMetaRow?

    @Query("SELECT m.*, i.imageBase FROM game_meta m JOIN game_meta_imports i ON i.consoleId = m.consoleId $WHERE_GAME")
    fun observeMeta(consoleId: String, titleKey: String): Flow<GameMetaRow?>

    /** The store games LaunchBox users rated most, most first (the Featured shelf; the count is never shown). */
    @Query(
        "SELECT m.consoleId, m.titleKey FROM game_meta m $JOIN_STORE_GAMES WHERE m.ratings > 0 " +
            "ORDER BY m.ratings DESC, m.consoleId, m.titleKey LIMIT :limit"
    )
    suspend fun mostRated(limit: Int): List<GameKey>

    /** What the game pages of [titleKeys] (at most 900 at a time) say; games without a row are left out. */
    @Query(
        "SELECT consoleId, titleKey, genres, year, developer, publisher, overview, floppy FROM game_meta " +
            "WHERE consoleId = :consoleId AND titleKey IN (:titleKeys)"
    )
    suspend fun pageFacts(consoleId: String, titleKeys: List<String>): List<PageFacts>

    /**
     * Store games one of whose genres, or whose developer or publisher, has a word starting with the query, the most
     * rated first. LIKE patterns, escaped with '!': [genre] for a genre's start (on "|Action|Role-Playing|"), [first]
     * for a name's start, [word] for a later word of either.
     */
    @Query(
        "SELECT m.consoleId, m.titleKey FROM game_meta m $JOIN_STORE_GAMES " +
            "WHERE m.genres LIKE :genre ESCAPE '!' OR m.genres LIKE :word ESCAPE '!' " +
            "OR m.developer LIKE :first ESCAPE '!' OR m.developer LIKE :word ESCAPE '!' " +
            "OR m.publisher LIKE :first ESCAPE '!' OR m.publisher LIKE :word ESCAPE '!' " +
            "ORDER BY m.ratings DESC, m.titleKey, m.consoleId LIMIT :limit"
    )
    suspend fun search(genre: String, first: String, word: String, limit: Int): List<GameKey>

    @Query("UPDATE game_meta SET floppy = :floppy WHERE consoleId = :console AND titleKey = :slug")
    suspend fun selectedMedium(console: String, slug: String, floppy: Boolean)

    // Videos ([VideoCheck])

    @Query("SELECT * FROM video_checks WHERE videoId = :videoId")
    suspend fun videoCheck(videoId: String): VideoCheckEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putVideoCheck(check: VideoCheckEntity)

    companion object {
        /** The game [titleKey] is a key of: its own, or the game it is another title of ([StoreGameKeyEntity]). */
        const val WHERE_GAME = "WHERE m.consoleId = :consoleId AND m.titleKey = COALESCE(" +
            "(SELECT k.titleKey FROM store_game_keys k WHERE k.consoleId = :consoleId AND k.nameKey = :titleKey), :titleKey)"

        /** Only games the store has now (a console's rows are matched again after its games are built again). */
        const val JOIN_STORE_GAMES = "JOIN store_games g ON g.consoleId = m.consoleId AND g.titleKey = m.titleKey"
    }
}
