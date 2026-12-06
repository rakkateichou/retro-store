package com.santiifm.milou.store.state

import com.santiifm.milou.core.install.RemovalPlan
import com.santiifm.milou.core.install.RemovalScope
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.ui.screens.details.RemovalSummary

/*
 * Removing a game from the library (plan #24, research `removal` section 6). The confirmation is the store's state,
 * not a window: the top screen draws it over everything and the bottom screen as a card in its panel, the controller's
 * keys come here while it is open, and B is Keep. The remover plans first (what goes, what stays and why, the
 * downloads it cancels), the owner confirms that plan, and the remover asks again when the library changed since.
 */

/** A removal being asked about: the plan shown, where the cursor is on the card, and how it went. */
data class RemoveAsk(
    /** The game (or the library's file that isn't a store game) being removed. */
    val item: StoreItem,
    val scope: RemovalScope,
    /** Null while it is being planned. */
    val plan: RemovalPlan? = null,
    val summary: RemovalSummary? = null,
    /** The cursor is on Remove; Keep is where it starts, every time the card shows a plan. */
    val onRemove: Boolean = false,
    /** The owner confirmed: the remover is at it. */
    val busy: Boolean = false,
    /** The library changed since the plan the owner saw: this is the new one, to confirm again. */
    val changed: Boolean = false,
    /** Why the removal failed: nothing was removed. Remove becomes Retry. */
    val error: String? = null,
    /** The game is out of the library, but some of its files couldn't be deleted yet: why, and only OK. */
    val partial: String? = null,
) {
    /** Remove can be pressed: the plan removes something, and nothing is under way or over. */
    val canRemove: Boolean get() = plan != null && summary?.canRemove == true && !busy && partial == null
}

/** What the remover found, as inputs: the confirmation follows them when they are about its [scope]. */
sealed interface RemoveInput : StoreInput {
    val scope: RemovalScope

    /** The plan to confirm; [changed]: a new plan, because the library changed since the one confirmed. */
    data class Planned(
        override val scope: RemovalScope,
        val plan: RemovalPlan,
        val summary: RemovalSummary,
        val changed: Boolean = false,
    ) : RemoveInput

    /** Nothing was removed, for [reason]. */
    data class Failed(override val scope: RemovalScope, val reason: String) : RemoveInput

    /** The game is out of the library; [partial]: what to tell the owner about files that are still there. */
    data class Finished(override val scope: RemovalScope, val partial: String? = null) : RemoveInput
}

/** The remover's work, run by the store's controller. */
sealed interface RemoveEffect : Effect {
    data class Plan(val scope: RemovalScope) : RemoveEffect

    /** The plan the owner confirmed. */
    data class Remove(val scope: RemovalScope, val plan: RemovalPlan) : RemoveEffect
}

/** Taps on Remove and on the confirmation, from either screen. */
sealed interface RemoveTap : TapTarget {
    /** A Remove button: the game page's (either screen), the Library details panel's. */
    data class Ask(val id: String) : RemoveTap

    /** Keep (or OK after a partial removal, or a tap beside the card). */
    data object Keep : RemoveTap

    /** The top screen's Remove, or the bottom card's hold, on the [plan] they showed. */
    data class Confirm(val plan: RemovalPlan) : RemoveTap
}

/** A line of the confirmation, in order; [kind] says how it is drawn. */
data class RemoveLine(val text: String, val kind: Kind) {
    enum class Kind { CHANGED, GOES, PATH, KEPT, NOTE }
}

/** What both screens show of a removal's confirmation (pure). */
data class RemoveCardModel(
    val title: String,
    val lines: List<RemoveLine>,
    /** "Couldn't remove: ...": the one reason line of a failure. */
    val error: String?,
    /** After a partial removal: what is left and when it goes. Only OK then. */
    val message: String?,
    /** The plan is still being made: nothing to confirm yet (one that couldn't be made is an [error]). */
    val planning: Boolean,
    val canRemove: Boolean,
    val onRemove: Boolean,
    val busy: Boolean,
    /** Remove says Retry (after a failure). */
    val retry: Boolean,
    /** The plan a confirmation from this card confirms. */
    val plan: RemovalPlan?,
) {
    companion object {
        fun of(ask: RemoveAsk): RemoveCardModel {
            val s = ask.summary
            val lines = buildList {
                if (ask.changed) add(RemoveLine("What's in the library changed since: check it again.", RemoveLine.Kind.CHANGED))
                if (s != null) {
                    s.goes?.let { add(RemoveLine("Deletes $it:", RemoveLine.Kind.GOES)) }
                    s.paths.forEach { add(RemoveLine(it, RemoveLine.Kind.PATH)) }
                    if (s.more > 0) add(RemoveLine("+${s.more} more", RemoveLine.Kind.PATH))
                    s.kept.forEach { add(RemoveLine(it, RemoveLine.Kind.KEPT)) }
                    s.notes.forEach { add(RemoveLine(it, RemoveLine.Kind.NOTE)) }
                }
            }
            return RemoveCardModel(
                title = "Remove ${ask.item.parts.full}?",
                lines = lines,
                error = ask.error?.let(RemoveText::failed),
                message = ask.partial,
                planning = ask.plan == null && ask.error == null,
                canRemove = ask.canRemove,
                onRemove = ask.onRemove && ask.canRemove,
                busy = ask.busy,
                retry = ask.error != null,
                plan = ask.plan,
            )
        }
    }
}

/** The removal's own wording. */
object RemoveText {
    /** The failure's line: the remover's reason, said once ("Couldn't remove: no access to all files"). */
    fun failed(reason: String): String =
        if (reason.startsWith("Couldn't")) reason else "Couldn't remove: ${reason.replaceFirstChar { it.lowercaseChar() }}"

    /**
     * After a partial removal: the remover's reason ("Couldn't delete 2 files: ..."), and what becomes of what it
     * left. The library's files ([filesLeft]) go the next time the app starts; what Vita3K's storage kept
     * ([vitaKept]) stays in Vita3K: nothing tries it again.
     */
    fun partial(reason: String, filesLeft: Boolean = true, vitaKept: Boolean = false): String {
        val head = "${reason.trimEnd('.')}. It's out of the library"
        return when {
            vitaKept && filesLeft -> "$head; the files go the next time the app starts, what Vita3K kept stays in Vita3K."
            vitaKept -> "$head, but that stays in Vita3K."
            else -> "$head; they go the next time the app starts."
        }
    }
}
