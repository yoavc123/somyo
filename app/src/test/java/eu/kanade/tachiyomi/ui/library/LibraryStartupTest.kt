package eu.kanade.tachiyomi.ui.library

// KMK -->
import eu.kanade.presentation.components.SEARCH_DEBOUNCE_MILLIS
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class LibraryStartupTest {
    @Test
    fun initialLibraryIsImmediateWhileEditsAndClearingKeepTheirDelay() = runTest {
        val wait = SEARCH_DEBOUNCE_MILLIS
        val input = flow {
            emit(null)
            delay(1)
            emit("a")
            delay(1)
            emit("ab")
            delay(wait + 1)
            emit(null)
            delay(wait + 1)
        }.libraryInput()

        repeat(2) {
            val start = testScheduler.currentTime
            val seen = mutableListOf<Pair<Long, String?>>()
            input.collect { seen.add(testScheduler.currentTime - start to it) }
            seen shouldBe listOf(0L to null, wait + 2 to "ab", 2 * wait + 3 to null)
        }
    }

    @Test
    fun existingInputStillWaits() = runTest {
        flow {
            emit("existing")
            delay(SEARCH_DEBOUNCE_MILLIS + 1)
        }.libraryInput().collect {
            testScheduler.currentTime shouldBe SEARCH_DEBOUNCE_MILLIS
        }
    }
}
// KMK <--
