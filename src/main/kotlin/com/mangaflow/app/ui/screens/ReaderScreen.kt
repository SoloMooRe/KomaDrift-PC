package com.mangaflow.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.TextDecrease
import androidx.compose.material.icons.rounded.TextIncrease
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil3.BitmapImage
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import coil3.request.maxBitmapSize
import coil3.size.Size as CoilSize
import com.mangaflow.app.data.cache.ReaderFrameCacheManager
import com.mangaflow.app.data.model.ChapterContent
import com.mangaflow.app.data.model.ChapterItem
import com.mangaflow.app.data.model.ImageServerOption
import com.mangaflow.app.data.model.NovelTheme
import com.mangaflow.app.data.model.PageItem
import com.mangaflow.app.data.model.ReaderMode
import com.mangaflow.app.data.repository.MangaRepository
import com.mangaflow.app.ui.components.CompactChip
import com.mangaflow.app.ui.components.SmallBadge
import com.mangaflow.app.ui.components.computeAutoScrollVelocity
import com.mangaflow.app.ui.theme.MintSuccess
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.jetbrains.skia.CubicResampler
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Image as SkiaImage
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Rect as SkiaRect
import org.jetbrains.skia.SamplingMode
import java.io.File
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Chapter-scoped LRU cache for GPU-backed SkiaImage instances so scrolling up/down
 * across page boundaries never drops frames from synchronous texture upload & mipmap rebuilds.
 */
private class ChapterSkiaImageCache(private val maxEntries: Int = 16) {
    private val map = LinkedHashMap<BitmapImage, SkiaImage>(maxEntries + 2, 0.75f, true)

    @Synchronized
    fun getOrCreate(coilImage: BitmapImage): SkiaImage {
        val existing = map[coilImage]
        if (existing != null && !existing.isClosed) {
            return existing
        }
        val created = SkiaImage.makeFromBitmap(coilImage.bitmap)
        map[coilImage] = created
        if (map.size > maxEntries) {
            val iter = map.entries.iterator()
            if (iter.hasNext()) {
                val eldest = iter.next()
                iter.remove()
                try {
                    eldest.value.close()
                } catch (_: Throwable) {
                }
            }
        }
        return created
    }

    @Synchronized
    fun clear() {
        map.values.forEach { img ->
            try {
                if (!img.isClosed) img.close()
            } catch (_: Throwable) {
            }
        }
        map.clear()
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalComposeUiApi::class)
@Composable
fun ReaderScreen(
    mangaKey: String,
    initialChapterId: String,
    repository: MangaRepository,
    isFullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onExitFullscreen: () -> Unit,
    onBack: () -> Unit
) {
    val readerMode by repository.preferences.readerMode.collectAsState()
    val autoSwitchMangaManhwa by repository.preferences.autoSwitchMangaManhwa.collectAsState()
    val readerDarkTheme by repository.preferences.readerDarkTheme.collectAsState()
    val readerBrightness by repository.preferences.readerBrightness.collectAsState()
    val readerPageWidthPercent by repository.preferences.readerPageWidthPercent.collectAsState()
    val readerImageZoom by repository.preferences.readerImageZoom.collectAsState()
    val readerDisableSmoothing by repository.preferences.readerDisableSmoothing.collectAsState()
    val autoDownloadOnRead by repository.preferences.autoDownloadOnRead.collectAsState()
    val imageServersMap by repository.preferences.imageServers.collectAsState()
    val novelFontSize by repository.preferences.novelFontSize.collectAsState()
    val novelTheme by repository.preferences.novelTheme.collectAsState()
    val libraryEntity by repository.observeLibraryManga(mangaKey).collectAsState(initial = null)
    val progressList by repository.observeProgressForManga(mangaKey).collectAsState(initial = emptyList())

    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }

    var rawChapters by remember { mutableStateOf(repository.getCachedChapters(mangaKey)) }
    var currentChapterId by remember { mutableStateOf(initialChapterId) }
    var currentChapter by remember { mutableStateOf<ChapterItem?>(null) }
    var availableServers by remember { mutableStateOf<List<ImageServerOption>>(emptyList()) }
    var content by remember { mutableStateOf<ChapterContent?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    // Keyed chapter load version + initial page so switching chapters ALWAYS creates fresh scroll/pager state at Page 1!
    var contentLoadVersion by remember { mutableIntStateOf(0) }
    var initialPageForContent by remember { mutableIntStateOf(0) }
    var forceFirstPageOnNextLoad by remember { mutableStateOf(false) }

    var showReaderUi by remember { mutableStateOf(true) }
    var showChaptersSheet by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var currentPageIndex by remember { mutableIntStateOf(0) }
    var pagedOffset by remember { mutableStateOf(Offset.Zero) }
    var pagedPanBounds by remember { mutableStateOf(Offset.Zero) }
    var alignNewPageToTop by remember { mutableStateOf(false) }
    var lastWheelFlipMs by remember { mutableLongStateOf(0L) }
    var viewportHeightPx by remember { mutableIntStateOf(800) }

    // Active state refs updated by the keyed content subtree so keyboard/slider controls always target the live chapter
    var activeListState by remember { mutableStateOf<LazyListState?>(null) }
    var activePagerState by remember { mutableStateOf<PagerState?>(null) }

    // Title metadata for Manga/Manhwa auto-switch + ongoing status tracking
    val cachedDetailsInit = remember(mangaKey) { repository.getCachedDetails(mangaKey) }
    var loadedTitleType by remember(mangaKey) { mutableStateOf(cachedDetailsInit?.titleType.orEmpty()) }
    var loadedTitleStatus by remember(mangaKey) { mutableStateOf(cachedDetailsInit?.status.orEmpty()) }
    var loadedGenres by remember(mangaKey) {
        mutableStateOf(cachedDetailsInit?.genres.orEmpty())
    }
    var manualModeOverride by remember(mangaKey) { mutableStateOf<ReaderMode?>(null) }

    // Browser-style middle-click autoscroll state (supports both click-toggle AND press-hold-release)
    var autoScrollActive by remember { mutableStateOf(false) }
    var autoScrollAnchor by remember { mutableStateOf(Offset.Zero) }
    var autoScrollPointer by remember { mutableStateOf(Offset.Zero) }
    var middleButtonHeld by remember { mutableStateOf(false) }
    var middlePressTimeMs by remember { mutableLongStateOf(0L) }
    var middleDraggedWhileHeld by remember { mutableStateOf(false) }

    val mangaTitle = libraryEntity?.title
        ?: repository.getCachedManga(mangaKey)?.title
        ?: "Читалка"

    val readChapterIds = remember(progressList) {
        progressList.filter { it.isRead }.map { it.chapterId }.toSet()
    }

    val currentSourceId = currentChapter?.sourceId.orEmpty()
    val selectedServerId = imageServersMap[currentSourceId]

    LaunchedEffect(Unit) {
        try {
            focusRequester.requestFocus()
        } catch (_: Throwable) {
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            repository.frameCache.onReaderClosed()
        }
    }

    LaunchedEffect(currentSourceId) {
        availableServers = if (currentSourceId.isNotBlank()) {
            repository.getAvailableImageServers(currentSourceId)
        } else {
            emptyList()
        }
    }

    LaunchedEffect(mangaKey, currentChapterId, selectedServerId) {
        val isServerSwitchReload = currentChapter?.id == currentChapterId && content != null
        val pageBeforeReload = currentPageIndex
        val mustStartFromZero = forceFirstPageOnNextLoad
        forceFirstPageOnNextLoad = false

        // Clear old content BEFORE loading so old chapter's scroll state NEVER leaks into the new chapter!
        if (!isServerSwitchReload) {
            content = null
            activeListState = null
            activePagerState = null
            autoScrollActive = false
            currentPageIndex = 0
            initialPageForContent = 0
        }
        isLoading = true
        errorMsg = null
        pagedOffset = Offset.Zero
        pagedPanBounds = Offset.Zero
        alignNewPageToTop = readerImageZoom > 1.02f

        try {
            if (rawChapters.isEmpty()) {
                val lang = repository.preferences.selectedLanguage.value
                val d = repository.getMangaDetails(mangaKey, lang)
                rawChapters = d.chapters
                if (d.titleType.isNotBlank()) loadedTitleType = d.titleType
                if (d.status.isNotBlank()) loadedTitleStatus = d.status
                if (d.genres.isNotEmpty()) loadedGenres = d.genres
            }
            val target = rawChapters.firstOrNull { it.id == currentChapterId }
                ?: throw IllegalStateException("Глава не найдена")
            currentChapter = target

            repository.markChapterOpened(mangaKey, target)

            val loaded = repository.getChapterContent(target)
            val totalItems = when (loaded) {
                is ChapterContent.Pages -> loaded.pages.size
                is ChapterContent.NovelText -> loaded.paragraphs.size
            }
            val restoredPage = when {
                isServerSwitchReload -> pageBeforeReload
                mustStartFromZero -> 0
                else -> repository.getInitialPageForChapter(target.uniqueKey, totalItems)
            }.coerceIn(0, (totalItems - 1).coerceAtLeast(0))

            initialPageForContent = restoredPage
            currentPageIndex = restoredPage
            contentLoadVersion += 1
            content = loaded
        } catch (e: Exception) {
            errorMsg = e.message ?: "Ошибка загрузки главы"
            content = null
        } finally {
            isLoading = false
        }
    }

    val sortedChapters = remember(rawChapters, currentChapter) {
        val curScan = currentChapter?.scanlator.orEmpty()
        val scoped = if (curScan.isNotBlank()) {
            val same = rawChapters.filter { it.scanlator == curScan }
            if (same.size > 1) same else rawChapters
        } else {
            rawChapters
        }
        scoped.sortedWith(
            compareBy<ChapterItem>(
                { it.volume.toDoubleOrNull() ?: Double.MAX_VALUE },
                { it.number.toDoubleOrNull() ?: Double.MAX_VALUE }
            )
        )
    }

    val currentIdxInList = sortedChapters.indexOfFirst { it.id == currentChapterId }
    val prevChapter: ChapterItem? = if (currentIdxInList > 0) sortedChapters[currentIdxInList - 1] else null
    val nextChapter: ChapterItem? =
        if (currentIdxInList in 0 until sortedChapters.lastIndex) sortedChapters[currentIdxInList + 1] else null

    // Sequential frame prefetcher: caches 100% of the currently reading chapter FIRST,
    // and ONLY THEN prefetches the next chapter into the 500 MB frame cache.
    LaunchedEffect(contentLoadVersion, currentChapter?.uniqueKey, nextChapter?.uniqueKey, selectedServerId) {
        val cur = currentChapter ?: return@LaunchedEffect
        val pages = (content as? ChapterContent.Pages)?.pages ?: return@LaunchedEffect
        if (pages.isEmpty()) return@LaunchedEffect
        repository.frameCache.startReadingPrefetch(
            currentChapter = cur,
            currentPages = pages,
            nextChapter = nextChapter,
            serverId = selectedServerId,
            resolveNextChapterPages = { next -> repository.resolvePagesForPrefetch(next) }
        )
    }

    // Auto-download opened chapter into Downloads when "Автоскачка при чтении" is enabled
    LaunchedEffect(autoDownloadOnRead, contentLoadVersion, currentChapter?.uniqueKey) {
        val cur = currentChapter ?: return@LaunchedEffect
        if (content == null || !autoDownloadOnRead) return@LaunchedEffect
        repository.autoDownloadChapterIfNeeded(mangaKey, cur)
    }

    fun switchToChapter(target: ChapterItem, markCurrentFinished: Boolean) {
        scope.launch {
            val cur = currentChapter
            val total = when (val c = content) {
                is ChapterContent.Pages -> c.pages.size
                is ChapterContent.NovelText -> c.paragraphs.size
                null -> 0
            }
            if (markCurrentFinished && cur != null && total > 0) {
                repository.saveReadingProgress(mangaKey, cur, total - 1, total)
            }
            forceFirstPageOnNextLoad = true
            currentChapterId = target.id
        }
    }

    val isNovel = content is ChapterContent.NovelText
    val isOfflineChapter = when (val c = content) {
        is ChapterContent.Pages -> c.isOffline
        is ChapterContent.NovelText -> c.isOffline
        null -> false
    }
    val totalCount = when (val c = content) {
        is ChapterContent.Pages -> c.pages.size
        is ChapterContent.NovelText -> c.paragraphs.size
        null -> 0
    }

    // Mark ongoing title for startup new-chapter checks when user finishes reading the latest chapter
    val effectiveStatus = loadedTitleStatus.ifBlank { libraryEntity?.status.orEmpty() }
    LaunchedEffect(currentChapter?.uniqueKey, currentPageIndex, totalCount, nextChapter?.uniqueKey, effectiveStatus) {
        val cur = currentChapter ?: return@LaunchedEffect
        if (nextChapter != null || totalCount <= 0 || rawChapters.isEmpty()) return@LaunchedEffect
        val reachedEnd = currentPageIndex >= (totalCount - 2).coerceAtLeast(0) ||
            totalCount <= 2 ||
            (currentPageIndex.toFloat() / totalCount.toFloat() >= 0.85f)
        if (reachedEnd) {
            repository.markLastChapterFinishedIfApplicable(
                mangaKey = mangaKey,
                finishedChapter = cur,
                allChapters = rawChapters,
                titleStatus = effectiveStatus
            )
        }
    }

    val readerBgColor = when {
        isNovel && novelTheme == NovelTheme.SEPIA -> Color(0xFFF3E8D2)
        readerDarkTheme -> Color(0xFF0E1015)
        else -> Color(0xFFF7F8FC)
    }
    val barBgColor = if (readerDarkTheme) Color(0xF0141720) else Color(0xF2FFFFFF)
    val barContentColor = if (readerDarkTheme) Color(0xFFF2F4FA) else Color(0xFF141720)
    val barSubtleColor = if (readerDarkTheme) Color(0xFFA2AABF) else Color(0xFF5A6275)
    val novelTextColor = when {
        novelTheme == NovelTheme.SEPIA -> Color(0xFF3A2D1D)
        readerDarkTheme -> Color(0xFFE6E8EE)
        else -> Color(0xFF181B22)
    }

    val pagesList = (content as? ChapterContent.Pages)?.pages.orEmpty()
    val effectiveGenres = remember(loadedGenres, libraryEntity) {
        if (loadedGenres.isNotEmpty()) loadedGenres
        else libraryEntity?.genresCsv?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() }.orEmpty()
    }
    val effectiveAltTitle = libraryEntity?.altTitle?.takeIf { it.isNotBlank() }
        ?: repository.getCachedManga(mangaKey)?.altTitle.orEmpty()
    val effectiveReaderMode = remember(
        manualModeOverride,
        autoSwitchMangaManhwa,
        isNovel,
        loadedTitleType,
        effectiveGenres,
        effectiveAltTitle,
        readerMode
    ) {
        when {
            manualModeOverride != null -> manualModeOverride!!
            autoSwitchMangaManhwa && !isNovel -> ReaderMode.detectForTitle(
                titleType = loadedTitleType,
                genres = effectiveGenres,
                altTitle = effectiveAltTitle,
                fallback = readerMode
            )
            else -> readerMode
        }
    }
    val isVerticalMode = isNovel || effectiveReaderMode == ReaderMode.VERTICAL

    LaunchedEffect(isVerticalMode, showChaptersSheet, showSettingsSheet, isLoading) {
        if (!isVerticalMode || showChaptersSheet || showSettingsSheet || isLoading) {
            autoScrollActive = false
        }
    }

    // Smooth vertical scroll accumulator (used when scroll smoothing is enabled; bypassed when disabled)
    val pendingSmoothDelta = remember { floatArrayOf(0f) }

    // Frame-synced smooth scroll loop (eliminates overlapping animateScrollBy jitter & frame skips)
    LaunchedEffect(activeListState, readerDisableSmoothing) {
        val ls = activeListState
        if (ls == null || readerDisableSmoothing) {
            pendingSmoothDelta[0] = 0f
            return@LaunchedEffect
        }
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                val rem = pendingSmoothDelta[0]
                if (abs(rem) > 0.35f) {
                    if (lastNanos != 0L) {
                        val dtSec = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.033f)
                        val factor = 1f - exp(-18f * dtSec)
                        val step = rem * factor
                        val consumed = ls.dispatchRawDelta(step)
                        if (abs(consumed) < 0.05f) {
                            pendingSmoothDelta[0] = 0f
                        } else {
                            pendingSmoothDelta[0] = rem - step
                        }
                    }
                    lastNanos = frameNanos
                } else {
                    if (rem != 0f) {
                        ls.dispatchRawDelta(rem)
                        pendingSmoothDelta[0] = 0f
                    }
                    lastNanos = 0L
                }
            }
        }
    }

    // Frame-synced smooth browser-like autoscroll loop (60–144 FPS via dispatchRawDelta)
    LaunchedEffect(autoScrollActive, activeListState) {
        val ls = activeListState
        if (!autoScrollActive || ls == null) return@LaunchedEffect
        pendingSmoothDelta[0] = 0f
        var lastNanos = 0L
        while (autoScrollActive) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dtSec = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    val velocity = computeAutoScrollVelocity(autoScrollPointer.y - autoScrollAnchor.y)
                    if (velocity != 0f) {
                        ls.dispatchRawDelta(velocity * dtSec)
                    }
                }
                lastNanos = frameNanos
            }
        }
    }

    fun clampPagedOffset(raw: Offset, bounds: Offset = pagedPanBounds): Offset = Offset(
        x = raw.x.coerceIn(-bounds.x, bounds.x),
        y = raw.y.coerceIn(-bounds.y, bounds.y)
    )

    fun setZoom(next: Float) {
        val prev = readerImageZoom
        val clamped = next.coerceIn(0.50f, 3.00f)
        repository.preferences.setReaderImageZoom(clamped)
        if (clamped <= 1.01f) {
            pagedOffset = Offset.Zero
        } else if (prev > 0.1f) {
            val ratio = clamped / prev
            pagedOffset = Offset(pagedOffset.x * ratio, pagedOffset.y * ratio)
        }
    }

    fun scrollVerticalByPixels(px: Float) {
        val ls = activeListState ?: return
        if (readerDisableSmoothing) {
            pendingSmoothDelta[0] = 0f
            ls.dispatchRawDelta(px)
        } else {
            pendingSmoothDelta[0] = (pendingSmoothDelta[0] + px).coerceIn(-3600f, 3600f)
        }
    }

    fun scrollVerticalByFraction(fraction: Float) {
        val px = (viewportHeightPx * fraction).coerceIn(-1200f, 1200f)
        scrollVerticalByPixels(px)
    }

    fun navigatePagedDelta(delta: Int) {
        val ps = activePagerState ?: return
        if (pagesList.isEmpty()) return
        val next = ps.currentPage + delta
        if (next in pagesList.indices) {
            pagedOffset = Offset.Zero
            alignNewPageToTop = readerImageZoom > 1.02f
            scope.launch { ps.scrollToPage(next) }
        } else if (next >= pagesList.size && nextChapter != null) {
            switchToChapter(nextChapter, markCurrentFinished = true)
        } else if (next < 0 && prevChapter != null) {
            switchToChapter(prevChapter, markCurrentFinished = false)
        }
    }

    val zoomPercent = (readerImageZoom * 100f).roundToInt()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(readerBgColor)
            .onSizeChanged { viewportHeightPx = it.height.coerceAtLeast(300) }
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Escape -> {
                        when {
                            autoScrollActive -> autoScrollActive = false
                            showChaptersSheet -> showChaptersSheet = false
                            showSettingsSheet -> showSettingsSheet = false
                            isFullscreen -> onExitFullscreen()
                            else -> onBack()
                        }
                        true
                    }
                    Key.F11, Key.F -> {
                        onToggleFullscreen()
                        true
                    }
                    Key.H -> {
                        showReaderUi = !showReaderUi
                        true
                    }
                    Key.LeftBracket -> {
                        prevChapter?.let { switchToChapter(it, markCurrentFinished = false) }
                        true
                    }
                    Key.RightBracket -> {
                        nextChapter?.let { switchToChapter(it, markCurrentFinished = true) }
                        true
                    }
                    Key.DirectionRight, Key.D -> {
                        if (isVerticalMode) {
                            scrollVerticalByFraction(0.75f)
                        } else {
                            navigatePagedDelta(1)
                        }
                        true
                    }
                    Key.DirectionLeft, Key.A -> {
                        if (isVerticalMode) {
                            scrollVerticalByFraction(-0.75f)
                        } else {
                            navigatePagedDelta(-1)
                        }
                        true
                    }
                    Key.Spacebar, Key.PageDown -> {
                        if (isVerticalMode) {
                            scrollVerticalByFraction(0.80f)
                        } else {
                            navigatePagedDelta(1)
                        }
                        true
                    }
                    Key.PageUp -> {
                        if (isVerticalMode) {
                            scrollVerticalByFraction(-0.80f)
                        } else {
                            navigatePagedDelta(-1)
                        }
                        true
                    }
                    Key.DirectionDown, Key.S -> {
                        if (isVerticalMode) {
                            scrollVerticalByFraction(0.35f)
                            true
                        } else if (pagedPanBounds.y > 1f) {
                            pagedOffset = clampPagedOffset(pagedOffset + Offset(0f, -viewportHeightPx * 0.28f))
                            true
                        } else false
                    }
                    Key.DirectionUp, Key.W -> {
                        if (isVerticalMode) {
                            scrollVerticalByFraction(-0.35f)
                            true
                        } else if (pagedPanBounds.y > 1f) {
                            pagedOffset = clampPagedOffset(pagedOffset + Offset(0f, viewportHeightPx * 0.28f))
                            true
                        } else false
                    }
                    Key.Equals, Key.NumPadAdd -> {
                        if (isNovel) {
                            repository.preferences.setNovelFontSize(novelFontSize + 1)
                        } else {
                            setZoom(readerImageZoom + 0.15f)
                        }
                        true
                    }
                    Key.Minus, Key.NumPadSubtract -> {
                        if (isNovel) {
                            repository.preferences.setNovelFontSize(novelFontSize - 1)
                        } else {
                            setZoom(readerImageZoom - 0.15f)
                        }
                        true
                    }
                    Key.Zero, Key.NumPad0 -> {
                        if (!isNovel) {
                            setZoom(1.0f)
                        }
                        true
                    }
                    else -> false
                }
            }
            // Browser-style middle-click autoscroll:
            // - Quick middle-click toggles continuous autoscroll ON/OFF
            // - Holding middle button while moving scrolls until you release the wheel
            .onPointerEvent(PointerEventType.Press, pass = PointerEventPass.Initial) { pointerEvent ->
                val canAutoScroll = isVerticalMode && !isLoading && errorMsg == null && !showChaptersSheet && !showSettingsSheet
                if (canAutoScroll && pointerEvent.button == PointerButton.Tertiary) {
                    val pos = pointerEvent.changes.firstOrNull()?.position ?: Offset.Zero
                    pointerEvent.changes.forEach { it.consume() }
                    if (autoScrollActive) {
                        autoScrollActive = false
                        middleButtonHeld = false
                    } else {
                        autoScrollAnchor = pos
                        autoScrollPointer = pos
                        middlePressTimeMs = System.currentTimeMillis()
                        middleDraggedWhileHeld = false
                        middleButtonHeld = true
                        autoScrollActive = true
                    }
                } else if (autoScrollActive) {
                    pointerEvent.changes.forEach { it.consume() }
                    autoScrollActive = false
                    middleButtonHeld = false
                }
            }
            .onPointerEvent(PointerEventType.Move, pass = PointerEventPass.Initial) { pointerEvent ->
                if (autoScrollActive) {
                    pointerEvent.changes.firstOrNull()?.position?.let { pos ->
                        autoScrollPointer = pos
                        if (middleButtonHeld && abs(pos.y - autoScrollAnchor.y) >= 18f) {
                            middleDraggedWhileHeld = true
                        }
                    }
                }
            }
            .onPointerEvent(PointerEventType.Release, pass = PointerEventPass.Initial) { pointerEvent ->
                if (middleButtonHeld && (pointerEvent.button == PointerButton.Tertiary || !pointerEvent.buttons.isTertiaryPressed)) {
                    middleButtonHeld = false
                    val heldMs = System.currentTimeMillis() - middlePressTimeMs
                    if (middleDraggedWhileHeld || heldMs >= 260L) {
                        autoScrollActive = false
                    }
                }
            }
            // Intercept Ctrl + Mouse Wheel in PointerEventPass.Initial and consume BEFORE
            // LazyColumn / HorizontalPager ever receives the scroll delta!
            .onPointerEvent(PointerEventType.Scroll, pass = PointerEventPass.Initial) { pointerEvent ->
                val scrollDelta = pointerEvent.changes.firstOrNull()?.scrollDelta ?: Offset.Zero
                val deltaX = scrollDelta.x
                val deltaY = scrollDelta.y
                if (autoScrollActive && !pointerEvent.keyboardModifiers.isCtrlPressed) {
                    autoScrollActive = false
                }
                if (pointerEvent.keyboardModifiers.isCtrlPressed) {
                    pointerEvent.changes.forEach { it.consume() }
                    if (deltaY != 0f) {
                        if (isNovel) {
                            repository.preferences.setNovelFontSize(novelFontSize + if (deltaY < 0) 1 else -1)
                        } else {
                            val step = if (deltaY < 0) 0.10f else -0.10f
                            setZoom(readerImageZoom + step)
                        }
                    }
                } else if (isVerticalMode && deltaY != 0f && !pointerEvent.keyboardModifiers.isShiftPressed &&
                    !showChaptersSheet && !showSettingsSheet && !isLoading && errorMsg == null
                ) {
                    pointerEvent.changes.forEach { it.consume() }
                    val stepPx = if (readerDisableSmoothing) 135f else 150f
                    scrollVerticalByPixels(deltaY * stepPx)
                } else if (!isVerticalMode) {
                    val hasPanRoom = pagedPanBounds.y > 1f || pagedPanBounds.x > 1f
                    if (hasPanRoom && (deltaY != 0f || deltaX != 0f)) {
                        pointerEvent.changes.forEach { it.consume() }
                        val panStep = 95f
                        val dx = when {
                            deltaX != 0f -> -deltaX * panStep
                            pointerEvent.keyboardModifiers.isShiftPressed -> -deltaY * panStep
                            else -> 0f
                        }
                        val dy = if (!pointerEvent.keyboardModifiers.isShiftPressed) -deltaY * panStep else 0f
                        pagedOffset = clampPagedOffset(pagedOffset + Offset(dx, dy))
                    } else if (!hasPanRoom && deltaY != 0f) {
                        val now = System.currentTimeMillis()
                        if (now - lastWheelFlipMs >= 160L) {
                            lastWheelFlipMs = now
                            pointerEvent.changes.forEach { it.consume() }
                            if (deltaY > 0f) navigatePagedDelta(1) else navigatePagedDelta(-1)
                        }
                    }
                }
            }
    ) {
        when {
            isLoading -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(10.dp))
                        Text("Загрузка главы...", color = barSubtleColor, fontSize = 13.5.sp)
                    }
                }
            }

            errorMsg != null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(errorMsg!!, color = barContentColor, fontSize = 14.5.sp)
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = onBack) { Text("Назад") }
                    }
                }
            }

            content is ChapterContent.NovelText -> {
                val novel = content as ChapterContent.NovelText
                val loadedChapter = currentChapter
                key(currentChapterId, contentLoadVersion) {
                    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialPageForContent)
                    LaunchedEffect(listState) { activeListState = listState }
                    LaunchedEffect(listState, loadedChapter, novel) {
                        if (loadedChapter != null && novel.paragraphs.isNotEmpty()) {
                            snapshotFlow { listState.firstVisibleItemIndex }.collect { idx ->
                                val clamped = idx.coerceIn(0, novel.paragraphs.lastIndex)
                                currentPageIndex = clamped
                                repository.saveReadingProgress(mangaKey, loadedChapter, clamped, novel.paragraphs.size)
                            }
                        }
                    }

                    var novelBoxW by remember { mutableIntStateOf(1) }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .onSizeChanged { novelBoxW = it.width.coerceAtLeast(1) }
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    onTap = { pos ->
                                        val ratio = pos.x / novelBoxW.toFloat()
                                        when {
                                            ratio < 0.26f -> scrollVerticalByFraction(-0.78f)
                                            ratio > 0.74f -> scrollVerticalByFraction(0.78f)
                                            else -> showReaderUi = !showReaderUi
                                        }
                                    }
                                )
                            },
                        contentAlignment = Alignment.TopCenter
                    ) {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(
                                top = 72.dp,
                                bottom = 96.dp,
                                start = 28.dp,
                                end = 28.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy((novelFontSize * 0.65f).dp),
                            modifier = Modifier
                                .widthIn(max = 820.dp)
                                .fillMaxSize()
                        ) {
                            item {
                                Text(
                                    text = novel.title,
                                    fontSize = (novelFontSize + 5).sp,
                                    lineHeight = (novelFontSize + 12).sp,
                                    fontWeight = FontWeight.Bold,
                                    color = novelTextColor,
                                    modifier = Modifier.padding(bottom = 10.dp)
                                )
                            }
                            itemsIndexed(novel.paragraphs, key = { idx, _ -> "p_$idx" }) { _, paragraph ->
                                Text(
                                    text = paragraph,
                                    fontSize = novelFontSize.sp,
                                    lineHeight = (novelFontSize * 1.6f).sp,
                                    color = novelTextColor
                                )
                            }
                            item {
                                ChapterEndFooter(
                                    nextChapter = nextChapter,
                                    subtleColor = barSubtleColor,
                                    onNext = { switchToChapter(it, markCurrentFinished = true) }
                                )
                            }
                        }
                        VerticalScrollbar(
                            adapter = rememberScrollbarAdapter(listState),
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .fillMaxHeight()
                                .padding(end = 4.dp, top = 56.dp, bottom = 60.dp)
                        )
                    }
                }
            }

            content is ChapterContent.Pages -> {
                val pages = (content as ChapterContent.Pages).pages
                val loadedChapter = currentChapter
                val skiaCache = remember(currentChapterId, contentLoadVersion) { ChapterSkiaImageCache(maxEntries = 16) }
                val pageAspectRatios = remember(currentChapterId, contentLoadVersion) { mutableStateMapOf<Int, Float>() }

                DisposableEffect(skiaCache) {
                    onDispose { skiaCache.clear() }
                }

                // Proactively pre-decode adjacent pages [-1..+3] into Coil memory cache so scrolling up/down never drops frames
                LaunchedEffect(currentPageIndex, pages, loadedChapter?.uniqueKey, selectedServerId) {
                    if (pages.isEmpty()) return@LaunchedEffect
                    val chapterKey = loadedChapter?.uniqueKey.orEmpty()
                    val loader = SingletonImageLoader.get(PlatformContext.INSTANCE)
                    val startIdx = (currentPageIndex - 1).coerceAtLeast(0)
                    val endIdx = (currentPageIndex + 3).coerceAtMost(pages.lastIndex)
                    for (i in startIdx..endIdx) {
                        val p = pages[i]
                        val req = buildReaderPageRequest(p, chapterKey, selectedServerId, repository.frameCache)
                        loader.enqueue(req)
                    }
                }

                key(currentChapterId, contentLoadVersion, effectiveReaderMode) {
                    if (isVerticalMode) {
                        val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialPageForContent)
                        LaunchedEffect(listState) {
                            activeListState = listState
                            activePagerState = null
                        }
                        LaunchedEffect(listState, loadedChapter, pages) {
                            if (loadedChapter != null && pages.isNotEmpty()) {
                                snapshotFlow { listState.firstVisibleItemIndex }.collectLatest { idx ->
                                    val clamped = idx.coerceIn(0, pages.lastIndex)
                                    currentPageIndex = clamped
                                    delay(120L)
                                    repository.saveReadingProgress(mangaKey, loadedChapter, clamped, pages.size)
                                }
                            }
                        }

                        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                            val viewportWidth = maxWidth
                            val baseWidth = viewportWidth * (readerPageWidthPercent / 100f)
                            val scaledWidth = baseWidth * readerImageZoom
                            val hScroll = rememberScrollState()
                            val needsHScroll = scaledWidth > viewportWidth
                            var containerWidthPx by remember { mutableIntStateOf(1) }

                            LaunchedEffect(needsHScroll) {
                                if (needsHScroll && hScroll.maxValue > 0 && hScroll.value == 0) {
                                    hScroll.scrollTo(hScroll.maxValue / 2)
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .onSizeChanged { containerWidthPx = it.width.coerceAtLeast(1) }
                                    .onPointerEvent(PointerEventType.Scroll, pass = PointerEventPass.Initial) { ev ->
                                        if (needsHScroll && ev.keyboardModifiers.isShiftPressed && !ev.keyboardModifiers.isCtrlPressed) {
                                            val dy = ev.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                                            if (dy != 0f) {
                                                ev.changes.forEach { it.consume() }
                                                scope.launch {
                                                    val target = (hScroll.value + (dy * 95f).roundToInt()).coerceIn(0, hScroll.maxValue)
                                                    hScroll.scrollTo(target)
                                                }
                                            }
                                        }
                                    }
                                    .pointerInput(Unit) {
                                        detectTapGestures(
                                            onTap = { pos ->
                                                val ratio = pos.x / containerWidthPx.toFloat()
                                                when {
                                                    ratio < 0.28f -> scrollVerticalByFraction(-0.78f)
                                                    ratio > 0.72f -> scrollVerticalByFraction(0.78f)
                                                    else -> showReaderUi = !showReaderUi
                                                }
                                            }
                                        )
                                    },
                                contentAlignment = Alignment.TopCenter
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .then(if (needsHScroll) Modifier.horizontalScroll(hScroll) else Modifier),
                                    contentAlignment = Alignment.TopCenter
                                ) {
                                    LazyColumn(
                                        state = listState,
                                        contentPadding = PaddingValues(top = 0.dp, bottom = 72.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier
                                            .width(if (needsHScroll) scaledWidth else viewportWidth)
                                            .fillMaxHeight()
                                    ) {
                                        itemsIndexed(pages, key = { idx, p -> "${idx}_${p.imageUrl}" }) { _, page ->
                                            ReaderPageImage(
                                                page = page,
                                                chapterKey = loadedChapter?.uniqueKey.orEmpty(),
                                                serverId = selectedServerId,
                                                frameCache = repository.frameCache,
                                                skiaCache = skiaCache,
                                                knownAspectRatio = pageAspectRatios[page.index],
                                                onAspectRatioKnown = { ratio ->
                                                    if (pageAspectRatios[page.index] != ratio) {
                                                        pageAspectRatios[page.index] = ratio
                                                    }
                                                },
                                                modifier = Modifier.width(scaledWidth)
                                            )
                                        }
                                        item {
                                            ChapterEndFooter(
                                                nextChapter = nextChapter,
                                                subtleColor = barSubtleColor,
                                                onNext = { switchToChapter(it, markCurrentFinished = true) }
                                            )
                                        }
                                    }
                                }
                                VerticalScrollbar(
                                    adapter = rememberScrollbarAdapter(listState),
                                    modifier = Modifier
                                        .align(Alignment.CenterEnd)
                                        .fillMaxHeight()
                                        .padding(end = 4.dp, top = 56.dp, bottom = 60.dp)
                                )
                            }
                        }
                    } else {
                        val pagerState = rememberPagerState(
                            initialPage = initialPageForContent.coerceIn(0, (pages.size - 1).coerceAtLeast(0)),
                            pageCount = { pages.size.coerceAtLeast(1) }
                        )
                        LaunchedEffect(pagerState) {
                            activePagerState = pagerState
                            activeListState = null
                        }
                        LaunchedEffect(pagerState, loadedChapter, pages) {
                            if (loadedChapter != null && pages.isNotEmpty()) {
                                snapshotFlow { pagerState.currentPage }.collect { idx ->
                                    currentPageIndex = idx
                                    pagedOffset = Offset.Zero
                                    alignNewPageToTop = readerImageZoom > 1.02f
                                    repository.saveReadingProgress(mangaKey, loadedChapter, idx, pages.size)
                                }
                            }
                        }

                        HorizontalPager(
                            state = pagerState,
                            beyondViewportPageCount = 1,
                            userScrollEnabled = false,
                            modifier = Modifier.fillMaxSize()
                        ) { pageIdx ->
                            val isActivePage = pageIdx == pagerState.currentPage
                            DesktopZoomablePage(
                                page = pages[pageIdx],
                                chapterKey = loadedChapter?.uniqueKey.orEmpty(),
                                serverId = selectedServerId,
                                frameCache = repository.frameCache,
                                skiaCache = skiaCache,
                                isActivePage = isActivePage,
                                zoom = readerImageZoom,
                                offset = if (isActivePage) pagedOffset else Offset.Zero,
                                onPanBoundsChanged = { bounds ->
                                    if (isActivePage) {
                                        pagedPanBounds = bounds
                                        if (alignNewPageToTop && bounds.y > 1f) {
                                            alignNewPageToTop = false
                                            pagedOffset = Offset(0f, bounds.y)
                                        } else {
                                            val clamped = clampPagedOffset(pagedOffset, bounds)
                                            if (clamped != pagedOffset) pagedOffset = clamped
                                        }
                                    }
                                },
                                onOffsetChange = { nextOff ->
                                    if (isActivePage) {
                                        alignNewPageToTop = false
                                        pagedOffset = nextOff
                                    }
                                },
                                onLeftZoneClick = { navigatePagedDelta(-1) },
                                onCenterClick = { showReaderUi = !showReaderUi },
                                onRightZoneClick = { navigatePagedDelta(1) }
                            )
                        }
                    }
                }
            }
        }

        // Browser-style middle-click autoscroll anchor indicator
        if (autoScrollActive && isVerticalMode) {
            val anchor = autoScrollAnchor
            val dy = autoScrollPointer.y - anchor.y
            val accentColor = MaterialTheme.colorScheme.primary
            Canvas(modifier = Modifier.fillMaxSize()) {
                val radius = 17.dp.toPx()
                drawCircle(
                    color = Color.Black.copy(alpha = 0.72f),
                    radius = radius,
                    center = anchor
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.85f),
                    radius = radius,
                    center = anchor,
                    style = Stroke(width = 1.6.dp.toPx())
                )
                // Center dot
                drawCircle(
                    color = Color.White,
                    radius = 2.6.dp.toPx(),
                    center = anchor
                )
                // Up triangle
                val upColor = if (dy < -16f) accentColor else Color.White.copy(alpha = 0.65f)
                val triW = 4.5.dp.toPx()
                val triH = 4.dp.toPx()
                val upTopY = anchor.y - radius + 4.dp.toPx()
                val upPath = Path().apply {
                    moveTo(anchor.x, upTopY)
                    lineTo(anchor.x - triW, upTopY + triH)
                    lineTo(anchor.x + triW, upTopY + triH)
                    close()
                }
                drawPath(upPath, color = upColor)
                // Down triangle
                val downColor = if (dy > 16f) accentColor else Color.White.copy(alpha = 0.65f)
                val downBotY = anchor.y + radius - 4.dp.toPx()
                val downPath = Path().apply {
                    moveTo(anchor.x, downBotY)
                    lineTo(anchor.x - triW, downBotY - triH)
                    lineTo(anchor.x + triW, downBotY - triH)
                    close()
                }
                drawPath(downPath, color = downColor)
            }
        }

        // Software dimming overlay for Reader Brightness on PC
        val dimAlpha = ((1f - readerBrightness) * 0.78f).coerceIn(0f, 0.72f)
        if (dimAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = dimAlpha))
            )
        }

        // OVERLAY TOP BAR
        AnimatedVisibility(
            visible = showReaderUi,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Surface(
                color = barBgColor,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onBack, modifier = Modifier.size(38.dp)) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Назад (Esc)",
                                tint = barContentColor
                            )
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 8.dp)
                        ) {
                            Text(
                                text = mangaTitle,
                                color = barContentColor,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = currentChapter?.displayTitle ?: "Загрузка...",
                                    color = barSubtleColor,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (isOfflineChapter) {
                                    Icon(
                                        imageVector = Icons.Rounded.CloudOff,
                                        contentDescription = "Оффлайн",
                                        tint = MintSuccess,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                        }

                        if (!isNovel && zoomPercent != 100) {
                            CompactChip(
                                label = "Масштаб $zoomPercent%",
                                selected = true,
                                onClick = { setZoom(1.0f) },
                                modifier = Modifier.padding(end = 8.dp)
                            )
                        }

                        Text(
                            text = "Клик слева/справа • Ctrl+Колесо зум • F11 • Esc",
                            color = barSubtleColor.copy(alpha = 0.78f),
                            fontSize = 11.sp,
                            maxLines = 1,
                            modifier = Modifier.padding(end = 10.dp)
                        )

                        IconButton(
                            enabled = prevChapter != null,
                            onClick = { prevChapter?.let { switchToChapter(it, markCurrentFinished = false) } },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                contentDescription = "Предыдущая глава ([)",
                                tint = if (prevChapter != null) barContentColor else barSubtleColor.copy(alpha = 0.35f)
                            )
                        }
                        IconButton(
                            enabled = nextChapter != null,
                            onClick = { nextChapter?.let { switchToChapter(it, markCurrentFinished = true) } },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = "Следующая глава (])",
                                tint = if (nextChapter != null) barContentColor else barSubtleColor.copy(alpha = 0.35f)
                            )
                        }
                        IconButton(onClick = onToggleFullscreen, modifier = Modifier.size(38.dp)) {
                            Icon(
                                imageVector = if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                contentDescription = "Полный экран (F11)",
                                tint = barContentColor
                            )
                        }
                    }
                    HorizontalDivider(color = barSubtleColor.copy(alpha = 0.16f))
                }
            }
        }

        // OVERLAY BOTTOM BAR
        AnimatedVisibility(
            visible = showReaderUi && totalCount > 0,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    color = Color.Black.copy(alpha = 0.7f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.padding(bottom = 8.dp)
                ) {
                    Text(
                        text = if (isNovel) {
                            "${((currentPageIndex + 1) * 100 / totalCount.coerceAtLeast(1))}%"
                        } else {
                            "${currentPageIndex + 1} / $totalCount"
                        },
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }

                Surface(
                    color = barBgColor,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        HorizontalDivider(color = barSubtleColor.copy(alpha = 0.16f))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = { showChaptersSheet = true },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.FormatListBulleted,
                                    contentDescription = "Список глав",
                                    tint = barContentColor,
                                    modifier = Modifier.size(22.dp)
                                )
                            }

                            SlimReaderSlider(
                                value = currentPageIndex,
                                maxIndex = (totalCount - 1).coerceAtLeast(0),
                                activeColor = MaterialTheme.colorScheme.primary,
                                inactiveColor = barSubtleColor.copy(alpha = 0.35f),
                                onValueChange = { idx ->
                                    currentPageIndex = idx
                                    scope.launch {
                                        if (isVerticalMode) {
                                            activeListState?.scrollToItem(idx)
                                        } else {
                                            activePagerState?.scrollToPage(idx)
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 16.dp)
                            )

                            IconButton(
                                onClick = { showSettingsSheet = true },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = "Настройки ридера",
                                    tint = barContentColor,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // CHAPTERS DIALOG
    if (showChaptersSheet) {
        Dialog(onDismissRequest = { showChaptersSheet = false }) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp,
                modifier = Modifier
                    .widthIn(min = 420.dp, max = 560.dp)
                    .heightIn(max = 560.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = "Главы (${sortedChapters.size})", style = MaterialTheme.typography.titleMedium)
                        IconButton(onClick = { showChaptersSheet = false }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Закрыть")
                        }
                    }
                    HorizontalDivider()
                    LazyColumn(modifier = Modifier.fillMaxWidth()) {
                        items(sortedChapters, key = { it.uniqueKey }) { ch ->
                            val isCurrent = ch.id == currentChapterId
                            val isRead = ch.id in readChapterIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        if (isCurrent) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                                        else Color.Transparent
                                    )
                                    .clickable {
                                        showChaptersSheet = false
                                        if (!isCurrent) switchToChapter(ch, markCurrentFinished = false)
                                    }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isRead) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = "Прочитано",
                                        tint = MintSuccess,
                                        modifier = Modifier
                                            .size(16.dp)
                                            .padding(end = 6.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = ch.displayTitle,
                                        fontSize = 13.5.sp,
                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (isRead) {
                                        Text("Прочитано", fontSize = 11.sp, color = MintSuccess)
                                    }
                                }
                                if (isCurrent) {
                                    SmallBadge(
                                        text = "Текущая",
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = Color.White
                                    )
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                        }
                    }
                }
            }
        }
    }

    // READER SETTINGS DIALOG
    if (showSettingsSheet) {
        Dialog(onDismissRequest = { showSettingsSheet = false }) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp,
                modifier = Modifier
                    .widthIn(min = 440.dp, max = 560.dp)
                    .heightIn(max = 640.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Настройки ридера", style = MaterialTheme.typography.titleMedium)
                        IconButton(onClick = { showSettingsSheet = false }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Закрыть")
                        }
                    }

                    if (!isNovel) {
                        AnimatedReadingModeSelector(
                            selectedMode = effectiveReaderMode,
                            onSelectMode = { chosen ->
                                if (autoSwitchMangaManhwa) {
                                    manualModeOverride = chosen
                                } else {
                                    manualModeOverride = null
                                    repository.preferences.setReaderMode(chosen)
                                }
                            }
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Автопереключение манга / манхва", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = "Манга → горизонтальный, манхва → вертикальный",
                                    fontSize = 11.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = autoSwitchMangaManhwa,
                                onCheckedChange = {
                                    manualModeOverride = null
                                    repository.preferences.setAutoSwitchMangaManhwa(it)
                                }
                            )
                        }

                        // Image Zoom scaling control (50-300%)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.ZoomIn, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Масштаб изображения", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    IconButton(
                                        onClick = { setZoom(readerImageZoom - 0.10f) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(Icons.Rounded.ZoomOut, contentDescription = "Уменьшить", modifier = Modifier.size(16.dp))
                                    }
                                    Text(
                                        text = "$zoomPercent%",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    IconButton(
                                        onClick = { setZoom(readerImageZoom + 0.10f) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(Icons.Rounded.ZoomIn, contentDescription = "Увеличить", modifier = Modifier.size(16.dp))
                                    }
                                    if (zoomPercent != 100) {
                                        CompactChip(
                                            label = "100%",
                                            selected = false,
                                            onClick = { setZoom(1.0f) }
                                        )
                                    }
                                }
                            }
                            SlimReaderSlider(
                                value = zoomPercent,
                                minVal = 50,
                                maxIndex = 300,
                                activeColor = MaterialTheme.colorScheme.primary,
                                inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                                onValueChange = { pct -> setZoom(pct / 100f) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        // Disable scroll smoothing (instant wheel/keyboard scrolling without easing animation)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Отключить сглаживание пролистывания", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = "Мгновенная прокрутка колёсиком и клавишами без плавной анимации",
                                    fontSize = 11.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = readerDisableSmoothing,
                                onCheckedChange = { repository.preferences.setReaderDisableSmoothing(it) }
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Размер шрифта", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { repository.preferences.setNovelFontSize(novelFontSize - 1) }) {
                                    Icon(Icons.Rounded.TextDecrease, contentDescription = "Меньше")
                                }
                                Text("$novelFontSize", fontWeight = FontWeight.Bold)
                                IconButton(onClick = { repository.preferences.setNovelFontSize(novelFontSize + 1) }) {
                                    Icon(Icons.Rounded.TextIncrease, contentDescription = "Больше")
                                }
                            }
                        }
                    }

                    if (!isNovel && isVerticalMode) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.AspectRatio, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Ширина колонки", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                                }
                                Text(
                                    text = "$readerPageWidthPercent%",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            SlimReaderSlider(
                                value = readerPageWidthPercent,
                                minVal = 40,
                                maxIndex = 100,
                                activeColor = MaterialTheme.colorScheme.primary,
                                inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                                onValueChange = { pct ->
                                    repository.preferences.setReaderPageWidthPercent(pct)
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    // Reader Theme
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Тема ридера", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CompactChip(
                                label = "Тёмная",
                                selected = readerDarkTheme && (!isNovel || novelTheme != NovelTheme.SEPIA),
                                onClick = {
                                    repository.preferences.setReaderDarkTheme(true)
                                    if (isNovel) repository.preferences.setNovelTheme(NovelTheme.DARK)
                                }
                            )
                            CompactChip(
                                label = "Светлая",
                                selected = !readerDarkTheme && (!isNovel || novelTheme != NovelTheme.SEPIA),
                                onClick = {
                                    repository.preferences.setReaderDarkTheme(false)
                                    if (isNovel) repository.preferences.setNovelTheme(NovelTheme.LIGHT)
                                }
                            )
                            if (isNovel) {
                                CompactChip(
                                    label = "Сепия",
                                    selected = novelTheme == NovelTheme.SEPIA,
                                    onClick = {
                                        repository.preferences.setReaderDarkTheme(false)
                                        repository.preferences.setNovelTheme(NovelTheme.SEPIA)
                                    }
                                )
                            }
                        }
                    }

                    // Brightness dimming
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val brightnessPct = (readerBrightness * 100).toInt().coerceIn(15, 100)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Brightness6, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Яркость (затемнение)", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Text(
                                text = "$brightnessPct%",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        SlimReaderSlider(
                            value = brightnessPct,
                            minVal = 15,
                            maxIndex = 100,
                            activeColor = MaterialTheme.colorScheme.primary,
                            inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                            onValueChange = { pct ->
                                repository.preferences.setReaderBrightness(pct / 100f)
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // Image server selector
                    if (!isNovel && availableServers.size > 1 && currentSourceId.isNotBlank()) {
                        val activeServerId = selectedServerId?.takeIf { id -> availableServers.any { it.id == id } }
                            ?: availableServers.firstOrNull { it.id == "compress" || it.id == "data" || it.id == "primary" }?.id
                            ?: availableServers.first().id
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Сервер изображений", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                availableServers.forEach { srv ->
                                    CompactChip(
                                        label = srv.label,
                                        selected = activeServerId == srv.id,
                                        onClick = {
                                            if (activeServerId != srv.id) {
                                                repository.preferences.setImageServer(currentSourceId, srv.id)
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            enabled = prevChapter != null,
                            onClick = {
                                showSettingsSheet = false
                                prevChapter?.let { switchToChapter(it, markCurrentFinished = false) }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Пред. глава", fontSize = 12.5.sp)
                        }
                        Button(
                            enabled = nextChapter != null,
                            onClick = {
                                showSettingsSheet = false
                                nextChapter?.let { switchToChapter(it, markCurrentFinished = true) }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("След. глава", fontSize = 12.5.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AnimatedReadingModeSelector(
    selectedMode: ReaderMode,
    onSelectMode: (ReaderMode) -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "reading_mode_anim")
    val animProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "reading_mode_progress"
    )

    val containerBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    val selectedTileBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.95f)
    val primaryColor = MaterialTheme.colorScheme.primary
    val onSurfaceColor = MaterialTheme.colorScheme.onSurface
    val subtleColor = MaterialTheme.colorScheme.onSurfaceVariant
    val handOutlineColor = MaterialTheme.colorScheme.surface

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Режим чтения", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
            Text(text = selectedMode.labelRu, fontSize = 12.sp, color = subtleColor)
        }

        Surface(
            color = containerBg,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val options = listOf(ReaderMode.VERTICAL, ReaderMode.HORIZONTAL)
                options.forEach { mode ->
                    val isSelected = selectedMode == mode
                    val tileBg by animateColorAsState(
                        targetValue = if (isSelected) selectedTileBg else Color.Transparent,
                        label = "tile_bg_${mode.key}"
                    )
                    val borderColor by animateColorAsState(
                        targetValue = if (isSelected) primaryColor.copy(alpha = 0.55f) else Color.Transparent,
                        label = "tile_border_${mode.key}"
                    )
                    Surface(
                        color = tileBg,
                        shape = RoundedCornerShape(10.dp),
                        border = if (isSelected) BorderStroke(1.dp, borderColor) else null,
                        modifier = Modifier
                            .weight(1f)
                            .height(74.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSelectMode(mode) }
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            AnimatedModeGestureIcon(
                                mode = mode,
                                progress = animProgress,
                                isSelected = isSelected,
                                strokeColor = if (isSelected) onSurfaceColor else onSurfaceColor.copy(alpha = 0.78f),
                                accentColor = if (isSelected) primaryColor else onSurfaceColor.copy(alpha = 0.85f),
                                pageColor = subtleColor.copy(alpha = if (isSelected) 0.42f else 0.30f),
                                handOutlineColor = handOutlineColor,
                                modifier = Modifier.size(width = 74.dp, height = 46.dp)
                            )
                            Text(
                                text = mode.labelRu,
                                fontSize = 11.5.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) primaryColor else subtleColor
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AnimatedModeGestureIcon(
    mode: ReaderMode,
    progress: Float,
    isSelected: Boolean,
    strokeColor: Color,
    accentColor: Color,
    pageColor: Color,
    handOutlineColor: Color,
    modifier: Modifier = Modifier
) {
    val handAlpha = when {
        progress < 0.14f -> (progress / 0.14f).coerceIn(0f, 1f)
        progress < 0.72f -> 1f
        progress < 0.88f -> (1f - (progress - 0.72f) / 0.16f).coerceIn(0f, 1f)
        else -> 0f
    }
    val rawSlide = when {
        progress < 0.14f -> 0f
        progress < 0.72f -> ((progress - 0.14f) / 0.58f).coerceIn(0f, 1f)
        else -> 1f
    }
    val easedSlide = rawSlide * rawSlide * (3f - 2f * rawSlide)

    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f

        val phoneW = 21.dp.toPx()
        val phoneH = 31.dp.toPx()
        val phoneLeft = cx - phoneW / 2f
        val phoneTop = cy - phoneH / 2f
        val phoneRadius = 4.dp.toPx()
        val strokeW = 1.8.dp.toPx()
        val inset = 2.6.dp.toPx()

        if (mode == ReaderMode.HORIZONTAL) {
            val sideW = 11.dp.toPx()
            val sideH = 19.dp.toPx()
            val sideTop = cy - sideH / 2f
            val gap = 3.5.dp.toPx()
            drawRoundRect(
                color = pageColor,
                topLeft = Offset(phoneLeft - gap - sideW, sideTop),
                size = Size(sideW, sideH),
                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
            )
            drawRoundRect(
                color = pageColor,
                topLeft = Offset(phoneLeft + phoneW + gap, sideTop),
                size = Size(sideW, sideH),
                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
            )
        }

        val innerLeft = phoneLeft + inset
        val innerTop = phoneTop + inset
        val innerRight = phoneLeft + phoneW - inset
        val innerBottom = phoneTop + phoneH - inset - 2.5.dp.toPx()
        val innerW = innerRight - innerLeft
        val innerH = innerBottom - innerTop

        clipRect(innerLeft, innerTop, innerRight, innerBottom) {
            val pageFill = if (isSelected) accentColor.copy(alpha = 0.28f) else pageColor.copy(alpha = 0.55f)
            if (mode == ReaderMode.HORIZONTAL) {
                val shift = (0.35f - easedSlide * 0.70f) * innerW
                drawRoundRect(
                    color = pageFill,
                    topLeft = Offset(innerLeft + shift, innerTop + 1.dp.toPx()),
                    size = Size(innerW * 0.85f, innerH - 2.dp.toPx()),
                    cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
                )
            } else {
                val shiftY = (0.35f - easedSlide * 0.75f) * innerH
                drawRoundRect(
                    color = pageFill,
                    topLeft = Offset(innerLeft + 1.dp.toPx(), innerTop + shiftY),
                    size = Size(innerW - 2.dp.toPx(), innerH * 0.65f),
                    cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
                )
                drawRoundRect(
                    color = pageFill,
                    topLeft = Offset(innerLeft + 1.dp.toPx(), innerTop + shiftY + innerH * 0.78f),
                    size = Size(innerW - 2.dp.toPx(), innerH * 0.65f),
                    cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
                )
            }
        }

        drawRoundRect(
            color = strokeColor,
            topLeft = Offset(phoneLeft, phoneTop),
            size = Size(phoneW, phoneH),
            cornerRadius = CornerRadius(phoneRadius, phoneRadius),
            style = Stroke(width = strokeW)
        )
        drawLine(
            color = strokeColor.copy(alpha = 0.75f),
            start = Offset(cx - 3.5.dp.toPx(), phoneTop + phoneH - 3.dp.toPx()),
            end = Offset(cx + 3.5.dp.toPx(), phoneTop + phoneH - 3.dp.toPx()),
            strokeWidth = 1.3.dp.toPx(),
            cap = StrokeCap.Round
        )

        if (handAlpha > 0.02f) {
            val handPos = if (mode == ReaderMode.HORIZONTAL) {
                Offset(cx + (7.dp.toPx() - easedSlide * 14.dp.toPx()), cy + 5.5.dp.toPx())
            } else {
                Offset(cx + 7.5.dp.toPx(), cy + (6.5.dp.toPx() - easedSlide * 11.dp.toPx()))
            }
            val handAngle = if (mode == ReaderMode.HORIZONTAL) 16f else -28f
            drawPointingHand(
                center = handPos,
                angleDeg = handAngle,
                fillColor = strokeColor.copy(alpha = handAlpha),
                outlineColor = handOutlineColor.copy(alpha = handAlpha * 0.92f)
            )
        }
    }
}

private fun DrawScope.drawPointingHand(
    center: Offset,
    angleDeg: Float,
    fillColor: Color,
    outlineColor: Color
) {
    val u = 1.dp.toPx()
    withTransform({
        translate(left = center.x, top = center.y)
        rotate(degrees = angleDeg, pivot = Offset.Zero)
    }) {
        val handPath = Path().apply {
            moveTo(-1.3f * u, -1.5f * u)
            lineTo(-1.3f * u, -8.2f * u)
            quadraticTo(-1.3f * u, -9.8f * u, 0f, -9.8f * u)
            quadraticTo(1.3f * u, -9.8f * u, 1.3f * u, -8.2f * u)
            lineTo(1.3f * u, -2.6f * u)
            cubicTo(2.9f * u, -3.1f * u, 3.6f * u, -1.7f * u, 3.6f * u, -0.4f * u)
            cubicTo(5.1f * u, -0.7f * u, 5.7f * u, 0.7f * u, 5.6f * u, 2.0f * u)
            cubicTo(6.9f * u, 2.0f * u, 7.2f * u, 3.5f * u, 6.6f * u, 5.2f * u)
            quadraticTo(5.8f * u, 8.2f * u, 2.2f * u, 8.5f * u)
            lineTo(-1.8f * u, 8.5f * u)
            quadraticTo(-4.8f * u, 7.6f * u, -6.2f * u, 4.2f * u)
            quadraticTo(-7.1f * u, 2.2f * u, -5.6f * u, 1.3f * u)
            quadraticTo(-4.2f * u, 0.6f * u, -2.8f * u, 2.3f * u)
            lineTo(-1.3f * u, 3.0f * u)
            close()
        }
        drawPath(
            path = handPath,
            color = outlineColor,
            style = Stroke(width = 2.2f * u, join = StrokeJoin.Round, cap = StrokeCap.Round)
        )
        drawPath(path = handPath, color = fillColor)
    }
}

@Composable
private fun SlimReaderSlider(
    value: Int,
    maxIndex: Int,
    activeColor: Color,
    inactiveColor: Color,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    minVal: Int = 0
) {
    var widthPx by remember { mutableIntStateOf(1) }
    val span = (maxIndex - minVal).coerceAtLeast(1)
    val fraction = ((value - minVal).toFloat() / span.toFloat()).coerceIn(0f, 1f)

    fun updateFromX(x: Float) {
        val f = (x / widthPx.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
        val next = (minVal + (f * span).roundToInt()).coerceIn(minVal, maxIndex)
        onValueChange(next)
    }

    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = modifier
            .height(28.dp)
            .onSizeChanged { widthPx = it.width }
            .pointerInput(minVal, maxIndex) {
                detectTapGestures { offset -> updateFromX(offset.x) }
            }
            .pointerInput(minVal, maxIndex) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    updateFromX(change.position.x)
                }
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(inactiveColor)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction)
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(activeColor)
        )
        val thumbSizePx = with(LocalDensity.current) { 12.dp.toPx() }
        val thumbOffsetX = fraction * (widthPx - thumbSizePx).coerceAtLeast(0f)
        Box(
            modifier = Modifier
                .graphicsLayer { translationX = thumbOffsetX }
                .size(12.dp)
                .clip(CircleShape)
                .background(activeColor)
        )
    }
}

@Composable
private fun ChapterEndFooter(
    nextChapter: ChapterItem?,
    subtleColor: Color,
    onNext: (ChapterItem) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 32.dp, horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        if (nextChapter != null) {
            Button(onClick = { onNext(nextChapter) }) {
                Text("Следующая: ${nextChapter.displayTitle}", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        } else {
            Text("Конец доступных глав", color = subtleColor, fontSize = 13.5.sp)
        }
    }
}

private fun chooseReaderSamplingMode(effectiveScale: Float): SamplingMode = when {
    effectiveScale < 0.99f -> FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR)
    effectiveScale <= 1.01f -> FilterMipmap(FilterMode.LINEAR, MipmapMode.NONE)
    else -> CubicResampler(0f, 0.5f)
}

private fun buildReaderPageRequest(
    page: PageItem,
    chapterKey: String,
    serverId: String?,
    frameCache: ReaderFrameCacheManager
): ImageRequest {
    val cachedFile = if (page.localPath.isNullOrBlank() && chapterKey.isNotBlank()) {
        frameCache.getExistingCachedFile(chapterKey, page.index, serverId)
    } else {
        null
    }
    val data: Any = when {
        !page.localPath.isNullOrBlank() -> File(page.localPath)
        cachedFile != null -> cachedFile
        else -> page.imageUrl
    }
    val builder = ImageRequest.Builder(PlatformContext.INSTANCE)
        .data(data)
        .size(CoilSize.ORIGINAL)
        .maxBitmapSize(CoilSize(4096, 16384))
    if (data is String && !page.referer.isNullOrBlank()) {
        builder.httpHeaders(
            NetworkHeaders.Builder()
                .set("Referer", page.referer)
                .build()
        )
    }
    return builder.build()
}

@Composable
private fun rememberReaderPageRequest(
    page: PageItem,
    chapterKey: String,
    serverId: String?,
    frameCache: ReaderFrameCacheManager
): ImageRequest = remember(page, chapterKey, serverId) {
    buildReaderPageRequest(page, chapterKey, serverId, frameCache)
}

@Composable
private fun DesktopZoomablePage(
    page: PageItem,
    chapterKey: String,
    serverId: String?,
    frameCache: ReaderFrameCacheManager,
    skiaCache: ChapterSkiaImageCache,
    isActivePage: Boolean,
    zoom: Float,
    offset: Offset,
    onPanBoundsChanged: (Offset) -> Unit,
    onOffsetChange: (Offset) -> Unit,
    onLeftZoneClick: () -> Unit,
    onCenterClick: () -> Unit,
    onRightZoneClick: () -> Unit
) {
    val request = rememberReaderPageRequest(page, chapterKey, serverId, frameCache)
    val painter = rememberAsyncImagePainter(
        model = request,
        filterQuality = FilterQuality.Medium
    )
    val state by painter.state.collectAsState()

    var boxWidth by remember { mutableIntStateOf(1) }
    var boxHeight by remember { mutableIntStateOf(1) }

    val loadedBitmapImage = (state as? AsyncImagePainter.State.Success)?.result?.image as? BitmapImage
    val srcW = loadedBitmapImage?.width?.coerceAtLeast(1) ?: 0
    val srcH = loadedBitmapImage?.height?.coerceAtLeast(1) ?: 0

    val fitScale = if (srcW > 0 && srcH > 0) {
        min(boxWidth.toFloat() / srcW.toFloat(), boxHeight.toFloat() / srcH.toFloat())
    } else {
        1f
    }
    val dispW = if (srcW > 0) srcW * fitScale * zoom else boxWidth * zoom
    val dispH = if (srcH > 0) srcH * fitScale * zoom else boxHeight * zoom
    val maxPanX = ((dispW - boxWidth) / 2f).coerceAtLeast(0f)
    val maxPanY = ((dispH - boxHeight) / 2f).coerceAtLeast(0f)

    LaunchedEffect(isActivePage, maxPanX, maxPanY, srcW, srcH) {
        if (isActivePage && srcW > 0 && srcH > 0) {
            onPanBoundsChanged(Offset(maxPanX, maxPanY))
        }
    }

    val currentOffset by rememberUpdatedState(offset)
    val currentMaxPanX by rememberUpdatedState(maxPanX)
    val currentMaxPanY by rememberUpdatedState(maxPanY)
    val canPan = maxPanX > 1f || maxPanY > 1f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged {
                boxWidth = it.width.coerceAtLeast(1)
                boxHeight = it.height.coerceAtLeast(1)
            }
            .pointerInput(boxWidth) {
                // Single-click zones (no double-tap delay so clicking left/right turns pages instantly!)
                detectTapGestures(
                    onTap = { pos ->
                        val ratio = pos.x / boxWidth.toFloat()
                        when {
                            ratio < 0.30f -> onLeftZoneClick()
                            ratio > 0.70f -> onRightZoneClick()
                            else -> onCenterClick()
                        }
                    }
                )
            }
            .pointerInput(canPan) {
                if (canPan) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        val nextX = (currentOffset.x + dragAmount.x).coerceIn(-currentMaxPanX, currentMaxPanX)
                        val nextY = (currentOffset.y + dragAmount.y).coerceIn(-currentMaxPanY, currentMaxPanY)
                        onOffsetChange(Offset(nextX, nextY))
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        when (val s = state) {
            is AsyncImagePainter.State.Loading, is AsyncImagePainter.State.Empty -> {
                CircularProgressIndicator(modifier = Modifier.size(28.dp))
            }
            is AsyncImagePainter.State.Error -> {
                Box(
                    modifier = Modifier
                        .padding(16.dp)
                        .background(Color(0xFF1A1D26), RoundedCornerShape(10.dp))
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Не удалось загрузить стр. ${page.index + 1}",
                        color = Color.LightGray,
                        fontSize = 13.5.sp
                    )
                }
            }
            is AsyncImagePainter.State.Success -> {
                val bmpImg = s.result.image as? BitmapImage
                if (bmpImg != null) {
                    val skiaImage = remember(bmpImg, skiaCache) { skiaCache.getOrCreate(bmpImg) }
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        if (skiaImage.isClosed) return@Canvas
                        val imgW = skiaImage.width.toFloat().coerceAtLeast(1f)
                        val imgH = skiaImage.height.toFloat().coerceAtLeast(1f)
                        val scaleFit = min(size.width / imgW, size.height / imgH)
                        val targetW = imgW * scaleFit * zoom
                        val targetH = imgH * scaleFit * zoom
                        val limX = ((targetW - size.width) / 2f).coerceAtLeast(0f)
                        val limY = ((targetH - size.height) / 2f).coerceAtLeast(0f)
                        val cx = size.width / 2f + offset.x.coerceIn(-limX, limX)
                        val cy = size.height / 2f + offset.y.coerceIn(-limY, limY)

                        val left = (cx - targetW / 2f).roundToInt().toFloat()
                        val top = (cy - targetH / 2f).roundToInt().toFloat()
                        val right = (cx + targetW / 2f).roundToInt().toFloat()
                        val bottom = (cy + targetH / 2f).roundToInt().toFloat()

                        val effectiveScale = (right - left) / imgW
                        val sampling = chooseReaderSamplingMode(effectiveScale)
                        clipRect {
                            drawIntoCanvas { canvas ->
                                canvas.nativeCanvas.drawImageRect(
                                    image = skiaImage,
                                    src = SkiaRect.makeWH(imgW, imgH),
                                    dst = SkiaRect.makeLTRB(left, top, right, bottom),
                                    samplingMode = sampling,
                                    paint = null,
                                    strict = true
                                )
                            }
                        }
                    }
                } else {
                    Image(
                        painter = painter,
                        contentDescription = "Страница ${page.index + 1}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = zoom
                                scaleY = zoom
                                translationX = offset.x
                                translationY = offset.y
                            }
                    )
                }
            }
        }
    }
}

@Composable
private fun ReaderPageImage(
    page: PageItem,
    chapterKey: String,
    serverId: String?,
    frameCache: ReaderFrameCacheManager,
    skiaCache: ChapterSkiaImageCache,
    knownAspectRatio: Float? = null,
    onAspectRatioKnown: (Float) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val request = rememberReaderPageRequest(page, chapterKey, serverId, frameCache)
    val painter = rememberAsyncImagePainter(
        model = request,
        filterQuality = FilterQuality.Medium
    )
    val state by painter.state.collectAsState()

    when (val s = state) {
        is AsyncImagePainter.State.Loading, is AsyncImagePainter.State.Empty -> {
            val placeholderModifier = if (knownAspectRatio != null) {
                modifier.aspectRatio(knownAspectRatio)
            } else {
                modifier.aspectRatio(0.70f)
            }
            Box(
                modifier = placeholderModifier,
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp))
            }
        }
        is AsyncImagePainter.State.Error -> {
            Box(
                modifier = modifier
                    .height(220.dp)
                    .padding(16.dp)
                    .background(Color(0xFF1A1D26), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Не удалось загрузить стр. ${page.index + 1}",
                    color = Color.LightGray,
                    fontSize = 13.5.sp
                )
            }
        }
        is AsyncImagePainter.State.Success -> {
            val bmpImg = s.result.image as? BitmapImage
            if (bmpImg != null) {
                val skiaImage = remember(bmpImg, skiaCache) { skiaCache.getOrCreate(bmpImg) }
                val ratio = (skiaImage.width.toFloat() / skiaImage.height.toFloat().coerceAtLeast(1f)).coerceIn(0.05f, 10f)
                LaunchedEffect(ratio) { onAspectRatioKnown(ratio) }
                Canvas(modifier = modifier.aspectRatio(ratio)) {
                    if (skiaImage.isClosed) return@Canvas
                    val imgW = skiaImage.width.toFloat().coerceAtLeast(1f)
                    val imgH = skiaImage.height.toFloat().coerceAtLeast(1f)
                    val dstW = size.width.roundToInt().toFloat().coerceAtLeast(1f)
                    val dstH = size.height.roundToInt().toFloat().coerceAtLeast(1f)
                    val effectiveScale = dstW / imgW
                    val sampling = chooseReaderSamplingMode(effectiveScale)
                    drawIntoCanvas { canvas ->
                        canvas.nativeCanvas.drawImageRect(
                            image = skiaImage,
                            src = SkiaRect.makeWH(imgW, imgH),
                            dst = SkiaRect.makeWH(dstW, dstH),
                            samplingMode = sampling,
                            paint = null,
                            strict = true
                        )
                    }
                }
            } else {
                Image(
                    painter = painter,
                    contentDescription = "Страница ${page.index + 1}",
                    contentScale = ContentScale.FillWidth,
                    modifier = modifier
                )
            }
        }
    }
}
