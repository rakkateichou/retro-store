package com.santiifm.milou.ui.screens.settings

import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.santiifm.milou.core.psn.Vita3k
import com.santiifm.milou.data.library.VitaGrant
import com.santiifm.milou.di.VitaEntryPoint
import dagger.hilt.android.EntryPointAccessors

/** What the Vita3K storage row says and offers. */
internal data class Vita3kRowState(val text: String, val button: String?)

internal fun vita3kRowState(installed: Boolean, granted: Boolean, problem: String?): Vita3kRowState = when {
    !installed -> Vita3kRowState("PS Vita games install into Vita3K ZX, which isn't installed.", null)
    granted -> Vita3kRowState(
        "Retro Store installs PS Vita games into Vita3K and removes them from there. Saves always stay.", "Change",
    )
    else -> Vita3kRowState(
        (problem?.let { "$it\n" } ?: "") + "Allow it to install PS Vita games into Vita3K, and remove them. " +
            "Pick \"Vita3K\" in the list that opens, then \"Use this folder\".",
        "Allow",
    )
}

/**
 * Milou r: the grant on Vita3K ZX's storage ([VitaGrant]), in Settings > ROM library: the PS Vita installs and removals
 * need it. A new grant moves the waiting installs on at once.
 */
@Composable
fun Vita3kStorageRow() {
    val context = LocalContext.current
    var installed by remember { mutableStateOf(zxInstalled(context)) }
    var granted by remember { mutableStateOf(VitaGrant.tree(context.contentResolver) != null) }
    var problem by remember { mutableStateOf<String?>(null) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        installed = zxInstalled(context)
        granted = VitaGrant.tree(context.contentResolver) != null
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        problem = VitaGrant.accept(context.contentResolver, uri)
        granted = VitaGrant.tree(context.contentResolver) != null
        if (granted) EntryPointAccessors.fromApplication(context.applicationContext, VitaEntryPoint::class.java).vitaInstaller().kick()
    }
    val state = vita3kRowState(installed, granted, problem)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Vita3K storage", style = MaterialTheme.typography.titleMedium)
            Text(state.text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        state.button?.let { label ->
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onClick = { picker.launch(VitaGrant.initialUri()) }) { Text(label) }
        }
    }
}

private fun zxInstalled(context: Context): Boolean = try {
    context.packageManager.getPackageInfo(Vita3k.ZX, 0)
    true
} catch (_: PackageManager.NameNotFoundException) {
    false
}
