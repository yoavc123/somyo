package eu.kanade.tachiyomi.profile

// KMK -->
import android.content.Context
import android.util.AtomicFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

@Serializable
internal data class Profile(
    val id: String,
    val name: String,
    val pin: String? = null,
) {
    val isOriginal: Boolean get() = id == ProfileRegistry.ORIGINAL
}

@Serializable
internal data class ProfileState(
    val profiles: List<Profile>,
    val active: String = ProfileRegistry.ORIGINAL,
    val previous: String? = null,
    val starting: Boolean = false,
    val askOnLaunch: Boolean = false,
)

internal class ProfileRegistry(private val directory: File, private val defaultName: String) {
    private val file = AtomicFile(File(directory, "registry.json"))
    private val mutableState = MutableStateFlow(read())
    val state = mutableState.asStateFlow()

    @Synchronized
    fun read(): ProfileState = try {
        Json.decodeFromString<ProfileState>(file.readFully().decodeToString())
    } catch (_: java.io.FileNotFoundException) {
        ProfileState(listOf(Profile(ORIGINAL, defaultName)))
    }

    @Synchronized
    fun setAskOnLaunch(value: Boolean) {
        write(read().copy(askOnLaunch = value))
    }

    @Synchronized
    fun create(name: String): Profile {
        val profile = Profile(UUID.randomUUID().toString(), name.trim().also { require(it.isNotEmpty()) })
        val state = read()
        write(state.copy(profiles = state.profiles + profile))
        return profile
    }

    @Synchronized
    fun update(id: String, change: (Profile) -> Profile): Profile {
        val state = read()
        val profile = change(state.profiles.first { it.id == id })
        require(profile.id == id)
        write(state.copy(profiles = state.profiles.map { if (it.id == id) profile else it }))
        return profile
    }

    @Synchronized
    fun delete(id: String, removeData: () -> Unit) {
        val state = read()
        require(id != ORIGINAL && id != state.active && state.profiles.any { it.id == id })
        removeData()
        write(state.copy(profiles = state.profiles.filterNot { it.id == id }))
    }

    @Synchronized
    fun select(id: String) {
        val state = read()
        require(state.profiles.any { it.id == id })
        if (state.active == id) return
        write(state.copy(active = id, previous = state.active, starting = false))
    }

    @Synchronized
    fun beginStartup(): Profile {
        val state = read()
        val target = if (state.starting) state.previous ?: ORIGINAL else state.active
        val profile = state.profiles.firstOrNull { it.id == target } ?: state.profiles.first { it.isOriginal }
        if (state.previous != null || state.active != profile.id) {
            write(
                state.copy(
                    active = profile.id,
                    previous = state.previous.takeUnless { state.starting },
                    starting = state.previous != null && !state.starting,
                ),
            )
        }
        return profile
    }

    @Synchronized
    fun completeStartup(id: String): ProfileState {
        val state = read()
        if (state.active == id && state.starting) {
            return state.copy(previous = null, starting = false).also { write(it) }
        }
        return state
    }

    private fun write(state: ProfileState) {
        val stream = file.startWrite()
        try {
            stream.write(Json.encodeToString(ProfileState.serializer(), state).encodeToByteArray())
            file.finishWrite(stream)
            mutableState.value = state
        } catch (e: Exception) {
            file.failWrite(stream)
            throw e
        }
    }

    companion object {
        const val ORIGINAL = "original"

        fun directory(context: Context) = File(context.noBackupFilesDir, "profiles")
    }
}
// KMK <--
