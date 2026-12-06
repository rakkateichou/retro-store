package com.santiifm.milou.ui.screens.details

import com.santiifm.milou.core.install.Blocked
import com.santiifm.milou.core.install.KeepReason
import com.santiifm.milou.core.install.KeptFile
import com.santiifm.milou.core.install.RemovalPlan
import com.santiifm.milou.core.naming.RomName
import com.santiifm.milou.data.library.Cocoon
import com.santiifm.milou.util.FileSizeFormat
import java.io.File

/** Milou r: what a removal's confirmation says, from its plan (research `removal`, section 6). */
data class RemovalSummary(
    val title: String,
    /** "1 file · 1.7 GB", null when no file goes. */
    val goes: String?,
    /** Up to four of the files that go, relative to the ROMs folder's parent ("ROMs/psp/..."). */
    val paths: List<String>,
    val more: Int,
    /** What stays: saves first. */
    val kept: List<String>,
    val notes: List<String>,
    val canRemove: Boolean,
)

/**
 * [vitaGrantAt]: where the grant on Vita3K's storage is given, for a PS Vita game that stays in Vita3K without it (the
 * old Settings' row, or the store's own settings page).
 */
internal fun removalSummary(
    plan: RemovalPlan,
    libraryRoot: String,
    cocoon: Boolean,
    vitaGrantAt: String = VITA_GRANT_IN_SETTINGS,
): RemovalSummary {
    val shownRoot = libraryRoot.replace('\\', '/').trimEnd('/').substringBeforeLast('/') + "/"
    fun shown(path: String) = path.replace('\\', '/').removePrefix(shownRoot)
    val present = plan.present
    // A PS Vita game: its stub, and the game in Vita3K's storage.
    val vita = if (plan.vitaFolders.isEmpty()) "" else if (present.isEmpty()) "the game in Vita3K" else " and the game in Vita3K"
    val goes = if (present.isEmpty() && vita.isEmpty()) null
    else "${if (present.isEmpty()) "" else "${present.size} ${if (present.size == 1) "file" else "files"}"}$vita · ${FileSizeFormat.format(plan.bytes)}"

    val kept = ArrayList<String>()
    val saves = plan.keep.filter { it.why == KeepReason.SAVE_OR_STATE }
    kept += if (saves.isEmpty()) "Saves stay." else "Kept: ${names(saves)}"
    fun line(why: KeepReason, prefix: String) {
        plan.keep.filter { it.why == why }.takeIf { it.isNotEmpty() }?.let { kept += "$prefix: ${names(it)}" }
    }
    line(KeepReason.NOT_A_ROM, "Kept in the folder")
    line(KeepReason.PREEXISTING, "Kept, it was there before Retro Store installed over it")
    line(KeepReason.SHARED, "Kept, another console's install uses it")
    line(KeepReason.BIOS, "BIOS files stay")
    line(KeepReason.LISTS_KEPT_FILES, "Kept, it lists files that stay")
    line(KeepReason.OUTSIDE_LIBRARY, "Kept, outside the library")

    val notes = ArrayList<String>()
    if (plan.cancels.isNotEmpty()) {
        notes += "Also cancels: " + plan.cancels.joinToString { RomName.parse(it.fileName.substringAfterLast('/')).baseName }
    }
    if (plan.appDataStays) notes += "The game itself stays in Vita3K: allow Vita3K's storage in $vitaGrantAt to remove it too."
    notes += if (plan.inStore) "You can get it again anytime." else "This file isn't in the store."
    if (cocoon) notes += Cocoon.REMOVAL_NOTE
    when (plan.blocked) {
        Blocked.NO_ACCESS -> notes += "Can't remove it without access to all files."
        Blocked.INSTALLING -> notes += "It's being installed: remove it once that's done."
        null -> if (plan.isEmpty) notes += "Nothing of it is left to remove."
    }
    return RemovalSummary(
        title = "Remove ${plan.title}?",
        goes = goes,
        paths = (present.map { shown(it.path) } + plan.vitaFolders.map { "Vita3K: ${it.path}" }).take(4),
        more = (present.size + plan.vitaFolders.size - 4).coerceAtLeast(0),
        kept = kept,
        notes = notes,
        canRemove = plan.blocked == null && !plan.isEmpty,
    )
}

/** The old Settings' row for the grant on Vita3K's storage. */
internal const val VITA_GRANT_IN_SETTINGS = "Settings > ROM library"

/** "WarioWare - D.I.Y. (USA).sav, .ml1": files of one name by their extensions after the first. Up to four, then "+N more". */
private fun names(files: List<KeptFile>): String {
    val all = files.map { File(it.path).name }
    val first = all.first()
    val base = first.substringBeforeLast('.') + "."
    val shown = all.take(4).mapIndexed { i, name ->
        if (i > 0 && base.length > 1 && name.startsWith(base, ignoreCase = true)) "." + name.substring(base.length) else name
    }
    return shown.joinToString() + if (all.size > 4) " +${all.size - 4} more" else ""
}
