package eu.kanade.tachiyomi.data.library

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.model.Manga

// KMK -->
class SmartCategoryTest {
    @Test
    fun `action limits and names are validated`() {
        val rule = SmartRules.parse("A = unread >= 3 -> download 3, category To Read, notify, interval 7").single()
        rule.actions.size shouldBe 4
        listOf("download 11", "interval 0", "category", "unknown").forEach {
            SmartRules.saved("A = total > 0 -> $it").size shouldBe 0
        }
    }

    @Test
    fun `custom rules support precedence references and stable identity`() {
        val rules = SmartRules.parse("A = read > 0 OR total = 4 AND bookmarks > 0\nB = @A AND NOT (unread < 2)")
        rules.first().matches(empty.copy(totalChapters = 4)) shouldBe false
        rules.last().matches(empty.copy(totalChapters = 4, readCount = 1)) shouldBe true
        rules.last().id shouldBe SmartRules.parse("B = read = 1").single().id
        listOf("A = @A", "A = (read > 1", "A = read > 1 AND", "A = read = 1\nA = total > 0").forEach {
            SmartRules.saved(it) shouldBe emptyList<SmartRule>()
        }
    }

    private val empty = LibraryManga(Manga.create(), emptyList(), 0, 0, 0, 0, 0, 0, 0, 0)

    private fun groups(item: LibraryManga) = SmartCategory.entries.filter { it.matches(item) }

    @Test
    fun `reading progress and new releases change membership`() {
        groups(empty) shouldBe listOf(SmartCategory.EMPTY)
        val title = empty.copy(totalChapters = 2)
        groups(title) shouldBe listOf(SmartCategory.UNSTARTED)
        groups(title.copy(readCount = 1)) shouldBe listOf(SmartCategory.CONTINUE)
        val finished = title.copy(readCount = 2)
        groups(finished) shouldBe listOf(SmartCategory.CAUGHT_UP)
        groups(finished.copy(totalChapters = 3)) shouldBe listOf(SmartCategory.CONTINUE)
    }

    @Test
    fun `bookmark membership overlaps progress without duplicating tabs`() {
        val title = empty.copy(totalChapters = 2, readCount = 1, bookmarkCount = 1)
        groups(title) shouldBe listOf(SmartCategory.CONTINUE, SmartCategory.BOOKMARKS)
        SmartCategory.entries.map { it.id }.distinct().size shouldBe SmartCategory.entries.size
    }
}
// KMK <--
