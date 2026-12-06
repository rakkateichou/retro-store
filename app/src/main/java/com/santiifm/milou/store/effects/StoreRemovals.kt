package com.santiifm.milou.store.effects

import android.content.Context
import com.santiifm.milou.core.install.RemovalPlan
import com.santiifm.milou.core.install.RemovalScope
import com.santiifm.milou.data.library.Cocoon
import com.santiifm.milou.data.library.LibraryLocator
import com.santiifm.milou.data.library.LibraryRemover
import com.santiifm.milou.data.library.RemovalResult
import com.santiifm.milou.ui.screens.details.RemovalSummary
import com.santiifm.milou.ui.screens.details.removalSummary
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Milou r: the store's removals (#24), through the library's [LibraryRemover]: the plan, the removal the owner
 * confirmed, and the confirmation's text, which is the Details page's ([removalSummary]): what goes, "Saves stay." and
 * what else stays and why, the downloads it cancels, and Cocoon's line when Cocoon is installed; a PS Vita game left in
 * Vita3K for want of the grant points to the store's own settings for it.
 */
@Singleton
class StoreRemovals @Inject constructor(
    private val remover: LibraryRemover,
    private val locator: LibraryLocator,
    @param:ApplicationContext private val context: Context,
) {
    suspend fun plan(scope: RemovalScope): RemovalPlan = remover.plan(scope)

    suspend fun remove(plan: RemovalPlan): RemovalResult = remover.remove(plan)

    /** Asked each time: Cocoon may have come or gone since the last removal. */
    suspend fun summary(plan: RemovalPlan): RemovalSummary = withContext(Dispatchers.IO) {
        removalSummary(plan, locator.root().absolutePath, Cocoon.isInstalled(context), VITA_GRANT_IN_STORE)
    }

    companion object {
        /** The store's settings page (Start) has the grant on Vita3K's storage, in Access. */
        const val VITA_GRANT_IN_STORE = "Settings (Start) > Access"
    }
}
