package com.santiifm.milou.store.ui.top

import com.santiifm.milou.store.model.GameMeta
import com.santiifm.milou.store.model.ObjectFormat
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.model.game
import com.santiifm.milou.store.model.gameKey
import com.santiifm.milou.store.state.ActionState
import com.santiifm.milou.store.state.Actions
import com.santiifm.milou.store.state.DlcListModel
import com.santiifm.milou.store.state.Page
import com.santiifm.milou.store.state.RemoveFlow
import com.santiifm.milou.store.state.StoreReducer
import com.santiifm.milou.store.state.StoreState

/**
 * A game page's top screen, the owner's slim layout (pure): the console's name over the title and subtitle, the meta
 * line, the description, and the media strip; "B <where>" over the game. Regions, languages, the versions, the
 * achievements and the action (Get, Remove) are the bottom screen's (its install panel): the cursor's place on the
 * action ([actionFocused], [onRemove]) shows there.
 */
data class GamePageModel(
    val item: StoreItem,
    /** The console's name, and nothing else (no region chip). */
    val eyebrow: String,
    val title: String,
    val subtitle: String?,
    /** "Genre · Year · Developer / Publisher": what is known; null when nothing is. */
    val meta: String?,
    /** Get with the selected version's size, Installed, the download's progress or place in line. */
    val action: ActionState,
    /** Remove right of the action: the library has some of the game (#24). */
    val removable: Boolean,
    /** The cursor is on Remove (else on the action, or on the media strip: Up from there goes back to Remove). */
    val onRemove: Boolean,
    val description: String?,
    /**
     * Where B goes back to, by the page under this one: "Search", the console's short name, the game whose page it is
     * (Milou r: a game opened from another's games like it goes back to that one), or the tab's name.
     */
    val back: String,
    /** The media strip under the description (the video, gameplay shots, the title screen); null when there is none. */
    val strip: MediaStripModel? = null,
    /**
     * A PS Vita game's DLC ([DlcFlow]); null when it has none. Not drawn on the top screen (the owner took the rows
     * off it): the bottom screen lists them, and the D-pad still goes down from the action onto them.
     */
    val dlc: DlcListModel? = null,
) {
    /** The cursor is on the action (not on the DLC or the media strip). */
    val actionFocused: Boolean get() = (strip == null || strip.focused < 0) && (dlc == null || dlc.focused < 0)

    companion object {
        fun of(state: StoreState, page: Page.GamePage): GamePageModel {
            val data = state.data
            val item = page.item
            val version = StoreReducer.selectedVersion(state, page)
            val removable = RemoveFlow.offered(data, item)
            return GamePageModel(
                item = item,
                eyebrow = data.console(item.consoleId)?.name ?: ObjectFormat.displayName(item.consoleId),
                title = item.parts.title,
                subtitle = item.parts.subtitle,
                meta = metaLine(data.metaOf(item.gameKey)),
                action = Actions.of(data, item, version),
                removable = removable,
                onRemove = page.onRemove && removable && !page.media.onStrip && page.dlc < 0,
                description = data.metaOf(item.gameKey).description?.takeIf { it.isNotBlank() },
                back = when (val below = state.stack.getOrNull(state.stack.size - 2)) {
                    is Page.SearchPage -> "Search"
                    is Page.ConsolePage -> data.console(below.consoleId)?.shortName ?: ObjectFormat.shortName(below.consoleId)
                    is Page.GamePage -> below.item.parts.title
                    else -> state.tab.title
                },
                strip = MediaStripModel.of(state, page),
                dlc = DlcListModel.of(state, page, DlcListModel.TOP_ROWS),
            )
        }

        /** `Genre · Year · Developer`, with ` / Publisher` when the publisher is someone else. */
        fun metaLine(meta: GameMeta): String? {
            val developer = meta.developer?.takeIf { it.isNotBlank() }
            val publisher = meta.publisher?.takeIf { it.isNotBlank() }
            val makers = when {
                developer == null -> publisher
                publisher == null || publisher.equals(developer, ignoreCase = true) -> developer
                else -> "$developer / $publisher"
            }
            return listOfNotNull(meta.genre?.takeIf { it.isNotBlank() }, meta.year?.takeIf { it.isNotBlank() }, makers)
                .joinToString(" · ").ifEmpty { null }
        }
    }
}
