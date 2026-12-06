package com.santiifm.milou.store.stage3d.turntable

import com.santiifm.milou.store.model.ObjectFormat
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.model.gameKey
import com.santiifm.milou.store.stage3d.KitFormat
import com.santiifm.milou.store.stage3d.ObjLook
import com.santiifm.milou.store.stage3d.ObjState
import com.santiifm.milou.store.stage3d.kit.BackFacts
import com.santiifm.milou.store.state.ActionState
import com.santiifm.milou.store.state.StoreData

/**
 * The game on the turntable, as its object needs it: which object ([format]), what its prints say (the title, the
 * box art by [consoleId] and [coverName], the back's [facts]) and its download ([progress] or [queued]: the fill and
 * the spin on the object). Pure.
 */
data class TurntableGame(
    val id: String,
    val title: String,
    val consoleId: String,
    val coverName: String,
    val format: KitFormat,
    val facts: BackFacts,
    val progress: Float? = null,
    val queued: Boolean = false,
) {
    /**
     * The object's look turned [turn] degrees: it stands on the platter as on a shelf (dir-d.js `objState`); or
     * [inspect]ed: open, its medium out in front, large and still (no download spin under the finger).
     */
    fun look(turn: Float, inspect: Boolean = false): ObjLook =
        if (inspect) ObjLook(state = ObjState.OPEN, inspect = true, progress = progress, queued = queued, spin = false)
        else ObjLook(state = ObjState.SHELF, turn = turn, progress = progress, queued = queued)

    companion object {
        /**
         * [item] on the turntable, with [action] its button's state. The back prints what the store knows of it: the
         * media index's facts, the default version's languages and regions, and its size; nothing it doesn't.
         */
        fun of(data: StoreData, item: StoreItem, action: ActionState): TurntableGame {
            val key = item.gameKey
            val default = key?.let { data.versions[it] }?.default
            val meta = data.metaOf(key)
            val regions = default?.regions ?: (item as? StoreItem.OfGame)?.game?.defaultRegions.orEmpty()
            val facts = BackFacts(
                title = item.parts.full,
                genre = meta.genre?.takeIf { it.isNotBlank() },
                year = meta.year?.trim()?.take(4)?.toIntOrNull(),
                developer = meta.developer?.takeIf { it.isNotBlank() },
                publisher = meta.publisher?.takeIf { it.isNotBlank() },
                languages = default?.languages.orEmpty(),
                description = meta.description?.takeIf { it.isNotBlank() },
                region = regions.takeIf { it.isNotEmpty() }?.joinToString(", "),
                sizeBytes = (default?.size ?: item.size).takeIf { it > 0 },
            )
            return TurntableGame(
                id = item.id,
                title = item.parts.full,
                consoleId = item.consoleId,
                coverName = item.coverName,
                format = ObjectFormat.of(item.consoleId),
                facts = facts,
                progress = (action as? ActionState.Progress)?.progress,
                queued = action is ActionState.Queued,
            )
        }
    }
}
