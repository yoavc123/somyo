package eu.kanade.tachiyomi.data.download

// KMK -->
internal const val MIB = 1_048_576L

internal data class BudgetItem(
    val id: Long,
    val scopes: Set<String>,
    val bytes: Long,
    val lastRead: Long,
    val removable: Boolean,
)

internal class BudgetPlan(
    val items: List<BudgetItem>,
    val limits: Map<String, Long>,
) {
    val usage = mutableMapOf<String, Long>()

    init {
        for (item in items) for (key in item.scopes) usage[key] = usage.getOrDefault(key, 0L) + item.bytes
    }

    // Resolve narrower limits first so a global overage never evicts unrelated titles unnecessarily.
    fun select(largestFirst: Boolean): List<BudgetItem> {
        val left = usage.toMutableMap()
        val selected = linkedMapOf<Long, BudgetItem>()
        val candidates = items.filter { it.removable && it.scopes.none { key -> limits[key] == -1L } }
            .sortedBy { if (largestFirst) -it.bytes else it.lastRead }
        val byScope = candidates.flatMap { item -> item.scopes.map { it to item } }.groupBy({ it.first }, { it.second })
        for (key in limits.keys.sortedByDescending { it.first() }) {
            val limit = limits.getValue(key)
            if (limit <= 0) continue
            for (item in byScope[key].orEmpty()) {
                if (left.getValue(key) <= limit) break
                if (selected.put(item.id, item) != null) continue
                item.scopes.forEach { left[it] = left.getValue(it) - item.bytes }
            }
        }
        return selected.values.toList()
    }
}
// KMK <--
