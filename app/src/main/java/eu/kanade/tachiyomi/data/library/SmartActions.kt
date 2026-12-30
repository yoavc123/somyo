package eu.kanade.tachiyomi.data.library

// KMK -->
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import eu.kanade.domain.manga.interactor.UpdateManga
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.data.notification.Notifications
import exh.source.LIBRARY_UPDATE_EXCLUDED_SOURCES
import exh.source.MERGED_SOURCE_ID
import kotlinx.coroutines.CancellationException
import logcat.LogPriority
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.category.interactor.GetCategories
import tachiyomi.domain.category.interactor.SetMangaCategories
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.manga.interactor.GetLibraryManga
import tachiyomi.i18n.kmk.KMR
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

internal class SmartActions(
    private val context: Context,
    private val preferences: LibraryPreferences = Injekt.get(),
    private val downloads: DownloadManager = Injekt.get(),
    private val chapters: GetChaptersByMangaId = Injekt.get(),
    private val categories: GetCategories = Injekt.get(),
    private val assign: SetMangaCategories = Injekt.get(),
    private val update: UpdateManga = Injekt.get(),
    private val library: GetLibraryManga = Injekt.get(),
) {
    suspend fun run() {
        val rules = SmartRules.saved(preferences.smartRules.get()).filter { it.actions.isNotEmpty() }
        if (rules.isEmpty()) {
            preferences.smartMatches.delete()
            return
        }
        val previous = preferences.smartMatches.get()
        val current = mutableSetOf<String>()
        val targets = categories.await().filterNot { it.isSystemCategory || it.hidden }
        var remaining = 25
        val notices = mutableSetOf<Long>()
        for (item in library.await().distinctBy { it.id }) {
            val manga = item.manga
            val actions = rules.filter { it.matches(item) }.flatMap { rule ->
                rule.actions.map { action -> "${rule.id}:${item.id}:$action" to action }
            }
            for ((key, action) in actions) {
                if (key in previous) {
                    current.add(key)
                    continue
                }
                if (remaining <= 0) continue
                try {
                    when (action.substringBefore(' ')) {
                        "notify" -> notices.add(item.id)
                        "category" -> {
                            val target = targets.singleOrNull { it.name == action.substringAfter(' ') } ?: continue
                            val ids = categories.await(item.id).filterNot { it.isSystemCategory }.map { it.id }
                            if (target.id !in ids) assign.await(item.id, ids + target.id)
                        }
                        "interval" -> {
                            val interval = -action.substringAfter(' ').toInt()
                            if (manga.fetchInterval != interval &&
                                !update.awaitUpdateFetchInterval(manga.copy(fetchInterval = interval))
                            ) {
                                continue
                            }
                        }
                        "download" -> {
                            if (manga.source in LIBRARY_UPDATE_EXCLUDED_SOURCES || manga.source == MERGED_SOURCE_ID) continue
                            val count = action.substringAfter(' ').toInt()
                            if (count > remaining) continue
                            val next = chapters.await(item.id, applyFilter = true)
                                .filterNot { it.read }.sortedByDescending { it.sourceOrder }
                                .take(count)
                                .filterNot {
                                    downloads.getQueuedDownloadOrNull(it.id) != null ||
                                        downloads.isChapterDownloaded(it.name, it.scanlator, it.url, manga.ogTitle, manga.source)
                                }
                            if (next.isNotEmpty()) {
                                downloads.downloadChapters(manga, next)
                                remaining -= next.size - 1
                            }
                        }
                    }
                    current.add(key)
                    remaining--
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    logcat(LogPriority.ERROR, e)
                }
            }
        }
        preferences.smartMatches.set(current)
        val manager = NotificationManagerCompat.from(context)
        if (notices.isNotEmpty() && manager.areNotificationsEnabled()) {
            val notification = NotificationCompat.Builder(context, Notifications.CHANNEL_NEW_CHAPTERS)
                .setSmallIcon(R.drawable.ic_somyo_notification)
                .setContentTitle(context.stringResource(KMR.strings.smart_categories))
                .setContentText(context.stringResource(KMR.strings.smart_notices, notices.size))
                .setAutoCancel(true)
                .build()
            manager.notify("smart-actions", 1, notification)
        }
    }
}
// KMK <--
