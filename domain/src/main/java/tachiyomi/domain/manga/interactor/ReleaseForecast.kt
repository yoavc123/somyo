package tachiyomi.domain.manga.interactor

// KMK -->
data class ReleaseForecast(val due: Long, val interval: Long, val confidence: Int) {
    companion object {
        fun fromDays(days: List<Long>): ReleaseForecast? {
            val dates = days.distinct().sortedDescending().take(10)
            if (dates.size < 3) return null
            val gaps = dates.zipWithNext { newer, older -> newer - older }.sorted()
            val median = gaps[(gaps.size - 1) / 2]
            val regular = gaps.count { kotlin.math.abs(it - median) <= maxOf(1L, median / 5) }
            val confidence = when {
                gaps.size >= 5 && regular * 5 >= gaps.size * 4 -> 2
                gaps.size >= 3 && regular * 3 >= gaps.size * 2 -> 1
                else -> 0
            }
            return ReleaseForecast(dates.first() + median, median, confidence)
        }
    }
}
// KMK <--
