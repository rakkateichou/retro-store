package com.santiifm.milou.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.santiifm.milou.data.local.entity.DownloadableFileEntity
import com.santiifm.milou.data.local.entity.InstallEntity
import com.santiifm.milou.data.local.entity.InstallFileEntity
import com.santiifm.milou.data.local.entity.LibraryEntryEntity
import com.santiifm.milou.data.local.entity.QueueEntity

@Dao
interface LibraryDao {
    // Library contents

    @Query("DELETE FROM library_entries WHERE consoleId = :consoleId")
    suspend fun clearConsole(consoleId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEntries(entries: List<LibraryEntryEntity>)

    @Transaction
    suspend fun replaceConsole(consoleId: String, entries: List<LibraryEntryEntity>) {
        clearConsole(consoleId)
        if (entries.isNotEmpty()) insertEntries(entries)
    }

    @Query("DELETE FROM library_entries WHERE consoleId != 'steam' AND consoleId NOT IN (:consoleIds)")
    suspend fun retainConsoles(consoleIds: List<String>)

    @Query("SELECT * FROM library_entries WHERE consoleId = :consoleId AND nameKey = :nameKey")
    suspend fun entriesFor(consoleId: String, nameKey: String): List<LibraryEntryEntity>

    @Query("SELECT COUNT(*) FROM library_entries")
    suspend fun entryCount(): Int

    /**
     * Milou r: which of [nameKeys] (at most 450) a console's catalog knows, as a file's name or a store game's key
     * ([com.santiifm.milou.data.library.LibraryTitles]).
     */
    @Query(
        "SELECT nameKey FROM downloadable_files WHERE consoleId = :consoleId AND nameKey IN (:nameKeys) " +
            "UNION SELECT nameKey FROM store_game_keys WHERE consoleId = :consoleId AND nameKey IN (:nameKeys)"
    )
    suspend fun knownKeys(consoleId: String, nameKeys: List<String>): List<String>

    /**
     * Milou r: a console's catalog files of these titles: as written ([titles]), or in lower case ([titleKeys], at
     * most 400 of each; SQLite lowers ASCII letters only, so a title with others is found as written).
     */
    @Query(
        "SELECT * FROM downloadable_files WHERE consoleId = :consoleId AND (title IN (:titles) OR lower(title) IN (:titleKeys))"
    )
    suspend fun filesOfTitles(consoleId: String, titles: List<String>, titleKeys: List<String>): List<DownloadableFileEntity>

    // Installs

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putInstall(install: InstallEntity)

    @Query("SELECT * FROM installs WHERE consoleId = :consoleId AND fileName = :fileName")
    suspend fun install(consoleId: String, fileName: String): InstallEntity?

    @Query("DELETE FROM installs WHERE consoleId = :consoleId AND fileName = :fileName")
    suspend fun deleteInstall(consoleId: String, fileName: String)

    // Milou r (v7): the files of each install

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putInstallFiles(files: List<InstallFileEntity>)

    @Query("SELECT * FROM install_files WHERE consoleId = :consoleId AND fileName = :fileName")
    suspend fun installFiles(consoleId: String, fileName: String): List<InstallFileEntity>

    @Query("DELETE FROM install_files WHERE consoleId = :consoleId AND fileName = :fileName")
    suspend fun deleteInstallFiles(consoleId: String, fileName: String)

    /** Every install's claim on these paths ([InstallFileEntity.pathKey]s; at most 900 at a time). */
    @Query("SELECT * FROM install_files WHERE pathKey IN (:pathKeys)")
    suspend fun claims(pathKeys: List<String>): List<InstallFileEntity>

    /** An install and its files, replacing what the install had before. */
    @Transaction
    suspend fun recordInstall(install: InstallEntity, files: List<InstallFileEntity>) {
        putInstall(install)
        deleteInstallFiles(install.consoleId, install.fileName)
        if (files.isNotEmpty()) putInstallFiles(files)
    }

    // Milou r (v7): removals (LibraryRemover)

    /** The library entries of these name keys on a console (at most 900 at a time). */
    @Query("SELECT * FROM library_entries WHERE consoleId = :consoleId AND nameKey IN (:nameKeys)")
    suspend fun entriesForKeys(consoleId: String, nameKeys: List<String>): List<LibraryEntryEntity>

    @Query("SELECT * FROM library_entries")
    suspend fun allEntries(): List<LibraryEntryEntity>

    @Delete
    suspend fun deleteEntries(entries: List<LibraryEntryEntity>)

    /** Every catalog file of a title on a console (BrowseDao.versions stops at 200). */
    @Query("SELECT * FROM downloadable_files WHERE consoleId = :consoleId AND title = :title COLLATE NOCASE")
    suspend fun titleFiles(consoleId: String, title: String): List<DownloadableFileEntity>

    @Query("SELECT * FROM downloadable_files WHERE consoleId = :consoleId AND fileName = :fileName")
    suspend fun catalogFiles(consoleId: String, fileName: String): List<DownloadableFileEntity>

    /** The installs of these catalog files (at most 900 at a time). */
    @Query("SELECT * FROM installs WHERE consoleId = :consoleId AND fileName IN (:fileNames)")
    suspend fun installsOf(consoleId: String, fileNames: List<String>): List<InstallEntity>

    @Query("SELECT * FROM installs WHERE state = :state")
    suspend fun installsIn(state: String): List<InstallEntity>

    /** Claims on files under a folder: path keys starting with [prefix] (a folder's key and '/'). */
    @Query("SELECT * FROM install_files WHERE substr(pathKey, 1, length(:prefix)) = :prefix")
    suspend fun claimsUnder(prefix: String): List<InstallFileEntity>

    @Query("DELETE FROM install_files WHERE consoleId = :consoleId AND fileName = :fileName AND pathKey = :pathKey")
    suspend fun deleteInstallFile(consoleId: String, fileName: String, pathKey: String)

    @Query("DELETE FROM download_queue WHERE consoleId = :consoleId AND fileName IN (:fileNames)")
    suspend fun deleteQueueOf(consoleId: String, fileNames: List<String>)

    /**
     * A removal's journal: [installs] (state REMOVING) with only the files it deletes. Games put in by hand come in
     * here as installs of their own, so one recovery finishes both.
     */
    @Transaction
    suspend fun journal(installs: List<InstallEntity>, files: List<InstallFileEntity>) {
        for (install in installs) {
            putInstall(install)
            deleteInstallFiles(install.consoleId, install.fileName)
        }
        if (files.isNotEmpty()) putInstallFiles(files)
    }

    /** A journal's next state ([InstallEntity.HIDDEN] once its files are all hidden). */
    @Query("UPDATE installs SET state = :state WHERE consoleId = :consoleId AND fileName IN (:fileNames)")
    suspend fun setState(consoleId: String, fileNames: List<String>, state: String)

    /** Undoes [journal]: the installs and files as they were, and the adopted games' installs gone. */
    @Transaction
    suspend fun unjournal(installs: List<InstallEntity>, files: List<InstallFileEntity>, adopted: List<InstallEntity>) {
        for (install in adopted) {
            deleteInstall(install.consoleId, install.fileName)
            deleteInstallFiles(install.consoleId, install.fileName)
        }
        journal(installs, files)
    }

    /** A removal's commit: the library no longer has its files, and its downloads leave the saved queue. */
    @Transaction
    suspend fun commitRemoval(entries: List<LibraryEntryEntity>, consoleId: String, fileNames: List<String>) {
        if (entries.isNotEmpty()) deleteEntries(entries)
        fileNames.chunked(900).forEach { deleteQueueOf(consoleId, it) }
    }

    // Download queue

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putQueue(entry: QueueEntity)

    @Query(
        "UPDATE download_queue SET state = :state, message = :message " +
            "WHERE consoleId = :consoleId AND fileName = :fileName AND source = :source"
    )
    suspend fun setQueueState(consoleId: String, fileName: String, source: String, state: String, message: String?)

    @Query("DELETE FROM download_queue WHERE consoleId = :consoleId AND fileName = :fileName AND source = :source")
    suspend fun deleteQueue(consoleId: String, fileName: String, source: String)

    @Query("SELECT * FROM download_queue WHERE state IN ('QUEUED', 'ACTIVE') ORDER BY addedAt ASC")
    suspend fun pendingQueue(): List<QueueEntity>

    @Query("SELECT * FROM download_queue ORDER BY addedAt ASC")
    suspend fun allQueue(): List<QueueEntity>
}
