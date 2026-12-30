package eu.kanade.tachiyomi.data.library

import dev.icerock.moko.resources.StringResource
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.i18n.kmk.KMR

// KMK -->
// IDs are persisted in queued refresh requests. Keep them independent of display order.
internal enum class SmartCategory(
    val id: Long,
    val label: StringResource,
    val matches: (LibraryManga) -> Boolean,
) {
    CONTINUE(1, KMR.strings.smart_continue, { it.hasStarted && it.readCount < it.totalChapters }),
    UNSTARTED(2, KMR.strings.smart_unstarted, { !it.hasStarted && it.totalChapters > 0 }),
    CAUGHT_UP(3, KMR.strings.smart_caught_up, { it.hasStarted && it.readCount >= it.totalChapters }),
    EMPTY(4, KMR.strings.smart_empty, { it.totalChapters == 0L }),
    BOOKMARKS(5, KMR.strings.smart_bookmarks, { it.hasBookmarks }),
}
// KMK <--
