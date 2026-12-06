package com.santiifm.milou.store.effects

/** Whether a saved folder tree is really granted: it must be among the app's persisted URI grants. */
object TreeGrant {
    fun docId(saved: String, persisted: List<String>, treeDocId: (String) -> String?): String? =
        saved.takeIf { it.isNotEmpty() && it in persisted }?.let(treeDocId)
}
