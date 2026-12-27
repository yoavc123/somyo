package eu.kanade.tachiyomi.profile

// KMK -->
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import app.cash.sqldelight.db.SqlDriver
import com.eygraber.sqldelight.androidx.driver.AndroidxSqliteConfiguration
import com.eygraber.sqldelight.androidx.driver.AndroidxSqliteConnectionFactory
import com.eygraber.sqldelight.androidx.driver.AndroidxSqliteDatabaseType
import com.eygraber.sqldelight.androidx.driver.AndroidxSqliteDriver
import com.eygraber.sqldelight.androidx.driver.DefaultAndroidxSqliteConnectionFactory
import eu.kanade.tachiyomi.App
import eu.kanade.tachiyomi.core.security.SecurityPreferences
import eu.kanade.tachiyomi.data.download.DownloadProvider
import mihon.core.archive.CbzCrypto
import net.zetetic.database.sqlcipher.driver.SQLCipherDriver
import tachiyomi.core.common.preference.AndroidPreferenceStore
import tachiyomi.core.common.storage.AndroidStorageFolderProvider
import tachiyomi.data.Chapters
import tachiyomi.data.Database
import tachiyomi.data.DateColumnAdapter
import tachiyomi.data.History
import tachiyomi.data.Mangas
import tachiyomi.data.MemoColumnAdapter
import tachiyomi.data.StringListColumnAdapter
import tachiyomi.data.UpdateStrategyColumnAdapter
import tachiyomi.domain.download.service.DownloadPreferences
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.storage.service.StorageManager
import tachiyomi.domain.storage.service.StoragePreferences
import java.io.Closeable
import java.io.File

/**
 * A narrow, explicitly namespaced connection to an inactive profile.
 * Never rebind Injekt, the active profile, WorkManager, or WebView.
 * Only construct after destination PIN authentication.
 */
internal class ProfileTransferTarget(app: App, id: String) : Closeable {
    private val context = object : ContextWrapper(app.baseContext) {
        private fun namespaced(name: String): String = if (id == ProfileRegistry.ORIGINAL) {
            name
        } else {
            ProfileRuntime.preferencePrefix(id) + name
        }

        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
            return baseContext.getSharedPreferences(namespaced(name), mode)
        }

        override fun getDatabasePath(name: String): File = baseContext.getDatabasePath(namespaced(name))
    }
    private val preferences = AndroidPreferenceStore(context)
    val security = SecurityPreferences(preferences)
    private val encrypted = security.encryptDatabase.get()
    private val driver: SqlDriver = AndroidxSqliteDriver(
        connectionFactory = if (encrypted) {
            System.loadLibrary("sqlcipher")
            DefaultAndroidxSqliteConnectionFactory(
                SQLCipherDriver(CbzCrypto.decryptProfileSqlPassword(security.sqlPassword.get()), null, null),
            )
        } else {
            object : AndroidxSqliteConnectionFactory {
                override val driver: SQLiteDriver = BundledSQLiteDriver()

                override fun createConnection(name: String): SQLiteConnection = driver.open(name).apply {
                    execSQL("PRAGMA busy_timeout = 3000")
                }
            }
        },
        // The Context overload resolves applicationContext, which belongs to the active profile.
        databaseType = AndroidxSqliteDatabaseType.FileProvider {
            val name = if (encrypted) CbzCrypto.DATABASE_NAME else "tachiyomi.db"
            context.getDatabasePath(name).absolutePath
        },
        schema = Database.Schema,
        configuration = AndroidxSqliteConfiguration(isForeignKeyConstraintsEnabled = true),
    )
    val database = Database(
        driver = driver,
        historyAdapter = History.Adapter(last_readAdapter = DateColumnAdapter),
        mangasAdapter = Mangas.Adapter(
            genreAdapter = StringListColumnAdapter,
            update_strategyAdapter = UpdateStrategyColumnAdapter,
            memoAdapter = MemoColumnAdapter,
        ),
        chaptersAdapter = Chapters.Adapter(memoAdapter = MemoColumnAdapter),
    )
    val storage = StorageManager(
        context,
        StoragePreferences(AndroidStorageFolderProvider(context), preferences),
        id.takeUnless { it == ProfileRegistry.ORIGINAL }?.let { "profile_$it" },
    )
    val downloads = DownloadProvider(
        context,
        storage,
        LibraryPreferences(preferences),
        DownloadPreferences(preferences),
    )

    override fun close() {
        storage.close()
        driver.close()
    }
}
// KMK <--
