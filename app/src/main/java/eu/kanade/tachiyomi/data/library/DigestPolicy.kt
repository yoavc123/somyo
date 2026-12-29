package eu.kanade.tachiyomi.data.library

// KMK -->
internal object DigestPolicy {
    fun ready(mode: Int, count: Int) = mode >= 0 && count > 0 && count >= mode

    fun days(mode: Int) = if (mode == -7) 7L else 1L
}
// KMK <--
