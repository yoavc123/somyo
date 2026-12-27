package eu.kanade.tachiyomi.profile

// KMK -->
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class TransferProgressTest {

    @Test
    fun `Merging keeps read flags bookmarks and furthest page from either profile`() {
        val existing = TransferProgress(read = true, bookmark = false, page = 12)
        val incoming = TransferProgress(read = false, bookmark = true, page = 8)
        val expected = TransferProgress(read = true, bookmark = true, page = 12)
        assertEquals(expected, existing.merge(incoming))
        assertEquals(expected, incoming.merge(existing))
    }

    @Test
    fun `Retrying the same merge does not change the result`() {
        val existing = TransferProgress(false, true, 7)
        val incoming = TransferProgress(false, false, 22)
        val result = existing.merge(incoming)
        assertEquals(TransferProgress(false, true, 22), result)
        assertEquals(result, result.merge(incoming))
    }
}
// KMK <--
