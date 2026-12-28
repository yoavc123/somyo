package eu.kanade.tachiyomi.profile

// KMK -->
import android.provider.DocumentsContract
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.App
import eu.kanade.tachiyomi.core.security.SecurityPreferences
import eu.kanade.tachiyomi.data.BackupRestoreStatus
import eu.kanade.tachiyomi.data.LibraryUpdateStatus
import eu.kanade.tachiyomi.data.SyncStatus
import eu.kanade.tachiyomi.data.download.DownloadCache
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.data.download.DownloadProvider
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.util.storage.DiskUtil
import exh.source.MERGED_SOURCE_ID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import logcat.LogPriority
import mihon.core.archive.CbzCrypto
import tachiyomi.core.common.util.system.logcat
import tachiyomi.data.Chapters
import tachiyomi.data.Database
import tachiyomi.data.Mangas
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.model.StubSource
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.domain.storage.service.StorageManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID

internal data class TransferTitle(val id: Long, val name: String, val duplicate: Boolean)

internal data class TitleTransferPlan(
    val sourceId: String,
    val destination: Profile,
    val titles: List<TransferTitle>,
)

internal enum class DuplicateTransferChoice {
    Merge,
    Skip,
}

internal enum class TransferProblem {
    Pin,
    Busy,
    Changed,
    Unsupported,
    Storage,
    Failed,
}

internal class TransferException(val problem: TransferProblem) : IOException(problem.name)

internal data class TransferFailure(val title: TransferTitle, val problem: TransferProblem)

internal data class TitleTransferResult(
    val moved: Int,
    val skipped: Int,
    val failures: List<TransferFailure>,
)

internal data class TransferProgress(val read: Boolean, val bookmark: Boolean, val page: Long) {
    fun merge(other: TransferProgress) = TransferProgress(
        read || other.read,
        bookmark || other.bookmark,
        maxOf(page, other.page),
    )
}

/**
 * Copy, verify, then remove from the source library. Never overwrite a different file.
 * A process death before source removal can leave a second copy, not a missing title.
 * Retrying a merge is safe: chapter progress, history and copied file checks are idempotent.
 */
internal object ProfileTitleTransfer {
    private val mutex = Mutex()
    val isRunning: Boolean get() = mutex.isLocked

    private fun requireIdle(ids: Set<Long>) {
        if (
            ProfileRuntime.locked ||
            Injekt.get<BackupRestoreStatus>().runningNow ||
            Injekt.get<SyncStatus>().runningNow ||
            Injekt.get<LibraryUpdateStatus>().runningNow ||
            Injekt.get<DownloadManager>().isRunning ||
            Injekt.get<DownloadManager>().queueState.value.any { it.manga.id in ids }
        ) {
            throw TransferException(TransferProblem.Busy)
        }
    }

    private fun destination(id: String): Profile {
        if (id == ProfileRuntime.id) throw TransferException(TransferProblem.Changed)
        return ProfileRuntime.registry.read().profiles.firstOrNull { it.id == id }
            ?: throw TransferException(TransferProblem.Changed)
    }

    suspend fun prepare(app: App, ids: List<Long>, destinationId: String, pin: String): TitleTransferPlan =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                requireIdle(ids.toSet())
                val profile = destination(destinationId)
                if (profile.pin != null && !ProfilePin.matches(pin, profile.pin)) {
                    throw TransferException(TransferProblem.Pin)
                }
                val source = Injekt.get<Database>()
                ProfileTransferTarget(app, profile.id).use { target ->
                    val titles = ids.distinct().map { id ->
                        val manga = source.mangasQueries.getMangaById(id).executeAsOneOrNull()
                            ?.takeIf { it.favorite } ?: throw TransferException(TransferProblem.Changed)
                        TransferTitle(
                            id,
                            manga.title,
                            target.database.mangasQueries.getMangaByUrlAndSource(manga.url, manga.source)
                                .executeAsOneOrNull() != null,
                        )
                    }
                    TitleTransferPlan(ProfileRuntime.id, profile, titles)
                }
            }
        }

    suspend fun execute(
        app: App,
        plan: TitleTransferPlan,
        choices: Map<Long, DuplicateTransferChoice>,
    ): TitleTransferResult = withContext(Dispatchers.IO + NonCancellable) {
        mutex.withLock {
            requireIdle(plan.titles.map { it.id }.toSet())
            if (plan.sourceId != ProfileRuntime.id || destination(plan.destination.id) != plan.destination) {
                throw TransferException(TransferProblem.Changed)
            }
            if (plan.titles.any { it.duplicate && it.id !in choices }) {
                throw TransferException(TransferProblem.Changed)
            }
            val source = Injekt.get<Database>()
            val failures = mutableListOf<TransferFailure>()
            var moved = 0
            var skipped = 0
            ProfileTransferTarget(app, plan.destination.id).use { target ->
                for (title in plan.titles) {
                    if (title.duplicate && choices[title.id] == DuplicateTransferChoice.Skip) {
                        skipped++
                        continue
                    }
                    try {
                        requireIdle(setOf(title.id))
                        if (destination(plan.destination.id) != plan.destination) {
                            throw TransferException(TransferProblem.Changed)
                        }
                        moveOne(source, target, title)
                        moved++
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        logcat(LogPriority.WARN, e)
                        failures += TransferFailure(title, (e as? TransferException)?.problem ?: TransferProblem.Failed)
                    }
                }
            }
            Injekt.get<DownloadCache>().invalidateCache()
            TitleTransferResult(moved, skipped, failures)
        }
    }

    private fun Database.chaptersOf(mangaId: Long): List<Chapters> =
        chaptersQueries.getChaptersByMangaId(
            mangaId,
            0L,
            Manga.CHAPTER_SHOW_NOT_BOOKMARKED,
            Manga.CHAPTER_SHOW_BOOKMARKED,
        ).executeAsList()

    private fun moveOne(source: Database, target: ProfileTransferTarget, title: TransferTitle) {
        val manga = source.mangasQueries.getMangaById(title.id).executeAsOneOrNull()
            ?.takeIf { it.favorite } ?: throw TransferException(TransferProblem.Changed)
        // Local files are not managed downloads. Merged titles contain references to other titles.
        // Neither may be deleted as an ordinary series transfer.
        if (manga.source == 0L || manga.source == MERGED_SOURCE_ID) {
            throw TransferException(TransferProblem.Unsupported)
        }
        // A missing extension is not a reason to lose access to an otherwise local library entry.
        // Resolve its persisted source identity without contacting the source or installing anything.
        val sourceManager = Injekt.get<SourceManager>()
        val extension = sourceManager.get(manga.source)
            ?: source.sourcesQueries.findOne(manga.source).executeAsOneOrNull()
                ?.takeIf { it.name.isNotBlank() && it.lang.isNotBlank() }
                ?.let { StubSource(it._id, it.lang, it.name) }
            ?: sourceManager.getOrStub(manga.source)
        val chapters = source.chaptersOf(manga._id)
        val history = source.historyQueries.getHistoryByMangaId(manga._id).executeAsList()
        val categories = source.categoriesQueries.getCategoriesByMangaId(manga._id).executeAsList()
        val scanlators = source.excluded_scanlatorsQueries.getExcludedScanlatorsByMangaId(manga._id).executeAsList()
        val targetDb = target.database
        val existing = targetDb.mangasQueries.getMangaByUrlAndSource(manga.url, manga.source).executeAsOneOrNull()
        if ((existing != null) != title.duplicate) throw TransferException(TransferProblem.Changed)

        val sourceProvider = Injekt.get<DownloadProvider>()
        val sourceStorage = Injekt.get<StorageManager>()
        // If a configured download directory is inaccessible, do not assert there were no downloads.
        val sourceRoot = sourceStorage.getDownloadsDirectory() ?: throw TransferException(TransferProblem.Storage)
        val sourceDir = if (extension is StubSource) {
            findUnavailableSourceDownloads(sourceRoot, manga.title, extension, sourceProvider)
        } else {
            sourceProvider.findMangaDir(manga.title, extension)
        }
        // An inactive profile may already know the source by a newer name. Preserve that folder
        // identity rather than replacing it with incomplete or older stub metadata.
        val targetSource = if (extension is StubSource) {
            targetDb.sourcesQueries.findOne(extension.id).executeAsOneOrNull()
                ?.takeIf { it.name.isNotBlank() && it.lang.isNotBlank() }
                ?.let { StubSource(it._id, it.lang, it.name) }
                ?: extension
        } else {
            extension
        }
        val copied = mutableListOf<Pair<UniFile, UniFile>>()

        val destinationMangaId = targetDb.transactionWithResult {
            // Existing manga metadata is kept on merge; never transfer profile accounts or settings.
            val id = existing?._id ?: insertManga(targetDb, manga)
            targetDb.mangasQueries.setTransferLibraryMembership(true, id)
            val targetManga = targetDb.mangasQueries.getMangaById(id).executeAsOne()
            targetDb.sourcesQueries.upsert(targetSource.id, targetSource.lang, targetSource.name)

            val targetCategories = targetDb.categoriesQueries.getCategories().executeAsList()
            val existingMemberships = targetDb.categoriesQueries.getCategoriesByMangaId(id).executeAsList().map { it.id }.toSet()
            categories.mapNotNull { category -> targetCategories.firstOrNull { it.name == category.name }?.id }
                .distinct().filterNot { it in existingMemberships }.forEach {
                    targetDb.mangas_categoriesQueries.insert(id, it)
                }
            val excluded = targetDb.excluded_scanlatorsQueries.getExcludedScanlatorsByMangaId(id).executeAsList().toSet()
            scanlators.distinct().filterNot { it in excluded }.forEach {
                targetDb.excluded_scanlatorsQueries.insert(id, it)
            }

            val targetChapters = chapters.associate { chapter ->
                val targetChapter = targetDb.chaptersQueries.getChapterByUrlAndMangaId(chapter.url, id).executeAsOneOrNull()
                val chapterId = if (targetChapter == null) {
                    targetDb.chaptersQueries.insert(
                        id, chapter.url, chapter.name, chapter.scanlator, chapter.read, chapter.bookmark,
                        chapter.last_page_read, chapter.chapter_number, chapter.source_order,
                        chapter.date_fetch, chapter.date_upload, chapter.version, chapter.memo,
                    )
                    targetDb.chaptersQueries.selectLastInsertedRowId().executeAsOne()
                } else {
                    val progress = TransferProgress(chapter.read, chapter.bookmark, chapter.last_page_read)
                        .merge(TransferProgress(targetChapter.read, targetChapter.bookmark, targetChapter.last_page_read))
                    targetDb.chaptersQueries.mergeTransferProgress(progress.read, progress.bookmark, progress.page, targetChapter._id)
                    targetChapter._id
                }
                history.firstOrNull { it.chapter_id == chapter._id }?.let {
                    targetDb.historyQueries.mergeTransferHistory(chapterId, it.last_read, it.time_read)
                }
                chapter._id to targetDb.chaptersQueries.getChapterById(chapterId).executeAsOne()
            }

            if (sourceDir != null) {
                copyDownloads(source, target, manga, targetManga, targetSource, sourceProvider, sourceDir, chapters, targetChapters, copied)
            }
            id
        }

        // The target transaction is committed. Verify using fresh reads before touching the source.
        val committed = targetDb.mangasQueries.getMangaById(destinationMangaId).executeAsOne()
        check(committed.favorite && committed.source == manga.source && committed.url == manga.url)
        for (chapter in chapters) {
            val actual = targetDb.chaptersQueries.getChapterByUrlAndMangaId(chapter.url, committed._id).executeAsOne()
            check(!chapter.read || actual.read)
            check(!chapter.bookmark || actual.bookmark)
            check(actual.last_page_read >= chapter.last_page_read)
            history.firstOrNull { it.chapter_id == chapter._id }?.let { expected ->
                val restored = targetDb.historyQueries.getHistoryByMangaId(committed._id).executeAsList()
                    .first { it.chapter_id == actual._id }
                check((restored.last_read?.time ?: 0L) >= (expected.last_read?.time ?: 0L))
                check(restored.time_read >= expected.time_read)
            }
        }
        copied.forEach { (from, to) -> check(fingerprint(from) == fingerprint(to)) }
        requireIdle(setOf(title.id))
        if (
            source.mangasQueries.getMangaById(manga._id).executeAsOne() != manga ||
            source.chaptersOf(manga._id) != chapters ||
            source.historyQueries.getHistoryByMangaId(manga._id).executeAsList() != history
        ) {
            throw TransferException(TransferProblem.Changed)
        }

        // New/unexpected source files mean the snapshots are no longer valid. Leave the original.
        if (sourceDir != null) {
            val current = sourceDir.listFiles()?.map { it.uri }?.toSet() ?: throw TransferException(TransferProblem.Storage)
            check(current == copied.map { it.first.uri }.toSet())
            // Delete only verified entries, never a newly arrived file by recursively deleting
            // the whole title directory. A concurrent change leaves the title in the library.
            copied.forEach { (from, to) ->
                check(fingerprint(from) == fingerprint(to))
                check(from.delete())
            }
            check(sourceDir.listFiles()?.isEmpty() == true)
            // Leave the empty directory rather than recursively deleting a racing new file.
        }
        // Use ordinary library removal semantics: keep non-library cached history/metadata for
        // browsing, but remove the title and its verified managed downloads from the source library.
        source.transaction {
            source.mangasQueries.setTransferLibraryMembership(false, manga._id)
        }
        check(!source.mangasQueries.getMangaById(manga._id).executeAsOne().favorite)
    }

    /**
     * Stubs with a saved name/language use the same folder key as the original HTTP source.
     * For an unknown source id, there can also be an old named folder we cannot attribute.
     * Never guess ownership or silently drop such downloads: move only the exact numeric stub
     * directory, or a metadata-only title when no possible download folder exists.
     */
    private fun findUnavailableSourceDownloads(
        root: UniFile,
        title: String,
        source: StubSource,
        provider: DownloadProvider,
    ): UniFile? {
        val expectedSourceName = provider.getSourceDirName(source)
        val expectedMangaName = provider.getMangaDirName(title)
        // Include both filename preferences when checking for ambiguous legacy directory names.
        fun possibleNames(value: String) = setOf(
            DiskUtil.buildValidFilename(value, disallowNonAscii = false),
            DiskUtil.buildValidFilename(value, disallowNonAscii = true),
        )
        val mangaNames = possibleNames(title)
        val sourceNames = possibleNames(source.toString())
        val knownIdentity = source.name.isNotBlank() && source.lang.isNotBlank()
        val directories = root.listFiles() ?: throw TransferException(TransferProblem.Storage)
        var resolved: UniFile? = null
        for (directory in directories) {
            val name = directory.name ?: throw TransferException(TransferProblem.Storage)
            if (knownIdentity && sourceNames.none { it.equals(name, ignoreCase = true) }) continue
            if (!directory.isDirectory) {
                if (name.equals(expectedSourceName, ignoreCase = true)) throw TransferException(TransferProblem.Storage)
                continue
            }
            val mangaDirectories = directory.listFiles() ?: throw TransferException(TransferProblem.Storage)
            for (candidate in mangaDirectories) {
                val candidateName = candidate.name ?: throw TransferException(TransferProblem.Storage)
                if (mangaNames.none { it.equals(candidateName, ignoreCase = true) }) continue
                // Even one potential folder outside the exact expected path cannot be attributed
                // safely to this title. Keep the source entry and every file intact.
                if (
                    name != expectedSourceName ||
                    candidateName != expectedMangaName ||
                    !candidate.isDirectory ||
                    resolved != null
                ) {
                    throw TransferException(TransferProblem.Storage)
                }
                resolved = candidate
            }
        }
        return resolved
    }

    private fun insertManga(db: Database, manga: Mangas): Long {
        db.mangasQueries.insert(
            source = manga.source,
            url = manga.url,
            artist = manga.artist,
            author = manga.author,
            description = manga.description,
            genre = manga.genre,
            title = manga.title,
            status = manga.status,
            thumbnailUrl = manga.thumbnail_url,
            favorite = true,
            lastUpdate = manga.last_update,
            nextUpdate = manga.next_update,
            initialized = manga.initialized,
            viewerFlags = manga.viewer,
            chapterFlags = manga.chapter_flags,
            coverLastModified = 0,
            dateAdded = manga.date_added,
            updateStrategy = manga.update_strategy,
            calculateInterval = manga.calculate_interval,
            version = manga.version,
            notes = manga.notes,
            memo = manga.memo,
        )
        return db.mangasQueries.selectLastInsertedRowId().executeAsOne()
    }

    private fun copyDownloads(
        source: Database,
        target: ProfileTransferTarget,
        manga: Mangas,
        targetManga: Mangas,
        extension: Source,
        sourceProvider: DownloadProvider,
        sourceDir: UniFile,
        chapters: List<Chapters>,
        targetChapters: Map<Long, Chapters>,
        copied: MutableList<Pair<UniFile, UniFile>>,
    ) {
        val files = sourceDir.listFiles() ?: throw TransferException(TransferProblem.Storage)
        if (files.isEmpty()) return
        if (files.any { it.name?.endsWith("_tmp") == true }) throw TransferException(TransferProblem.Busy)
        // Manga names are filesystem keys, not unique database ids. Do not steal another title's files.
        val sourceName = sourceProvider.getMangaDirName(manga.title)
        val targetName = target.downloads.getMangaDirName(targetManga.title)
        if (
            source.mangasQueries.getBySource(manga.source).executeAsList().any {
                it._id != manga._id && sourceProvider.getMangaDirName(it.title) == sourceName
            } ||
            target.database.mangasQueries.getBySource(manga.source).executeAsList().any {
                it._id != targetManga._id && target.downloads.getMangaDirName(it.title) == targetName
            }
        ) {
            throw TransferException(TransferProblem.Storage)
        }

        // Do not move password-protected archives into a profile that cannot read them.
        val sourcePassword = Injekt.get<SecurityPreferences>().cbzPassword.get()
        if (sourcePassword.isNotBlank()) {
            val targetPassword = target.security.cbzPassword.get()
            if (targetPassword.isBlank()) throw TransferException(TransferProblem.Storage)
            val a = CbzCrypto.decryptProfileArchivePassword(sourcePassword)
            val b = CbzCrypto.decryptProfileArchivePassword(targetPassword)
            try {
                if (!MessageDigest.isEqual(a, b)) throw TransferException(TransferProblem.Storage)
            } finally {
                a.fill(0)
                b.fill(0)
            }
        }

        val targetDir = target.downloads.getMangaDir(targetManga.title, extension).getOrElse {
            throw TransferException(TransferProblem.Storage)
        }
        // A nested or aliased destination could be deleted along with the source. Fail closed
        // if the storage provider cannot establish that the paths are disjoint.
        if (!disjointDirectories(sourceDir, targetDir)) throw TransferException(TransferProblem.Storage)
        // A user-selected path can alias another SAF/file URI; test actual directory identity.
        val markerName = ".somyo-transfer-${UUID.randomUUID()}"
        val marker = targetDir.createFile(markerName) ?: throw TransferException(TransferProblem.Storage)
        try {
            if (sourceDir.findFile(checkNotNull(marker.name)) != null) throw TransferException(TransferProblem.Storage)
        } finally {
            marker.delete()
        }

        files.forEach { from ->
            val name = checkNotNull(from.name)
            val matched = chapters.filter {
                name in sourceProvider.getValidChapterDirNames(it.name, it.scanlator, it.url)
            }
            if (matched.size > 1) throw TransferException(TransferProblem.Storage)
            val targetChapter = matched.singleOrNull()?.let { targetChapters.getValue(it._id) }
            val existing = targetChapter?.let { chapter ->
                target.downloads.getValidChapterDirNames(chapter.name, chapter.scanlator, chapter.url)
                    .mapNotNull(targetDir::findFile).firstOrNull()
            }
            val desired = targetChapter?.let { chapter ->
                target.downloads.getChapterDirName(chapter.name, chapter.scanlator, chapter.url) +
                    if (from.isFile && name.endsWith(".cbz", ignoreCase = true)) ".cbz" else ""
            } ?: name
            val to = existing ?: copyTree(from, targetDir, desired)
            if (fingerprint(from) != fingerprint(to)) throw TransferException(TransferProblem.Storage)
            copied += from to to
        }
    }

    private fun disjointDirectories(a: UniFile, b: UniFile): Boolean {
        fun distinctPaths(x: String, y: String): Boolean {
            val first = x.trimEnd('/')
            val second = y.trimEnd('/')
            return first != second && !first.startsWith("$second/") && !second.startsWith("$first/")
        }
        val x = a.filePath
        val y = b.filePath
        if (x != null && y != null) {
            return distinctPaths(File(x).canonicalPath, File(y).canonicalPath)
        }
        // ExternalStorageProvider uses hierarchical document ids (volume:path).
        if (a.uri.authority == "com.android.externalstorage.documents" && a.uri.authority == b.uri.authority) {
            return runCatching {
                distinctPaths(DocumentsContract.getDocumentId(a.uri), DocumentsContract.getDocumentId(b.uri))
            }.getOrDefault(false)
        }
        return false
    }

    private fun copyTree(from: UniFile, parent: UniFile, name: String): UniFile {
        parent.findFile(name)?.let {
            if (fingerprint(from) != fingerprint(it)) throw TransferException(TransferProblem.Storage)
            return it
        }
        val temporaryName = ".somyo-transfer-${UUID.randomUUID()}"
        val temporary = if (from.isDirectory) parent.createDirectory(temporaryName) else parent.createFile(temporaryName)
        temporary ?: throw TransferException(TransferProblem.Storage)
        val actualTemporaryName = checkNotNull(temporary.name)
        try {
            if (from.isDirectory) {
                (from.listFiles() ?: throw TransferException(TransferProblem.Storage)).forEach {
                    copyTree(it, temporary, checkNotNull(it.name))
                }
            } else {
                check(from.isFile)
                from.openInputStream().use { input ->
                    temporary.openOutputStream().use { output -> input.copyTo(output) }
                }
            }
            check(fingerprint(from) == fingerprint(temporary))
            check(parent.findFile(name) == null)
            check(temporary.renameTo(name))
            return parent.findFile(name) ?: throw TransferException(TransferProblem.Storage)
        } finally {
            // After rename, never delete the verified final path. Only the temporary name is ours.
            parent.findFile(actualTemporaryName)?.delete()
        }
    }

    private fun fingerprint(file: UniFile): Map<String, String> {
        if (file.isFile) {
            val digest = MessageDigest.getInstance("SHA-256")
            file.openInputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    digest.update(buffer, 0, read)
                }
            }
            return mapOf("" to digest.digest().joinToString("") { "%02x".format(it) })
        }
        check(file.isDirectory)
        return buildMap {
            put("", "directory")
            (file.listFiles() ?: throw TransferException(TransferProblem.Storage)).forEach { child ->
                val name = checkNotNull(child.name)
                fingerprint(child).forEach { (path, hash) -> put("$name/$path", hash) }
            }
        }
    }
}
// KMK <--
