package com.santiifm.milou.store.stage3d.stage

/**
 * The room's work done a little per main-loop turn, never inside a frame ([Room3d]): building the objects that came
 * into view, then destroying the ones that went. A shelf scrolled away used to destroy its dozen objects (each its
 * entities, material instances and meshes) in the frame that planned it: up to 34 ms on the Thor. Now they are only
 * hidden then, and destroyed here when no build is waiting. Pure.
 */
object Chores {
    /**
     * One turn: builds from [builds] (front first), then destroys from [gone], while [budgetNs] lasts by [clock] (at
     * least one thing, so a slow one still moves on). True when work is left for another turn.
     */
    fun <B, G> run(
        builds: ArrayDeque<B>,
        gone: ArrayDeque<G>,
        budgetNs: Long,
        clock: () -> Long,
        build: (B) -> Unit,
        destroy: (G) -> Unit,
    ): Boolean {
        val t0 = clock()
        var first = true
        while (builds.isNotEmpty() && (first || clock() - t0 < budgetNs)) {
            build(builds.removeFirst())
            first = false
        }
        while (gone.isNotEmpty() && (first || clock() - t0 < budgetNs)) {
            destroy(gone.removeFirst())
            first = false
        }
        return builds.isNotEmpty() || gone.isNotEmpty()
    }
}
