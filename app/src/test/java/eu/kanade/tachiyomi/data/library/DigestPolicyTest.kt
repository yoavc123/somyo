package eu.kanade.tachiyomi.data.library

// KMK -->
import org.junit.jupiter.api.Test

class DigestPolicyTest {
    @Test
    fun regression() {
        check(!DigestPolicy.ready(5, 4))
        check(DigestPolicy.ready(5, 6))
        check(DigestPolicy.ready(0, 1))
        check(!DigestPolicy.ready(-1, 100))
        check(DigestPolicy.days(-7) == 7L)
        check(DigestPolicy.days(-1) == 1L)
    }
}
// KMK <--
