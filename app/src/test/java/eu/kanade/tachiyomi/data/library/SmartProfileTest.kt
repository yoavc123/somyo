package eu.kanade.tachiyomi.data.library

// KMK -->
import eu.kanade.tachiyomi.data.backup.create.creators.PreferenceBackupCreator
import eu.kanade.tachiyomi.data.backup.models.BackupPreference
import eu.kanade.tachiyomi.data.backup.models.BooleanPreferenceValue
import eu.kanade.tachiyomi.data.backup.models.IntPreferenceValue
import eu.kanade.tachiyomi.data.backup.models.StringPreferenceValue
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.InMemoryPreferenceStore
import tachiyomi.core.common.preference.InMemoryPreferenceStore.InMemoryPreference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.manga.model.Manga

class SmartProfileTest {
    private class Profile(val values: Map<String, Any>) : PreferenceStore by InMemoryPreferenceStore() {
        override fun getStringSet(key: String, defaultValue: Set<String>) = InMemoryPreference(key, null, defaultValue)
        override fun getString(key: String, defaultValue: String) = InMemoryPreference(key, values[key] as? String, defaultValue)
        override fun getInt(key: String, defaultValue: Int) = InMemoryPreference(key, values[key] as? Int, defaultValue)
        override fun getBoolean(key: String, defaultValue: Boolean) = InMemoryPreference(key, values[key] as? Boolean, defaultValue)
        override fun getAll() = values
    }

    @Test
    fun independentProfilesAndPreferenceBackup() {
        val profile = Profile(
            mapOf(
                "somyo_smart_rules" to SmartRules.mapped(SmartRules.templates, mapOf("Queue" to 1)),
                "somyo_smart_threshold" to 2,
                "somyo_smart_policies" to "download deny = dropped",
                "somyo_smart_cleanup" to false,
            ),
        )
        val saved = PreferenceBackupCreator(mockk(), profile).createApp(false)
        val encoded = Json.encodeToString(saved)
        val restored = Profile(
            Json.decodeFromString<List<BackupPreference>>(encoded).associate { entry ->
                entry.key to when (val value = entry.value) {
                    is BooleanPreferenceValue -> value.value
                    is IntPreferenceValue -> value.value
                    is StringPreferenceValue -> value.value
                    else -> error(entry.key)
                }
            },
        )
        restored.values shouldBe profile.values
        val a = LibraryPreferences(restored)
        val b = LibraryPreferences(Profile(emptyMap()))
        val item = LibraryManga(Manga.create(), listOf(7), 3, 0, 0, 0, 0, 0, 0, 0)
        fun views(prefs: LibraryPreferences, started: Boolean): List<String> {
            val progress = Progress(started, listOf(1, 2, 3), false, null)
            val snapshot = SmartSnapshot(SmartRules.categories(prefs.smartRules.get()), prefs.smartThreshold.get(), mapOf(item.id to progress))
            return snapshot.rules.filter { it.matches(snapshot.facts(item)) }.map { it.name }
        }
        views(a, true) shouldBe listOf("Reading")
        views(b, true) shouldBe listOf("~Caught up")
        views(a, false) shouldBe listOf("Plan to read", "Queue")
        views(b, false) shouldBe listOf("Plan to read")
        b.smartPolicies.get() shouldBe ""
        a.smartPolicies.get() shouldBe "download deny = dropped"
        item.categories shouldBe listOf(7L)
    }
}
// KMK <--
