package eu.kanade.tachiyomi.data.library

// KMK -->
import org.junit.jupiter.api.Test
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.model.Manga

class AdaptiveChecksTest {
    @Test
    fun regression() {
        val day = 86_400_000L
        val now = 100 * day
        val manga = Manga.create().copy(lastUpdate = now - day, fetchInterval = 7)
        val item = LibraryManga(manga, emptyList(), 10, 9, 0, 0, 0, 0, 0, now)
        val checks = AdaptiveChecks(emptySet(), now)
        check(checks.due(item))
        check(!checks.due(item.copy(totalChapters = 100)))
        checks.record(manga.source, false)
        check(!AdaptiveChecks(checks.save(), now).due(item))
        check(checks.due(item.copy(manga = manga.copy(fetchInterval = -3))))
        checks.record(manga.source, true)
        check(checks.due(item))
    }
}
// KMK <--
