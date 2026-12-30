package eu.kanade.tachiyomi.data.library

// KMK -->
import eu.kanade.domain.manga.interactor.UpdateManga
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import tachiyomi.data.DatabaseHandler
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaUpdate
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.util.Date

internal const val DROP_KEY = "somyo.dropped"
internal val Manga.dropped get() = DROP_KEY in memo
internal val Manga.promptPending get() = memo[DROP_KEY] == JsonPrimitive("pending")

internal suspend fun setDrop(id: Long, dropped: Boolean, declined: Boolean = false): Boolean {
    val manga = Injekt.get<GetManga>().await(id) ?: return false
    if (!manga.favorite || (declined && !manga.promptPending)) return false
    val memo = manga.memo.toMutableMap()
    if (dropped) memo[DROP_KEY] = JsonPrimitive(if (declined) "kept" else "pending") else memo.remove(DROP_KEY)
    return Injekt.get<UpdateManga>().await(MangaUpdate(id, memo = JsonObject(memo)))
}

internal data class ProgressRow(
    val series: Long,
    val id: Long,
    val number: Double,
    val order: Long,
    val read: Boolean,
    val page: Long,
    val error: Long?,
    val lastRead: Date?,
    val name: String,
)

internal data class Progress(
    val started: Boolean,
    val ahead: List<Long>?,
    val stale: Boolean,
    val furthest: Double?,
) {
    companion object {
        private val season = Regex("""(?i)\b(?:season|s)\s*(\d+)\b""")

        // SQL returns oldest first. Numeric labels identify duplicates, never distance or ordering.
        fun from(rows: List<ProgressRow>): Progress {
            val started = rows.any { it.read || it.page > 0 }
            val stale = rows.any { it.error != null }
            if (rows.isEmpty()) return Progress(started, null, stale, null)
            val groups = rows.groupBy {
                when {
                    !it.number.isFinite() || it.number < 0 -> it.id
                    it.number == 0.0 -> it.name.trim().lowercase()
                    else -> it.number to season.find(it.name)?.groupValues?.get(1)
                }
            }.values.toList()
            val last = groups.indexOfLast { group -> group.any { it.read } }
            val ahead = groups.drop(last + 1).map { it.first().id }
            return Progress(started, ahead, stale, groups.getOrNull(last)?.first()?.number?.takeIf { it.isFinite() && it >= 0 })
        }
    }
}

internal data class Facts(val item: LibraryManga, val progress: Progress, val threshold: Int, val correction: Long? = null) {
    val status get() = correction ?: item.manga.status
    val started get() = progress.started || item.readCount > 0
    val ahead get() = progress.ahead?.size?.toLong()?.takeUnless { progress.stale }
}

internal class SmartSnapshot(
    val rules: List<SmartRule>,
    val threshold: Int,
    val progress: Map<Long, Progress>,
    private val effective: (Manga) -> Long = { it.status },
) {
    fun facts(item: LibraryManga) = Facts(item, progress[item.id] ?: Progress(false, null, false, null), threshold, effective(item.manga))
}

internal class ReadingFacts(private val db: DatabaseHandler = Injekt.get()) {
    companion object {
        // Custom publication edits live outside SQLDelight.
        val publicationRevision = kotlinx.coroutines.flow.MutableStateFlow(0L)
    }

    private val corrections = Injekt.get<tachiyomi.domain.manga.interactor.GetCustomMangaInfo>()

    suspend fun rows(id: Long? = null) = db.awaitList { chaptersQueries.smartProgress(id, ::ProgressRow) }

    fun observe(prefs: LibraryPreferences) = combine(
        publicationRevision,
        prefs.smartRules.changes(),
        prefs.smartThreshold.changes(),
        db.subscribeToList { chaptersQueries.smartProgress(null, ::ProgressRow) }.map { entries ->
            entries.groupBy { it.series }.mapValues { Progress.from(it.value) }
        },
    ) { _, rules, threshold, progress ->
        SmartSnapshot(SmartRules.categories(rules), threshold, progress) { corrections.get(it.id)?.status ?: it.ogStatus }
    }
}
// KMK <--
