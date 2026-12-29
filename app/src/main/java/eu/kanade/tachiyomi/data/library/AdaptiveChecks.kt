package eu.kanade.tachiyomi.data.library

// KMK -->
import tachiyomi.domain.library.model.LibraryManga

internal class AdaptiveChecks(saved: Set<String>, private val now: Long) {
    private val day = 86_400_000L
    private val failures = saved.mapNotNull {
        val source = it.substringBefore(':').toLongOrNull() ?: return@mapNotNull null
        val strikes = it.substringAfter(':').substringBefore(':').toIntOrNull() ?: return@mapNotNull null
        val time = it.substringAfterLast(':').toLongOrNull() ?: return@mapNotNull null
        if (now - time !in 0..30 * day) return@mapNotNull null
        source to (strikes.coerceIn(1, 5) to time)
    }.toMap().toMutableMap()

    fun due(item: LibraryManga): Boolean {
        val manga = item.manga
        if (manga.fetchInterval < 0) return true
        failures[manga.source]?.let { (count, time) ->
            if (now - time < (day / 2) * (1L shl (count - 1))) return false
        }
        if (manga.lastUpdate <= 0 || manga.lastUpdate > now || item.totalChapters == 0L) return true
        val active = item.lastRead > 0 && now - item.lastRead <= 14 * day
        val spacing = when {
            item.unreadCount >= 30 -> 7 * day
            !active && item.unreadCount >= 5 -> 3 * day
            !active -> 2 * day
            else -> day / 2
        }
        val release = if (manga.fetchInterval > 0) manga.nextUpdate - (if (active) day else 0L) else 0L
        return now - manga.lastUpdate >= spacing && (now >= release || now - manga.lastUpdate >= 28 * day)
    }

    fun record(source: Long, success: Boolean) {
        if (success) failures.remove(source) else failures[source] = minOf(5, (failures[source]?.first ?: 0) + 1) to now
    }

    fun save() = failures.map { (source, entry) -> "$source:${entry.first}:${entry.second}" }.toSet()
}
// KMK <--
