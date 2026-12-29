package eu.kanade.tachiyomi.ui.library

// KMK -->
internal object HomeLayout {
    val sections = listOf("continue", "recent", "rules", "stats", "shortcuts")

    fun decode(text: String) = text.split(',').filter { it in sections }.distinct().ifEmpty { sections }

    fun move(layout: List<String>, index: Int, delta: Int): List<String> {
        val target = index + delta
        if (index !in layout.indices || target !in layout.indices) return layout
        return layout.toMutableList().apply { add(target, removeAt(index)) }
    }
}
// KMK <--
