package com.santiifm.milou.store.catalog

/**
 * Milou r: which titles of a console are one game. A game sold under other names elsewhere ("Super Mario All-Stars"
 * and Japan's "Super Mario Collection", "Street Fighter Alpha 2" and "Street Fighter Zero 2", Brazil's pirate "Super
 * Irmaos" of "Super Mario Bros.") is one LaunchBox game, which the media index finds by all of its names: those titles
 * are one store game, with the others' files as its versions, not two games with the same box art and facts.
 */
object SameGames {
    /**
     * [titles] (title key to a title of it) grouped by the LaunchBox game [idOf] finds for each; a title it finds none
     * for is a group of its own. The groups and their keys are in [titles]' order.
     */
    fun group(titles: Map<String, String>, idOf: (title: String) -> Long?): List<List<String>> {
        val groups = LinkedHashMap<Any, MutableList<String>>()
        for ((key, title) in titles) groups.getOrPut(idOf(title) ?: key) { ArrayList(1) } += key
        return groups.values.toList()
    }
}
