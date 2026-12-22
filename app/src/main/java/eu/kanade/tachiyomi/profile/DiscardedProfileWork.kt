package eu.kanade.tachiyomi.profile

// KMK -->
import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

internal class DiscardedProfileWork(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = Result.failure()
}
// KMK <--
