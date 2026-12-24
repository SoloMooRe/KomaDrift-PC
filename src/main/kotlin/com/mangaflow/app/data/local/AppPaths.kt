package com.mangaflow.app.data.local

import java.awt.Desktop
import java.io.File

/**
 * Resolves standard Windows/Desktop application directories for KomaDrift PC.
 * Data (SQLite DB, preferences, cookies, offline chapters) lives in %APPDATA%\KomaDriftPC.
 * Cache (images, downloaded update installers) lives in %LOCALAPPDATA%\KomaDriftPC\cache.
 */
object AppPaths {
    val dataDir: File by lazy {
        val appData = System.getenv("APPDATA")?.takeIf { it.isNotBlank() }
        val base = if (appData != null) {
            File(appData, "KomaDriftPC")
        } else {
            File(System.getProperty("user.home"), ".komadrift-pc")
        }
        base.apply { mkdirs() }
    }

    val cacheDir: File by lazy {
        val localAppData = System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }
        val base = if (localAppData != null) {
            File(localAppData, "KomaDriftPC/cache")
        } else {
            File(dataDir, "cache")
        }
        base.apply { mkdirs() }
    }

    val downloadsDir: File
        get() = File(dataDir, "manga_downloads").apply { mkdirs() }

    val imageCacheDir: File
        get() = File(cacheDir, "image_cache").apply { mkdirs() }

    val updatesDir: File
        get() = File(cacheDir, "updates").apply { mkdirs() }

    val databaseFile: File
        get() = File(dataDir, "komadrift.db")

    val prefsFile: File
        get() = File(dataDir, "preferences.json")

    val cookiesFile: File
        get() = File(dataDir, "cookies.json")

    fun openInFileManager(dir: File): Boolean {
        return try {
            dir.mkdirs()
            if (Desktop.isDesktopSupported()) {
                Desktop.getDesktop().open(dir)
                true
            } else {
                false
            }
        } catch (_: Throwable) {
            try {
                ProcessBuilder("explorer.exe", dir.absolutePath).start()
                true
            } catch (_: Throwable) {
                false
            }
        }
    }
}
