package eu.kanade.tachiyomi.data.library

// KMK -->
import kotlinx.serialization.json.JsonObject
import org.junit.jupiter.api.Test
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.model.Manga

class PersonalFieldsTest {
    @Test
    fun regression() {
        val values = PersonalFields.parse("priority=4\nTranslation=Very Good")
        val manga = Manga.create().copy(memo = JsonObject(mapOf(PersonalFields.KEY to values)))
        val item = LibraryManga(manga, emptyList(), 10, 1, 0, 0, 0, 0, 0, 0)
        check(SmartRules.parse("A = field.priority >= 4 AND field.translation = very good").single().matches(item))
        check(!SmartRules.parse("A = field.missing != x").single().matches(item))
        check(runCatching { PersonalFields.parse("A=1\na=2") }.isFailure)
    }
}
// KMK <--
