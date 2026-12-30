package eu.kanade.tachiyomi.data.library

// KMK -->
import org.junit.jupiter.api.Test
import tachiyomi.domain.manga.interactor.ReleaseForecast

class ReleaseForecastTest {
    @Test
    fun regression() {
        check(ReleaseForecast.fromDays(listOf(1L, 1, 2)) == null)
        check(ReleaseForecast.fromDays(listOf(1L, 8, 15, 22, 29, 36, 36)) == ReleaseForecast(43, 7, 2))
        check(ReleaseForecast.fromDays(listOf(1L, 8, 15, 100))?.interval == 7L)
    }
}
// KMK <--
