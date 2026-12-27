// KMK -->
package eu.kanade.tachiyomi.ui.library

import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.serialization.Serializable
import tachiyomi.i18n.kmk.KMR

enum class Condition(val label: dev.icerock.moko.resources.StringResource) {
    Unread(KMR.strings.sub_unread),
    Downloaded(KMR.strings.sub_downloaded),
    Started(KMR.strings.sub_started),
    Bookmarked(KMR.strings.sub_bookmarked),
    Completed(KMR.strings.sub_completed),
    Recent(KMR.strings.sub_recent),
    ;

    fun test(item: LibraryItem): Boolean = with(item.libraryManga) {
        when (this@Condition) {
            Unread -> unreadCount > 0
            Downloaded -> item.availableOffline
            Started -> hasStarted
            Bookmarked -> hasBookmarks
            Completed -> manga.status.toInt() == SManga.COMPLETED
            Recent -> chapterFetchedAt >= System.currentTimeMillis() - 7L * 86_400_000
        }
    }
}

enum class SecondaryGroup {
    Subcategories,
    Source,
    Status,
    Genre,
    Language,
    Author,
    Ungrouped,
    ;

    fun key(item: LibraryItem): String = when (this) {
        Source -> item.libraryManga.manga.source.toString()
        Status -> item.libraryManga.manga.status.toString()
        Genre -> item.libraryManga.manga.genre?.firstOrNull()
        Language -> item.subLanguage
        Author -> item.libraryManga.manga.author
        else -> null
    }.orEmpty().trim()
}

// Preserve the original numeric JSON keys. Virtual tabs can share IDs with real categories.
fun subcategoryKey(groupType: Int, id: Long): String =
    if (groupType == tachiyomi.domain.library.model.LibraryGroup.BY_DEFAULT) id.toString() else "$groupType:$id"

@Serializable
data class Subcategory(
    val name: String = "",
    val smart: Boolean = false,
    val members: Set<Long> = emptySet(),
    val rules: Map<Condition, Boolean> = emptyMap(),
    val any: Boolean = false,
    val filters: Map<Condition, Boolean> = emptyMap(),
    val sort: String = "parent",
    val reverse: Boolean = false,
    val order: List<Long> = emptyList(),
) {
    fun includes(item: LibraryItem): Boolean {
        if (!smart) return item.id in members
        if (any) return rules.any { (key, value) -> key.test(item) == value }
        return rules.all { (key, value) -> key.test(item) == value }
    }

    fun visible(item: LibraryItem) = includes(item) && filters.all { (key, value) -> key.test(item) == value }

    fun arrange(items: List<LibraryItem>): List<LibraryItem> {
        val matches = items.filter(::visible)
        val sorted = when (sort) {
            "title" -> matches.sortedBy { it.libraryManga.manga.title.lowercase() }
            "unread" -> matches.sortedBy { it.libraryManga.unreadCount }
            "last" -> matches.sortedBy { it.libraryManga.lastRead }
            "updated" -> matches.sortedBy { it.libraryManga.chapterFetchedAt }
            "added" -> matches.sortedBy { it.libraryManga.manga.dateAdded }
            "manual" -> {
                val positions = order.withIndex().associate { it.value to it.index }
                matches.sortedBy { positions[it.id] ?: Int.MAX_VALUE }
            }
            else -> matches
        }
        return if (reverse) sorted.asReversed() else sorted
    }
}

@Serializable
data class Subcategories(
    val entries: List<Subcategory> = emptyList(),
    val selected: String? = null,
    val grouping: SecondaryGroup = SecondaryGroup.Subcategories,
    val groupKey: String? = null,
) {
    val current get() = entries.find { it.name == selected }

    fun withGrouping(mode: SecondaryGroup) =
        if (grouping == mode) this else copy(grouping = mode, groupKey = null)

    fun arrange(items: List<LibraryItem>): List<LibraryItem> = when (grouping) {
        SecondaryGroup.Subcategories -> current?.arrange(items) ?: items
        SecondaryGroup.Ungrouped -> items
        else -> if (groupKey == null) items else items.filter { grouping.key(it) == groupKey }
    }
}
// KMK <--
