package com.santiifm.milou.data.model

enum class DownloadStatus {
    DOWNLOADING,
    COPYING,
    UNZIPPING,
    COMPLETED,
    FAILED,
    STOPPED,
    // Milou r: waiting for its turn (a free download slot, then a short start delay); see DownloadQueue.
    QUEUED
}

data class DownloadItemModel(
    val name: String,
    val fileName: String,
    val downloadSpeed: Float, // MB/s
    val progress: Float, // 0f..1f
    val fileSize: Long, // bytes
    val downloadedBytes: Long = 0L, // bytes downloaded so far
    val status: DownloadStatus,
    // Milou r: where it was installed, or why it failed.
    val message: String? = null,
    val consoleId: String = "",
    // Milou r: with consoleId and fileName, which download this is (see DownloadKey), and its place in line while
    // QUEUED (1 starts next; 0 otherwise).
    val source: String = "GAME",
    val queuePosition: Int = 0,
)
