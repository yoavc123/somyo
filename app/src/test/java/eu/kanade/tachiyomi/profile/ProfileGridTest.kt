package eu.kanade.tachiyomi.profile

// KMK -->
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ProfileGridTest {

    private val original = Profile(ProfileRegistry.ORIGINAL, "Personal")
    private val second = Profile("second", "Manhwa")
    private val third = Profile("third", "Manga", pin = "verifier")

    @Test
    fun `Grid wraps profiles in pairs with exactly one add tile at the end`() {
        assertEquals(listOf(listOf(original, null)), profileGridRows(listOf(original)))
        assertEquals(listOf(listOf(original, second), listOf(null)), profileGridRows(listOf(original, second)))
        assertEquals(
            listOf(listOf(original, second), listOf(third, null)),
            profileGridRows(listOf(original, second, third)),
        )
        val additional = Profile("fourth", "Comics")
        assertEquals(
            listOf(listOf(original, second), listOf(third, additional), listOf(null)),
            profileGridRows(listOf(original, second, third, additional)),
        )
    }

    @Test
    fun `Only the active profile can change its PIN and it cannot be deleted`() {
        val actions = listOf(ProfileManagementAction.Rename, ProfileManagementAction.ChangePin)
        assertEquals(actions, profileManagementActions(original, active = true))
        assertEquals(actions, profileManagementActions(third, active = true))
    }

    @Test
    fun `Inactive profiles can be renamed but only non-original profiles can be deleted`() {
        assertEquals(listOf(ProfileManagementAction.Rename), profileManagementActions(original, active = false))
        val actions = listOf(ProfileManagementAction.Rename, ProfileManagementAction.Delete)
        assertEquals(actions, profileManagementActions(second, active = false))
        assertEquals(actions, profileManagementActions(third, active = false))
    }
}
// KMK <--
