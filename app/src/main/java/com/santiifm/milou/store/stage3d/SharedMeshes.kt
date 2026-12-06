package com.santiifm.milou.store.stage3d

/**
 * Meshes every object of one shape shares: a case's or cartridge's shell, lid, rings and medium depend only on its
 * format and size, so the objects of a shelf (and of both screens: one engine) draw the same buffers instead of each
 * building and uploading its own. [take] makes one the first time its key is asked for ([make]) and counts its
 * users; [release] lets one go. One nobody uses is kept among the [keepIdle] last let go, so scrolling back to a
 * format doesn't build it again; past that the oldest is destroyed ([destroy]). Main thread; pure (the engine is the
 * caller's).
 */
class SharedMeshes<M : Any>(private val keepIdle: Int, private val destroy: (M) -> Unit) {
    private class Entry<M>(val mesh: M, var users: Int)

    private val entries = HashMap<String, Entry<M>>()

    // Unused ones, the oldest first.
    private val idle = LinkedHashSet<String>()

    /** How many meshes there are (used or kept). */
    val size: Int get() = entries.size

    /** The mesh for [key], made by [make] if there is none; the caller [release]s it when done with it. */
    fun take(key: String, make: () -> M): M {
        val e = entries.getOrPut(key) { Entry(make(), 0) }
        e.users++
        idle.remove(key)
        return e.mesh
    }

    /** A user of [key]'s mesh is done with it. */
    fun release(key: String) {
        val e = entries[key] ?: return
        if (--e.users > 0) return
        idle.add(key)
        while (idle.size > keepIdle) {
            val oldest = idle.first()
            idle.remove(oldest)
            entries.remove(oldest)?.let { destroy(it.mesh) }
        }
    }

    /** Destroys them all (the engine is going). */
    fun clear() {
        entries.values.forEach { destroy(it.mesh) }
        entries.clear()
        idle.clear()
    }
}
