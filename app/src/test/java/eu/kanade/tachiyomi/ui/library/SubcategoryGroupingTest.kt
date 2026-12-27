// KMK -->
package eu.kanade.tachiyomi.ui.library

import io.mockk.mockk
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import tachiyomi.domain.library.model.LibraryGroup
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.model.Manga

class SubcategoryGroupingTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `category modes and virtual tabs survive a restart independently`() {
        val saved = mapOf(
            subcategoryKey(LibraryGroup.BY_DEFAULT, 1) to Subcategories(grouping = SecondaryGroup.Status, groupKey = "2"),
            subcategoryKey(LibraryGroup.BY_DEFAULT, 2) to Subcategories(grouping = SecondaryGroup.Ungrouped),
            subcategoryKey(LibraryGroup.BY_SOURCE, 1) to Subcategories(grouping = SecondaryGroup.Language),
            subcategoryKey(LibraryGroup.BY_STATUS, 1) to Subcategories(grouping = SecondaryGroup.Author),
        )
        assertEquals(4, saved.size)
        val restored = json.decodeFromString<Map<String, Subcategories>>(json.encodeToString(saved))
        assertEquals(saved, restored)
    }

    @Test
    fun `legacy selection returns after switching modes`() {
        val old = """{"1":{"entries":[{"name":"Saved","members":[2],"group":"genre","collapsed":["A"]}],"selected":"Saved"}}"""
        val data = json.decodeFromString<Map<String, Subcategories>>(old).getValue(subcategoryKey(0, 1))
        val items = listOf(item(1), item(2))
        val automatic = data.withGrouping(SecondaryGroup.Source).copy(groupKey = "1")
        assertEquals(listOf(items.first()), automatic.arrange(items))
        assertEquals(items, automatic.withGrouping(SecondaryGroup.Ungrouped).arrange(items))
        assertEquals(items, automatic.withGrouping(SecondaryGroup.Genre).arrange(items))
        assertEquals(listOf(items.last()), automatic.withGrouping(SecondaryGroup.Subcategories).arrange(items))
    }

    @Test
    fun `automatic groups use stable keys and preserve parent order`() {
        val items = listOf(item(2), item(1), item(3))
        val keys = mapOf(
            SecondaryGroup.Status to "1",
            SecondaryGroup.Source to "1",
            SecondaryGroup.Language to "ko",
            SecondaryGroup.Author to "A",
            SecondaryGroup.Genre to "Fantasy",
        )
        keys.forEach { (mode, key) ->
            val data = Subcategories(grouping = mode, groupKey = key)
            assertEquals(items.drop(1), data.arrange(items), mode.name)
            assertEquals(items, data.copy(groupKey = null).arrange(items))
        }
    }

    @Test
    fun `smart rules and filters resume after grouping`() {
        val rule = Subcategory("Reading", smart = true, rules = mapOf(Condition.Unread to true), filters = mapOf(Condition.Started to false))
        val data = Subcategories(listOf(rule), rule.name)
        val items = listOf(item(1), item(2))
        val restored = data.withGrouping(SecondaryGroup.Status).withGrouping(SecondaryGroup.Subcategories)
        assertEquals(listOf(items.first()), restored.arrange(items))
    }

    private fun item(id: Long): LibraryItem {
        val first = id != 2L
        val manga = Manga.create().copy(
            id = id,
            source = if (first) 1 else 2,
            ogStatus = if (first) 1 else 2,
            ogGenre = if (first) listOf("Fantasy", "Action") else listOf("Action", "Fantasy"),
            ogAuthor = if (first) "A" else null,
        )
        return LibraryItem(
            libraryManga = LibraryManga(manga, emptyList(), 3, if (first) 0 else 1, 0, 0, 0, 0, 0, 0),
            subLanguage = if (first) "ko" else "en",
            sourceManager = mockk(),
        )
    }
}
// KMK <--
