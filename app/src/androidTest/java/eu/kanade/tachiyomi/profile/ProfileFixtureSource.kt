package eu.kanade.tachiyomi.profile

// KMK -->
import eu.kanade.tachiyomi.source.ConfigurableSource
import eu.kanade.tachiyomi.source.PreferenceScreen
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.awaitCancellation

class ProfileFixtureSource : HttpSource(), ConfigurableSource {
    override val baseUrl = "https://profiles-test.example"
    override val lang = "en"
    override val id = 2_247_212_022L
    override val name = "Profile acceptance fixture"
    override val supportsLatest = false

    override fun setupPreferenceScreen(screen: PreferenceScreen) = Unit

    override suspend fun getPopularManga(page: Int) = MangasPage(emptyList(), false)

    override suspend fun getLatestUpdates(page: Int) = MangasPage(emptyList(), false)

    override suspend fun getSearchManga(page: Int, query: String, filters: FilterList) = MangasPage(emptyList(), false)

    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate = throw UnsupportedOperationException()

    override suspend fun getPageList(chapter: SChapter): List<Page> {
        check(getSourcePreferences().edit().putBoolean("started_download", true).commit())
        awaitCancellation()
    }
}
// KMK <--
