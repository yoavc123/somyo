package eu.kanade.tachiyomi.profile

// KMK -->
import android.app.Activity
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import android.webkit.CookieManager
import androidx.work.ListenableWorker
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import eu.kanade.tachiyomi.App
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.ui.main.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.kmk.KMR
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileLock

internal object ProfileRuntime {
    private const val WORK_TAG_PREFIX = "somyo-profile:"
    const val EXTRA_PROFILE = "somyo.profile"
    const val SWITCH_PROCESS = ":profile_switch"
    lateinit var registry: ProfileRegistry
        private set
    private lateinit var lease: FileLock
    var id: String = ProfileRegistry.ORIGINAL
        private set
    val isOriginal get() = id == ProfileRegistry.ORIGINAL
    val workTag get() = WORK_TAG_PREFIX + id
    var locked = false
        private set
    private var switching = false

    fun initialize(context: Context, process: String) {
        registry = openRegistry(context)
        if (process == context.packageName) {
            lease = openLease(context).channel.lock()
        }
        val profile = if (process == context.packageName) {
            registry.beginStartup()
        } else {
            registry.read().let { state -> state.profiles.first { it.id == state.active } }
        }
        id = profile.id
        locked = profile.pin != null
    }

    fun openRegistry(context: Context): ProfileRegistry {
        return ProfileRegistry(ProfileRegistry.directory(context), context.stringResource(KMR.strings.profile_default_name))
    }

    fun openLease(context: Context): RandomAccessFile {
        val directory = ProfileRegistry.directory(context).apply { mkdirs() }
        return RandomAccessFile(File(directory, "process.lock"), "rw")
    }

    fun processName(context: Context): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Application.getProcessName()
        } else {
            runCatching { File("/proc/self/cmdline").readText().substringBefore('\u0000') }.getOrDefault(context.packageName)
        }
    }

    fun unlock(pin: String): Boolean {
        val profile = registry.read().profiles.first { it.id == id }
        if (profile.pin?.let { ProfilePin.matches(pin, it) } != true) return false
        locked = false
        return true
    }

    fun allowActivity(activity: Activity, intent: Intent = activity.intent): Boolean {
        if (locked) {
            activity.startActivity(
                Intent(activity, ProfileUnlockActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
            )
            activity.finishAfterTransition()
            return false
        }
        if (intent.getStringExtra(EXTRA_PROFILE)?.let { it != id } == true) {
            activity.startActivity(mainIntent(activity))
            activity.finish()
            return false
        }
        return true
    }

    fun mainIntent(context: Context): Intent = Intent(context, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)

    suspend fun switch(activity: Activity, target: String) {
        check(!switching && !ProfileTitleTransfer.isRunning && target != id)
        switching = true
        try {
            Injekt.get<DownloadManager>().pauseDownloads()
            withContext(Dispatchers.IO) {
                WorkManager.getInstance(activity).cancelAllWork().result.get()
                (activity.application as App).flushProfilePreferences()
                CookieManager.getInstance().flush()
            }
            activity.getSystemService(NotificationManager::class.java).cancelAll()
            activity.startActivity(
                Intent(activity, ProfileSwitchActivity::class.java)
                    .putExtra(EXTRA_PROFILE, target)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
            )
            Process.killProcess(Process.myPid())
        } finally {
            switching = false
        }
    }

    fun ownsWork(tags: Set<String>): Boolean {
        val owners = tags.filter { it.startsWith(WORK_TAG_PREFIX) }
        return if (owners.isEmpty()) isOriginal else owners.singleOrNull() == workTag
    }

    val workerFactory = object : WorkerFactory() {
        override fun createWorker(
            appContext: Context,
            workerClassName: String,
            workerParameters: WorkerParameters,
        ): ListenableWorker? {
            return if (ownsWork(workerParameters.tags)) null else DiscardedProfileWork(appContext, workerParameters)
        }
    }

    fun namespaced(name: String): String = if (isOriginal) name else preferencePrefix(id) + name

    fun preferencePrefix(id: String): String = "profile_${id}_"
}
// KMK <--
