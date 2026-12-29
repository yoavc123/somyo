package eu.kanade.presentation.more

// KMK -->
import org.junit.jupiter.api.Test

class SomyoPackageTest {
    @Test
    fun regression() {
        val pack = SomyoPackage(1, "A = read > 0", 2, 4, emptySet(), mapOf("crop" to true))
        check(SomyoPackage.decode(pack.encode()) == pack)
        check(runCatching { SomyoPackage.decode(pack.copy(version = 2).encode()) }.isFailure)
        check(runCatching { SomyoPackage.decode("x".repeat(65537)) }.isFailure)
    }
}
// KMK <--
