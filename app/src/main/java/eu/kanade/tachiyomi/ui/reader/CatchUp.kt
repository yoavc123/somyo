package eu.kanade.tachiyomi.ui.reader

// KMK -->
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.ui.reader.loader.ChapterLoader
import eu.kanade.tachiyomi.ui.reader.model.ReaderChapter
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.history.interactor.GetHistory
import tachiyomi.i18n.kmk.KMR
import tachiyomi.presentation.core.i18n.stringResource
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

internal class CatchUp(val chapter: Chapter, val loader: ChapterLoader) {
    suspend fun preview(): List<Bitmap> = withContext(Dispatchers.IO) {
        val copy = ReaderChapter(chapter)
        copy.ref()
        try {
            withTimeoutOrNull(30_000) {
                loader.loadChapter(copy)
                val pages = copy.pages.orEmpty()
                pages.slice(recapWindow(pages.size, chapter.read, chapter.lastPageRead)).mapNotNull { page ->
                    coroutineScope {
                        val job = launch { copy.pageLoader?.loadPage(page) }
                        try {
                            val status = page.statusFlow.first { it is Page.State.Error || it == Page.State.Ready }
                            if (status == Page.State.Ready) decode(page) else null
                        } finally {
                            job.cancel()
                        }
                    }
                }
            }.orEmpty()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            emptyList()
        } finally {
            copy.unref()
        }
    }

    private fun decode(page: ReaderPage): Bitmap? {
        val stream = page.stream ?: return null
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        stream().use { BitmapFactory.decodeStream(it, null, options) }
        if (options.outWidth <= 0 || options.outHeight <= 0) return null
        options.inJustDecodeBounds = false
        options.inSampleSize = 1
        while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > 3072 ||
            options.outWidth.toLong() * options.outHeight / options.inSampleSize / options.inSampleSize > 2_000_000
        ) {
            options.inSampleSize *= 2
        }
        return stream().use { BitmapFactory.decodeStream(it, null, options) }
    }

    companion object {
        suspend fun find(mangaId: Long, current: Long, chapters: List<Chapter>, loader: ChapterLoader): CatchUp? {
            val last = Injekt.get<GetHistory>().await(mangaId)
                .filter { it.readAt != null }.maxByOrNull { it.readAt!!.time } ?: return null
            if (System.currentTimeMillis() - last.readAt!!.time < 14L * 86_400_000) return null
            val previous = chapters.firstOrNull { it.id == last.chapterId } ?: return null
            val target = chapters.firstOrNull { it.id == current } ?: return null
            if (previous.sourceOrder < target.sourceOrder) return null
            if (previous.id != current && !previous.read) return null
            if (previous.id == current && (previous.read || previous.lastPageRead <= 0)) return null
            return CatchUp(previous, loader)
        }
    }
}

@Composable
internal fun CatchUpDialog(recap: CatchUp, dismiss: () -> Unit) {
    var index by rememberSaveable { mutableStateOf(-1) }
    val pages by produceState<List<Bitmap>?>(null, recap, index >= 0) {
        if (index >= 0) value = recap.preview()
    }
    val page = pages?.getOrNull(index)
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(KMR.strings.catch_up)) },
        text = {
            when {
                index < 0 -> Text(stringResource(KMR.strings.catch_up_intro))
                pages == null -> CircularProgressIndicator()
                page == null -> Text(stringResource(KMR.strings.catch_up_missing))
                else -> Image(
                    page.asImageBitmap(),
                    recap.chapter.name,
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    contentScale = ContentScale.FillWidth,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = dismiss) { Text(stringResource(KMR.strings.catch_up_resume)) }
        },
        dismissButton = {
            if (index < 0 || index + 1 < (pages?.size ?: 0)) {
                TextButton(onClick = { index++ }) {
                    Text(stringResource(if (index < 0) KMR.strings.catch_up_show else KMR.strings.catch_up_next))
                }
            }
        },
    )
}
// KMK <--
