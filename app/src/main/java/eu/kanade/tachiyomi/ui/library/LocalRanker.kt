package eu.kanade.tachiyomi.ui.library

// KMK -->
import tachiyomi.domain.library.model.LibraryManga
import kotlin.math.ln

internal data class Pick(val item: LibraryManga, val score: Double, val reasons: List<String>)

internal object LocalRanker {
    private fun signals(item: LibraryManga): Map<String, String> = buildMap {
        val manga = item.manga
        for (tag in manga.genre.orEmpty()) {
            if (tag.isNotBlank()) put("tag:" + tag.trim().lowercase(), tag.trim())
        }
        for (creator in listOfNotNull(manga.author, manga.artist)) {
            if (creator.isNotBlank()) put("by:" + creator.trim().lowercase(), creator.trim())
        }
    }

    fun rank(library: List<LibraryManga>, now: Long): List<Pick> {
        val weights = mutableMapOf<String, Double>()
        val seen = mutableSetOf<String>()
        val unique = library.distinctBy { it.id }
        for (item in unique) {
            if (!item.hasStarted && !item.hasBookmarks) continue
            seen += item.manga.title.trim().lowercase()
            val completion = item.readCount.toDouble() / item.totalChapters.coerceAtLeast(1)
            val recent = if (item.lastRead > 0 && now - item.lastRead in 0..2_592_000_000L) 1.5 else 1.0
            val interest = (completion + ln(1.0 + item.readCount) / 4 + if (item.hasBookmarks) 2.0 else 0.0) * recent
            for (signal in signals(item).keys) {
                weights[signal] = weights.getOrDefault(signal, 0.0) + interest * if (signal.startsWith("by:")) 3 else 1
            }
        }
        return unique.asSequence().filter {
            !it.hasStarted && it.totalChapters > 0 && it.manga.title.trim().lowercase() !in seen
        }.mapNotNull { item ->
            val features = signals(item)
            val matches = features.keys.filter { it in weights }.sortedByDescending { weights.getValue(it) }
            if (matches.isEmpty()) return@mapNotNull null
            val score = matches.sumOf { weights.getValue(it) } / kotlin.math.sqrt(features.size.toDouble())
            Pick(item, score, matches.take(3).map { features.getValue(it) })
        }.sortedWith(compareByDescending<Pick> { it.score }.thenBy { it.item.id })
            .distinctBy { it.item.manga.title.trim().lowercase() }.take(30).toList()
    }
}
// KMK <--
