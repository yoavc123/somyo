package eu.kanade.tachiyomi.data.download

// KMK -->
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class PredictionTest {
    @Test
    fun `prefer current activity and exclude old history`() {
        readingScore(31, 10, true) shouldBe 0
        (readingScore(0, 1, true) > readingScore(0, 1, false)) shouldBe true
        (readingScore(1, 4, false) > readingScore(5, 1, false)) shouldBe true
    }

    @Test
    fun `rejected reservations leave shared capacity intact`() {
        val plan = BudgetPlan(emptyList(), mapOf("all" to 100L, "category1" to 30L))
        val reservations = Reservations(plan)
        reservations.reserve(setOf("all", "category1"), 31) shouldBe false
        reservations.reserve(setOf("all", "category1"), 30) shouldBe true
        reservations.reserve(setOf("all", "title2"), 70) shouldBe true
        reservations.reserve(setOf("all"), 1) shouldBe false
    }
}
// KMK <--
