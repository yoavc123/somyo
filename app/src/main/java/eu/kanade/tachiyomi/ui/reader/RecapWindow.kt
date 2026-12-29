package eu.kanade.tachiyomi.ui.reader

// KMK -->
internal fun recapWindow(size: Int, read: Boolean, resume: Long): IntRange {
    val end = if (read) size else resume.coerceIn(0L, size.toLong()).toInt()
    return maxOf(0, end - 3) until end
}
// KMK <--
