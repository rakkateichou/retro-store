package com.santiifm.milou.store

import android.widget.Toast
import com.santiifm.milou.store.steam.SteamLibrary
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.Settings
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.santiifm.milou.data.library.FrontendNotifier
import com.santiifm.milou.data.library.VitaGrant
import com.santiifm.milou.store.state.SettingsEffect
import com.santiifm.milou.store.state.SettingsInput
import com.santiifm.milou.store.state.StoreInput
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/**
 * What the store's settings page asks of its activity ([SettingsEffect.Ask]): Android's folder picker (at the storage
 * or at Vita3K's) and the system's all files access page. Both open from the store's activity, so on its screen (the
 * top one), and come back to the page, which is in the view model's state all along: the picked folder as
 * [SettingsInput.Picked], and at every return to the front [SettingsInput.Resumed], which reads the grants again.
 */
object SettingsAsks {
    /** Call in onCreate (the picker's result is registered then). */
    fun attach(activity: StoreActivity, asks: Flow<SettingsEffect.Ask>, dispatch: (StoreInput) -> Unit) {
        val steam = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val uri = result.data?.data
            if (result.resultCode == android.app.Activity.RESULT_OK && uri == SteamLibrary.URI) {
                activity.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                activity.lifecycleScope.launch { activity.steam.refresh() }
            }
        }
        val picker = activity.registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            // Only the storage's own folders have paths (not the Downloads provider's or a cloud's).
            dispatch(SettingsInput.Picked(uri?.toString(), uri?.takeIf { it.authority == FrontendNotifier.AUTHORITY }?.let { treeDocId(it) }))
        }
        activity.lifecycleScope.launch {
            activity.repeatOnLifecycle(Lifecycle.State.STARTED) {
                asks.collect { ask ->
                    when (ask) {
                        is SettingsEffect.PickFolder -> try {
                            picker.launch(ask.initialDocId?.let { DocumentsContract.buildDocumentUri(FrontendNotifier.AUTHORITY, it) })
                        } catch (e: ActivityNotFoundException) {
                            Log.w(TAG, "No folder picker: ${e.message}")
                            dispatch(SettingsInput.Picked(null, null))
                        }
                        SettingsEffect.SteamAccess -> try {
                            steam.launch(SteamLibrary.accessIntent())
                        } catch (e: ActivityNotFoundException) {
                            Toast.makeText(activity, "Update GameNative to connect your Steam library.", Toast.LENGTH_LONG).show()
                        }
                        SettingsEffect.AllFilesAccess -> allFilesAccess(activity)
                        // Vita3K ZX's storage: the picker opens at its root, which is the folder to pick.
                        SettingsEffect.PickVita3k -> try {
                            picker.launch(VitaGrant.initialUri())
                        } catch (e: ActivityNotFoundException) {
                            Log.w(TAG, "No folder picker: ${e.message}")
                            dispatch(SettingsInput.Picked(null, null))
                        }
                    }
                }
            }
        }
        activity.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onResume(owner: LifecycleOwner) = dispatch(SettingsInput.Resumed)
        })
    }

    private fun treeDocId(uri: Uri): String? = try {
        DocumentsContract.getTreeDocumentId(uri)
    } catch (e: IllegalArgumentException) {
        null
    }

    /** The app's page of "All files access", or its app info page where there is none. */
    private fun allFilesAccess(activity: ComponentActivity) {
        val app = Uri.parse("package:${activity.packageName}")
        val page = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, app)
        else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app)
        try {
            activity.startActivity(page)
        } catch (_: ActivityNotFoundException) {
            activity.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app))
        }
    }

    private const val TAG = "SettingsAsks"
}
