package com.mangaflow.app.ui.screens

import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.mangaflow.app.data.model.ChapterItem
import com.mangaflow.app.data.model.DownloadStatus
import com.mangaflow.app.data.model.MangaDetails
import com.mangaflow.app.data.model.MangaItem
import com.mangaflow.app.data.model.MangaLanguage
import com.mangaflow.app.data.repository.LibraryStatusIndex
import com.mangaflow.app.data.repository.MangaRepository
import com.mangaflow.app.ui.components.CategoryPickerSheet
import com.mangaflow.app.ui.components.CompactChip
import com.mangaflow.app.ui.components.CompactTopBar
import com.mangaflow.app.ui.components.MangaCoverImage
import com.mangaflow.app.ui.components.SmallBadge
import com.mangaflow.app.ui.theme.AmberWarn
import com.mangaflow.app.ui.theme.MintSuccess
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MangaDetailsScreen(
    mangaKey: String,
    repository: MangaRepository,
    onBack: () -> Unit,
    onOpenReader: (mangaKey: String, chapterId: String) -> Unit
) {
    val selectedGlobalLang by repository.preferences.selectedLanguage.collectAsState()
    var activeMangaKey by remember(mangaKey) { mutableStateOf(mangaKey) }

    val libraryEntity by repository.observeLibraryManga(activeMangaKey).collectAsState(initial = null)
    val allLibraryItems by repository.observeLibrary().collectAsState(initial = emptyList())
    val libraryStatusIndex = remember(allLibraryItems) { LibraryStatusIndex(allLibraryItems) }
    val progressList by repository.observeProgressForManga(activeMangaKey).collectAsState(initial = emptyList())
    val downloadedList by repository.observeDownloadsForManga(activeMangaKey).collectAsState(initial = emptyList())
    val activeTasks by repository.downloadManager.activeTasks.collectAsState()
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var details by remember(mangaKey) { mutableStateOf<MangaDetails?>(null) }
    var firstChapterProbedPaid by remember(mangaKey) { mutableStateOf(false) }
    var isProbingFirstChapter by remember(mangaKey) { mutableStateOf(false) }
    var alternativeSources by remember(mangaKey) {
        mutableStateOf(repository.getKnownAlternativeSources(mangaKey))
    }
    var switchedFromSource by remember(mangaKey) { mutableStateOf<String?>(null) }
    var isLoading by remember(mangaKey) { mutableStateOf(true) }
    var isSearchingSites by remember(mangaKey) { mutableStateOf(false) }
    var errorMsg by remember(mangaKey) { mutableStateOf<String?>(null) }
    var expandDescription by remember { mutableStateOf(false) }
    var reverseOrder by remember { mutableStateOf(false) }
    var chapterLangFilter by remember { mutableStateOf(MangaLanguage.ALL) }
    var selectedTranslator by remember { mutableStateOf<String?>(null) }
    var showCategorySheet by remember { mutableStateOf(false) }
    var showTranslatorSheet by remember { mutableStateOf(false) }
    var showDownloadSheet by remember { mutableStateOf(false) }
    var showSourceSwitcher by remember { mutableStateOf(false) }

    val readChapterIds = remember(progressList) {
        progressList.filter { it.isRead }.map { it.chapterId }.toSet()
    }
    val downloadedKeys = remember(downloadedList) {
        downloadedList.map { it.chapterKey }.toSet()
    }

    fun loadDetails(targetKey: String, allowAutoFallback: Boolean) {
        scope.launch {
            isLoading = true
            errorMsg = null
            if (!allowAutoFallback) {
                switchedFromSource = null
            }
            try {
                val resolved = repository.getMangaDetailsWithAutoFallback(
                    uniqueKey = targetKey,
                    language = selectedGlobalLang,
                    autoFallback = allowAutoFallback
                )
                activeMangaKey = resolved.activeMangaKey
                details = resolved.details
                alternativeSources = resolved.alternatives.ifEmpty { listOf(resolved.details.manga) }
                switchedFromSource = resolved.switchedFromSource
                selectedTranslator = null
                chapterLangFilter = MangaLanguage.ALL
            } catch (e: Exception) {
                errorMsg = e.message ?: "Не удалось загрузить информацию"
            } finally {
                isLoading = false
            }
        }
    }

    LaunchedEffect(mangaKey) {
        activeMangaKey = mangaKey
        loadDetails(mangaKey, allowAutoFallback = true)
    }

    val ascendingAllChapters = remember(details) {
        details?.chapters.orEmpty().sortedWith(
            compareBy<ChapterItem>(
                { it.volume.toDoubleOrNull() ?: Double.MAX_VALUE },
                { it.number.toDoubleOrNull() ?: Double.MAX_VALUE }
            )
        )
    }
    val firstChapter = ascendingAllChapters.firstOrNull()
    val paidChaptersCount = remember(details) { details?.chapters.orEmpty().count { it.isPaid } }
    val firstChapterPaidStatic = firstChapter?.isPaid == true

    // Active check of the first chapter: if the 1st chapter is paid/locked, likely the rest are too!
    LaunchedEffect(details?.manga?.uniqueKey, firstChapter?.uniqueKey) {
        firstChapterProbedPaid = false
        val ch = firstChapter ?: return@LaunchedEffect
        if (ch.isPaid || ch.uniqueKey in downloadedKeys) {
            isProbingFirstChapter = false
            return@LaunchedEffect
        }
        isProbingFirstChapter = true
        firstChapterProbedPaid = try {
            repository.isChapterLockedOrPaidOnSource(ch)
        } catch (_: Exception) {
            false
        } finally {
            isProbingFirstChapter = false
        }
    }

    val translatorsWithCounts = remember(details) {
        details?.chapters.orEmpty()
            .filter { it.scanlator.isNotBlank() }
            .groupingBy { it.scanlator }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { it.key to it.value }
    }
    val hasMultipleTranslators = translatorsWithCounts.size > 1

    val displayedChapters = remember(details, reverseOrder, chapterLangFilter, selectedTranslator) {
        val filtered = details?.chapters.orEmpty().filter { ch ->
            (chapterLangFilter == MangaLanguage.ALL || ch.language == chapterLangFilter) &&
                (selectedTranslator == null || ch.scanlator == selectedTranslator)
        }
        val ascending = filtered.sortedWith(
            compareBy<ChapterItem>(
                { it.volume.toDoubleOrNull() ?: Double.MAX_VALUE },
                { it.number.toDoubleOrNull() ?: Double.MAX_VALUE }
            )
        )
        if (reverseOrder) ascending.reversed() else ascending
    }

    val lastReadId = libraryEntity?.lastReadChapterId
    val continueChapter: ChapterItem? = remember(displayedChapters, details, lastReadId, readChapterIds) {
        val all = details?.chapters.orEmpty()
        if (all.isEmpty()) null
        else {
            all.firstOrNull { it.id == lastReadId }
                ?: displayedChapters.firstOrNull { it.id !in readChapterIds }
                ?: displayedChapters.firstOrNull()
                ?: all.last()
        }
    }

    Scaffold(
        topBar = {
            CompactTopBar(
                title = details?.manga?.title ?: "Загрузка...",
                leading = {
                    IconButton(onClick = onBack, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Назад", modifier = Modifier.size(20.dp))
                    }
                }
            )
        },
        floatingActionButton = {
            if (continueChapter != null) {
                ExtendedFloatingActionButton(
                    onClick = { onOpenReader(activeMangaKey, continueChapter.id) },
                    icon = { Icon(Icons.Rounded.PlayArrow, contentDescription = null) },
                    text = {
                        Text(if (lastReadId != null) "Продолжить" else "Читать")
                    }
                )
            }
        }
    ) { innerPadding ->
        when {
            isLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Проверка доступности и загрузка глав...",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            errorMsg != null && details == null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Ошибка загрузки", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        Text(errorMsg!!, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.5.sp)
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { loadDetails(activeMangaKey, allowAutoFallback = true) }) {
                                Text("Повторить")
                            }
                            if (alternativeSources.size > 1) {
                                OutlinedButton(onClick = { showSourceSwitcher = true }) {
                                    Text("Выбрать другой сайт")
                                }
                            }
                        }
                    }
                }
            }

            details != null -> {
                val d = details!!
                val inLib = libraryEntity?.inLibrary == true

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.TopCenter
                ) {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(bottom = 96.dp, start = 16.dp, end = 22.dp, top = 12.dp),
                        modifier = Modifier
                            .widthIn(max = 1080.dp)
                            .fillMaxSize()
                    ) {
                        if (!switchedFromSource.isNullOrBlank()) {
                            item {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 12.dp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.SwapHoriz,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                text = "На $switchedFromSource нет доступных глав — автоматически переключено на ${d.manga.sourceName}",
                                                fontSize = 12.5.sp,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                        TextButton(onClick = { showSourceSwitcher = true }) {
                                            Text("Сменить", fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }

                        // Paid / locked chapters warning banner (checks first chapter + paid flags)
                        val totalCh = d.chapters.size
                        val allOrFirstPaid = totalCh > 0 && (firstChapterPaidStatic || firstChapterProbedPaid || paidChaptersCount == totalCh)
                        val somePaid = totalCh > 0 && !allOrFirstPaid && paidChaptersCount > 0
                        if (allOrFirstPaid || somePaid) {
                            item {
                                Surface(
                                    color = AmberWarn.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 12.dp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Lock,
                                                contentDescription = null,
                                                tint = AmberWarn,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                text = when {
                                                    firstChapterPaidStatic || (paidChaptersCount == totalCh && totalCh > 0) ->
                                                        "На ${d.manga.sourceName} главы платные (включая первую — скорее всего, остальные тоже платные)."
                                                    firstChapterProbedPaid ->
                                                        "Первая глава на ${d.manga.sourceName} платная или закрыта (скорее всего, остальные главы тоже недоступны без оплаты/входа)."
                                                    else ->
                                                        "Часть глав на ${d.manga.sourceName} платная ($paidChaptersCount из $totalCh отмечены замком)."
                                                },
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                        TextButton(onClick = { showSourceSwitcher = true }) {
                                            Text("Другой сайт", fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 14.dp),
                                horizontalArrangement = Arrangement.spacedBy(18.dp)
                            ) {
                                MangaCoverImage(
                                    coverPathOrUrl = libraryEntity?.localCoverPath?.takeIf { it.isNotBlank() }
                                        ?: d.manga.coverUrl,
                                    contentDescription = d.manga.title,
                                    modifier = Modifier
                                        .width(156.dp)
                                        .aspectRatio(0.68f)
                                        .clip(RoundedCornerShape(12.dp))
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = d.manga.title,
                                        style = MaterialTheme.typography.headlineMedium.copy(fontSize = 22.sp),
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (d.manga.altTitle.isNotBlank() && d.manga.altTitle != d.manga.title) {
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = d.manga.altTitle,
                                            fontSize = 13.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        SmallBadge(
                                            text = d.manga.contentType.labelRu,
                                            containerColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.22f),
                                            contentColor = MaterialTheme.colorScheme.tertiary
                                        )
                                        SmallBadge(
                                            text = d.manga.sourceName,
                                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                        SmallBadge(
                                            text = d.manga.language.badge,
                                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                    }
                                    if (d.author.isNotBlank()) {
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = "Автор: ${d.author}",
                                            fontSize = 12.5.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (d.status.isNotBlank()) {
                                        Text(
                                            text = "Статус: ${d.status}",
                                            fontSize = 12.5.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    val syncedFromOtherSite = if (!inLib) libraryStatusIndex.findCategory(d.manga) else null
                                    if (syncedFromOtherSite != null) {
                                        Spacer(Modifier.height(6.dp))
                                        SmallBadge(
                                            text = "В библиотеке (другой сайт): ${syncedFromOtherSite.labelRu}",
                                            containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                                            contentColor = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    val lastChTitle = libraryEntity?.lastReadChapterTitle
                                    if (!lastChTitle.isNullOrBlank()) {
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = "Последняя: $lastChTitle",
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }

                                    Spacer(Modifier.height(14.dp))
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            onClick = { showCategorySheet = true },
                                            modifier = Modifier.height(38.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (inLib) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkAdd,
                                                contentDescription = null,
                                                modifier = Modifier.size(17.dp)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = if (inLib) libraryEntity!!.category.labelRu else "В библиотеку",
                                                fontSize = 13.sp
                                            )
                                        }

                                        // Source Switcher button (always available inside title!)
                                        OutlinedButton(
                                            onClick = { showSourceSwitcher = true },
                                            modifier = Modifier.height(38.dp)
                                        ) {
                                            Icon(Icons.Rounded.Public, contentDescription = null, modifier = Modifier.size(17.dp))
                                            Spacer(Modifier.width(6.dp))
                                            val countSuffix = if (alternativeSources.size > 1) " (${alternativeSources.size})" else ""
                                            Text(
                                                text = "Сайт: ${d.manga.sourceName}$countSuffix",
                                                fontSize = 13.sp
                                            )
                                        }

                                        OutlinedButton(
                                            enabled = d.chapters.isNotEmpty(),
                                            onClick = { showDownloadSheet = true },
                                            modifier = Modifier.height(38.dp)
                                        ) {
                                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(17.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Скачать главы", fontSize = 13.sp)
                                        }

                                        if (hasMultipleTranslators) {
                                            OutlinedButton(
                                                onClick = { showTranslatorSheet = true },
                                                modifier = Modifier.height(38.dp)
                                            ) {
                                                Icon(Icons.Rounded.Groups, contentDescription = null, modifier = Modifier.size(17.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text(
                                                    text = "Переводчик: ${selectedTranslator ?: "Все (${translatorsWithCounts.size})"}",
                                                    fontSize = 12.5.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 12.dp)
                            ) {
                                Text(
                                    text = d.description,
                                    fontSize = 13.5.sp,
                                    lineHeight = 20.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = if (expandDescription) Int.MAX_VALUE else 4,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.clickable { expandDescription = !expandDescription }
                                )
                                if (d.genres.isNotEmpty()) {
                                    Spacer(Modifier.height(10.dp))
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        d.genres.forEach { genre ->
                                            CompactChip(label = genre, selected = false, onClick = {})
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            HorizontalDivider()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Главы (${displayedChapters.size})",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    val langs = d.chapters.map { it.language }.distinct()
                                    if (langs.size > 1) {
                                        MangaLanguage.entries.forEach { lang ->
                                            CompactChip(
                                                label = lang.badge,
                                                selected = chapterLangFilter == lang,
                                                onClick = { chapterLangFilter = lang }
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { reverseOrder = !reverseOrder },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(Icons.Rounded.SwapVert, contentDescription = "Порядок глав", modifier = Modifier.size(20.dp))
                                    }
                                }
                            }
                        }

                        if (displayedChapters.isEmpty()) {
                            item {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "На сайте ${d.manga.sourceName} нет доступных глав.",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 13.5.sp
                                    )
                                    OutlinedButton(onClick = { showSourceSwitcher = true }) {
                                        Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Найти и открыть на другом сайте")
                                    }
                                }
                            }
                        } else {
                            items(displayedChapters, key = { it.uniqueKey }) { chapter ->
                                val isRead = chapter.id in readChapterIds
                                val isLastRead = chapter.id == lastReadId
                                val isDownloaded = chapter.uniqueKey in downloadedKeys
                                val task = activeTasks[chapter.uniqueKey]
                                val isDownloading = task != null &&
                                    (task.status == DownloadStatus.QUEUED || task.status == DownloadStatus.DOWNLOADING)

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(
                                            if (isLastRead) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
                                            else MaterialTheme.colorScheme.surface.copy(alpha = 0f)
                                        )
                                        .clickable { onOpenReader(activeMangaKey, chapter.id) }
                                        .padding(horizontal = 10.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            if (isRead) {
                                                Icon(
                                                    imageVector = Icons.Rounded.CheckCircle,
                                                    contentDescription = "Прочитано",
                                                    tint = MintSuccess.copy(alpha = 0.8f),
                                                    modifier = Modifier
                                                        .size(15.dp)
                                                        .padding(end = 4.dp)
                                                )
                                            }
                                            if (chapter.isPaid) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Lock,
                                                    contentDescription = null,
                                                    tint = AmberWarn,
                                                    modifier = Modifier
                                                        .size(15.dp)
                                                        .padding(end = 4.dp)
                                                )
                                            }
                                            Text(
                                                text = chapter.displayTitle,
                                                fontSize = 14.sp,
                                                fontWeight = when {
                                                    isLastRead -> FontWeight.Bold
                                                    isRead -> FontWeight.Normal
                                                    else -> FontWeight.Medium
                                                },
                                                color = when {
                                                    isLastRead -> MaterialTheme.colorScheme.primary
                                                    isRead -> MaterialTheme.colorScheme.onSurfaceVariant
                                                    else -> MaterialTheme.colorScheme.onSurface
                                                },
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(chapter.language.badge, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.primary)
                                            if (chapter.isPaid) {
                                                SmallBadge(
                                                    text = "Платная",
                                                    containerColor = AmberWarn.copy(alpha = 0.22f),
                                                    contentColor = AmberWarn
                                                )
                                            }
                                            if (isRead) {
                                                SmallBadge(
                                                    text = "Прочитано",
                                                    containerColor = MintSuccess.copy(alpha = 0.2f),
                                                    contentColor = MintSuccess
                                                )
                                            }
                                            if (isLastRead) {
                                                Text("Последняя", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.secondary)
                                            }
                                            if (chapter.date.isNotBlank()) {
                                                Text(chapter.date, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            if (chapter.scanlator.isNotBlank()) {
                                                Text(
                                                    text = chapter.scanlator,
                                                    fontSize = 11.5.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }

                                    IconButton(
                                        onClick = {
                                            scope.launch {
                                                repository.setChapterReadManual(activeMangaKey, chapter, !isRead)
                                            }
                                        },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isRead) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                            contentDescription = if (isRead) "Снять отметку прочитано" else "Отметить прочитанной",
                                            tint = if (isRead) MintSuccess else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }

                                    when {
                                        isDownloading -> {
                                            Box(modifier = Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                            }
                                        }
                                        isDownloaded -> {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(
                                                    imageVector = Icons.Rounded.DownloadDone,
                                                    contentDescription = "Скачано",
                                                    tint = MintSuccess,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                IconButton(
                                                    onClick = {
                                                        scope.launch {
                                                            repository.downloadManager.deleteDownload(chapter.uniqueKey)
                                                        }
                                                    },
                                                    modifier = Modifier.size(34.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.DeleteOutline,
                                                        contentDescription = "Удалить",
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.size(17.dp)
                                                    )
                                                }
                                            }
                                        }
                                        else -> {
                                            IconButton(
                                                onClick = { repository.downloadManager.enqueueDownload(d.manga, chapter) },
                                                modifier = Modifier.size(36.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Download,
                                                    contentDescription = "Скачать",
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))
                            }
                        }
                    }
                    VerticalScrollbar(
                        adapter = rememberScrollbarAdapter(listState),
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .padding(end = 4.dp, top = 6.dp, bottom = 6.dp)
                    )
                }
            }
        }
    }

    // SOURCE SWITCHER DIALOG
    if (showSourceSwitcher && details != null) {
        val currentItem = details!!.manga
        SourceSwitcherDialog(
            currentKey = activeMangaKey,
            sources = alternativeSources.ifEmpty { listOf(currentItem) },
            isSearching = isSearchingSites,
            onSearchAllSites = {
                scope.launch {
                    isSearchingSites = true
                    try {
                        alternativeSources = repository.discoverAlternativeSources(currentItem, selectedGlobalLang)
                    } finally {
                        isSearchingSites = false
                    }
                }
            },
            onSelectSource = { chosen ->
                showSourceSwitcher = false
                if (chosen.uniqueKey != activeMangaKey) {
                    repository.cacheManga(chosen)
                    activeMangaKey = chosen.uniqueKey
                    loadDetails(chosen.uniqueKey, allowAutoFallback = false)
                }
            },
            onDismiss = { showSourceSwitcher = false }
        )
    }

    if (showCategorySheet && details != null) {
        CategoryPickerSheet(
            currentCategory = libraryEntity?.takeIf { it.inLibrary }?.category,
            onSelectCategory = { cat -> scope.launch { repository.saveToLibrary(details!!, cat) } },
            onRemove = { scope.launch { repository.removeFromLibrary(activeMangaKey) } },
            onDismiss = { showCategorySheet = false }
        )
    }

    if (showTranslatorSheet && hasMultipleTranslators) {
        TranslatorPickerDialog(
            translators = translatorsWithCounts,
            selected = selectedTranslator,
            totalChapters = details?.chapters?.size ?: 0,
            onSelect = { selectedTranslator = it },
            onDismiss = { showTranslatorSheet = false }
        )
    }

    if (showDownloadSheet && details != null) {
        DownloadChaptersDialog(
            allChapters = details!!.chapters.filter {
                chapterLangFilter == MangaLanguage.ALL || it.language == chapterLangFilter
            },
            translators = translatorsWithCounts,
            initialTranslator = selectedTranslator,
            downloadedKeys = downloadedKeys,
            onDownload = { chosen ->
                repository.downloadManager.enqueueBatch(details!!.manga, chosen)
                showDownloadSheet = false
            },
            onDismiss = { showDownloadSheet = false }
        )
    }
}

@Composable
private fun SourceSwitcherDialog(
    currentKey: String,
    sources: List<MangaItem>,
    isSearching: Boolean,
    onSearchAllSites: () -> Unit,
    onSelectSource: (MangaItem) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .widthIn(min = 420.dp, max = 560.dp)
                .heightIn(max = 560.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Выбор сайта для чтения", style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Закрыть")
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                LazyColumn(modifier = Modifier.weight(1f, fill = false)) {
                    items(sources, key = { it.uniqueKey }) { item ->
                        val selected = item.uniqueKey == currentKey
                        ListItem(
                            headlineContent = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = item.sourceName,
                                        fontSize = 14.5.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    SmallBadge(
                                        text = item.language.badge,
                                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            },
                            supportingContent = {
                                Text(
                                    text = item.title,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            trailingContent = {
                                if (selected) {
                                    Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                }
                            },
                            modifier = Modifier.clickable { onSelectSource(item) }
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        enabled = !isSearching,
                        onClick = onSearchAllSites
                    ) {
                        if (isSearching) {
                            CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("Ищем на сайтах...", fontSize = 12.5.sp)
                        } else {
                            Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Найти на других сайтах", fontSize = 12.5.sp)
                        }
                    }
                    TextButton(onClick = onDismiss) {
                        Text("Закрыть")
                    }
                }
            }
        }
    }
}

@Composable
private fun TranslatorPickerDialog(
    translators: List<Pair<String, Int>>,
    selected: String?,
    totalChapters: Int,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .widthIn(min = 380.dp, max = 500.dp)
                .heightIn(max = 520.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Выбор переводчика", style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Закрыть")
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                LazyColumn {
                    item {
                        ListItem(
                            headlineContent = {
                                Text(
                                    text = "Все переводчики ($totalChapters гл.)",
                                    fontWeight = if (selected == null) FontWeight.Bold else FontWeight.Normal,
                                    color = if (selected == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                            },
                            trailingContent = {
                                if (selected == null) {
                                    Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                }
                            },
                            modifier = Modifier.clickable {
                                onSelect(null)
                                onDismiss()
                            }
                        )
                    }
                    items(translators) { (name, count) ->
                        val isSel = selected == name
                        ListItem(
                            headlineContent = {
                                Text(
                                    text = "$name ($count гл.)",
                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                            },
                            trailingContent = {
                                if (isSel) {
                                    Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                }
                            },
                            modifier = Modifier.clickable {
                                onSelect(name)
                                onDismiss()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadChaptersDialog(
    allChapters: List<ChapterItem>,
    translators: List<Pair<String, Int>>,
    initialTranslator: String?,
    downloadedKeys: Set<String>,
    onDownload: (List<ChapterItem>) -> Unit,
    onDismiss: () -> Unit
) {
    var chosenTranslator by remember {
        mutableStateOf(
            initialTranslator ?: translators.firstOrNull()?.first?.takeIf { translators.size > 1 }
        )
    }

    val availableChapters = remember(allChapters, chosenTranslator, downloadedKeys) {
        allChapters
            .filter { ch ->
                !ch.isPaid &&
                    ch.uniqueKey !in downloadedKeys &&
                    (chosenTranslator == null || ch.scanlator == chosenTranslator)
            }
            .sortedWith(
                compareBy<ChapterItem>(
                    { it.volume.toDoubleOrNull() ?: Double.MAX_VALUE },
                    { it.number.toDoubleOrNull() ?: Double.MAX_VALUE }
                )
            )
    }

    val selectedKeys = remember(chosenTranslator) { mutableStateListOf<String>() }
    var customCount by remember(availableChapters.size) {
        mutableIntStateOf(minOf(10, availableChapters.size.coerceAtLeast(1)))
    }

    fun selectFirstN(n: Int) {
        selectedKeys.clear()
        availableChapters.take(n.coerceIn(0, availableChapters.size)).forEach {
            selectedKeys.add(it.uniqueKey)
        }
    }

    LaunchedEffect(availableChapters) {
        selectFirstN(minOf(10, availableChapters.size))
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier.widthIn(min = 460.dp, max = 600.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Скачать главы (оффлайн)", style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Закрыть")
                    }
                }
                Spacer(Modifier.height(6.dp))

                if (translators.size > 1) {
                    Text("Переводчик:", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CompactChip(
                            label = "Все",
                            selected = chosenTranslator == null,
                            onClick = { chosenTranslator = null }
                        )
                        translators.forEach { (name, count) ->
                            CompactChip(
                                label = "$name ($count)",
                                selected = chosenTranslator == name,
                                onClick = { chosenTranslator = name }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }

                if (availableChapters.isEmpty()) {
                    Text(
                        text = "Все доступные бесплатные главы уже скачаны!",
                        fontSize = 13.5.sp,
                        color = MintSuccess,
                        modifier = Modifier.padding(vertical = 18.dp)
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(5, 10, 25, 50).filter { it < availableChapters.size }.forEach { preset ->
                            CompactChip(
                                label = "$preset гл.",
                                selected = selectedKeys.size == preset,
                                onClick = {
                                    customCount = preset
                                    selectFirstN(preset)
                                }
                            )
                        }
                        CompactChip(
                            label = "Выбрать все (${availableChapters.size})",
                            selected = selectedKeys.size == availableChapters.size,
                            onClick = {
                                if (selectedKeys.size == availableChapters.size) {
                                    selectedKeys.clear()
                                } else {
                                    customCount = availableChapters.size
                                    selectFirstN(availableChapters.size)
                                }
                            }
                        )
                    }

                    Spacer(Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Количество глав:", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    customCount = (customCount - 1).coerceAtLeast(1)
                                    selectFirstN(customCount)
                                },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Rounded.Remove, contentDescription = "Меньше", modifier = Modifier.size(18.dp))
                            }
                            Text(
                                text = "${selectedKeys.size} / ${availableChapters.size}",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )
                            IconButton(
                                onClick = {
                                    customCount = (customCount + 1).coerceAtMost(availableChapters.size)
                                    selectFirstN(customCount)
                                },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = "Больше", modifier = Modifier.size(18.dp))
                            }
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 300.dp)
                    ) {
                        items(availableChapters, key = { it.uniqueKey }) { ch ->
                            val checked = ch.uniqueKey in selectedKeys
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (checked) selectedKeys.remove(ch.uniqueKey)
                                        else selectedKeys.add(ch.uniqueKey)
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = {
                                        if (it) {
                                            if (ch.uniqueKey !in selectedKeys) selectedKeys.add(ch.uniqueKey)
                                        } else {
                                            selectedKeys.remove(ch.uniqueKey)
                                        }
                                    }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = ch.displayTitle,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (ch.scanlator.isNotBlank()) {
                                        Text(
                                            text = ch.scanlator,
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TextButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                            Text("Отмена")
                        }
                        Button(
                            enabled = selectedKeys.isNotEmpty(),
                            onClick = {
                                val chosenSet = selectedKeys.toSet()
                                onDownload(availableChapters.filter { it.uniqueKey in chosenSet })
                            },
                            modifier = Modifier.weight(2f)
                        ) {
                            Text("Скачать (${selectedKeys.size})")
                        }
                    }
                }
            }
        }
    }
}
