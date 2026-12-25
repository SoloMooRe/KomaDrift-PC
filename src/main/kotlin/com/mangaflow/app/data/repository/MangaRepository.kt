package com.mangaflow.app.data.repository

import com.mangaflow.app.data.cache.ReaderFrameCacheManager
import com.mangaflow.app.data.download.ChapterDownloadManager
import com.mangaflow.app.data.local.AppPreferences
import com.mangaflow.app.data.local.ChapterProgressEntity
import com.mangaflow.app.data.local.DownloadDao
import com.mangaflow.app.data.local.DownloadedChapterEntity
import com.mangaflow.app.data.local.LibImportSite
import com.mangaflow.app.data.local.LibraryDao
import com.mangaflow.app.data.local.LibraryImportSummary
import com.mangaflow.app.data.local.LibraryMangaEntity
import com.mangaflow.app.data.local.MangaLibImporter
import com.mangaflow.app.data.local.ProgressDao
import okhttp3.OkHttpClient
import com.mangaflow.app.data.model.CatalogFilter
import com.mangaflow.app.data.model.ChapterContent
import com.mangaflow.app.data.model.ChapterItem
import com.mangaflow.app.data.model.ContentType
import com.mangaflow.app.data.model.ImageServerOption
import com.mangaflow.app.data.model.LibraryCategory
import com.mangaflow.app.data.model.MangaDetails
import com.mangaflow.app.data.model.MangaItem
import com.mangaflow.app.data.model.MangaLanguage
import com.mangaflow.app.data.model.PageItem
import com.mangaflow.app.data.network.BrowserAuthCapture
import com.mangaflow.app.data.network.DesktopBrowserAuth
import com.mangaflow.app.data.network.WebViewCookieJar
import com.mangaflow.app.data.source.SourceRegistry
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import java.util.concurrent.ConcurrentHashMap

data class CatalogResult(
    val items: List<MangaItem>,
    val sourceErrors: Map<String, String>,
    val isGrouped: Boolean = false
)

data class ResolvedMangaDetails(
    val details: MangaDetails,
    val activeMangaKey: String,
    val alternatives: List<MangaItem>,
    val switchedFromSource: String? = null
)

data class CatalogCacheEntry(
    val query: String,
    val language: MangaLanguage,
    val enabledSources: Set<String>,
    val filter: CatalogFilter,
    val items: List<MangaItem>,
    val sourceErrors: Map<String, String>,
    val page: Int,
    val savedAtMillis: Long
)

class MangaRepository(
    val preferences: AppPreferences,
    val sourceRegistry: SourceRegistry,
    val downloadManager: ChapterDownloadManager,
    val frameCache: ReaderFrameCacheManager,
    private val cookieJar: WebViewCookieJar,
    private val okHttpClient: OkHttpClient,
    private val libraryDao: LibraryDao,
    private val progressDao: ProgressDao,
    private val downloadDao: DownloadDao
) {
    companion object {
        const val CATALOG_CACHE_TTL_MS = 10L * 60L * 1000L
        private val LIB_NETWORK_IDS = listOf("mangalib", "ranobelib", "hentailib", "slashlib")
        private val GROUPLE_NETWORK_IDS = listOf("readmanga", "seimanga", "selfmanga", "mintmanga", "librebook", "selflib")
    }

    val browserAuth = DesktopBrowserAuth(okHttpClient)

    private val mangaMemoryCache = ConcurrentHashMap<String, MangaItem>()
    private val detailsMemoryCache = ConcurrentHashMap<String, MangaDetails>()
    private val chaptersMemoryCache = ConcurrentHashMap<String, List<ChapterItem>>()
    private val catalogCache = ConcurrentHashMap<ContentType, CatalogCacheEntry>()
    private val groupedAlternativesCache = ConcurrentHashMap<String, List<MangaItem>>()

    fun getValidCatalogCache(
        contentType: ContentType,
        language: MangaLanguage,
        enabledSources: Set<String>,
        filter: CatalogFilter? = null
    ): CatalogCacheEntry? {
        val entry = catalogCache[contentType] ?: return null
        val age = System.currentTimeMillis() - entry.savedAtMillis
        if (age < 0L || age >= CATALOG_CACHE_TTL_MS) {
            catalogCache.remove(contentType)
            return null
        }
        if (entry.language != language || entry.enabledSources != enabledSources) {
            return null
        }
        if (filter != null && entry.filter != filter) {
            return null
        }
        return entry
    }

    fun saveCatalogCache(
        contentType: ContentType,
        query: String,
        language: MangaLanguage,
        enabledSources: Set<String>,
        filter: CatalogFilter = CatalogFilter(),
        items: List<MangaItem>,
        sourceErrors: Map<String, String>,
        page: Int
    ) {
        catalogCache[contentType] = CatalogCacheEntry(
            query = query,
            language = language,
            enabledSources = enabledSources.toSet(),
            filter = filter,
            items = items,
            sourceErrors = sourceErrors,
            page = page,
            savedAtMillis = System.currentTimeMillis()
        )
    }

    fun clearCatalogCache(contentType: ContentType) {
        catalogCache.remove(contentType)
    }

    suspend fun getAvailableImageServers(sourceId: String): List<ImageServerOption> {
        return try {
            sourceRegistry.getById(sourceId)?.getAvailableImageServers().orEmpty()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun cacheManga(manga: MangaItem) {
        mangaMemoryCache[manga.uniqueKey] = manga
        if (manga.groupedSources.size > 1) {
            registerGroupedAlternatives(manga.groupedSources)
        }
    }

    fun registerGroupedAlternatives(members: List<MangaItem>) {
        val distinct = members.distinctBy { it.sourceId }
        if (distinct.isEmpty()) return
        distinct.forEach { m ->
            mangaMemoryCache[m.uniqueKey] = m
            groupedAlternativesCache[m.uniqueKey] = distinct
        }
    }

    fun getKnownAlternativeSources(mangaKey: String): List<MangaItem> {
        val fromCache = groupedAlternativesCache[mangaKey]
        if (!fromCache.isNullOrEmpty()) return fromCache
        val single = mangaMemoryCache[mangaKey] ?: return emptyList()
        return listOf(single)
    }

    fun getCachedManga(uniqueKey: String): MangaItem? = mangaMemoryCache[uniqueKey]

    fun getCachedDetails(uniqueKey: String): MangaDetails? = detailsMemoryCache[uniqueKey]

    fun getCachedChapters(mangaKey: String): List<ChapterItem> = chaptersMemoryCache[mangaKey].orEmpty()

    fun observeLibrary(): Flow<List<LibraryMangaEntity>> = libraryDao.observeLibrary()

    fun observeLibraryManga(uniqueKey: String): Flow<LibraryMangaEntity?> = libraryDao.observeManga(uniqueKey)

    fun observeAllProgress(): Flow<List<ChapterProgressEntity>> =
        progressDao.observeAll()

    fun observeProgressForManga(mangaKey: String): Flow<List<ChapterProgressEntity>> =
        progressDao.observeForManga(mangaKey)

    fun observeAllDownloads(): Flow<List<DownloadedChapterEntity>> = downloadDao.observeAll()

    fun observeDownloadsForManga(mangaKey: String): Flow<List<DownloadedChapterEntity>> =
        downloadDao.observeForManga(mangaKey)

    suspend fun loadCatalog(
        query: String,
        language: MangaLanguage,
        enabledSourceIds: Set<String>,
        contentType: ContentType = ContentType.MANGA,
        page: Int = 1,
        filter: CatalogFilter = CatalogFilter()
    ): CatalogResult = coroutineScope {
        val activeSources = sourceRegistry.getActiveSources(enabledSourceIds, language, contentType)
        if (activeSources.isEmpty()) {
            return@coroutineScope CatalogResult(emptyList(), emptyMap())
        }

        val errors = ConcurrentHashMap<String, String>()
        val perSourceLists = activeSources.map { source ->
            async {
                try {
                    val items = if (query.isBlank()) {
                        source.getPopular(language, page, filter)
                    } else {
                        source.search(query, language, page, filter)
                    }
                    items.forEach { cacheManga(it) }
                    items
                } catch (e: Exception) {
                    errors[source.info.name] = e.message ?: "Ошибка сети"
                    emptyList()
                }
            }
        }.awaitAll()

        val merged = mutableListOf<MangaItem>()
        val maxLen = perSourceLists.maxOfOrNull { it.size } ?: 0
        for (i in 0 until maxLen) {
            for (list in perSourceLists) {
                if (i < list.size) merged.add(list[i])
            }
        }

        val shouldGroup = activeSources.size > 1
        val finalItems = if (shouldGroup) {
            val grouped = TitleGrouping.groupByOriginalTitle(merged)
            grouped.forEach { item ->
                cacheManga(item)
                if (item.groupedSources.size > 1) {
                    registerGroupedAlternatives(item.groupedSources)
                }
            }
            grouped
        } else {
            merged.distinctBy { it.uniqueKey }
        }
        CatalogResult(finalItems, errors, isGrouped = shouldGroup)
    }

    /**
     * Searches other enabled sources of the same ContentType for matching entries of [baseManga]
     * by its original / display title.
     */
    suspend fun discoverAlternativeSources(
        baseManga: MangaItem,
        language: MangaLanguage
    ): List<MangaItem> = coroutineScope {
        val existing = getKnownAlternativeSources(baseManga.uniqueKey).ifEmpty { listOf(baseManga) }
        val knownSourceIds = existing.map { it.sourceId }.toSet()
        val enabledIds = preferences.enabledSources.value
        val candidateSources = sourceRegistry.getActiveSources(enabledIds, language, baseManga.contentType)
            .filter { it.info.id !in knownSourceIds }

        if (candidateSources.isEmpty()) return@coroutineScope existing

        val primaryQuery = TitleGrouping.primarySearchTerm(baseManga)
        val secondaryQuery = baseManga.title.takeIf {
            it.isNotBlank() && !it.equals(primaryQuery, ignoreCase = true)
        }

        val discovered = candidateSources.map { src ->
            async {
                try {
                    val firstTry = src.search(primaryQuery, language, page = 1, filter = CatalogFilter())
                    val match1 = firstTry.firstOrNull { TitleGrouping.titlesMatch(baseManga, it) }
                    if (match1 != null) return@async match1

                    if (secondaryQuery != null) {
                        val secondTry = src.search(secondaryQuery, language, page = 1, filter = CatalogFilter())
                        secondTry.firstOrNull { TitleGrouping.titlesMatch(baseManga, it) }
                    } else {
                        null
                    }
                } catch (_: Exception) {
                    null
                }
            }
        }.awaitAll().filterNotNull()

        val combined = (existing + discovered).distinctBy { it.sourceId }
        registerGroupedAlternatives(combined)
        combined
    }

    /**
     * Loads manga details for [uniqueKey]. If [autoFallback] is true and the current source
     * fails or has 0 chapters, automatically checks other grouped / discovered sources and
     * switches to the first source that actually has chapters available.
     */
    suspend fun getMangaDetailsWithAutoFallback(
        uniqueKey: String,
        language: MangaLanguage,
        autoFallback: Boolean = true
    ): ResolvedMangaDetails {
        val dbEntity = libraryDao.getManga(uniqueKey)
        val baseManga = mangaMemoryCache[uniqueKey] ?: dbEntity?.toMangaItem()
        val offlineOnly = preferences.offlineOnlyMode.value

        var primaryDetails: MangaDetails? = null
        var primaryError: Exception? = null

        try {
            primaryDetails = getMangaDetails(uniqueKey, language)
        } catch (e: Exception) {
            primaryError = e
        }

        val knownAlts = getKnownAlternativeSources(uniqueKey).let { list ->
            val currentItem = primaryDetails?.manga ?: baseManga
            if (currentItem != null && list.none { it.sourceId == currentItem.sourceId }) {
                listOf(currentItem) + list
            } else {
                list
            }
        }

        if (primaryDetails != null && (primaryDetails.chapters.isNotEmpty() || !autoFallback || offlineOnly)) {
            return ResolvedMangaDetails(
                details = primaryDetails,
                activeMangaKey = uniqueKey,
                alternatives = knownAlts,
                switchedFromSource = null
            )
        }

        // Primary source failed or returned 0 chapters -> automatically try alternative sources!
        val anchorManga = primaryDetails?.manga ?: baseManga
        if (anchorManga != null && autoFallback && !offlineOnly) {
            val triedKeys = mutableSetOf(uniqueKey)

            // Phase 1: try already-grouped catalog alternatives first (fast, no search needed)
            for (alt in knownAlts) {
                if (!triedKeys.add(alt.uniqueKey)) continue
                try {
                    cacheManga(alt)
                    val altDetails = getMangaDetails(alt.uniqueKey, language)
                    if (altDetails.chapters.isNotEmpty()) {
                        return ResolvedMangaDetails(
                            details = altDetails,
                            activeMangaKey = alt.uniqueKey,
                            alternatives = knownAlts,
                            switchedFromSource = anchorManga.sourceName
                        )
                    }
                } catch (_: Exception) {
                }
            }

            // Phase 2: discover across all other enabled sources by original title
            val discoveredAlts = discoverAlternativeSources(anchorManga, language)
            for (alt in discoveredAlts) {
                if (!triedKeys.add(alt.uniqueKey)) continue
                try {
                    cacheManga(alt)
                    val altDetails = getMangaDetails(alt.uniqueKey, language)
                    if (altDetails.chapters.isNotEmpty()) {
                        return ResolvedMangaDetails(
                            details = altDetails,
                            activeMangaKey = alt.uniqueKey,
                            alternatives = discoveredAlts,
                            switchedFromSource = anchorManga.sourceName
                        )
                    }
                } catch (_: Exception) {
                }
            }

            if (primaryDetails != null) {
                return ResolvedMangaDetails(
                    details = primaryDetails,
                    activeMangaKey = uniqueKey,
                    alternatives = discoveredAlts,
                    switchedFromSource = null
                )
            }
        }

        if (primaryDetails != null) {
            return ResolvedMangaDetails(
                details = primaryDetails,
                activeMangaKey = uniqueKey,
                alternatives = knownAlts,
                switchedFromSource = null
            )
        }
        throw primaryError ?: IllegalStateException("Не удалось загрузить тайтл")
    }

    suspend fun getMangaDetails(uniqueKey: String, language: MangaLanguage): MangaDetails {
        val dbEntity = libraryDao.getManga(uniqueKey)
        val baseManga = mangaMemoryCache[uniqueKey]
            ?: dbEntity?.toMangaItem()
            ?: throw IllegalStateException("Тайтл не найден")

        val source = sourceRegistry.getById(baseManga.sourceId)
        val offlineOnly = preferences.offlineOnlyMode.value

        if (!offlineOnly && source != null) {
            try {
                val details = source.getMangaDetails(baseManga, language)
                cacheManga(details.manga)
                detailsMemoryCache[uniqueKey] = details
                chaptersMemoryCache[uniqueKey] = details.chapters

                if (dbEntity != null) {
                    libraryDao.upsert(
                        dbEntity.copy(
                            title = details.manga.title,
                            coverUrl = details.manga.coverUrl.ifBlank { dbEntity.coverUrl },
                            contentTypeKey = details.manga.contentType.key,
                            description = details.description,
                            author = details.author,
                            status = details.status,
                            genresCsv = details.genres.joinToString(",")
                        )
                    )
                }
                return details
            } catch (e: Exception) {
                val offlineDetails = buildOfflineDetails(baseManga, dbEntity)
                if (offlineDetails.chapters.isNotEmpty() || dbEntity != null) {
                    return offlineDetails
                }
                throw e
            }
        }

        return buildOfflineDetails(baseManga, dbEntity)
    }

    private suspend fun buildOfflineDetails(
        baseManga: MangaItem,
        dbEntity: LibraryMangaEntity?
    ): MangaDetails {
        val downloaded = downloadDao.getForManga(baseManga.uniqueKey)
        val offlineChapters = downloaded.map { d ->
            ChapterItem(
                sourceId = d.sourceId,
                mangaId = d.mangaId,
                id = d.chapterId,
                title = d.chapterTitle,
                number = d.chapterNumber,
                volume = d.chapterVolume,
                language = MangaLanguage.entries.firstOrNull { it.code == d.languageCode } ?: MangaLanguage.RU,
                contentType = d.contentType
            )
        }
        chaptersMemoryCache[baseManga.uniqueKey] = offlineChapters
        return MangaDetails(
            manga = dbEntity?.toMangaItem() ?: baseManga,
            description = dbEntity?.description?.takeIf { it.isNotBlank() }
                ?: "Оффлайн-режим: доступны скачанные главы (${offlineChapters.size}).",
            author = dbEntity?.author.orEmpty(),
            status = dbEntity?.status.orEmpty(),
            genres = dbEntity?.genresCsv?.split(",")?.filter { it.isNotBlank() }.orEmpty(),
            chapters = offlineChapters
        )
    }

    suspend fun getChapterContent(chapter: ChapterItem): ChapterContent {
        val source = sourceRegistry.getById(chapter.sourceId)
        val isRanobe = chapter.contentType == ContentType.RANOBE || source?.info?.contentType == ContentType.RANOBE

        if (isRanobe) {
            val offlineText = downloadManager.getOfflineNovelText(chapter.uniqueKey)
            if (!offlineText.isNullOrEmpty()) {
                return ChapterContent.NovelText(chapter.displayTitle, offlineText, isOffline = true)
            }
            if (preferences.offlineOnlyMode.value) {
                throw IllegalStateException("Включён оффлайн-режим. Сначала скачайте эту главу.")
            }
            val src = source ?: throw IllegalStateException("Источник не найден")
            val paragraphs = src.getChapterText(chapter)
            if (paragraphs.isEmpty()) {
                throw IllegalStateException("Текст главы недоступен. Возможно, глава платная или требуется вход в аккаунт.")
            }
            return ChapterContent.NovelText(chapter.displayTitle, paragraphs, isOffline = false)
        }

        val offlinePages = downloadManager.getOfflinePages(chapter.uniqueKey)
        if (!offlinePages.isNullOrEmpty()) {
            return ChapterContent.Pages(offlinePages, isOffline = true)
        }
        val preferredServer = preferences.getImageServer(chapter.sourceId)
        val cachedPages = frameCache.getCachedChapterPages(chapter.uniqueKey, preferredServer)
        if (!cachedPages.isNullOrEmpty()) {
            return ChapterContent.Pages(cachedPages, isOffline = false)
        }
        if (preferences.offlineOnlyMode.value) {
            throw IllegalStateException("Включён оффлайн-режим. Сначала скачайте эту главу.")
        }
        val src = source ?: throw IllegalStateException("Источник не найден")
        val onlinePages = src.getChapterPages(chapter, preferredServer)
        if (onlinePages.isEmpty()) {
            throw IllegalStateException("Не удалось загрузить страницы. Возможно, глава платная или требуется вход в аккаунт.")
        }
        val hydrated = frameCache.overlayCachedLocalPaths(chapter.uniqueKey, preferredServer, onlinePages)
        return ChapterContent.Pages(hydrated, isOffline = false)
    }

    /**
     * Resolves page URLs for prefetching the next chapter (only called AFTER current chapter is 100% cached).
     * Returns null if offline-only mode is active, chapter is a novel, or chapter is already manually downloaded.
     */
    suspend fun resolvePagesForPrefetch(chapter: ChapterItem): List<PageItem>? {
        if (preferences.offlineOnlyMode.value) return null
        val source = sourceRegistry.getById(chapter.sourceId) ?: return null
        if (chapter.contentType == ContentType.RANOBE || source.info.contentType == ContentType.RANOBE) return null
        if (downloadDao.getByChapterKey(chapter.uniqueKey) != null) return null
        val preferredServer = preferences.getImageServer(chapter.sourceId)
        val cached = frameCache.getCachedChapterPages(chapter.uniqueKey, preferredServer)
        if (!cached.isNullOrEmpty()) return cached
        return try {
            source.getChapterPages(chapter, preferredServer).takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * When "Автоскачка при чтении" is enabled, immediately enqueues the opened chapter into Downloads
     * unless it is already downloaded or offline-only mode is enabled.
     */
    suspend fun autoDownloadChapterIfNeeded(mangaKey: String, chapter: ChapterItem) {
        if (!preferences.autoDownloadOnRead.value || preferences.offlineOnlyMode.value) return
        if (downloadDao.getByChapterKey(chapter.uniqueKey) != null) return
        val manga = getCachedManga(mangaKey)
            ?: libraryDao.getManga(mangaKey)?.toMangaItem()
            ?: MangaItem(
                sourceId = chapter.sourceId,
                sourceName = sourceRegistry.getById(chapter.sourceId)?.info?.name ?: chapter.sourceId,
                id = chapter.mangaId,
                title = chapter.mangaId,
                coverUrl = "",
                language = chapter.language,
                contentType = chapter.contentType
            )
        downloadManager.enqueueDownload(manga, chapter)
    }

    suspend fun saveToLibrary(
        details: MangaDetails,
        category: LibraryCategory
    ) {
        val allInLib = libraryDao.getAllInLibrary()
        val existingExact = libraryDao.getManga(details.manga.uniqueKey)
        val matchedByTitle = allInLib.filter {
            it.uniqueKey == details.manga.uniqueKey || TitleGrouping.titlesMatch(it.toMangaItem(), details.manga)
        }

        // Prevent duplicate cards across sites: if this title already exists in Library under another site,
        // update the existing canonical entry's status (and sync any older duplicates) instead of creating a second card!
        if (matchedByTitle.isNotEmpty() && (existingExact == null || !existingExact.inLibrary)) {
            val primary = matchedByTitle.first()
            libraryDao.upsert(
                primary.copy(
                    categoryKey = category.key,
                    inLibrary = true,
                    altTitle = primary.altTitle.ifBlank { details.manga.altTitle },
                    coverUrl = primary.coverUrl.ifBlank { details.manga.coverUrl },
                    description = primary.description.ifBlank { details.description },
                    author = primary.author.ifBlank { details.author }
                )
            )
            matchedByTitle.drop(1).forEach { dup ->
                libraryDao.updateCategory(dup.uniqueKey, category.key)
            }
            return
        }

        libraryDao.upsert(
            LibraryMangaEntity(
                uniqueKey = details.manga.uniqueKey,
                sourceId = details.manga.sourceId,
                sourceName = details.manga.sourceName,
                mangaId = details.manga.id,
                title = details.manga.title,
                altTitle = details.manga.altTitle,
                coverUrl = details.manga.coverUrl,
                localCoverPath = existingExact?.localCoverPath,
                languageCode = details.manga.language.code,
                contentTypeKey = details.manga.contentType.key,
                categoryKey = category.key,
                description = details.description,
                author = details.author,
                status = details.status,
                genresCsv = details.genres.joinToString(","),
                extraRef = details.manga.extraRef,
                inLibrary = true,
                addedAt = existingExact?.addedAt ?: System.currentTimeMillis(),
                lastReadAt = existingExact?.lastReadAt ?: 0L,
                lastReadChapterId = existingExact?.lastReadChapterId,
                lastReadChapterTitle = existingExact?.lastReadChapterTitle
            )
        )
        matchedByTitle.filter { it.uniqueKey != details.manga.uniqueKey }.forEach { dup ->
            libraryDao.updateCategory(dup.uniqueKey, category.key)
        }
    }

    suspend fun updateCategory(uniqueKey: String, category: LibraryCategory) {
        val anchor = libraryDao.getManga(uniqueKey)
        libraryDao.updateCategory(uniqueKey, category.key)
        if (anchor != null) {
            val anchorItem = anchor.toMangaItem()
            libraryDao.getAllInLibrary()
                .filter { it.uniqueKey != uniqueKey && TitleGrouping.titlesMatch(it.toMangaItem(), anchorItem) }
                .forEach { dup -> libraryDao.updateCategory(dup.uniqueKey, category.key) }
        }
    }

    suspend fun removeFromLibrary(uniqueKey: String) {
        val anchor = libraryDao.getManga(uniqueKey)
        libraryDao.removeFromLibrary(uniqueKey)
        if (anchor != null) {
            val anchorItem = anchor.toMangaItem()
            libraryDao.getAllInLibrary()
                .filter { it.uniqueKey != uniqueKey && TitleGrouping.titlesMatch(it.toMangaItem(), anchorItem) }
                .forEach { dup -> libraryDao.removeFromLibrary(dup.uniqueKey) }
        }
    }

    suspend fun importLibraryEntries(
        entries: List<LibraryMangaEntity>,
        overwriteExistingCategory: Boolean = false,
        profileLabel: String = ""
    ): LibraryImportSummary {
        var added = 0
        var updated = 0
        var skipped = 0
        val existingInLib = libraryDao.getAllInLibrary().toMutableList()
        var statusIndex = LibraryStatusIndex(existingInLib)

        for (entry in entries) {
            val existingExact = libraryDao.getManga(entry.uniqueKey)
            val existingMatched = existingExact?.takeIf { it.inLibrary }
                ?: statusIndex.findMatchingEntity(entry.toMangaItem())

            if (existingMatched == null) {
                val inserted = entry.copy(
                    inLibrary = true,
                    localCoverPath = existingExact?.localCoverPath,
                    lastReadAt = existingExact?.lastReadAt ?: 0L,
                    lastReadChapterId = existingExact?.lastReadChapterId,
                    lastReadChapterTitle = existingExact?.lastReadChapterTitle ?: entry.lastReadChapterTitle
                )
                libraryDao.upsert(inserted)
                existingInLib.add(inserted)
                statusIndex = LibraryStatusIndex(existingInLib)
                added++
            } else if (overwriteExistingCategory && existingMatched.categoryKey != entry.categoryKey) {
                libraryDao.updateCategory(existingMatched.uniqueKey, entry.categoryKey)
                updated++
            } else {
                skipped++
            }
        }
        return LibraryImportSummary(
            added = added,
            updated = updated,
            skipped = skipped,
            profileLabel = profileLabel
        )
    }

    suspend fun importFromMangaLibAccount(
        sites: Set<LibImportSite>,
        overwriteExistingCategory: Boolean = false,
        onProgress: (String) -> Unit = {}
    ): Result<LibraryImportSummary> = runCatching {
        onProgress("Проверка аккаунта MangaLib...")
        val me = MangaLibImporter.fetchAuthenticatedUser(okHttpClient)
            ?: throw IllegalStateException(
                "Сессия MangaLib не активна или устарела. Войдите в аккаунт MangaLib заново."
            )
        val (userId, profileLabel) = me

        // Refresh displayed username in auth prefs if needed
        val currentToken = preferences.getBearerToken("mangalib")
        if (currentToken.isNotBlank()) {
            LIB_NETWORK_IDS.forEach { libId ->
                if (preferences.authStates.value[libId]?.isLoggedIn == true) {
                    preferences.saveSourceAuth(libId, isLoggedIn = true, username = profileLabel, bearerToken = currentToken)
                }
            }
        }

        val bookmarks = MangaLibImporter.fetchBookmarksFromMangaLib(
            client = okHttpClient,
            userId = userId,
            sites = sites,
            onProgress = onProgress
        )
        if (bookmarks.isEmpty()) {
            throw IllegalStateException(
                "В аккаунте $profileLabel не найдено закладок на выбранных сайтах."
            )
        }
        onProgress("Сохранение ${bookmarks.size} тайтлов в библиотеку...")
        importLibraryEntries(
            entries = bookmarks,
            overwriteExistingCategory = overwriteExistingCategory,
            profileLabel = profileLabel
        )
    }

    /**
     * Read-only probe of a chapter (typically the first chapter on MangaDetailsScreen) to check
     * whether it is paid / locked / has no readable pages. Never mutates library or progress state.
     */
    suspend fun isChapterLockedOrPaidOnSource(chapter: ChapterItem): Boolean {
        if (chapter.isPaid) return true
        if (preferences.offlineOnlyMode.value) return false
        val source = sourceRegistry.getById(chapter.sourceId) ?: return false
        val isRanobe = chapter.contentType == ContentType.RANOBE || source.info.contentType == ContentType.RANOBE
        return try {
            if (isRanobe) {
                source.getChapterText(chapter).isEmpty()
            } else {
                val preferredServer = preferences.getImageServer(chapter.sourceId)
                source.getChapterPages(chapter, preferredServer).isEmpty()
            }
        } catch (e: Exception) {
            val msg = (e.message ?: "").lowercase()
            msg.contains("402") || msg.contains("403") || msg.contains("401") ||
                msg.contains("paid") || msg.contains("плат") || msg.contains("подпис") ||
                msg.contains("доступ") || msg.contains("купи") || msg.contains("закрыт")
        }
    }

    /**
     * Manually toggles a chapter's read flag (useful especially when automatic tracking is disabled).
     */
    suspend fun setChapterReadManual(
        mangaKey: String,
        chapter: ChapterItem,
        isRead: Boolean
    ) {
        val now = System.currentTimeMillis()
        val prev = progressDao.getProgress(chapter.uniqueKey)
        progressDao.upsert(
            ChapterProgressEntity(
                chapterKey = chapter.uniqueKey,
                mangaKey = mangaKey,
                chapterId = chapter.id,
                lastPage = prev?.lastPage ?: 0,
                totalPages = prev?.totalPages ?: 0,
                isRead = isRead,
                updatedAt = now
            )
        )
    }

    /**
     * Automatically adds an opened title to Library under "Читаю" (or moves from "В планах" to "Читаю"),
     * records the last opened/read chapter, and keeps every previously read chapter preserved.
     * Skipped completely when [AppPreferences.disableAutoTracking] is enabled.
     */
    suspend fun markChapterOpened(
        mangaKey: String,
        chapter: ChapterItem
    ) {
        if (preferences.disableAutoTracking.value) return

        val now = System.currentTimeMillis()
        val existing = libraryDao.getManga(mangaKey)
        val cachedDetails = detailsMemoryCache[mangaKey]
        val cachedManga = cachedDetails?.manga ?: mangaMemoryCache[mangaKey]

        if (existing == null && cachedManga != null) {
            libraryDao.upsert(
                LibraryMangaEntity(
                    uniqueKey = cachedManga.uniqueKey,
                    sourceId = cachedManga.sourceId,
                    sourceName = cachedManga.sourceName,
                    mangaId = cachedManga.id,
                    title = cachedManga.title,
                    altTitle = cachedManga.altTitle,
                    coverUrl = cachedManga.coverUrl,
                    languageCode = cachedManga.language.code,
                    contentTypeKey = cachedManga.contentType.key,
                    categoryKey = LibraryCategory.READING.key,
                    description = cachedDetails?.description.orEmpty(),
                    author = cachedDetails?.author.orEmpty(),
                    status = cachedDetails?.status ?: cachedManga.status,
                    genresCsv = cachedDetails?.genres?.joinToString(",").orEmpty(),
                    extraRef = cachedManga.extraRef,
                    inLibrary = true,
                    addedAt = now,
                    lastReadAt = now,
                    lastReadChapterId = chapter.id,
                    lastReadChapterTitle = chapter.displayTitle
                )
            )
        } else if (existing != null) {
            val shouldMoveToReading = !existing.inLibrary || existing.category == LibraryCategory.PLANNED
            val nextCategory = if (shouldMoveToReading) LibraryCategory.READING.key else existing.categoryKey
            libraryDao.upsert(
                existing.copy(
                    inLibrary = true,
                    categoryKey = nextCategory,
                    lastReadAt = now,
                    lastReadChapterId = chapter.id,
                    lastReadChapterTitle = chapter.displayTitle
                )
            )
        }

        // Preserve existing read flag if already read; record chapter in progress immediately
        val prevProgress = progressDao.getProgress(chapter.uniqueKey)
        progressDao.upsert(
            ChapterProgressEntity(
                chapterKey = chapter.uniqueKey,
                mangaKey = mangaKey,
                chapterId = chapter.id,
                lastPage = prevProgress?.lastPage ?: 0,
                totalPages = prevProgress?.totalPages ?: 0,
                isRead = prevProgress?.isRead ?: false,
                updatedAt = now
            )
        )
    }

    suspend fun saveReadingProgress(
        mangaKey: String,
        chapter: ChapterItem,
        pageIndex: Int,
        totalPages: Int
    ) {
        val autoDisabled = preferences.disableAutoTracking.value
        val now = System.currentTimeMillis()
        val existing = progressDao.getProgress(chapter.uniqueKey)

        if (autoDisabled) {
            // Never auto-add to library, never auto-move to "Читаю", never auto-mark chapters as read.
            // Only preserve existing manual read flag and store page resume position.
            progressDao.upsert(
                ChapterProgressEntity(
                    chapterKey = chapter.uniqueKey,
                    mangaKey = mangaKey,
                    chapterId = chapter.id,
                    lastPage = pageIndex,
                    totalPages = totalPages,
                    isRead = existing?.isRead ?: false,
                    updatedAt = now
                )
            )
            return
        }

        // Mark chapter read once user opens/scrolls past 40% or last 2 pages; never unmark read chapters!
        val reachedThreshold = totalPages > 0 && (
            pageIndex >= (totalPages - 2).coerceAtLeast(0) ||
                (totalPages <= 3) ||
                (pageIndex.toFloat() / totalPages.toFloat() >= 0.5f)
            )
        progressDao.upsert(
            ChapterProgressEntity(
                chapterKey = chapter.uniqueKey,
                mangaKey = mangaKey,
                chapterId = chapter.id,
                lastPage = pageIndex,
                totalPages = totalPages,
                isRead = reachedThreshold || (existing?.isRead == true),
                updatedAt = now
            )
        )
        val lib = libraryDao.getManga(mangaKey)
        if (lib != null) {
            libraryDao.updateLastRead(
                uniqueKey = mangaKey,
                timestamp = now,
                chapterId = chapter.id,
                chapterTitle = chapter.displayTitle
            )
        } else {
            markChapterOpened(mangaKey, chapter)
        }
    }

    /**
     * Returns the initial page when opening a chapter:
     * - Starts at page 0 (Page 1) if unread, already completed, or previously left on the final page.
     * - Resumes mid-chapter only if the user stopped in the middle of an unfinished chapter.
     */
    suspend fun getInitialPageForChapter(chapterKey: String, totalItems: Int): Int {
        if (totalItems <= 1) return 0
        val progress = progressDao.getProgress(chapterKey) ?: return 0
        if (progress.isRead || progress.lastPage >= totalItems - 1) return 0
        return progress.lastPage.coerceIn(0, totalItems - 1)
    }

    suspend fun directLogin(sourceId: String, username: String, password: String): Result<String> {
        val source = sourceRegistry.getById(sourceId)
            ?: return Result.failure(IllegalArgumentException("Источник не найден"))
        val res = source.directLogin(username, password)
        return res.map { (user, token) ->
            preferences.saveSourceAuth(sourceId, isLoggedIn = true, username = user, bearerToken = token)
            user
        }
    }

    fun saveBrowserAuthCapture(sourceId: String, capture: BrowserAuthCapture): String {
        if (capture.userAgent.isNotBlank()) {
            preferences.setBrowserUserAgent(capture.userAgent)
        }
        val importedCount = cookieJar.importCapturedCookies(capture.cookies)
        val cleanToken = capture.bearerToken.trim()
        val displayLabel = capture.username.ifBlank {
            when {
                cleanToken.isNotBlank() -> "Аккаунт подключён"
                importedCount > 0 -> "Сессия активна"
                else -> "Вход выполнен"
            }
        }

        val targetIds = when {
            sourceId in LIB_NETWORK_IDS -> LIB_NETWORK_IDS
            sourceId in GROUPLE_NETWORK_IDS && capture.cookies.any { it.domain.contains("grouple", ignoreCase = true) } ->
                GROUPLE_NETWORK_IDS
            else -> listOf(sourceId)
        }

        targetIds.forEach { targetId ->
            preferences.saveSourceAuth(
                sourceId = targetId,
                isLoggedIn = true,
                username = displayLabel,
                bearerToken = cleanToken.ifBlank { preferences.getBearerToken(targetId) }
            )
        }
        return displayLabel
    }

    fun logoutSource(sourceId: String) {
        val targetIds = if (sourceId in LIB_NETWORK_IDS) LIB_NETWORK_IDS else listOf(sourceId)
        targetIds.forEach { id ->
            val source = sourceRegistry.getById(id)
            if (source != null) {
                cookieJar.clearCookiesForDomains(source.cookieDomains())
            }
            browserAuth.markSiteLoggedOut(id)
            preferences.clearSourceAuth(id)
        }
    }
}
