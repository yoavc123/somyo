package eu.kanade.tachiyomi.data.library

// KMK -->
import eu.kanade.tachiyomi.data.download.DownloadCache
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.data.download.MIB
import eu.kanade.tachiyomi.data.download.StorageBudget
import eu.kanade.tachiyomi.util.storage.DiskUtil
import exh.source.LIBRARY_UPDATE_EXCLUDED_SOURCES
import exh.source.MERGED_SOURCE_ID
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import tachiyomi.domain.chapter.interactor.GetChapter
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.source.local.isLocal
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.util.concurrent.ConcurrentHashMap

internal data class Policy(
    val family: String,
    val allowed: Boolean,
    val condition: SmartRule,
    val line: Int,
    val limit: Int = 0,
    val days: Int = 0,
    val freeMiB: Int = 0,
) {
    fun protects(read: Boolean, bookmarked: Boolean, queued: Boolean, active: Boolean, local: Boolean) =
        !read || bookmarked || queued || active || local

    fun eligible(rank: Int, readAt: Long?, free: Long, now: Long): Boolean =
        allowed && rank >= limit && readAt != null && readAt > 0 && now - readAt > days * 86_400_000L &&
            (freeMiB == 0 || free in 0 until freeMiB * MIB)
}

internal class Policies(text: String) {
    init {
        require(text.length <= 8192 && text.lines().size <= 64)
    }

    val entries = text.lines().mapIndexedNotNull { index, raw ->
        val line = raw.trim()
        if (line.isEmpty() || line.startsWith("#")) return@mapIndexedNotNull null
        require('=' in line && '@' !in line && "->" !in line)
        val args = line.substringBefore('=').trim().split(Regex("""\s+"""))
        val family = args.first()
        require(family in listOf("refresh", "download", "notify", "cleanup"))
        val values = args.drop(1)
        val allow = values != listOf("deny")
        val predicate = SmartRules.parse("test = " + line.substringAfter('=')).single()
        if (!allow) return@mapIndexedNotNull Policy(family, false, predicate, index + 1)
        when (family) {
            "download" -> require(values.single().toInt() in 1..100)
            "cleanup" -> require(
                values.size == 3 && values[0].toInt() in 0..10000 &&
                    values[1].toInt() in 0..36500 && values[2].toInt() in 0..10000000,
            )
            else -> require(values == listOf("allow"))
        }
        Policy(
            family,
            true,
            predicate,
            index + 1,
            values.first().toIntOrNull() ?: 0,
            values.getOrNull(1)?.toInt() ?: 0,
            values.getOrNull(2)?.toInt() ?: 0,
        )
    }

    fun has(family: String) = entries.any { it.family == family }
    fun winner(family: String, facts: Facts) = entries.firstOrNull { it.family == family && it.condition.matches(facts) }
}

internal class SmartActions(
    private val prefs: LibraryPreferences = Injekt.get(),
    private val downloads: DownloadManager = Injekt.get(),
    private val data: ReadingFacts = ReadingFacts(),
) {
    companion object {
        // Protect the entire reader session including adjacent and merged chapters.
        val readers = ConcurrentHashMap.newKeySet<Any>()
    }

    suspend fun download(facts: Facts, policy: Policy): List<Chapter> {
        val manga = facts.item.manga
        if (!policy.allowed || facts.ahead == null || manga.isLocal() || manga.source == MERGED_SOURCE_ID ||
            manga.source in LIBRARY_UPDATE_EXCLUDED_SOURCES
        ) {
            return emptyList()
        }
        val byId = Injekt.get<GetChaptersByMangaId>().await(manga.id, applyFilter = true).associateBy { it.id }
        return facts.progress.ahead.orEmpty().take(policy.limit).mapNotNull { byId[it] }.filterNot {
            it.read || downloads.getQueuedDownloadOrNull(it.id) != null ||
                downloads.isChapterDownloaded(it.name, it.scanlator, it.url, manga.ogTitle, manga.source)
        }
    }

    private fun freeSpace(file: com.hippo.unifile.UniFile): Long {
        val uri = file.uri
        if (uri.scheme == "file") return DiskUtil.getAvailableStorageSpace(file)
        // A document URI path is not a filesystem path. Only use a known volume.
        if (uri.authority != "com.android.externalstorage.documents") return -1L
        val volume = runCatching { android.provider.DocumentsContract.getDocumentId(uri).substringBefore(':') }.getOrNull()
        return if (volume == "primary") {
            DiskUtil.getAvailableStorageSpace(android.os.Environment.getExternalStorageDirectory())
        } else {
            -1L
        }
    }

    suspend fun cleanup(text: String, threshold: Int, preview: Boolean): Int {
        val policies = Policies(text)
        if ((!preview && !prefs.smartCleanup.get()) || !policies.has("cleanup") || readers.isNotEmpty()) return 0
        val scan = StorageBudget().scan()
        val bySeries = data.rows().groupBy { it.series }
        val removable = scan.plan.items.filter { item ->
            item.removable && item.scopes.none { scan.plan.limits[it] == -1L }
        }.mapTo(hashSetOf()) { it.id }
        val getChapter = Injekt.get<GetChapter>()
        val getManga = Injekt.get<GetManga>()
        var count = 0
        for ((id, records) in scan.files.values.groupBy { it.item.id }) {
            val item = records.first().item
            val rows = bySeries[id] ?: continue
            val facts = Facts(item, Progress.from(rows), threshold)
            if (facts.ahead == null) continue
            val rule = policies.winner("cleanup", facts) ?: continue
            if (!rule.allowed) continue
            val history = rows.associateBy { it.id }
            for ((rank, record) in records.sortedBy { it.chapter.sourceOrder }.withIndex()) {
                currentCoroutineContext().ensureActive()
                val chapter = record.chapter
                if (chapter.id !in removable || rule.protects(
                        chapter.read,
                        chapter.bookmark,
                        downloads.getQueuedDownloadOrNull(chapter.id) != null,
                        readers.isNotEmpty(),
                        item.manga.isLocal(),
                    )
                ) {
                    continue
                }
                val time = history[chapter.id]?.lastRead?.time
                val free = if (rule.freeMiB > 0) freeSpace(record.file) else -1L
                if (!rule.eligible(rank, time, free, System.currentTimeMillis())) continue
                if (getChapter.await(chapter.id) != chapter) continue
                if (!preview) {
                    if (!prefs.smartCleanup.get() || prefs.smartPolicies.get() != text ||
                        prefs.smartThreshold.get() != threshold
                    ) {
                        return count
                    }
                    if (getManga.await(id) != item.manga || readers.isNotEmpty() ||
                        downloads.getQueuedDownloadOrNull(chapter.id) != null
                    ) {
                        continue
                    }
                    if (!record.file.delete()) continue
                    Injekt.get<DownloadCache>().removeChapter(chapter, item.manga)
                }
                count++
            }
        }
        return count
    }
}
// KMK <--
