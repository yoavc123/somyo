package eu.kanade.presentation.more

// KMK -->
import eu.kanade.tachiyomi.data.library.SmartRules
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import tachiyomi.domain.library.service.LibraryPreferences

@Serializable
internal data class SomyoPackage(
    val version: Int,
    val rules: String,
    val portrait: Int,
    val landscape: Int,
    val restrictions: Set<String>,
    val options: Map<String, Boolean>,
) {
    fun encode() = Json.encodeToString(serializer(), this)

    fun applyTo(library: LibraryPreferences, reader: ReaderPreferences) {
        validate(library, reader)
        library.portraitColumns.set(portrait)
        library.landscapeColumns.set(landscape)
        library.autoUpdateMangaRestrictions.set(restrictions)
        preferences(library, reader).forEach { (key, pref) -> pref.set(options.getValue(key)) }
        library.smartRules.set(rules)
    }

    fun validate(library: LibraryPreferences, reader: ReaderPreferences) {
        require(version == 1 && portrait in 0..24 && landscape in 0..24)
        require(options.keys == preferences(library, reader).keys)
        require(restrictions.all { it in allowed })
        SmartRules.parse(rules)
    }

    companion object {
        private val allowed = setOf(
            LibraryPreferences.MANGA_NON_COMPLETED,
            LibraryPreferences.MANGA_NON_READ,
            LibraryPreferences.MANGA_HAS_UNREAD,
            LibraryPreferences.MANGA_OUTSIDE_RELEASE_PERIOD,
        )

        private fun preferences(library: LibraryPreferences, reader: ReaderPreferences) = mapOf(
            "unreadBadge" to library.unreadBadge,
            "downloadBadge" to library.downloadBadge,
            "sourceBadge" to library.sourceBadge,
            "categoryTabs" to library.categoryTabs,
            "continueButton" to library.showContinueReadingButton,
            "pageNumber" to reader.showPageNumber,
            "fullscreen" to reader.fullscreen,
            "keepScreenOn" to reader.keepScreenOn,
            "crop" to reader.cropBorders,
            "webtoonCrop" to reader.cropBordersWebtoon,
            "pagerTransitions" to reader.pageTransitionsPager,
            "webtoonTransitions" to reader.pageTransitionsWebtoon,
            "split" to reader.dualPageSplitPaged,
            "skipRead" to reader.skipRead,
            "skipDuplicates" to reader.skipDupe,
        )

        fun capture(library: LibraryPreferences, reader: ReaderPreferences) = SomyoPackage(
            1,
            library.smartRules.get(),
            library.portraitColumns.get(),
            library.landscapeColumns.get(),
            library.autoUpdateMangaRestrictions.get(),
            preferences(library, reader).mapValues { it.value.get() },
        ).also { it.validate(library, reader) }

        fun decode(text: String): SomyoPackage {
            require(text.length <= 65536)
            return Json.decodeFromString(serializer(), text).also { require(it.version == 1) }
        }
    }
}
// KMK <--
