package exh.source

// KMK -->
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.InMemoryPreferenceStore
import tachiyomi.core.common.preference.InMemoryPreferenceStore.InMemoryPreference
import tachiyomi.core.common.preference.Preference

class NsfwPreferencesTest {
    @Test
    fun `existing opt out overrides integrated sources and saved login`() {
        val store = InMemoryPreferenceStore(
            sequenceOf(
                InMemoryPreference("show_nsfw_source", false, true),
                InMemoryPreference("eh_is_hentai_enabled", true, false),
                InMemoryPreference(Preference.privateKey("enable_exhentai"), true, false),
            ),
        )
        val preferences = NsfwPreferences(store)
        preferences.integrated.get() shouldBe false
        preferences.exHentai.get() shouldBe false
    }

    @Test
    fun `changing one profile masks saved settings without changing another`() = runBlocking {
        val firstProfile = Toggle(true)
        val secondProfile = Toggle(true)
        val integrated = Toggle(true).gatedBy(firstProfile)
        val login = Toggle(true).gatedBy(integrated)
        val otherLogin = Toggle(true).gatedBy(secondProfile)

        firstProfile.set(false)
        login.get() shouldBe false
        login.changes().first() shouldBe false
        otherLogin.get() shouldBe true

        firstProfile.set(true)
        login.changes().first() shouldBe true
        integrated.set(false)
        login.get() shouldBe false
        Unit
    }

    private class Toggle(initial: Boolean) : Preference<Boolean> by InMemoryPreference("test", initial, false) {
        private val value = MutableStateFlow(initial)

        override fun get() = value.value

        override fun set(value: Boolean) {
            this.value.value = value
        }

        override fun changes() = value
    }
}
// KMK <--
