package eu.kanade.tachiyomi.data.library

// KMK -->
import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import eu.kanade.tachiyomi.profile.ProfileRuntime
import eu.kanade.tachiyomi.util.system.workManager
import java.util.concurrent.TimeUnit

internal object ChapterDigest {
    private fun key() = "somyo.digest." + ProfileRuntime.id

    @Synchronized
    fun restore(context: Context) {
        val prefs = context.getSharedPreferences(key(), Context.MODE_PRIVATE)
        val mode = prefs.getInt("mode", 0)
        if (mode < 0 && prefs.getInt("pending", 0) > 0) add(context, 0, mode)
    }

    @Synchronized
    fun change(context: Context, mode: Int) {
        context.workManager.cancelUniqueWork(key())
        add(context, 0, mode)
    }

    @Synchronized
    fun add(context: Context, added: Int, mode: Int) {
        val prefs = context.getSharedPreferences(key(), Context.MODE_PRIVATE)
        val count = prefs.getInt("pending", 0) + added
        if (count == 0) return
        if (DigestPolicy.ready(mode, count)) {
            LibraryUpdateNotifier(context).showDigest(count)
            prefs.edit().clear().apply()
            return
        }
        val now = System.currentTimeMillis()
        val due = if (mode == prefs.getInt("mode", 0) && prefs.contains("due")) {
            prefs.getLong("due", now)
        } else {
            now + TimeUnit.DAYS.toMillis(DigestPolicy.days(mode))
        }
        prefs.edit().putInt("pending", count).putInt("mode", mode).putLong("due", due).apply()
        if (mode < 0) {
            val request = OneTimeWorkRequestBuilder<ChapterDigestWorker>()
                .setInputData(workDataOf("profile" to ProfileRuntime.id, "mode" to mode))
                .addTag(ProfileRuntime.workTag)
                .setInitialDelay((due - now).coerceAtLeast(0L), TimeUnit.MILLISECONDS)
                .build()
            context.workManager.enqueueUniqueWork(key(), ExistingWorkPolicy.KEEP, request)
        }
    }

    @Synchronized
    fun flush(context: Context, mode: Int) {
        val prefs = context.getSharedPreferences(key(), Context.MODE_PRIVATE)
        if (mode < 0 && prefs.getInt("mode", 0) == mode) add(context, 0, 0)
    }
}

class ChapterDigestWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (inputData.getString("profile") != ProfileRuntime.id) return Result.retry()
        ChapterDigest.flush(applicationContext, inputData.getInt("mode", 0))
        return Result.success()
    }
}
// KMK <--
