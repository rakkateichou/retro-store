package com.santiifm.milou.core.psn

/**
 * Milou r: where things are in Vita3K ZX's storage, as its DocumentsProvider names them (pure Kotlin). The provider
 * (`org.vita3k.emulator.ikhoeyZX.provider`, dexdump of the installed APK, research/vita.md 2.1) has one root,
 * `VitaRoot`, over `Android/data/org.vita3k.emulator.ikhoeyZX/files/vita/`, and a document's id is `VitaRoot:` and its
 * path under that folder: `VitaRoot:ux0/app/PCSA00011`. Paths here are those relative paths, with '/'.
 */
object VitaDocIds {
    const val AUTHORITY = "org.vita3k.emulator.ikhoeyZX.provider"
    const val ROOT = "VitaRoot"

    /** Where Retro Store puts a PKG for Vita3K to install, in Vita3K's own storage (Vita3K can't read ours). */
    const val INBOX = "retrostore-inbox"

    /** The folders of an installed title that a removal deletes. Never `ux0/user/` (the saves). */
    private val REMOVABLE = Regex("""ux0/(app|patch|addcont|license)/([A-Z]{4}\d{5})""")

    fun docId(path: String): String = "$ROOT:${path.trim('/')}"

    /** The path of a document id of the provider; null when it isn't one of its root. */
    fun pathOf(docId: String): String? =
        if (docId == ROOT) "" else docId.takeIf { it.startsWith("$ROOT:") }?.substring(ROOT.length + 1)?.trim('/')

    /** Whether a picked tree's document id is the root itself (the grant must cover all of Vita3K's storage). */
    fun isRootTree(treeDocId: String): Boolean = pathOf(treeDocId) == ""

    /** The absolute path of [path] for Vita3K itself (its `--pkg` argument), on the storage at [storageRoot]. */
    fun absolutePath(storageRoot: String, path: String): String =
        "${storageRoot.trimEnd('/')}/Android/data/${Vita3k.ZX}/files/vita/${path.trim('/')}"

    fun app(titleId: String) = "ux0/app/${checked(titleId)}"
    fun paramSfo(titleId: String) = "${app(titleId)}/sce_sys/param.sfo"
    fun eboot(titleId: String) = "${app(titleId)}/eboot.bin"

    /** A title's DLC folders' folder. */
    fun addcont(titleId: String) = "ux0/addcont/${checked(titleId)}"

    /** A DLC's folder: [folder] is the end of its content id, as Vita3K's pkg installer names it. */
    fun dlc(titleId: String, folder: String): String {
        require(DLC_FOLDER.matches(folder)) { "not a DLC folder: $folder" }
        return "${addcont(titleId)}/$folder"
    }

    private val DLC_FOLDER = Regex("""[A-Za-z0-9_]{1,16}""")

    /**
     * The folders a removal of [titleId] deletes, if they are there: the app, its patch, its add-ons and its licences
     * (the game's and its DLC's .rif files, which Vita3K writes from the zRIF at install).
     */
    fun removable(titleId: String): List<String> =
        listOf("ux0/app", "ux0/patch", "ux0/addcont", "ux0/license").map { "$it/${checked(titleId)}" }

    /** Whether a removal may delete [path]: exactly a title's app, patch, add-ons or licence folder, nothing else. */
    fun isRemovable(path: String): Boolean = REMOVABLE.matches(path)

    /**
     * What a removal of the folder [path] deletes first: an app's `param.sfo`, by which an installed title is known,
     * so that a folder a removal leaves half there never looks installed. Null for a patch's or add-ons' folder.
     */
    fun markerOf(path: String): String? =
        REMOVABLE.matchEntire(path)?.takeIf { it.groupValues[1] == "app" }?.let { paramSfo(it.groupValues[2]) }

    /** The inbox file of the PKG of [contentId] ("UP9000-PCSA00011_00-PDUSAP1648614961"). */
    fun inboxPkg(contentId: String): String = "$INBOX/${contentId.replace(Regex("""[^A-Za-z0-9_-]"""), "_")}.pkg"

    private fun checked(titleId: String): String {
        require(DptStub.isTitleId(titleId)) { "not a PS Vita title id: $titleId" }
        return titleId
    }
}
