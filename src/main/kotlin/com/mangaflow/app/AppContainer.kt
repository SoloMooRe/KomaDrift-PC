package com.mangaflow.app

import coil3.SingletonImageLoader
import com.mangaflow.app.data.download.ChapterDownloadManager
import com.mangaflow.app.data.local.AppPreferences
import com.mangaflow.app.data.local.MangaDatabase
import com.mangaflow.app.data.network.NetworkModule
import com.mangaflow.app.data.repository.MangaRepository
import com.mangaflow.app.data.source.SourceRegistry
import com.mangaflow.app.data.update.AppUpdateManager

class AppContainer(
    onRequestAppExit: () -> Unit
) {
    val preferences = AppPreferences()
    val database = MangaDatabase.getInstance()
    val networkModule = NetworkModule(preferences)
    val sourceRegistry = SourceRegistry(networkModule.okHttpClient)
    val updateManager = AppUpdateManager(
        client = networkModule.okHttpClient,
        preferences = preferences,
        onRequestAppExit = onRequestAppExit
    )
    val downloadManager = ChapterDownloadManager(
        client = networkModule.okHttpClient,
        sourceRegistry = sourceRegistry,
        downloadDao = database.downloadDao(),
        libraryDao = database.libraryDao(),
        preferences = preferences
    )
    val repository = MangaRepository(
        preferences = preferences,
        sourceRegistry = sourceRegistry,
        downloadManager = downloadManager,
        cookieJar = networkModule.cookieJar,
        libraryDao = database.libraryDao(),
        progressDao = database.progressDao(),
        downloadDao = database.downloadDao()
    )

    init {
        SingletonImageLoader.setSafe { networkModule.imageLoader }
    }

    fun shutdown() {
        database.close()
    }
}
