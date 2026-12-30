package eu.kanade.tachiyomi.data.download

// KMK -->
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class BudgetPlanTest {
    private val small = BudgetItem(1, setOf("all", "category2", "title1"), 4, 1, true)
    private val large = BudgetItem(2, setOf("all", "category2", "title2"), 8, 2, true)

    @Test
    fun `shared caps count a deletion only once`() {
        val plan = BudgetPlan(listOf(small, large), mapOf("title2" to 3L, "category2" to 5L, "all" to 6L))
        plan.select(false) shouldBe listOf(large)
    }

    @Test
    fun `policies keep protected and unread files`() {
        val items = listOf(small, large)
        val plan = BudgetPlan(items, mapOf("all" to 8L))
        plan.select(false) shouldBe listOf(small)
        plan.select(true) shouldBe listOf(large)
        BudgetPlan(items, mapOf("all" to 1L, "category2" to -1L)).select(false).size shouldBe 0
        BudgetPlan(listOf(large.copy(removable = false)), mapOf("all" to 1L)).select(true).size shouldBe 0
    }
}
// KMK <--
