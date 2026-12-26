package com.mangaflow.app.data.local

import com.google.gson.GsonBuilder
import com.mangaflow.app.data.model.MangaLanguage
import com.mangaflow.app.data.model.NovelTheme
import com.mangaflow.app.data.model.ReaderMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

enum class LibraryViewMode(val key: String, val labelRu: String) {
    LIST("list", "Список"),
    GRID("grid", "Плитка");

    companion object {
        fun fromKey(key: String?): LibraryViewMode =
            entries.firstOrNull { it.key == key } ?: LIST
    }
}

data class SourceAuthState(
    val isLoggedIn: Boolean = false,
    val username: String = "",
    val bearerToken: String = ""
)

data class PreferredTitleSource(
    val sourceId: String = "",
    val sourceName: String = "",
    val mangaId: String = "",
    val title: String = "",
    val altTitle: String = "",
    val coverUrl: String = "",
    val languageCode: String = "ru",
    val contentTypeKey: String = "manga",
    val extraRef: String = ""
)

private data class PersistedPrefs(
    val enabledSources: Set<String>? = null,
    val language: String = MangaLanguage.ALL.code,
    val ranobeLanguage: String = MangaLanguage.ALL.code,
    val readerMode: String = ReaderMode.VERTICAL.key,
    val autoSwitchMangaManhwa: Boolean = false,
    val v4SenkuroComxMigrated: Boolean = false,
    val v5WebOfComicsMigrated: Boolean = false,
    val readerDarkTheme: Boolean = true,
    val readerBrightness: Float = 1.0f,
    val readerPageWidthPercent: Int = 72,
    val readerImageZoom: Float = 1.0f,
    val readerDisableSmoothing: Boolean = false,
    val browserUserAgent: String = "",
    val imageServers: Map<String, String> = emptyMap(),
    val novelFontSize: Int = 18,
    val novelTheme: String = NovelTheme.DARK.key,
    val offlineOnly: Boolean = false,
    val darkTheme: Boolean = true,
    val autoCheckUpdates: Boolean = true,
    val disableAutoTracking: Boolean = false,
    val autoDownloadOnRead: Boolean = false,
    val lastCacheCleanupAt: Long = 0L,
    val libraryViewMode: String = LibraryViewMode.LIST.key,
    val authStates: Map<String, SourceAuthState> = emptyMap(),
    val preferredTitleSources: Map<String, PreferredTitleSource> = emptyMap(),
    val windowWidth: Int = 1280,
    val windowHeight: Int = 820,
    val windowMaximized: Boolean = false
)

class AppPreferences(
    private val fileProvider: () -> File = { AppPaths.prefsFile }
) {
    private val gson = GsonBuilder().setPrettyPrinting().create()
    private val lock = Any()

    private val defaultEnabledMangaSources = setOf(
        "mangalib",
        "remanga",
        "senkuro",
        "webofcomics",
        "mangabuff",
        "readmanga",
        "seimanga",
        "selfmanga",
        "hentailib",
        "mangadex",
        "weebcentral",
        "mangapill"
    )

    private val defaultEnabledRanobeSources = setOf(
        "ranobelib",
        "librebook",
        "selflib",
        "freewebnovel",
        "novelbin"
    )

    private val allKnownSourceIds = listOf(
        "mangalib", "hentailib", "slashlib", "remanga", "senkuro", "webofcomics", "mangabuff",
        "readmanga", "seimanga", "selfmanga", "mintmanga",
        "mangadex", "weebcentral", "mangapill",
        "ranobelib", "librebook", "selflib", "freewebnovel", "novelbin"
    )

    private var current: PersistedPrefs = loadFromDisk()

    private val _enabledSources = MutableStateFlow(loadInitialEnabledSources())
    val enabledSources: StateFlow<Set<String>> = _enabledSources.asStateFlow()

    private fun loadInitialEnabledSources(): Set<String> {
        val stored = current.enabledSources?.toMutableSet()
        if (stored == null) {
            val defaults = defaultEnabledMangaSources + defaultEnabledRanobeSources
            update { it.copy(enabledSources = defaults, v4SenkuroComxMigrated = true, v5WebOfComicsMigrated = true) }
            return defaults
        }
        var changed = false
        if (stored.remove("comx")) {
            changed = true
        }
        if (!current.v4SenkuroComxMigrated) {
            stored.add("senkuro")
            changed = true
        }
        if (!current.v5WebOfComicsMigrated) {
            stored.add("webofcomics")
            changed = true
        }
        if (changed) {
            update {
                it.copy(
                    enabledSources = stored,
                    v4SenkuroComxMigrated = true,
                    v5WebOfComicsMigrated = true
                )
            }
        }
        return stored.toSet()
    }

    private val _selectedLanguage = MutableStateFlow(
        MangaLanguage.entries.firstOrNull { it.code == current.language } ?: MangaLanguage.ALL
    )
    val selectedLanguage: StateFlow<MangaLanguage> = _selectedLanguage.asStateFlow()

    private val _ranobeLanguage = MutableStateFlow(
        MangaLanguage.entries.firstOrNull { it.code == current.ranobeLanguage } ?: MangaLanguage.ALL
    )
    val ranobeLanguage: StateFlow<MangaLanguage> = _ranobeLanguage.asStateFlow()

    private val _readerMode = MutableStateFlow(ReaderMode.fromKey(current.readerMode))
    val readerMode: StateFlow<ReaderMode> = _readerMode.asStateFlow()

    private val _autoSwitchMangaManhwa = MutableStateFlow(current.autoSwitchMangaManhwa)
    val autoSwitchMangaManhwa: StateFlow<Boolean> = _autoSwitchMangaManhwa.asStateFlow()

    private val _readerDarkTheme = MutableStateFlow(current.readerDarkTheme)
    val readerDarkTheme: StateFlow<Boolean> = _readerDarkTheme.asStateFlow()

    private val _readerBrightness = MutableStateFlow(current.readerBrightness.coerceIn(0.15f, 1.0f))
    val readerBrightness: StateFlow<Float> = _readerBrightness.asStateFlow()

    private val _readerPageWidthPercent = MutableStateFlow(current.readerPageWidthPercent.coerceIn(40, 100))
    val readerPageWidthPercent: StateFlow<Int> = _readerPageWidthPercent.asStateFlow()

    private val _readerImageZoom = MutableStateFlow(current.readerImageZoom.coerceIn(0.5f, 3.0f))
    val readerImageZoom: StateFlow<Float> = _readerImageZoom.asStateFlow()

    private val _readerDisableSmoothing = MutableStateFlow(current.readerDisableSmoothing)
    val readerDisableSmoothing: StateFlow<Boolean> = _readerDisableSmoothing.asStateFlow()

    private val _imageServers = MutableStateFlow(current.imageServers)
    val imageServers: StateFlow<Map<String, String>> = _imageServers.asStateFlow()

    private val _novelFontSize = MutableStateFlow(current.novelFontSize.coerceIn(13, 30))
    val novelFontSize: StateFlow<Int> = _novelFontSize.asStateFlow()

    private val _novelTheme = MutableStateFlow(NovelTheme.fromKey(current.novelTheme))
    val novelTheme: StateFlow<NovelTheme> = _novelTheme.asStateFlow()

    private val _offlineOnlyMode = MutableStateFlow(current.offlineOnly)
    val offlineOnlyMode: StateFlow<Boolean> = _offlineOnlyMode.asStateFlow()

    private val _darkTheme = MutableStateFlow(current.darkTheme)
    val darkTheme: StateFlow<Boolean> = _darkTheme.asStateFlow()

    private val _autoCheckUpdates = MutableStateFlow(current.autoCheckUpdates)
    val autoCheckUpdates: StateFlow<Boolean> = _autoCheckUpdates.asStateFlow()

    private val _disableAutoTracking = MutableStateFlow(current.disableAutoTracking)
    val disableAutoTracking: StateFlow<Boolean> = _disableAutoTracking.asStateFlow()

    private val _autoDownloadOnRead = MutableStateFlow(current.autoDownloadOnRead)
    val autoDownloadOnRead: StateFlow<Boolean> = _autoDownloadOnRead.asStateFlow()

    private val _lastCacheCleanupAt = MutableStateFlow(current.lastCacheCleanupAt)
    val lastCacheCleanupAt: StateFlow<Long> = _lastCacheCleanupAt.asStateFlow()

    private val _libraryViewMode = MutableStateFlow(LibraryViewMode.fromKey(current.libraryViewMode))
    val libraryViewMode: StateFlow<LibraryViewMode> = _libraryViewMode.asStateFlow()

    private val _authStates = MutableStateFlow(
        allKnownSourceIds.associateWith { id ->
            current.authStates[id] ?: SourceAuthState()
        }
    )
    val authStates: StateFlow<Map<String, SourceAuthState>> = _authStates.asStateFlow()

    val savedWindowWidth: Int get() = current.windowWidth.coerceIn(900, 3840)
    val savedWindowHeight: Int get() = current.windowHeight.coerceIn(620, 2160)
    val savedWindowMaximized: Boolean get() = current.windowMaximized

    private fun loadFromDisk(): PersistedPrefs {
        val file = fileProvider()
        return try {
            if (file.exists() && file.length() > 0L) {
                gson.fromJson(file.readText(Charsets.UTF_8), PersistedPrefs::class.java)
                    ?: PersistedPrefs(enabledSources = defaultEnabledMangaSources + defaultEnabledRanobeSources)
            } else {
                PersistedPrefs(enabledSources = defaultEnabledMangaSources + defaultEnabledRanobeSources)
            }
        } catch (_: Throwable) {
            PersistedPrefs(enabledSources = defaultEnabledMangaSources + defaultEnabledRanobeSources)
        }
    }

    fun persistCurrentToCurrentPath() {
        update { it }
    }

    private fun update(transform: (PersistedPrefs) -> PersistedPrefs) {
        synchronized(lock) {
            current = transform(current)
            val file = fileProvider()
            try {
                file.parentFile?.mkdirs()
                val tmp = File(file.parentFile, "${file.name}.tmp")
                tmp.writeText(gson.toJson(current), Charsets.UTF_8)
                if (!tmp.renameTo(file)) {
                    file.writeText(gson.toJson(current), Charsets.UTF_8)
                    tmp.delete()
                }
            } catch (_: Throwable) {
            }
        }
    }

    fun setSourceEnabled(sourceId: String, enabled: Boolean) {
        val next = _enabledSources.value.toMutableSet()
        if (enabled) next.add(sourceId) else next.remove(sourceId)
        _enabledSources.value = next
        update { it.copy(enabledSources = next) }
    }

    fun setLanguage(language: MangaLanguage) {
        _selectedLanguage.value = language
        update { it.copy(language = language.code) }
    }

    fun setRanobeLanguage(language: MangaLanguage) {
        _ranobeLanguage.value = language
        update { it.copy(ranobeLanguage = language.code) }
    }

    fun setReaderMode(mode: ReaderMode) {
        _readerMode.value = mode
        update { it.copy(readerMode = mode.key) }
    }

    fun setAutoSwitchMangaManhwa(enabled: Boolean) {
        _autoSwitchMangaManhwa.value = enabled
        update { it.copy(autoSwitchMangaManhwa = enabled) }
    }

    fun setReaderDarkTheme(dark: Boolean) {
        _readerDarkTheme.value = dark
        update { it.copy(readerDarkTheme = dark) }
    }

    fun setReaderBrightness(brightness: Float) {
        val value = brightness.coerceIn(0.15f, 1.0f)
        _readerBrightness.value = value
        update { it.copy(readerBrightness = value) }
    }

    fun setReaderPageWidthPercent(percent: Int) {
        val clamped = percent.coerceIn(40, 100)
        _readerPageWidthPercent.value = clamped
        update { it.copy(readerPageWidthPercent = clamped) }
    }

    fun setReaderImageZoom(zoom: Float) {
        val clamped = ((zoom * 100f).toInt().coerceIn(50, 300)) / 100f
        _readerImageZoom.value = clamped
        update { it.copy(readerImageZoom = clamped) }
    }

    fun setReaderDisableSmoothing(disabled: Boolean) {
        _readerDisableSmoothing.value = disabled
        update { it.copy(readerDisableSmoothing = disabled) }
    }

    fun getBrowserUserAgent(): String = current.browserUserAgent

    fun setBrowserUserAgent(ua: String) {
        val clean = ua.trim()
        if (clean.isNotBlank() && clean != current.browserUserAgent) {
            update { it.copy(browserUserAgent = clean) }
        }
    }

    fun getImageServer(sourceId: String): String? = _imageServers.value[sourceId]

    fun setImageServer(sourceId: String, serverId: String) {
        val next = _imageServers.value.toMutableMap().apply { put(sourceId, serverId) }
        _imageServers.value = next
        update { it.copy(imageServers = next) }
    }

    fun setNovelFontSize(sizeSp: Int) {
        val clamped = sizeSp.coerceIn(13, 30)
        _novelFontSize.value = clamped
        update { it.copy(novelFontSize = clamped) }
    }

    fun setNovelTheme(theme: NovelTheme) {
        _novelTheme.value = theme
        update { it.copy(novelTheme = theme.key) }
    }

    fun setOfflineOnlyMode(enabled: Boolean) {
        _offlineOnlyMode.value = enabled
        update { it.copy(offlineOnly = enabled) }
    }

    fun setDarkTheme(enabled: Boolean) {
        _darkTheme.value = enabled
        update { it.copy(darkTheme = enabled) }
    }

    fun setAutoCheckUpdates(enabled: Boolean) {
        _autoCheckUpdates.value = enabled
        update { it.copy(autoCheckUpdates = enabled) }
    }

    fun setDisableAutoTracking(enabled: Boolean) {
        _disableAutoTracking.value = enabled
        update { it.copy(disableAutoTracking = enabled) }
    }

    fun setAutoDownloadOnRead(enabled: Boolean) {
        _autoDownloadOnRead.value = enabled
        update { it.copy(autoDownloadOnRead = enabled) }
    }

    fun setLastCacheCleanupAt(timestampMs: Long) {
        _lastCacheCleanupAt.value = timestampMs
        update { it.copy(lastCacheCleanupAt = timestampMs) }
    }

    fun setLibraryViewMode(mode: LibraryViewMode) {
        _libraryViewMode.value = mode
        update { it.copy(libraryViewMode = mode.key) }
    }

    fun saveWindowGeometry(width: Int, height: Int, maximized: Boolean) {
        update {
            it.copy(
                windowWidth = width.coerceIn(900, 3840),
                windowHeight = height.coerceIn(620, 2160),
                windowMaximized = maximized
            )
        }
    }

    fun saveSourceAuth(sourceId: String, isLoggedIn: Boolean, username: String = "", bearerToken: String = "") {
        val next = _authStates.value.toMutableMap().apply {
            put(sourceId, SourceAuthState(isLoggedIn, username, bearerToken))
        }
        _authStates.value = next
        update { it.copy(authStates = next) }
    }

    fun clearSourceAuth(sourceId: String) {
        saveSourceAuth(sourceId, isLoggedIn = false, username = "", bearerToken = "")
    }

    fun getBearerToken(sourceId: String): String =
        _authStates.value[sourceId]?.bearerToken.orEmpty()

    fun getPreferredTitleSource(keys: Collection<String>): PreferredTitleSource? {
        val map = current.preferredTitleSources
        if (map.isEmpty()) return null
        for (k in keys) {
            if (k.isNotBlank()) {
                map[k]?.takeIf { it.sourceId.isNotBlank() && it.mangaId.isNotBlank() }?.let { return it }
            }
        }
        return null
    }

    fun setPreferredTitleSource(keys: Collection<String>, preferred: PreferredTitleSource) {
        val cleanKeys = keys.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        if (cleanKeys.isEmpty() || preferred.sourceId.isBlank() || preferred.mangaId.isBlank()) return
        update { prefs ->
            val next = LinkedHashMap(prefs.preferredTitleSources)
            cleanKeys.forEach { k ->
                next.remove(k)
                next[k] = preferred
            }
            // Keep preferences compact if user browses thousands of titles
            while (next.size > 1000) {
                val firstKey = next.keys.firstOrNull() ?: break
                next.remove(firstKey)
            }
            prefs.copy(preferredTitleSources = next)
        }
    }
}
