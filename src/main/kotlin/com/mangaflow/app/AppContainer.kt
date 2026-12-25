package com.mangaflow.app

import coil3.SingletonImageLoader
import com.mangaflow.app.data.cache.ReaderFrameCacheManager
import com.mangaflow.app.data.download.ChapterDownloadManager
import com.mangaflow.app.data.local.AppPaths
import com.mangaflow.app.data.local.AppPreferences
import com.mangaflow.app.data.local.MangaDatabase
import com.mangaflow.app.data.network.NetworkModule
import com.mangaflow.app.data.repository.MangaRepository
import com.mangaflow.app.data.source.SourceRegistry
import com.mangaflow.app.data.update.AppUpdateManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class AppContainer(
    onRequestAppExit: () -> Unit
) {
    val preferences = AppPreferences()
    val database = MangaDatabase.getInstance()
    val networkModule = NetworkModule(preferences)
    val sourceRegistry = SourceRegistry(networkModule.okHttpClient)
    val updateManager = AppUpdateManager(
        client = networkModule.okHttpClient,
        onRequestAppExit = onRequestAppExit
    )
    val frameCache = ReaderFrameCacheManager(
        client = networkModule.okHttpClient,
        preferences = preferences,
        imageLoaderProvider = { networkModule.imageLoader }
    )
    val downloadManager = ChapterDownloadManager(
        client = networkModule.okHttpClient,
        sourceRegistry = sourceRegistry,
        downloadDao = database.downloadDao(),
        libraryDao = database.libraryDao(),
        preferences = preferences,
        frameCache = frameCache
    )
    val repository = MangaRepository(
        preferences = preferences,
        sourceRegistry = sourceRegistry,
        downloadManager = downloadManager,
        frameCache = frameCache,
        cookieJar = networkModule.cookieJar,
        okHttpClient = networkModule.okHttpClient,
        libraryDao = database.libraryDao(),
        progressDao = database.progressDao(),
        downloadDao = database.downloadDao()
    )

    init {
        SingletonImageLoader.setSafe { networkModule.imageLoader }
    }

    /**
     * Migrates SQLite database, preferences, cookies, and downloaded chapters to [newDir]
     * without requiring a restart.
     */
    suspend fun relocateDataDirectory(newDir: File): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val oldRoot = AppPaths.dataDir
            val oldDownloads = AppPaths.downloadsDir
            val oldCanonical = oldRoot.canonicalFile
            val targetCanonical = newDir.canonicalFile
            if (oldCanonical == targetCanonical) {
                return@runCatching targetCanonical
            }
            if (targetCanonical.path.startsWith(oldCanonical.path + File.separator)) {
                throw IllegalArgumentException("Нельзя выбрать вложенную папку внутри текущей папки данных.")
            }

            targetCanonical.mkdirs()
            val newDownloads = File(targetCanonical, "manga_downloads")

            // 1. Copy downloaded chapters & offline covers to new location
            if (oldDownloads.exists()) {
                AppPaths.copyDirectoryContents(oldDownloads, newDownloads)
            }

            // 2. Relocate live SQLite database and rewrite stored offline paths
            val newDbFile = File(targetCanonical, "komadrift.db")
            database.relocateTo(
                newDbFile = newDbFile,
                oldDownloadsRoot = oldDownloads,
                newDownloadsRoot = newDownloads
            )

            // 3. Switch pointer & persist preferences + cookies in new location
            AppPaths.setDataDirPointer(targetCanonical)
            preferences.persistCurrentToCurrentPath()
            networkModule.cookieJar.persistToDisk()

            targetCanonical
        }
    }

    fun shutdown() {
        database.close()
    }
}
