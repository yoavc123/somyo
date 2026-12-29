package eu.kanade.tachiyomi.ui.reader

// KMK -->
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class RecapWindowTest {
    @Test
    fun `preview excludes the resume page and bounds short chapters`() {
        recapWindow(10, false, 5).toList() shouldBe listOf(2, 3, 4)
        recapWindow(2, true, 0).toList() shouldBe listOf(0, 1)
        recapWindow(10, false, 0).isEmpty() shouldBe true
    }
}
// KMK <--
