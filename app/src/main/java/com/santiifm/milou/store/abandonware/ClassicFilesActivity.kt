package com.santiifm.milou.store.abandonware

import com.santiifm.milou.store.model.PcMedia
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.santiifm.milou.data.local.MilouDatabase
import com.santiifm.milou.data.local.entity.DownloadableFileEntity
import com.santiifm.milou.data.service.DownloadService
import com.santiifm.milou.store.model.GameKey
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import java.io.IOException
import javax.inject.Inject

@AndroidEntryPoint
class ClassicFilesActivity : ComponentActivity() {
    @Inject lateinit var pages: AbandonwarePages
    @Inject lateinit var database: MilouDatabase
    @Inject lateinit var downloads: DownloadService

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val loading = AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setMessage("Loading edition files…").setOnCancelListener { finish() }.show()
        lifecycleScope.launch {
            val file = database.browseDao().byId(intent.getLongExtra(FILE_ID, 0))
            val platform = AbandonwareCatalog.editions[file?.consoleId]
            if (file == null || platform == null) { finish(); return@launch }
            val page = pages.page(GameKey(file.consoleId, file.nameKey))
            if (isFinishing) return@launch
            loading.dismiss()
            val dialog = sourceDialog(file, platform)
            val options = page?.downloads.orEmpty()
            if (options.isEmpty()) {
                dialog.setMessage(if (page == null) "Couldn’t load the file list." else "Visit My Abandonware for availability and purchase links for this edition.")
            } else {
                val labels = options.map { option ->
                    if (option.size > 0) "${option.title}  ·  ${Formatter.formatShortFileSize(this@ClassicFilesActivity, option.size)}" else option.title
                }
                dialog.setItems(labels.toTypedArray()) { _, which -> select(file, platform, options[which]) }
            }
            dialog.show()
        }
    }

    private fun sourceDialog(file: DownloadableFileEntity, platform: String) =
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert).setTitle("${file.displayTitle} · $platform")
            .setNeutralButton("View on My Abandonware") { _, _ ->
                val url = AbandonwareCatalog.page(file.nameKey) + "#downloads_" + platform.lowercase()
                try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                catch (_: ActivityNotFoundException) { Toast.makeText(this, "No browser available", Toast.LENGTH_LONG).show() }
                finish()
            }
            .setNegativeButton(android.R.string.cancel) { _, _ -> finish() }
            .setOnCancelListener { finish() }

    private fun select(file: DownloadableFileEntity, platform: String, option: ClassicDownload) {
        lifecycleScope.launch {
            val progress = AlertDialog.Builder(this@ClassicFilesActivity, android.R.style.Theme_Material_Dialog_Alert)
                .setMessage("Opening the selected file…").setOnCancelListener { finish() }.show()
            val ext = try { pages.transfer(file.nameKey, option.url)?.extension } catch (_: IOException) { null }
            if (isFinishing) return@launch
            progress.dismiss()
            if (ext == null) {
                sourceDialog(file, platform).setMessage("This file could not be opened. Check the edition’s download instructions on My Abandonware.").show()
                return@launch
            }
            val choice = file.copy(fileName = file.fileName.substringBeforeLast('.') + "." + ext,
                fileExtension = ext, fileSize = option.size, downloadUrl = option.url)
            database.browseDao().chooseClassicFile(choice.id, choice.downloadUrl, choice.fileName, ext, choice.fileSize)
            PcMedia.label(option.title)?.let {
                database.gameMetaDao().selectedMedium(choice.consoleId, choice.nameKey, it)
            }
            downloads.enqueue(choice)
            finish()
        }
    }

    companion object { const val FILE_ID = "file_id" }
}
