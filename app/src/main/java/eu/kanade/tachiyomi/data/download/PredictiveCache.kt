package eu.kanade.tachiyomi.data.download

// KMK -->
import android.content.Context
import eu.kanade.tachiyomi.source.online.HttpSource
import eu.kanade.tachiyomi.util.system.connectivityManager
import eu.kanade.tachiyomi.util.system.isConnectedToWifi
import exh.source.LIBRARY_UPDATE_EXCLUDED_SOURCES
import exh.source.MERGED_SOURCE_ID
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.download.service.DownloadPreferences
import tachiyomi.domain.history.interactor.GetHistory
import tachiyomi.domain.history.interactor.GetNextChapters
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.source.service.SourceManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

internal class PredictiveCache(
    private val context: Context,
    private val prefs: DownloadPreferences = Injekt.get(),
    private val downloads: DownloadManager = Injekt.get(),
    private val history: GetHistory = Injekt.get(),
    private val next: GetNextChapters = Injekt.get(),
    private val sources: SourceManager = Injekt.get(),
) {
    private data class Candidate(val title: LibraryManga, val score: Int, val chapters: List<Chapter>)

    private fun eligible() = prefs.predictiveCache.get() && context.isConnectedToWifi() &&
        !context.connectivityManager.isActiveNetworkMetered

    suspend fun replenish(eligibleTitle: suspend (LibraryManga) -> Boolean) {
        if (!eligible() || downloads.queueState.value.isNotEmpty()) return
        val scan = StorageBudget().scan()
        val reservations = Reservations(scan.plan)
        val now = System.currentTimeMillis()
        val cutoff = now - 30L * 86_400_000
        val depth = prefs.predictiveDepth.get().coerceIn(1, 5)
        val candidates = scan.titles.asSequence()
            .filter { it.lastRead in cutoff..now && it.unreadCount > 0 }
            .filter { it.manga.source != MERGED_SOURCE_ID && it.manga.source !in LIBRARY_UPDATE_EXCLUDED_SOURCES }
            .filter { sources.get(it.manga.source) is HttpSource }
            .sortedByDescending { it.lastRead }
            .take(12).toList()
            .mapNotNull { title ->
                if (!eligibleTitle(title)) return@mapNotNull null
                val recent = history.await(title.id).filter { (it.readAt?.time ?: 0L) in cutoff..now }
                val last = recent.maxByOrNull { it.readAt!!.time } ?: return@mapNotNull null
                val upcoming = next.await(title.id, last.chapterId, onlyUnread = true).take(depth)
                val first = upcoming.firstOrNull() ?: return@mapNotNull null
                val score = readingScore((now - title.lastRead) / 86_400_000, recent.size, first.lastPageRead > 0)
                Candidate(title, score, upcoming)
            }.sortedByDescending { it.score }.take(3)
        if (downloads.queueState.value.isNotEmpty()) return
        for ((title, _, chapters) in candidates) {
            if (!eligible()) return
            val keys = title.budgetKeys()
            val sample = scan.plan.items.filter { "title${title.id}" in it.scopes }
            val estimate = if (sample.isEmpty()) 64 * MIB else maxOf(8 * MIB, sample.maxOf { it.bytes })
            val manga = title.manga
            val pending = chapters.filterNot {
                it.read || it.id in scan.files || downloads.getQueuedDownloadOrNull(it.id) != null ||
                    downloads.isChapterDownloaded(it.name, it.scanlator, it.url, manga.ogTitle, manga.source)
            }.takeWhile { reservations.reserve(keys, estimate) }
            if (pending.isNotEmpty()) downloads.downloadChapters(manga, pending)
        }
    }
}
// KMK <--
