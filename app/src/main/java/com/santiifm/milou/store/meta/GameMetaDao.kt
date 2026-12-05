package com.santiifm.milou.store.meta

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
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

    // Reading

    @Query("SELECT m.*, i.imageBase FROM game_meta m JOIN game_meta_imports i ON i.consoleId = m.consoleId $WHERE_GAME")
    suspend fun meta(consoleId: String, titleKey: String): GameMetaRow?

    @Query("SELECT m.*, i.imageBase FROM game_meta m JOIN game_meta_imports i ON i.consoleId = m.consoleId $WHERE_GAME")
    fun observeMeta(consoleId: String, titleKey: String): Flow<GameMetaRow?>

    // Videos ([VideoCheck])

    @Query("SELECT * FROM video_checks WHERE videoId = :videoId")
    suspend fun videoCheck(videoId: String): VideoCheckEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putVideoCheck(check: VideoCheckEntity)

    companion object {
        const val WHERE_GAME = "WHERE m.consoleId = :consoleId AND m.titleKey = :titleKey"
    }
}
