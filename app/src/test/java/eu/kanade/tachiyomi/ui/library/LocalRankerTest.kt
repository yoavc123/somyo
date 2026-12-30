package eu.kanade.tachiyomi.ui.library

// KMK -->
import org.junit.jupiter.api.Test
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.model.Manga

class LocalRankerTest {
    @Test
    fun regression() {
        val manga = Manga.create().copy(id = 1, ogTitle = "A", ogGenre = listOf("Mystery"))
        val book = LibraryManga(manga, emptyList(), 10, 8, 0, 0, 0, 0, 0, 1)
        val other = book.copy(manga = manga.copy(id = 2, ogTitle = "B"), readCount = 0)
        check(LocalRanker.rank(listOf(book, other, other), 100).single().item.id == 2L)
        check(LocalRanker.rank(listOf(other), 100).isEmpty())
    }
}
// KMK <--
