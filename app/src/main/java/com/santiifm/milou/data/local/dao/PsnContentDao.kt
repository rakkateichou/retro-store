package com.santiifm.milou.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.santiifm.milou.data.local.entity.DownloadableFileEntity
import com.santiifm.milou.data.local.entity.FileTagEntity
import com.santiifm.milou.data.local.entity.PsnContentEntity
import com.santiifm.milou.data.local.entity.PsnDlcEntity

/** Milou r: PS Vita catalog files and what installing them needs ([PsnContentEntity]), and their DLC ([PsnDlcEntity]). */
@Dao
abstract class PsnContentDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertFiles(files: List<DownloadableFileEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertTags(tags: List<FileTagEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertContent(rows: List<PsnContentEntity>)

    /**
     * Inserts catalog files with their tags and content in one transaction, so a file never lacks its licence:
     * [tags] and [content] belong to the file at the same index (their file ids are set here).
     */
    @Transaction
    open suspend fun insertCatalog(
        files: List<DownloadableFileEntity>,
        tags: List<List<String>>,
        content: List<PsnContentEntity>,
    ) {
        require(files.size == tags.size && files.size == content.size) { "files, tags and content differ in number" }
        if (files.isEmpty()) return
        val ids = insertFiles(files)
        insertTags(ids.indices.flatMap { i -> tags[i].distinct().map { FileTagEntity(ids[i], it) } })
        insertContent(ids.indices.map { i -> content[i].copy(fileId = ids[i]) })
    }

    @Query("SELECT * FROM psn_content WHERE fileId = :fileId")
    abstract suspend fun byFileId(fileId: Long): PsnContentEntity?

    /**
     * The row of [consoleId]'s catalog file [fileName], by name: a download keeps the file it was queued with, and a
     * refresh of the console's catalog inserts its files again under new ids (their rows follow them).
     */
    @Query(
        "SELECT p.* FROM psn_content p JOIN downloadable_files f ON f.id = p.fileId " +
            "WHERE f.consoleId = :consoleId AND f.fileName = :fileName ORDER BY p.fileId DESC LIMIT 1"
    )
    abstract suspend fun byFile(consoleId: String, fileName: String): PsnContentEntity?

    /** Every catalog file of a title id (one per region's list entry; usually one). */
    @Query("SELECT * FROM psn_content WHERE titleId = :titleId ORDER BY fileId")
    abstract suspend fun byTitleId(titleId: String): List<PsnContentEntity>

    /**
     * The name key of [consoleId]'s catalog file of [titleId] (the first, when the list has several), for a stub in
     * the library that names the title: the library scan files the stub under it.
     */
    @Query(
        "SELECT f.nameKey FROM psn_content p JOIN downloadable_files f ON f.id = p.fileId " +
            "WHERE p.titleId = :titleId AND f.consoleId = :consoleId ORDER BY p.fileId LIMIT 1"
    )
    abstract suspend fun nameKeyOf(consoleId: String, titleId: String): String?

    @Query("SELECT COUNT(*) FROM psn_content")
    abstract suspend fun count(): Int

    // ---------- DLC ([PsnDlcEntity]) ----------

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertDlc(rows: List<PsnDlcEntity>)

    @Query("DELETE FROM psn_dlc WHERE consoleId = :consoleId")
    abstract suspend fun deleteDlc(consoleId: String)

    /** [consoleId]'s DLC from a new list, in place of the old list's in one transaction. */
    @Transaction
    open suspend fun replaceDlc(consoleId: String, rows: List<PsnDlcEntity>) {
        deleteDlc(consoleId)
        insertDlc(rows)
    }

    /** The DLC of the game [titleId], by name. */
    @Query("SELECT * FROM psn_dlc WHERE consoleId = :consoleId AND titleId = :titleId ORDER BY name COLLATE NOCASE, contentId")
    abstract suspend fun dlcOf(consoleId: String, titleId: String): List<PsnDlcEntity>

    @Query("SELECT * FROM psn_dlc WHERE consoleId = :consoleId AND contentId = :contentId")
    abstract suspend fun dlc(consoleId: String, contentId: String): PsnDlcEntity?

    @Query("SELECT COUNT(*) FROM psn_dlc")
    abstract suspend fun dlcCount(): Int
}
