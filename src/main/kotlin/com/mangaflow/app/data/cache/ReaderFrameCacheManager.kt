package com.mangaflow.app.data.cache

import coil3.ImageLoader
import com.google.gson.Gson
import com.mangaflow.app.data.local.AppPaths
import com.mangaflow.app.data.local.AppPreferences
import com.mangaflow.app.data.model.ChapterItem
import com.mangaflow.app.data.model.PageItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest

private data class CachedPageMeta(
    val index: Int,
    val imageUrl: String,
    val referer: String? = null,
    val fileName: String
)

private data class CachedChapterManifest(
    val chapterKey: String,
    val serverId: String = "",
    val totalPages: Int = 0,
    val updatedAt: Long = 0L,
    val pages: List<CachedPageMeta> = emptyList()
)

data class ReaderPrefetchState(
    val currentChapterKey: String? = null,
    val currentCached: Int = 0,
    val currentTotal: Int = 0,
    val nextChapterKey: String? = null,
    val nextCached: Int = 0,
    val nextTotal: Int = 0
)

/**
 * Dedicated disk cache & sequential prefetcher for manga reader frames.
 *
 * Guarantees:
 * - Stored exclusively under AppPaths.readerCacheDir (completely isolated from login cookies,
 *   preferences, browser_auth_profile, SQLite DB, and manually downloaded chapters in manga_downloads).
 * - Strict sequential prefetch order: finishes 100% of the currently reading chapter FIRST,
 *   and ONLY THEN prefetches the single next chapter.
 * - Strict 500 MB cap: on overflow, evicts all cached chapters EXCEPT the currently reading
 *   chapter and the next chapter after it.
 * - Automatic weekly cleanup (every 7 days) + manual clear action for Settings.
 */
class ReaderFrameCacheManager(
    private val client: OkHttpClient,
    private val preferences: AppPreferences,
    private val imageLoaderProvider: () -> ImageLoader,
    private val cacheRootProvider: () -> File = { AppPaths.readerCacheDir },
    private val imageCacheRootProvider: () -> File = { AppPaths.imageCacheDir }
) {
    companion object {
        const val MAX_CACHE_BYTES: Long = 500L * 1024L * 1024L
        const val WEEKLY_CLEANUP_INTERVAL_MS: Long = 7L * 24L * 60L * 60L * 1000L
        private const val MANIFEST_NAME = "manifest.json"
    }

    private val gson = Gson()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val ioLock = Any()
    private val pageConcurrency = Semaphore(3)

    @Volatile
    private var prefetchJob: Job? = null

    @Volatile
    private var protectedChapterKeys: Set<String> = emptySet()

    private val _cacheSizeBytes = MutableStateFlow(0L)
    val cacheSizeBytes: StateFlow<Long> = _cacheSizeBytes.asStateFlow()

    private val _prefetchState = MutableStateFlow(ReaderPrefetchState())
    val prefetchState: StateFlow<ReaderPrefetchState> = _prefetchState.asStateFlow()

    private val cacheRoot: File
        get() = cacheRootProvider().apply { mkdirs() }

    private fun hashKey(raw: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest(raw.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }.take(28)
    }

    private fun chapterDir(chapterKey: String): File = File(cacheRoot, hashKey(chapterKey))

    private fun pageFileName(index: Int): String = "%04d.img".format(index)

    private fun readManifest(dir: File): CachedChapterManifest? {
        val mf = File(dir, MANIFEST_NAME)
        if (!mf.exists() || mf.length() == 0L) return null
        return try {
            gson.fromJson(mf.readText(Charsets.UTF_8), CachedChapterManifest::class.java)
        } catch (_: Throwable) {
            null
        }
    }

    private fun writeManifest(dir: File, manifest: CachedChapterManifest) {
        synchronized(ioLock) {
            try {
                dir.mkdirs()
                val tmp = File(dir, "$MANIFEST_NAME.tmp")
                val dst = File(dir, MANIFEST_NAME)
                tmp.writeText(gson.toJson(manifest), Charsets.UTF_8)
                if (!tmp.renameTo(dst)) {
                    dst.writeText(gson.toJson(manifest), Charsets.UTF_8)
                    tmp.delete()
                }
            } catch (_: Throwable) {
            }
        }
    }

    /**
     * Returns all pages of [chapterKey] straight from the frame cache if every page is cached
     * on disk for the matching [serverId]. Enables instant opening of prefetched chapters.
     */
    suspend fun getCachedChapterPages(
        chapterKey: String,
        serverId: String?
    ): List<PageItem>? = withContext(Dispatchers.IO) {
        val dir = chapterDir(chapterKey)
        if (!dir.exists() || !dir.isDirectory) return@withContext null
        val manifest = readManifest(dir) ?: return@withContext null
        if (manifest.chapterKey != chapterKey) return@withContext null
        if (manifest.serverId != serverId.orEmpty()) return@withContext null
        if (manifest.totalPages <= 0 || manifest.pages.size != manifest.totalPages) return@withContext null

        val resolved = mutableListOf<PageItem>()
        for (meta in manifest.pages.sortedBy { it.index }) {
            val f = File(dir, meta.fileName)
            if (!f.exists() || f.length() <= 0L) return@withContext null
            resolved.add(
                PageItem(
                    index = meta.index,
                    imageUrl = meta.imageUrl,
                    localPath = f.absolutePath,
                    referer = meta.referer
                )
            )
        }
        resolved
    }

    /**
     * Attaches local cached paths to any pages of [onlinePages] that are already cached on disk.
     */
    suspend fun overlayCachedLocalPaths(
        chapterKey: String,
        serverId: String?,
        onlinePages: List<PageItem>
    ): List<PageItem> = withContext(Dispatchers.IO) {
        val dir = chapterDir(chapterKey)
        if (!dir.exists() || !dir.isDirectory) return@withContext onlinePages
        val manifest = readManifest(dir)
        if (manifest != null && manifest.serverId != serverId.orEmpty()) {
            // Image server changed for this chapter -> invalidate stale cached frames for this chapter
            synchronized(ioLock) { dir.deleteRecursively() }
            return@withContext onlinePages
        }
        onlinePages.map { page ->
            if (!page.localPath.isNullOrBlank()) {
                page
            } else {
                val f = File(dir, pageFileName(page.index))
                if (f.exists() && f.length() > 0L) {
                    page.copy(localPath = f.absolutePath)
                } else {
                    page
                }
            }
        }
    }

    /**
     * Fast non-suspending lookup used by ReaderPageImage and ChapterDownloadManager to reuse
     * already-cached frames without re-downloading from the network.
     */
    fun getExistingCachedFile(
        chapterKey: String,
        pageIndex: Int,
        serverId: String?
    ): File? {
        val dir = chapterDir(chapterKey)
        if (!dir.exists()) return null
        val manifest = readManifest(dir)
        if (manifest != null && manifest.serverId != serverId.orEmpty()) return null
        val f = File(dir, pageFileName(pageIndex))
        return if (f.exists() && f.length() > 0L) f else null
    }

    /**
     * Starts sequential background caching for [currentChapter] FIRST (until 100% complete),
     * and ONLY THEN prefetches [nextChapter] into the 500 MB frame cache.
     */
    fun startReadingPrefetch(
        currentChapter: ChapterItem,
        currentPages: List<PageItem>,
        nextChapter: ChapterItem?,
        serverId: String?,
        resolveNextChapterPages: suspend (ChapterItem) -> List<PageItem>?
    ) {
        prefetchJob?.cancel()
        val protected = buildSet {
            add(currentChapter.uniqueKey)
            if (nextChapter != null) add(nextChapter.uniqueKey)
        }
        protectedChapterKeys = protected

        prefetchJob = scope.launch {
            try {
                // Check if weekly auto-cleanup is due (preserves protected active + next chapters)
                runWeeklyCleanupIfDueInternal(protected)

                // Phase 1: Fully cache the currently reading chapter FIRST
                val needsCurrentCache = currentPages.any { it.localPath.isNullOrBlank() }
                if (needsCurrentCache) {
                    cacheChapterPagesInternal(
                        chapterKey = currentChapter.uniqueKey,
                        pages = currentPages,
                        serverId = serverId.orEmpty(),
                        protectedKeys = protected,
                        onProgress = { done, total ->
                            _prefetchState.value = ReaderPrefetchState(
                                currentChapterKey = currentChapter.uniqueKey,
                                currentCached = done,
                                currentTotal = total,
                                nextChapterKey = nextChapter?.uniqueKey,
                                nextCached = 0,
                                nextTotal = 0
                            )
                        }
                    )
                } else {
                    _prefetchState.value = ReaderPrefetchState(
                        currentChapterKey = currentChapter.uniqueKey,
                        currentCached = currentPages.size,
                        currentTotal = currentPages.size,
                        nextChapterKey = nextChapter?.uniqueKey,
                        nextCached = 0,
                        nextTotal = 0
                    )
                }

                // Enforce 500 MB limit after Phase 1 (protects active + next chapter)
                enforceSizeLimitInternal(protected)

                // Phase 2: ONLY AFTER current chapter is 100% cached, prefetch the next chapter
                if (nextChapter != null) {
                    val alreadyCached = getCachedChapterPages(nextChapter.uniqueKey, serverId)
                    if (alreadyCached != null) {
                        _prefetchState.value = _prefetchState.value.copy(
                            nextChapterKey = nextChapter.uniqueKey,
                            nextCached = alreadyCached.size,
                            nextTotal = alreadyCached.size
                        )
                    } else {
                        val nextPages = try {
                            resolveNextChapterPages(nextChapter)
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (_: Throwable) {
                            null
                        }
                        if (!nextPages.isNullOrEmpty() && nextPages.any { it.localPath.isNullOrBlank() }) {
                            cacheChapterPagesInternal(
                                chapterKey = nextChapter.uniqueKey,
                                pages = nextPages,
                                serverId = serverId.orEmpty(),
                                protectedKeys = protected,
                                onProgress = { done, total ->
                                    _prefetchState.value = _prefetchState.value.copy(
                                        nextChapterKey = nextChapter.uniqueKey,
                                        nextCached = done,
                                        nextTotal = total
                                    )
                                }
                            )
                        }
                    }
                    enforceSizeLimitInternal(protected)
                }

                refreshCacheSizeSync()
            } catch (_: CancellationException) {
                // Expected when user switches chapter or exits reader
            } catch (_: Throwable) {
            }
        }
    }

    fun onReaderClosed() {
        prefetchJob?.cancel()
        prefetchJob = null
        protectedChapterKeys = emptySet()
        _prefetchState.value = ReaderPrefetchState()
    }

    private suspend fun cacheChapterPagesInternal(
        chapterKey: String,
        pages: List<PageItem>,
        serverId: String,
        protectedKeys: Set<String>,
        onProgress: (done: Int, total: Int) -> Unit
    ) {
        if (pages.isEmpty()) return
        val dir = chapterDir(chapterKey)
        val existingManifest = readManifest(dir)
        if (existingManifest != null && existingManifest.serverId != serverId) {
            synchronized(ioLock) { dir.deleteRecursively() }
        }
        dir.mkdirs()

        val total = pages.size
        var completedCount = 0
        val countLock = Any()

        // Write initial manifest with serverId so partial hits are valid for this server
        val metas = pages.map { p ->
            CachedPageMeta(
                index = p.index,
                imageUrl = p.imageUrl,
                referer = p.referer,
                fileName = pageFileName(p.index)
            )
        }
        writeManifest(
            dir,
            CachedChapterManifest(
                chapterKey = chapterKey,
                serverId = serverId,
                totalPages = total,
                updatedAt = System.currentTimeMillis(),
                pages = metas
            )
        )

        coroutineScope {
            pages.map { page ->
                async(Dispatchers.IO) {
                    val dstFile = File(dir, pageFileName(page.index))
                    if (!dstFile.exists() || dstFile.length() <= 0L) {
                        pageConcurrency.withPermit {
                            downloadPageToCache(page, dstFile)
                        }
                    }
                    val curDone = synchronized(countLock) {
                        completedCount++
                        completedCount
                    }
                    onProgress(curDone, total)
                    if (curDone % 8 == 0) {
                        enforceSizeLimitInternal(protectedKeys)
                    }
                }
            }.awaitAll()
        }

        // Update manifest timestamp after completion
        writeManifest(
            dir,
            CachedChapterManifest(
                chapterKey = chapterKey,
                serverId = serverId,
                totalPages = total,
                updatedAt = System.currentTimeMillis(),
                pages = metas
            )
        )
    }

    private fun downloadPageToCache(page: PageItem, dstFile: File) {
        if (!page.localPath.isNullOrBlank()) {
            val src = File(page.localPath)
            if (src.exists() && src.length() > 0L) {
                try {
                    if (src.canonicalFile != dstFile.canonicalFile) {
                        val tmp = File(dstFile.parentFile, "${dstFile.name}.tmp")
                        src.copyTo(tmp, overwrite = true)
                        if (!tmp.renameTo(dstFile)) {
                            src.copyTo(dstFile, overwrite = true)
                            tmp.delete()
                        }
                    }
                } catch (_: Throwable) {
                }
                return
            }
        }
        if (!page.imageUrl.startsWith("http", ignoreCase = true)) return

        try {
            val reqBuilder = Request.Builder().url(page.imageUrl)
            if (!page.referer.isNullOrBlank()) {
                reqBuilder.header("Referer", page.referer)
            }
            client.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return
                val bytes = resp.body?.bytes() ?: return
                if (bytes.isEmpty()) return
                dstFile.parentFile?.mkdirs()
                val tmp = File(dstFile.parentFile, "${dstFile.name}.tmp")
                tmp.writeBytes(bytes)
                if (!tmp.renameTo(dstFile)) {
                    dstFile.writeBytes(bytes)
                    tmp.delete()
                }
            }
        } catch (_: Throwable) {
        }
    }

    /**
     * When the frame cache exceeds 500 MB, clears EVERYTHING inside the frame cache
     * EXCEPT the currently reading chapter and the next chapter after it.
     * Never touches login data or manual downloads.
     */
    private fun enforceSizeLimitInternal(protectedKeys: Set<String>) {
        synchronized(ioLock) {
            val root = cacheRoot
            val imageCacheRoot = imageCacheRootProvider()
            val totalBytes = computeDirectoryBytes(root) + computeDirectoryBytes(imageCacheRoot)
            if (totalBytes <= MAX_CACHE_BYTES) {
                _cacheSizeBytes.value = totalBytes
                return
            }
            val protectedHashes = protectedKeys.map { hashKey(it) }.toSet()
            root.listFiles()?.forEach { child ->
                if (child.name !in protectedHashes) {
                    child.deleteRecursively()
                }
            }
            // If thumbnail cache + protected chapters still exceed 500 MB, clear thumbnail cache too
            val afterReaderEvict = computeDirectoryBytes(root) + computeDirectoryBytes(imageCacheRoot)
            if (afterReaderEvict > MAX_CACHE_BYTES) {
                try {
                    imageLoaderProvider().diskCache?.clear()
                } catch (_: Throwable) {
                }
                clearDirectoryContents(imageCacheRoot)
            }
            refreshCacheSizeSync()
        }
    }

    /**
     * Checks whether 7 days have elapsed since the last automatic cleanup; if so,
     * clears all non-protected cached frames & thumbnail cache without touching login or downloads.
     */
    suspend fun runWeeklyCleanupIfDue(): Boolean = withContext(Dispatchers.IO) {
        runWeeklyCleanupIfDueInternal(protectedChapterKeys)
    }

    private fun runWeeklyCleanupIfDueInternal(protectedKeys: Set<String>): Boolean {
        val now = System.currentTimeMillis()
        val last = preferences.lastCacheCleanupAt.value
        if (last <= 0L) {
            preferences.setLastCacheCleanupAt(now)
            refreshCacheSizeSync()
            return false
        }
        if (now - last < WEEKLY_CLEANUP_INTERVAL_MS) {
            refreshCacheSizeSync()
            return false
        }
        synchronized(ioLock) {
            val protectedHashes = protectedKeys.map { hashKey(it) }.toSet()
            cacheRoot.listFiles()?.forEach { child ->
                if (child.name !in protectedHashes) {
                    child.deleteRecursively()
                }
            }
            // Clear thumbnail disk cache only (never touches cookies, prefs, DB, or manga_downloads)
            try {
                imageLoaderProvider().diskCache?.clear()
            } catch (_: Throwable) {
            }
            clearDirectoryContents(imageCacheRootProvider())
            try {
                imageLoaderProvider().memoryCache?.clear()
            } catch (_: Throwable) {
            }
            preferences.setLastCacheCleanupAt(now)
            refreshCacheSizeSync()
        }
        return true
    }

    /**
     * Manual cache cleanup triggered from Settings.
     * Clears reader frame cache, Coil thumbnail disk cache, and Coil memory cache.
     * Strictly preserves login data (cookies, tokens, browser profile), DB, and manual downloads.
     * Returns the number of bytes freed.
     */
    suspend fun clearAllCacheManually(): Long = withContext(Dispatchers.IO) {
        prefetchJob?.cancel()
        prefetchJob = null
        protectedChapterKeys = emptySet()
        _prefetchState.value = ReaderPrefetchState()

        synchronized(ioLock) {
            val beforeBytes = computeDirectoryBytes(cacheRoot) + computeDirectoryBytes(imageCacheRootProvider())
            clearDirectoryContents(cacheRoot)
            try {
                imageLoaderProvider().diskCache?.clear()
            } catch (_: Throwable) {
            }
            clearDirectoryContents(imageCacheRootProvider())
            try {
                imageLoaderProvider().memoryCache?.clear()
            } catch (_: Throwable) {
            }
            preferences.setLastCacheCleanupAt(System.currentTimeMillis())
            val afterBytes = computeDirectoryBytes(cacheRoot) + computeDirectoryBytes(imageCacheRootProvider())
            _cacheSizeBytes.value = afterBytes
            (beforeBytes - afterBytes).coerceAtLeast(0L)
        }
    }

    suspend fun refreshCacheSize(): Long = withContext(Dispatchers.IO) {
        refreshCacheSizeSync()
    }

    private fun refreshCacheSizeSync(): Long {
        val total = computeDirectoryBytes(cacheRoot) + computeDirectoryBytes(imageCacheRootProvider())
        _cacheSizeBytes.value = total
        return total
    }

    private fun clearDirectoryContents(dir: File) {
        if (!dir.exists() || !dir.isDirectory) return
        dir.listFiles()?.forEach { child ->
            try {
                child.deleteRecursively()
            } catch (_: Throwable) {
            }
        }
    }

    private fun computeDirectoryBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        if (dir.isFile) return dir.length()
        var sum = 0L
        dir.listFiles()?.forEach { child ->
            sum += computeDirectoryBytes(child)
        }
        return sum
    }
}
