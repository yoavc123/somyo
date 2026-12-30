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

    private fun row(id: Long, read: Boolean = false, page: Long = 0, number: Double = id.toDouble()) =
        ProgressRow(1, id, number, -id, read, page, null, null, "Chapter $number")

    private val templates = SmartRules.categories("")
    private fun groups(facts: Facts) = templates.filter { it.matches(facts) }.map { it.name }

    @Test
    fun lifecycle() {
        val chapters = (1L..6).map { row(it) }
        val preview = Facts(empty, Progress.from(chapters), 5)
        groups(preview) shouldBe listOf("Plan to read")
        val started = preview.copy(progress = Progress.from(listOf(row(1, page = 1)) + chapters.drop(1)))
        groups(started) shouldBe listOf("Reading")
        val five = started.copy(progress = Progress.from(listOf(row(1, true)) + chapters.drop(1)))
        groups(five) shouldBe listOf("~Caught up")
        groups(five.copy(threshold = 4)) shouldBe listOf("Reading")
        val done = five.copy(progress = Progress.from(chapters.map { it.copy(read = true) }))
        groups(done) shouldBe listOf("~Caught up")
        val complete = empty.copy(manga = empty.manga.copy(ogStatus = 2))
        groups(done.copy(item = complete)) shouldBe listOf("Finished")
        groups(five.copy(item = complete)) shouldBe listOf("~Caught up")
        val dropped = complete.manga.copy(memo = kotlinx.serialization.json.JsonObject(mapOf(DROP_KEY to kotlinx.serialization.json.JsonPrimitive("pending"))))
        groups(done.copy(item = empty.copy(manga = dropped))) shouldBe listOf("Dropped")
        groups(five.copy(item = empty.copy(manga = dropped))) shouldBe listOf("Dropped")
        dropped.promptPending shouldBe true
        groups(preview) shouldBe listOf("Plan to read")
    }

    @Test
    fun forwardCount() {
        val chapters = (1L..104).map { row(it, it <= 100 && it !in listOf(17L, 42L)) }
        val repeat = chapters + row(105, number = 101.0)
        val state = Progress.from(repeat)
        state.furthest shouldBe 100.0
        state.ahead shouldBe listOf(101L, 102L, 103L, 104L)
        Progress.from(repeat.map { it.copy(read = false) }).ahead?.size shouldBe 104
        val unusual = listOf(row(1, true, number = 100.0), row(2, number = 1.5), row(3, number = -1.0), row(4, number = -1.0))
        Progress.from(unusual).ahead shouldBe listOf(2L, 3L, 4L)
        val updates = SmartRules.parse("Updates = started AND NOT dropped AND ahead >= 1 AND ahead <= 5").single()
        val facts = Facts(empty, state, 5)
        updates.matches(facts) shouldBe true
        groups(facts) shouldBe listOf("~Caught up")
    }

    @Test
    fun uncertaintySurvivesNegation() {
        val facts = Facts(empty.copy(readCount = 1, manga = empty.manga.copy(ogStatus = 2)), Progress.from(emptyList()), 5)
        groups(facts) shouldBe emptyList<String>()
        val stale = facts.copy(progress = Progress.from(listOf(row(1, true).copy(error = 1))))
        stale.progress.ahead shouldBe emptyList<Long>()
        groups(stale) shouldBe emptyList<String>()
        SmartRules.parse("A = NOT (ahead > 0)").single().matches(stale) shouldBe false
        SmartRules.parse("A = stale OR ahead = 0").single().matches(stale) shouldBe true
    }

    @Test
    fun firstMatchByFamily() {
        val facts = Facts(empty, Progress.from(listOf(row(1, page = 1))), 5)
        val allow = "download 5 = started"
        val deny = "download deny = always"
        val rest = "notify deny = started\n# refresh deny = always\nrefresh allow = always"
        val first = Policies("$allow\n$deny\n$rest")
        val second = Policies("$deny\n$allow\n$rest")
        first.winner("download", facts)?.limit shouldBe 5
        second.winner("download", facts)?.allowed shouldBe false
        for (policy in listOf(first, second)) {
            policy.winner("notify", facts)?.allowed shouldBe false
            policy.winner("refresh", facts)?.allowed shouldBe true
            policy.winner("cleanup", facts) shouldBe null
        }
        listOf("notify allow = @Reading", "download -1 = always", "cleanup 0 -5 4 = always").forEach {
            runCatching { Policies(it) }.isFailure shouldBe true
        }
    }

    @Test
    fun cleanupRequiresAllConditions() {
        val rule = Policies("cleanup 3 7 2048 = always").entries.single()
        val now = 10L * 86_400_000
        rule.protects(true, false, false, false, false) shouldBe false
        rule.protects(false, false, false, false, false) shouldBe true
        rule.protects(true, true, false, false, false) shouldBe true
        rule.protects(true, false, true, false, false) shouldBe true
        rule.protects(true, false, false, true, false) shouldBe true
        rule.protects(true, false, false, false, true) shouldBe true
        rule.eligible(3, 1L, 500L, now) shouldBe true
        rule.eligible(2, 1L, 500L, now) shouldBe false
        rule.eligible(3, null, 500L, now) shouldBe false
        rule.eligible(3, now - 7L * 86_400_000, 500L, now) shouldBe false
        rule.eligible(3, 1L, -1L, now) shouldBe false
        rule.eligible(3, 1L, 2048L * 1048576, now) shouldBe false
    }

    @Test
    fun correctionsAndMapping() {
        val manual = empty.copy(categories = listOf(10, 14))
        val completed = Facts(manual, Progress.from(listOf(row(1, true))), 5)
        groups(completed.copy(correction = 2)) shouldBe listOf("Finished")
        groups(completed.copy(correction = null)) shouldBe listOf("~Caught up")
        val mapped = SmartRules.mapped(SmartRules.templates, mapOf("Dropped" to 2, "Old backlog" to 1))
        val rules = SmartRules.parse(mapped)
        rules.size shouldBe 6
        rules.single { it.name == "Dropped" }.matches(completed) shouldBe false
        rules.last().matches(Facts(manual, Progress.from(listOf(row(1))), 5)) shouldBe true
        manual.categories shouldBe listOf(10L, 14L)
    }
}
// KMK <--
