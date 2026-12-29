package eu.kanade.tachiyomi.ui.library

// KMK -->
import org.junit.jupiter.api.Test

class HomeLayoutTest {
    @Test
    fun regression() {
        check(HomeLayout.decode("rules,rules,bad,continue") == listOf("rules", "continue"))
        check(HomeLayout.move(listOf("rules", "stats"), 1, -1) == listOf("stats", "rules"))
        check(HomeLayout.decode("") == HomeLayout.sections)
    }
}
// KMK <--
