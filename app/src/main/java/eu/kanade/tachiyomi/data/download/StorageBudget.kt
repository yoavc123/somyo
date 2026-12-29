package eu.kanade.tachiyomi.data.download

// KMK -->
import com.hippo.unifile.UniFile
import exh.source.MERGED_SOURCE_ID
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import tachiyomi.domain.chapter.interactor.GetChapter
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.download.service.DownloadPreferences
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.interactor.GetLibraryManga
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.source.local.isLocal
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

internal fun LibraryManga.budgetKeys() = buildSet {
    add("all")
    add("title$id")
    categories.ifEmpty { listOf(0L) }.forEach { add("category$it") }
}

internal fun DownloadPreferences.limits() = storageLimits.get().mapNotNull {
    val value = it.substringAfter(':').toLongOrNull() ?: return@mapNotNull null
    when (value) {
        -1L -> it.substringBefore(':') to -1L
        in 1..10_000_000L -> it.substringBefore(':') to value * MIB
        else -> null
    }
}.toMap()

internal data class StoredChapter(val item: LibraryManga, val chapter: Chapter, val file: UniFile)

internal class StorageBudget(
    private val prefs: DownloadPreferences = Injekt.get(),
    private val library: GetLibraryManga = Injekt.get(),
    private val provider: DownloadProvider = Injekt.get(),
    private val sources: SourceManager = Injekt.get(),
    private val chapters: GetChaptersByMangaId = Injekt.get(),
    private val getChapter: GetChapter = Injekt.get(),
    private val cache: DownloadCache = Injekt.get(),
    private val manager: DownloadManager = Injekt.get(),
) {
    data class Scan(val plan: BudgetPlan, val files: Map<Long, StoredChapter>, val titles: List<LibraryManga>)

    suspend fun scan(): Scan {
        val titles = library.await().distinctBy { it.id }
        val files = mutableMapOf<Long, StoredChapter>()
        val items = mutableListOf<BudgetItem>()
        val excluded = prefs.removeExcludeCategories.get()
        val visited = mutableSetOf<String>()
        for ((sourceId, group) in titles.groupBy { it.manga.source }) {
            val source = sources.get(sourceId) ?: continue
            if (source.isLocal() || sourceId == MERGED_SOURCE_ID) continue
            val folders = provider.findSourceDir(source)?.listFiles().orEmpty().associateBy { it.name }
            val byFolder = group.groupBy { provider.getMangaDirName(it.manga.ogTitle) }
            for ((name, owners) in byFolder) {
                currentCoroutineContext().ensureActive()
                val folder = folders[name] ?: continue
                val title = owners.singleOrNull() ?: continue
                val keys = title.budgetKeys()
                val protected = excluded.any { "category$it" in keys }
                val names = chapters.await(title.id).flatMap { chapter ->
                    provider.getValidChapterDirNames(chapter.name, chapter.scanlator, chapter.url).distinct()
                        .map { it to chapter }
                }.groupBy({ it.first }, { it.second })
                for (file in folder.listFiles().orEmpty()) {
                    val chapter = names[file.name]?.singleOrNull() ?: continue
                    if (chapter.id in files || !visited.add(file.uri.toString())) continue
                    val bytes = file.diskBytes()
                    if (bytes <= 0) continue
                    files[chapter.id] = StoredChapter(title, chapter, file)
                    val removable = !protected && chapter.read && !chapter.bookmark
                    items.add(BudgetItem(chapter.id, keys, bytes, title.lastRead, removable))
                }
            }
        }
        return Scan(BudgetPlan(items, prefs.limits()), files, titles)
    }

    // Re-evaluate membership and protections. A changed plan cannot authorize new files.
    suspend fun remove(approved: List<StoredChapter>): Int {
        val fresh = scan()
        val allowed = approved.associateBy { it.chapter.id }
        var removed = 0
        for (entry in fresh.plan.select(prefs.largestFirst.get())) {
            currentCoroutineContext().ensureActive()
            val record = fresh.files.getValue(entry.id)
            if (allowed[entry.id]?.file?.uri != record.file.uri) continue
            if (manager.getQueuedDownloadOrNull(entry.id) != null) continue
            val chapter = getChapter.await(entry.id) ?: continue
            if (!chapter.read || chapter.bookmark || chapter != record.chapter) continue
            if (record.file.delete()) {
                cache.removeChapter(chapter, record.item.manga)
                removed++
            }
        }
        return removed
    }

    private fun UniFile.diskBytes(): Long = if (isDirectory) {
        listFiles().orEmpty().sumOf { it.length().coerceAtLeast(0L) }
    } else {
        length()
    }
}
// KMK <--
