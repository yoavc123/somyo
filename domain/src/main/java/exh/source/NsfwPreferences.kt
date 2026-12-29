package exh.source

// KMK -->
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore

// Reuse the authenticated, profile-scoped source switch so existing opt-outs survive upgrades.
fun PreferenceStore.nsfwFeatures() = getBoolean("show_nsfw_source", true)

internal class NsfwPreferences(store: PreferenceStore) {
    val integrated = store.getBoolean("eh_is_hentai_enabled", false).gatedBy(store.nsfwFeatures())
    val exHentai = store.getBoolean(Preference.privateKey("enable_exhentai"), false).gatedBy(integrated)
}

internal fun Preference<Boolean>.gatedBy(master: Preference<Boolean>): Preference<Boolean> {
    val setting = this
    return object : Preference<Boolean> by setting {
        override fun get() = master.get() && setting.get()

        override fun changes() = combine(master.changes(), setting.changes()) { enabled, selected ->
            enabled && selected
        }.distinctUntilChanged()

        override fun stateIn(scope: CoroutineScope) = changes().stateIn(scope, SharingStarted.Eagerly, get())
    }
}
// KMK <--
