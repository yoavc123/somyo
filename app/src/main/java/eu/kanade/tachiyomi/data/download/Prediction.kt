package eu.kanade.tachiyomi.data.download

// KMK -->
internal fun readingScore(daysAway: Long, recentChapters: Int, inProgress: Boolean): Int {
    if (daysAway !in 0L..30L || recentChapters <= 0) return 0
    return (31 - daysAway.toInt()) * 2 + recentChapters.coerceAtMost(10) * 3 + if (inProgress) 20 else 0
}

internal class Reservations(plan: BudgetPlan) {
    private val limits = plan.limits
    private val used = plan.usage.toMutableMap()

    fun reserve(keys: Set<String>, estimate: Long): Boolean {
        require(estimate > 0)
        if (keys.any { key ->
                val limit = limits[key] ?: return@any false
                limit > 0 && limit - used.getOrDefault(key, 0L) < estimate
            }
        ) {
            return false
        }
        keys.forEach { used[it] = used.getOrDefault(it, 0L) + estimate }
        return true
    }
}
// KMK <--
