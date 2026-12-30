package eu.kanade.tachiyomi.profile

// KMK -->
import android.app.ActivityOptions
import android.content.Intent
import android.os.Build
import android.webkit.CookieManager
import androidx.core.net.toUri
import androidx.test.platform.app.InstrumentationRegistry
import eu.kanade.domain.base.BasePreferences
import eu.kanade.tachiyomi.App
import eu.kanade.tachiyomi.data.backup.BackupDecoder
import eu.kanade.tachiyomi.data.backup.BackupNotifier
import eu.kanade.tachiyomi.data.backup.models.Backup
import eu.kanade.tachiyomi.data.backup.models.BackupChapter
import eu.kanade.tachiyomi.data.backup.models.BackupManga
import eu.kanade.tachiyomi.data.backup.restore.BackupRestorer
import eu.kanade.tachiyomi.data.backup.restore.RestoreOptions
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.data.notification.NotificationReceiver
import eu.kanade.tachiyomi.extension.model.LoadResult
import eu.kanade.tachiyomi.extension.util.ExtensionLoader
import eu.kanade.tachiyomi.ui.main.MainActivity
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.protobuf.ProtoBuf
import mihon.core.migration.Migrator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import tachiyomi.data.Database
import tachiyomi.domain.chapter.interactor.GetChapter
import tachiyomi.domain.download.service.DownloadPreferences
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.source.model.StubSource
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.domain.storage.service.StorageManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.File
import java.nio.file.Files

class ProfileAcceptanceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as App
    private val registry get() = ProfileRuntime.registry
    private val source = ProfileFixtureSource()
    private val testPackage get() = instrumentation.context.packageName
    private val fixtureApk get() = File(instrumentation.context.applicationInfo.sourceDir)
    private val reader get() = Injekt.get<ReaderPreferences>()
    private val downloads get() = Injekt.get<StorageManager>().getDownloadsDirectory()
    private val account get() = source.getSourcePreferences().getString("username", null)
    private val cookies get() = CookieManager.getInstance()

    @Test
    fun profileStartupRecoveryAndPin() {
        val directory = Files.createTempDirectory(app.cacheDir.toPath(), "registry").toFile()
        try {
            val fixture = ProfileRegistry(directory, "Personal")
            val other = fixture.create("Second")
            fixture.select(other.id)
            assertEquals(other, fixture.beginStartup())
            assertEquals(ProfileRegistry.ORIGINAL, fixture.beginStartup().id)

            fixture.select(other.id)
            assertEquals(other, fixture.beginStartup())
            fixture.completeStartup(other.id)
            assertEquals(other, fixture.beginStartup())
            val verifier = ProfilePin.create("1234")
            assertTrue(ProfilePin.matches("1234", verifier))
            assertFalse(ProfilePin.matches("1235", verifier))
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun profileRegistryPublishesManagementChanges() {
        val directory = Files.createTempDirectory(app.cacheDir.toPath(), "grid-registry").toFile()
        try {
            val fixture = ProfileRegistry(directory, "Personal")
            val profile = fixture.create("Manhwa")
            assertEquals(listOf("Personal", "Manhwa"), fixture.state.value.profiles.map { it.name })

            fixture.update(profile.id) { it.copy(name = "Manga") }
            assertEquals("Manga", fixture.state.value.profiles.last().name)
            fixture.setAskOnLaunch(true)
            assertTrue(fixture.state.value.askOnLaunch)
            fixture.update(profile.id) { it.copy(pin = ProfilePin.create("2468")) }
            assertTrue(ProfilePin.matches("2468", checkNotNull(fixture.state.value.profiles.last().pin)))

            fixture.delete(profile.id) { }
            assertEquals(listOf("Personal"), fixture.state.value.profiles.map { it.name })
            assertEquals(fixture.read(), fixture.state.value)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun crossProfileMovePreservesProgressAndDownloads() = runBlocking {
        // Never run against a personal library. It intentionally changes synthetic source membership.
        assumeTrue(
            "Run only on a clean disposable profile acceptance installation",
            ".profilesAcceptance." in app.packageName &&
                InstrumentationRegistry.getArguments().getString("profileTransfer") == "true" &&
                ProfileRuntime.isOriginal && registry.read().profiles.size == 1,
        )
        Migrator.await()
        Injekt.get<BasePreferences>().shownOnboardingFlow.set(true)
        check(ExtensionLoader.installPrivateExtensionFile(app, fixtureApk))
        withTimeout(15_000) {
            while (Injekt.get<SourceManager>().get(source.id) == null) delay(25)
        }
        val root = File(app.getExternalFilesDir(null), "transfer-test").apply { mkdirs() }
        Injekt.get<tachiyomi.domain.storage.service.StoragePreferences>().baseStorageDirectory.set(root.toUri().toString())
        withTimeout(5_000) {
            while (downloads?.uri?.toString()?.contains("transfer-test") != true) delay(25)
        }
        val backup = Backup(
            listOf(
                BackupManga(
                    source = source.id,
                    url = "/transfer-test",
                    title = "Transfer fixture",
                    chapters = listOf(BackupChapter(url = "/transfer-chapter", name = "Chapter 1", bookmark = true, lastPageRead = 7)),
                ),
            ),
        )
        val file = File(app.cacheDir, "transfer-test.tachibk")
        file.writeBytes(Injekt.get<ProtoBuf>().encodeToByteArray(Backup.serializer(), backup))
        BackupRestorer(app, BackupNotifier(app), isSync = false).restore(file.toUri(), RestoreOptions())
        val db = Injekt.get<Database>()
        val original = db.mangasQueries.getMangaByUrlAndSource("/transfer-test", source.id).executeAsOne()
        val targetProfile = registry.create("Transfer target")
        registry.update(targetProfile.id) { it.copy(pin = ProfilePin.create("4321")) }
        val targetPrefs = app.baseContext.getSharedPreferences(
            ProfileRuntime.preferencePrefix(targetProfile.id) + app.packageName + "_preferences",
            0,
        )
        targetPrefs.edit().putString(tachiyomi.core.common.preference.Preference.appStateKey("storage_dir"), root.toUri().toString()).commit()
        val provider = Injekt.get<eu.kanade.tachiyomi.data.download.DownloadProvider>()
        val sourceInstance = checkNotNull(Injekt.get<SourceManager>().get(source.id))
        val sourceDir = provider.getMangaDir(original.title, sourceInstance).getOrThrow()
        val chapterDir = checkNotNull(sourceDir.createDirectory(provider.getChapterDirName("Chapter 1", null, "/transfer-chapter")))
        val fixturePage = checkNotNull(chapterDir.createFile("001.jpg"))
        fixturePage.openOutputStream().use { it.write(byteArrayOf(1, 2, 3, 4)) }

        try {
            ProfileTitleTransfer.prepare(app, listOf(original._id), targetProfile.id, "0000")
            error("Wrong PIN was accepted")
        } catch (e: TransferException) {
            assertEquals(TransferProblem.Pin, e.problem)
        }
        val plan = ProfileTitleTransfer.prepare(app, listOf(original._id), targetProfile.id, "4321")
        assertFalse(plan.titles.single().duplicate)
        val moved = ProfileTitleTransfer.execute(app, plan, emptyMap())
        assertEquals(1, moved.moved)
        assertTrue(moved.failures.isEmpty())
        assertFalse(db.mangasQueries.getMangaById(original._id).executeAsOne().favorite)
        assertFalse(chapterDir.exists())
        ProfileTransferTarget(app, targetProfile.id).use { target ->
            val transferred = target.database.mangasQueries.getMangaByUrlAndSource("/transfer-test", source.id).executeAsOne()
            assertTrue(transferred.favorite)
            val chapter = target.database.chaptersQueries.getChapterByUrlAndMangaId("/transfer-chapter", transferred._id).executeAsOne()
            assertTrue(chapter.bookmark)
            assertEquals(7L, chapter.last_page_read)
            val download = checkNotNull(target.downloads.findChapterDir("Chapter 1", null, "/transfer-chapter", transferred.title, sourceInstance))
            val page = checkNotNull(download.findFile("001.jpg"))
            assertTrue(page.openInputStream().use { it.readBytes().contentEquals(byteArrayOf(1, 2, 3, 4)) })
        }

        // Re-favorite for a synthetic duplicate. A skip and a file conflict must keep the source.
        db.mangasQueries.setTransferLibraryMembership(true, original._id)
        val sourceChapter = db.chaptersQueries.getChapterByUrlAndMangaId("/transfer-chapter", original._id).executeAsOne()
        db.chaptersQueries.mergeTransferProgress(true, false, 11L, sourceChapter._id)
        val readdedDir = checkNotNull(sourceDir.createDirectory(provider.getChapterDirName("Chapter 1", null, "/transfer-chapter")))
        val readdedPage = checkNotNull(readdedDir.createFile("001.jpg"))
        readdedPage.openOutputStream().use { it.write(byteArrayOf(9, 9, 9)) }
        val duplicate = ProfileTitleTransfer.prepare(app, listOf(original._id), targetProfile.id, "4321")
        assertTrue(duplicate.titles.single().duplicate)
        val skipped = ProfileTitleTransfer.execute(app, duplicate, mapOf(original._id to DuplicateTransferChoice.Skip))
        assertEquals(1, skipped.skipped)
        assertTrue(db.mangasQueries.getMangaById(original._id).executeAsOne().favorite)
        val conflict = ProfileTitleTransfer.execute(app, duplicate, mapOf(original._id to DuplicateTransferChoice.Merge))
        assertEquals(1, conflict.failures.size)
        assertTrue(db.mangasQueries.getMangaById(original._id).executeAsOne().favorite)
        assertTrue(readdedPage.openInputStream().use { it.readBytes().contentEquals(byteArrayOf(9, 9, 9)) })

        readdedPage.openOutputStream().use { it.write(byteArrayOf(1, 2, 3, 4)) }
        val merged = ProfileTitleTransfer.execute(app, duplicate, mapOf(original._id to DuplicateTransferChoice.Merge))
        assertEquals(1, merged.moved)
        assertTrue(merged.failures.isEmpty())
        assertFalse(db.mangasQueries.getMangaById(original._id).executeAsOne().favorite)
        ProfileTransferTarget(app, targetProfile.id).use { target ->
            val transferred = target.database.mangasQueries.getMangaByUrlAndSource("/transfer-test", source.id).executeAsOne()
            val chapter = target.database.chaptersQueries.getChapterByUrlAndMangaId("/transfer-chapter", transferred._id).executeAsOne()
            assertTrue(chapter.read)
            assertTrue(chapter.bookmark)
            assertEquals(11L, chapter.last_page_read)
        }
    }

    @Test
    fun qaMultiTitleTransferAndReader() = runBlocking {
        assumeTrue(
            ".profilesAcceptance." in app.packageName &&
                InstrumentationRegistry.getArguments().getString("profileTransfer") == "true" &&
                ProfileRuntime.isOriginal && registry.read().profiles.size == 1,
        )
        Migrator.await()
        Injekt.get<BasePreferences>().shownOnboardingFlow.set(true)
        check(ExtensionLoader.installPrivateExtensionFile(app, fixtureApk))
        withTimeout(15_000) {
            while (Injekt.get<SourceManager>().get(source.id) == null) delay(25)
        }
        val root = File(app.getExternalFilesDir(null), "matrix-transfer").apply { mkdirs() }
        Injekt.get<tachiyomi.domain.storage.service.StoragePreferences>().baseStorageDirectory.set(root.toUri().toString())
        withTimeout(5_000) {
            while (downloads?.uri?.toString()?.contains("matrix-transfer") != true) delay(25)
        }
        val backup = Backup(
            (1..3).map { n ->
                BackupManga(
                    source = source.id,
                    url = "/matrix-$n",
                    title = "Matrix fixture $n",
                    chapters = listOf(BackupChapter(url = "/matrix-chapter", name = "Chapter 1", bookmark = true)),
                )
            },
        )
        val file = File(app.cacheDir, "matrix-transfer.tachibk")
        file.writeBytes(Injekt.get<ProtoBuf>().encodeToByteArray(Backup.serializer(), backup))
        BackupRestorer(app, BackupNotifier(app), isSync = false).restore(file.toUri(), RestoreOptions())
        val db = Injekt.get<Database>()
        val mangas = (1..3).map { db.mangasQueries.getMangaByUrlAndSource("/matrix-$it", source.id).executeAsOne() }
        val provider = Injekt.get<eu.kanade.tachiyomi.data.download.DownloadProvider>()
        val extension = checkNotNull(Injekt.get<SourceManager>().get(source.id))
        val manga = mangas.first()
        val chapter = db.chaptersQueries.getChapterByUrlAndMangaId("/matrix-chapter", manga._id).executeAsOne()
        val mangaDir = provider.getMangaDir(manga.title, extension).getOrThrow()
        val chapterDir = checkNotNull(mangaDir.createDirectory(provider.getChapterDirName("Chapter 1", null, "/matrix-chapter")))
        repeat(3) { n ->
            val bitmap = android.graphics.Bitmap.createBitmap(400, 600, android.graphics.Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(listOf(android.graphics.Color.RED, android.graphics.Color.GREEN, android.graphics.Color.BLUE)[n])
            val page = checkNotNull(chapterDir.createFile("00${n + 1}.png"))
            page.openOutputStream().use { assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)) }
            bitmap.recycle()
        }
        reader.showNavigationOverlayNewUser.set(false)
        reader.showNavigationOverlayOnStart.set(false)
        val monitor = instrumentation.addMonitor(eu.kanade.tachiyomi.ui.reader.ReaderActivity::class.java.name, null, false)
        try {
            app.startActivity(
                eu.kanade.tachiyomi.ui.reader.ReaderActivity.newIntent(app, manga._id, chapter._id)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            val activity = checkNotNull(instrumentation.waitForMonitorWithTimeout(monitor, 15_000))
            // Verify the actual page pixels, not just a launched Activity or screenshot of the tutorial.
            suspend fun capturePage(color: Int, name: String) {
                var lastMatch = 0
                try {
                    withTimeout(15_000) {
                        while (true) {
                            assertFalse(activity.isFinishing)
                            // Verify a substantial area of actual rendered pixels; old Android's
                            // UiAutomation screenshot can place the physical viewport in a larger canvas.
                            val screenshot = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
                            var matches = 0
                            repeat(32) { y ->
                                repeat(32) { x ->
                                    val pixel = screenshot.getPixel(
                                        (2 * x + 1) * screenshot.width / 64,
                                        (2 * y + 1) * screenshot.height / 64,
                                    )
                                    val expected = when (color) {
                                        android.graphics.Color.RED -> android.graphics.Color.red(pixel) > 200 &&
                                            android.graphics.Color.green(pixel) < 50 && android.graphics.Color.blue(pixel) < 50
                                        android.graphics.Color.GREEN -> android.graphics.Color.green(pixel) > 200 &&
                                            android.graphics.Color.red(pixel) < 50 && android.graphics.Color.blue(pixel) < 50
                                        else -> false
                                    }
                                    if (expected) matches++
                                }
                            }
                            lastMatch = matches
                            // Five percent of the capture must contain the distinctive fixture color,
                            // not just an isolated pixel or a successfully opened Activity.
                            if (matches >= 52) {
                                println("Reader pixel evidence $name: $matches of 1024 samples")
                                File(app.filesDir, name).outputStream().use {
                                    assertTrue(screenshot.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
                                }
                                screenshot.recycle()
                                break
                            }
                            screenshot.recycle()
                            delay(200)
                        }
                    }
                } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                    // Save the live failure frame before the instrumentation runner closes the Activity.
                    println("Reader pixel timeout $name: $lastMatch of 1024 samples")
                    instrumentation.uiAutomation.takeScreenshot()?.let { screenshot ->
                        File(app.filesDir, "last-$name").outputStream().use {
                            screenshot.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                        }
                        screenshot.recycle()
                    }
                    throw e
                }
            }
            capturePage(android.graphics.Color.RED, "qa-reader.png")
            // Use the laid-out logical view for the real tap, not screenshot coordinates;
            // a quarter-width tap hits the left navigation zone within a letterboxed page.
            var tapX = 0
            var tapY = 0
            instrumentation.runOnMainSync {
                val view = activity.window.decorView
                tapX = view.width / 4
                tapY = view.height / 2
            }
            check(tapX > 0 && tapY > 0)
            println("Reader page turn tap: $tapX,$tapY")
            android.os.ParcelFileDescriptor.AutoCloseInputStream(
                instrumentation.uiAutomation.executeShellCommand("input tap $tapX $tapY"),
            ).use { it.readBytes() }
            capturePage(android.graphics.Color.GREEN, "qa-reader-page-turn.png")
            instrumentation.runOnMainSync { activity.finish() }
            delay(1_000)
        } finally {
            instrumentation.removeMonitor(monitor)
        }

        val target = registry.create("Matrix destination")
        val targetPrefs = app.baseContext.getSharedPreferences(
            ProfileRuntime.preferencePrefix(target.id) + app.packageName + "_preferences",
            0,
        )
        targetPrefs.edit().putString(tachiyomi.core.common.preference.Preference.appStateKey("storage_dir"), root.toUri().toString()).commit()
        val first = ProfileTitleTransfer.prepare(app, listOf(manga._id), target.id, "")
        assertEquals(1, ProfileTitleTransfer.execute(app, first, emptyMap()).moved)
        db.mangasQueries.setTransferLibraryMembership(true, manga._id)
        val plan = ProfileTitleTransfer.prepare(app, mangas.map { it._id } + manga._id, target.id, "")
        assertEquals(3, plan.titles.size)
        assertEquals(1, plan.titles.count { it.duplicate })
        val result = ProfileTitleTransfer.execute(app, plan, mapOf(manga._id to DuplicateTransferChoice.Skip))
        assertEquals(2, result.moved)
        assertEquals(1, result.skipped)
        assertTrue(result.failures.isEmpty())
        assertTrue(db.mangasQueries.getMangaById(manga._id).executeAsOne().favorite)
        assertTrue(mangas.drop(1).all { !db.mangasQueries.getMangaById(it._id).executeAsOne().favorite })
        ProfileTransferTarget(app, target.id).use { destination ->
            assertEquals(3, destination.database.mangasQueries.getFavorites().executeAsList().size)
            mangas.forEach { sourceManga ->
                val copied = destination.database.mangasQueries.getMangaByUrlAndSource(sourceManga.url, source.id).executeAsOne()
                assertTrue(destination.database.chaptersQueries.getChapterByUrlAndMangaId("/matrix-chapter", copied._id).executeAsOne().bookmark)
            }
        }
    }

    // The host runs these phases in separate app processes on a disposable installation.
    @Test
    fun crossProfileMoveWithUnavailableSources() = runBlocking {
        assumeTrue(
            "Run only on a clean disposable profile acceptance installation",
            ".profilesAcceptance." in app.packageName &&
                InstrumentationRegistry.getArguments().getString("profileTransfer") == "true" &&
                ProfileRuntime.isOriginal && registry.read().profiles.size == 1,
        )
        Migrator.await()
        Injekt.get<BasePreferences>().shownOnboardingFlow.set(true)
        val manager = Injekt.get<SourceManager>()
        val savedSource = StubSource(817000000001L, "en", "Unavailable fixture")
        val unknownSource = StubSource(817000000002L, "", "")
        assertNull(manager.get(savedSource.id))
        assertNull(manager.get(unknownSource.id))
        val root = File(app.getExternalFilesDir(null), "unavailable-transfer-test").apply { mkdirs() }
        Injekt.get<tachiyomi.domain.storage.service.StoragePreferences>().baseStorageDirectory.set(root.toUri().toString())
        withTimeout(5_000) {
            while (downloads?.uri?.toString()?.contains("unavailable-transfer-test") != true) delay(25)
        }
        val titles = listOf("Saved source", "Metadata only", "Numeric stub download", "Ambiguous folder")
        val sourceIds = listOf(savedSource.id, unknownSource.id, unknownSource.id, unknownSource.id)
        val backup = Backup(
            titles.mapIndexed { index, title ->
                BackupManga(
                    source = sourceIds[index],
                    url = "/unavailable-$index",
                    title = title,
                    author = "Fixture author",
                    chapters = listOf(
                        BackupChapter(
                            url = "/chapter-$index",
                            name = "Chapter 1",
                            bookmark = true,
                            lastPageRead = 7,
                        ),
                    ),
                )
            },
        )
        val file = File(app.cacheDir, "unavailable-transfer.tachibk")
        file.writeBytes(Injekt.get<ProtoBuf>().encodeToByteArray(Backup.serializer(), backup))
        BackupRestorer(app, BackupNotifier(app), isSync = false).restore(file.toUri(), RestoreOptions())
        val db = Injekt.get<Database>()
        db.sourcesQueries.upsert(savedSource.id, savedSource.lang, savedSource.name)
        val originals = titles.indices.map { index ->
            db.mangasQueries.getMangaByUrlAndSource("/unavailable-$index", sourceIds[index]).executeAsOne()
        }
        assertTrue(originals.all { it.favorite })
        val profile = registry.create("Unavailable target")
        registry.update(profile.id) { it.copy(pin = ProfilePin.create("4321")) }
        app.baseContext.getSharedPreferences(
            ProfileRuntime.preferencePrefix(profile.id) + app.packageName + "_preferences",
            0,
        ).edit().putString(
            tachiyomi.core.common.preference.Preference.appStateKey("storage_dir"),
            root.toUri().toString(),
        ).commit()

        // The destination can have a known, newer name for the unavailable source.
        val destinationSource = savedSource.copy(name = "Renamed unavailable fixture")
        ProfileTransferTarget(app, profile.id).use { target ->
            target.database.sourcesQueries.upsert(destinationSource.id, destinationSource.lang, destinationSource.name)
        }
        val provider = Injekt.get<eu.kanade.tachiyomi.data.download.DownloadProvider>()
        val bytes = byteArrayOf(1, 9, 2, 8)
        fun seedDownload(index: Int, stub: StubSource): com.hippo.unifile.UniFile {
            val dir = provider.getMangaDir(titles[index], stub).getOrThrow()
            val chapter = checkNotNull(dir.createDirectory(provider.getChapterDirName("Chapter 1", null, "/chapter-$index")))
            checkNotNull(chapter.createFile("001.jpg")).openOutputStream().use { it.write(bytes) }
            return chapter
        }

        val savedDownload = seedDownload(0, savedSource)
        val numericDownload = seedDownload(2, unknownSource)
        val ambiguousDir = checkNotNull(
            checkNotNull(downloads?.createDirectory("Unidentified extension (EN)"))
                .createDirectory(provider.getMangaDirName(titles[3])),
        )
        val ambiguousPage = checkNotNull(ambiguousDir.createFile("001.jpg"))
        ambiguousPage.openOutputStream().use { it.write(bytes) }

        val plan = ProfileTitleTransfer.prepare(app, originals.map { it._id }, profile.id, "4321")
        val result = ProfileTitleTransfer.execute(app, plan, emptyMap())
        assertEquals(3, result.moved)
        assertEquals(1, result.failures.size)
        assertEquals(originals[3]._id, result.failures.single().title.id)
        assertEquals(TransferProblem.Storage, result.failures.single().problem)
        assertTrue(db.mangasQueries.getMangaById(originals[3]._id).executeAsOne().favorite)
        assertTrue(ambiguousPage.openInputStream().use { it.readBytes().contentEquals(bytes) })
        assertFalse(savedDownload.exists())
        assertFalse(numericDownload.exists())
        assertNull(manager.get(savedSource.id))
        assertNull(manager.get(unknownSource.id))
        ProfileTransferTarget(app, profile.id).use { target ->
            val persisted = target.database.sourcesQueries.findOne(savedSource.id).executeAsOne()
            assertEquals(destinationSource.name, persisted.name)
            for (index in 0..2) {
                assertFalse(db.mangasQueries.getMangaById(originals[index]._id).executeAsOne().favorite)
                val manga = target.database.mangasQueries.getMangaByUrlAndSource("/unavailable-$index", sourceIds[index]).executeAsOne()
                assertTrue(manga.favorite)
                assertEquals("Fixture author", manga.author)
                val chapter = target.database.chaptersQueries.getChapterByUrlAndMangaId("/chapter-$index", manga._id).executeAsOne()
                assertTrue(chapter.bookmark)
                assertEquals(7L, chapter.last_page_read)
                val stub = if (index == 0) destinationSource else unknownSource
                val download = target.downloads.findChapterDir(chapter.name, chapter.scanlator, chapter.url, manga.title, stub)
                if (index == 1) {
                    assertNull(download)
                } else {
                    val page = checkNotNull(checkNotNull(download).findFile("001.jpg"))
                    assertTrue(page.openInputStream().use { it.readBytes().contentEquals(bytes) })
                }
            }
            assertNull(target.database.mangasQueries.getMangaByUrlAndSource("/unavailable-3", unknownSource.id).executeAsOneOrNull())
        }
    }

    // The host runs these phases in separate app processes on a disposable installation.
    @Test
    fun isolatedProfileData() = runBlocking {
        val phase = InstrumentationRegistry.getArguments().getString("profilePhase")
        assumeTrue("Run only against the disposable acceptance application ID", phase != null && ".profilesAcceptance." in app.packageName)
        Migrator.await()
        Injekt.get<BasePreferences>().shownOnboardingFlow.set(true)
        when (phase) {
            "seedOriginal" -> {
                assertTrue(ProfileRuntime.isOriginal)
                assertEquals("tachiyomi.db", app.getDatabasePath("tachiyomi.db").name)
                // The original profile keeps the pre-profile settings and paths.
                app.baseContext.getSharedPreferences("source_${source.id}", 0).edit().putString("username", "alice").commit()
                assertEquals("alice", account)
                reader.showPageNumber.set(false)
                restore(3)
                assertEquals(3L, progress())
                ExtensionLoader.hideSharedExtension(app, testPackage)
                assertTrue(ExtensionLoader.installPrivateExtensionFile(app, fixtureApk))
                assertTrue(ExtensionLoader.loadExtensionFromPkgName(app, testPackage) is LoadResult.Success)
                cookies.setCookie(COOKIE_URL, "session=original; Max-Age=3600")
                cookies.flush()
                val root = File(app.getExternalFilesDir(null), "profile-test-legacy").apply { mkdirs() }
                val storage = Injekt.get<tachiyomi.domain.storage.service.StoragePreferences>()
                storage.baseStorageDirectory.set(root.toUri().toString())
                withTimeout(5_000) {
                    while (downloads?.uri?.toString()?.contains("profile-test-legacy") != true) delay(25)
                }
                val manga = checkNotNull(Injekt.get<GetManga>().await("/profile-test", source.id))
                val chapter = checkNotNull(Injekt.get<GetChapter>().await("/chapter", manga.id))
                withTimeout(10_000) {
                    while (Injekt.get<SourceManager>().get(source.id) == null) delay(25)
                    Injekt.get<DownloadPreferences>().downloadOnlyOverWifi.set(false)
                    Injekt.get<DownloadManager>().downloadChapters(manga, listOf(chapter), autoStart = false)
                    while (Injekt.get<DownloadManager>().queueState.value.isEmpty()) delay(25)
                }
                app.flushProfilePreferences()
                val other = registry.create("Acceptance second")
                registry.select(other.id)
            }
            "seedOther" -> {
                assertFalse(ProfileRuntime.isOriginal)
                registry.completeStartup(ProfileRuntime.id)
                assertNull(progress())
                assertNull(account)
                assertNull(cookies.getCookie(COOKIE_URL))
                assertTrue(reader.showPageNumber.get())
                assertNull(ExtensionLoader.getExtensionPackageInfoFromPkgName(app, testPackage))
                assertTrue(ExtensionLoader.installPrivateExtensionFile(app, fixtureApk))
                assertTrue(ExtensionLoader.loadExtensionFromPkgName(app, testPackage) is LoadResult.Success)
                ExtensionLoader.uninstallPrivateExtension(app, testPackage)
                assertNull(ExtensionLoader.getExtensionPackageInfoFromPkgName(app, testPackage))
                source.getSourcePreferences().edit().putString("username", "bob").commit()
                assertEquals("bob", account)
                cookies.setCookie(COOKIE_URL, "session=other; Max-Age=3600")
                cookies.flush()
                restore(11)
                assertEquals(11L, progress())
                assertFalse(ProfileRuntime.ownsWork(setOf("somyo-profile:original")))
                assertTrue(ProfileRuntime.ownsWork(setOf(ProfileRuntime.workTag)))
                assertTrue(downloads!!.uri.toString().contains(ProfileRuntime.id))
                registry.select(ProfileRegistry.ORIGINAL)
            }
            "verifyOriginal" -> {
                assertTrue(ProfileRuntime.isOriginal)
                registry.completeStartup(ProfileRuntime.id)
                assertEquals(3L, progress())
                assertFalse(reader.showPageNumber.get())
                assertEquals("alice", account)
                assertEquals("session=original", cookies.getCookie(COOKIE_URL))
                assertTrue(ExtensionLoader.loadExtensionFromPkgName(app, testPackage) is LoadResult.Success)
                assertTrue(checkNotNull(downloads).uri.toString().contains("profile-test-legacy"))
                registry.select(registry.read().profiles.single { !it.isOriginal }.id)
            }
            "verifyOther" -> {
                registry.completeStartup(ProfileRuntime.id)
                assertEquals(11L, progress())
                assertEquals("bob", account)
                assertEquals("session=other", cookies.getCookie(COOKIE_URL))
                assertTrue(reader.showPageNumber.get())
                registry.update(ProfileRuntime.id) { it.copy(pin = ProfilePin.create("2468")) }
                registry.select(ProfileRegistry.ORIGINAL)
            }
            "verifySwitchDuringDownload" -> {
                assertFalse(ProfileRuntime.isOriginal)
                assertTrue(ProfileRuntime.locked)
                assertFalse(source.getSourcePreferences().getBoolean("started_download", false))
                assertTrue(Injekt.get<DownloadManager>().queueState.value.isEmpty())
                assertTrue(downloads!!.listFiles().orEmpty().none { it.isDirectory })
                assertEquals(11L, progress())
                verifyLockedEntryPoints()
                registry.select(ProfileRegistry.ORIGINAL)
            }
            "deleteOther" -> {
                assertTrue(ProfileRuntime.isOriginal)
                registry.completeStartup(ProfileRuntime.id)
                assertTrue(source.getSourcePreferences().getBoolean("started_download", false))
                withTimeout(5_000) {
                    while (Injekt.get<DownloadManager>().queueState.value.isEmpty()) delay(25)
                }
                val other = registry.read().profiles.single { !it.isOriginal }
                registry.delete(other.id) { app.deleteProfileData(other.id) }
                assertEquals(1, registry.read().profiles.size)
                assertEquals(3L, progress())
                assertEquals("alice", account)
                assertNotNull(ExtensionLoader.getExtensionPackageInfoFromPkgName(app, testPackage))
                assertFalse(File(app.filesDir, "profiles/${other.id}").exists())
            }
            "prepareExternalBackup" -> {
                assertTrue(ProfileRuntime.isOriginal)
                assertEquals(1, favoriteCount())
                val profile = registry.create(EXTERNAL_BACKUP_PROFILE)
                registry.select(profile.id)
            }
            "restoreExternalBackup" -> {
                assertFalse(ProfileRuntime.isOriginal)
                assertEquals(0, favoriteCount())
                registry.completeStartup(ProfileRuntime.id)
                val input = File(app.baseContext.cacheDir, "provided-profile-test.tachibk")
                val decoded = BackupDecoder(app).decode(input.toUri())
                // Keep only library records, excluding tracker links and archived account or app settings.
                val library = Backup(decoded.backupManga.onEach { it.tracking = emptyList() }, decoded.backupCategories)
                val sanitized = File(app.cacheDir, "provided-library.tachibk")
                try {
                    sanitized.writeBytes(Injekt.get<ProtoBuf>().encodeToByteArray(Backup.serializer(), library))
                    BackupRestorer(app, BackupNotifier(app), isSync = false).restore(
                        sanitized.toUri(),
                        RestoreOptions(appSettings = false, extensionStores = false, sourceSettings = false, savedSearchesFeeds = false),
                    )
                    val restored = favoriteCount()
                    assertTrue(restored > 0)
                    println("Restored $restored favorites in the temporary profile")
                } finally {
                    sanitized.delete()
                    input.delete()
                }
                registry.select(ProfileRegistry.ORIGINAL)
            }
            "verifyExternalBackup" -> {
                assertTrue(ProfileRuntime.isOriginal)
                registry.completeStartup(ProfileRuntime.id)
                assertEquals(1, favoriteCount())
                assertEquals(3L, progress())
                assertEquals("alice", account)
                assertFalse(reader.showPageNumber.get())
                val profile = registry.read().profiles.single { it.name == EXTERNAL_BACKUP_PROFILE }
                registry.delete(profile.id) { app.deleteProfileData(profile.id) }
            }
            else -> error("Unknown profile acceptance phase")
        }
    }

    private suspend fun verifyLockedEntryPoints() {
        val manga = checkNotNull(Injekt.get<GetManga>().await("/profile-test", source.id))
        val chapter = checkNotNull(Injekt.get<GetChapter>().await("/chapter", manga.id))

        expectProfileUnlock {
            app.startActivity(
                Intent(Intent.ACTION_VIEW, "mihon://extension-store".toUri(), app, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
        expectProfileUnlock {
            val notification = NotificationReceiver.openChapterPendingActivity(app, manga, chapter)
            val options = ActivityOptions.makeBasic()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                options.pendingIntentBackgroundActivityStartMode = ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                notification.send(options.toBundle())
            } else {
                notification.send()
            }
        }
    }

    private fun expectProfileUnlock(launch: () -> Unit) {
        val monitor = instrumentation.addMonitor(ProfileUnlockActivity::class.java.name, null, false)
        try {
            launch()
            assertNotNull(instrumentation.waitForMonitorWithTimeout(monitor, 10_000))
            assertTrue(ProfileRuntime.locked)
        } finally {
            instrumentation.removeMonitor(monitor)
        }
    }

    private suspend fun restore(page: Long) {
        val backup = Backup(
            listOf(
                BackupManga(
                    source = source.id,
                    url = "/profile-test",
                    title = "Profile Test",
                    chapters = listOf(BackupChapter(url = "/chapter", name = "Chapter", lastPageRead = page)),
                ),
            ),
        )
        val file = File(app.cacheDir, "profiles-test.tachibk")
        file.writeBytes(Injekt.get<ProtoBuf>().encodeToByteArray(Backup.serializer(), backup))
        BackupRestorer(app, BackupNotifier(app), isSync = false).restore(file.toUri(), RestoreOptions())
    }

    private fun favoriteCount(): Int = Injekt.get<Database>().mangasQueries.getFavorites().executeAsList().size

    private fun progress(): Long? {
        val database = Injekt.get<Database>()
        val manga = database.mangasQueries.getMangaByUrlAndSource("/profile-test", source.id).executeAsOneOrNull() ?: return null
        return database.chaptersQueries.getChapterByUrlAndMangaId("/chapter", manga._id).executeAsOne().last_page_read
    }

    private companion object {
        const val EXTERNAL_BACKUP_PROFILE = "External backup check"
        const val COOKIE_URL = "https://profiles-test.example"
    }
}
// KMK <--
