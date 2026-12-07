package com.santiifm.milou.store.model

enum class ConsoleSort(val label: String) { TITLE("A–Z"), POPULAR("Popular"), NEWEST("Newest") }
enum class ConsoleFilter(val label: String) { ALL("All games"), OWNED("Installed"), ACHIEVEMENTS("Achievements") }

data class ConsoleBrowse(val sort: ConsoleSort = ConsoleSort.TITLE, val filter: ConsoleFilter = ConsoleFilter.ALL) {
    fun nextSort() = copy(sort = ConsoleSort.entries[(sort.ordinal + 1) % ConsoleSort.entries.size])
    fun nextFilter() = copy(filter = ConsoleFilter.entries[(filter.ordinal + 1) % ConsoleFilter.entries.size])
}
