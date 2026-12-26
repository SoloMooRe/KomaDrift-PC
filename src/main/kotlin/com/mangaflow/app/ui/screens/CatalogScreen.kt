package com.mangaflow.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.mangaflow.app.data.model.CatalogFilter
import com.mangaflow.app.data.model.ContentType
import com.mangaflow.app.data.model.MangaGenreFilter
import com.mangaflow.app.data.model.MangaLanguage
import com.mangaflow.app.data.model.MangaTypeFilter
import com.mangaflow.app.data.repository.LibraryStatusIndex
import com.mangaflow.app.data.repository.MangaRepository
import com.mangaflow.app.data.repository.TitleGrouping
import com.mangaflow.app.ui.components.CompactChip
import com.mangaflow.app.ui.components.CompactSearchBar
import com.mangaflow.app.ui.components.CompactTopBar
import com.mangaflow.app.ui.components.MangaGridCard
import com.mangaflow.app.ui.components.MiddleClickAutoScrollBox
import com.mangaflow.app.ui.components.SourcesPickerSheet
import com.mangaflow.app.ui.theme.MintSuccess
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CatalogScreen(
    repository: MangaRepository,
    contentType: ContentType = ContentType.MANGA,
    onOpenManga: (String) -> Unit
) {
    val enabledSources by repository.preferences.enabledSources.collectAsState()
    val selectedLanguage by if (contentType == ContentType.MANGA) {
        repository.preferences.selectedLanguage.collectAsState()
    } else {
        repository.preferences.ranobeLanguage.collectAsState()
    }
    val offlineOnly by repository.preferences.offlineOnlyMode.collectAsState()
    val allTrackedEntries by repository.observeAllMangaEntries().collectAsState(initial = emptyList())
    val libraryStatusIndex = remember(allTrackedEntries) { LibraryStatusIndex(allTrackedEntries) }
    val typeSources = remember(contentType) { repository.sourceRegistry.getInfoByType(contentType) }
    val enabledCountForType = remember(enabledSources, typeSources) {
        typeSources.count { it.id in enabledSources }
    }
    val scope = rememberCoroutineScope()
    val gridState = rememberLazyGridState()

    val initialCache = remember(contentType) {
        repository.getValidCatalogCache(contentType, selectedLanguage, enabledSources)
    }

    var query by remember(contentType) { mutableStateOf(initialCache?.query.orEmpty()) }
    var submittedQuery by remember(contentType) { mutableStateOf(initialCache?.query.orEmpty()) }
    var catalogFilter by remember(contentType) { mutableStateOf(initialCache?.filter ?: CatalogFilter()) }
    var items by remember(contentType) { mutableStateOf(initialCache?.items.orEmpty()) }
    var sourceErrors by remember(contentType) { mutableStateOf(initialCache?.sourceErrors.orEmpty()) }
    var isLoading by remember(contentType) { mutableStateOf(false) }
    var isLoadingMore by remember(contentType) { mutableStateOf(false) }
    var hasMorePages by remember(contentType) { mutableStateOf(true) }
    var currentPage by remember(contentType) { mutableIntStateOf(initialCache?.page ?: 1) }
    var showSourcesSheet by remember(contentType) { mutableStateOf(false) }
    var showFilterSheet by remember(contentType) { mutableStateOf(false) }
    var activeLoadJob by remember(contentType) { mutableStateOf<Job?>(null) }

    fun load(page: Int, append: Boolean) {
        if (offlineOnly) {
            activeLoadJob?.cancel()
            items = emptyList()
            sourceErrors = emptyMap()
            isLoading = false
            isLoadingMore = false
            return
        }
        if (append && (isLoadingMore || isLoading)) return
        if (!append) {
            activeLoadJob?.cancel()
        }
        activeLoadJob = scope.launch {
            if (append) {
                isLoadingMore = true
            } else {
                isLoading = true
                isLoadingMore = false
                hasMorePages = true
            }
            try {
                val result = repository.loadCatalog(
                    query = submittedQuery,
                    language = selectedLanguage,
                    enabledSourceIds = enabledSources,
                    contentType = contentType,
                    page = page,
                    filter = catalogFilter
                )
                if (append) {
                    val combinedRaw = (items + result.items)
                    val merged = if (result.isGrouped) {
                        val regrouped = TitleGrouping.groupByOriginalTitle(combinedRaw.flatMap { m ->
                            if (m.groupedSources.isNotEmpty()) m.groupedSources else listOf(m)
                        })
                        regrouped.forEach { repository.cacheManga(it) }
                        regrouped
                    } else {
                        combinedRaw.distinctBy { it.uniqueKey }
                    }
                    val addedNew = merged.size > items.size || result.items.isNotEmpty()
                    items = merged
                    sourceErrors = result.sourceErrors
                    if (addedNew) {
                        currentPage = page
                        hasMorePages = true
                    } else if (result.sourceErrors.isEmpty()) {
                        hasMorePages = false
                    }
                } else {
                    items = result.items.distinctBy { it.uniqueKey }
                    sourceErrors = result.sourceErrors
                    currentPage = page
                    hasMorePages = items.isNotEmpty()
                }
                repository.saveCatalogCache(
                    contentType = contentType,
                    query = submittedQuery,
                    language = selectedLanguage,
                    enabledSources = enabledSources,
                    filter = catalogFilter,
                    items = items,
                    sourceErrors = sourceErrors,
                    page = currentPage
                )
            } finally {
                isLoading = false
                isLoadingMore = false
            }
        }
    }

    LaunchedEffect(enabledSources, selectedLanguage, submittedQuery, catalogFilter, offlineOnly, contentType) {
        if (offlineOnly) {
            activeLoadJob?.cancel()
            items = emptyList()
            sourceErrors = emptyMap()
            isLoading = false
            isLoadingMore = false
            return@LaunchedEffect
        }
        val cached = repository.getValidCatalogCache(contentType, selectedLanguage, enabledSources, catalogFilter)
        if (cached != null && cached.query == submittedQuery && cached.items.isNotEmpty()) {
            items = cached.items
            sourceErrors = cached.sourceErrors
            currentPage = cached.page
            hasMorePages = true
            isLoading = false
            isLoadingMore = false
        } else {
            load(page = 1, append = false)
        }
    }

    val titleText = if (contentType == ContentType.MANGA) "Каталог манги" else "Каталог ранобэ"
    val searchPlaceholder = if (contentType == ContentType.MANGA) {
        "Поиск манги (Enter для поиска)..."
    } else {
        "Поиск ранобэ (Enter для поиска)..."
    }

    Column(modifier = Modifier.fillMaxSize()) {
        CompactTopBar(
            title = titleText,
            actions = {
                CompactChip(
                    label = "Язык: ${selectedLanguage.badge}",
                    selected = false,
                    onClick = { showFilterSheet = true }
                )
                CompactChip(
                    label = "Сайты ($enabledCountForType)",
                    selected = false,
                    onClick = { showSourcesSheet = true },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Checklist,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                )
                IconButton(
                    onClick = {
                        repository.clearCatalogCache(contentType)
                        load(page = 1, append = false)
                    },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Обновить",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            CompactSearchBar(
                value = query,
                onValueChange = { query = it },
                placeholder = searchPlaceholder,
                onSearch = {
                    val trimmed = query.trim()
                    if (trimmed == submittedQuery) {
                        repository.clearCatalogCache(contentType)
                        load(page = 1, append = false)
                    } else {
                        submittedQuery = trimmed
                    }
                },
                onClear = {
                    query = ""
                    submittedQuery = ""
                    repository.clearCatalogCache(contentType)
                },
                modifier = Modifier.weight(1f)
            )

            val filterActive = !catalogFilter.isEmpty
            Surface(
                color = if (filterActive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (filterActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
                ),
                modifier = Modifier
                    .height(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { showFilterSheet = true }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(horizontal = 12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = "Фильтры каталога",
                        tint = if (filterActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (filterActive) "Фильтры (${catalogFilter.activeCount})" else "Фильтры",
                        fontSize = 12.5.sp,
                        fontWeight = if (filterActive) FontWeight.Bold else FontWeight.Medium,
                        color = if (filterActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        if (sourceErrors.isNotEmpty() && !offlineOnly) {
            val errorLine = if (sourceErrors.size == 1) {
                val (srcName, errMsg) = sourceErrors.entries.first()
                "$srcName: $errMsg"
            } else {
                "Не ответили: ${sourceErrors.keys.joinToString(", ")}"
            }
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp)
            ) {
                Text(
                    text = errorLine,
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }

        when {
            offlineOnly -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Rounded.CloudOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(52.dp)
                        )
                        Spacer(Modifier.height(12.dp))
                        Text("Оффлайн-режим активен", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Читайте скачанные главы во вкладке «Загрузки» или отключите оффлайн-режим.",
                            textAlign = TextAlign.Center,
                            fontSize = 13.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(14.dp))
                        Button(onClick = { repository.preferences.setOfflineOnlyMode(false) }) {
                            Text("Выйти из оффлайн-режима")
                        }
                    }
                }
            }

            enabledCountForType == 0 -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Не выбраны сайты", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Отметьте галочками нужные сайты для прогрузки.",
                            textAlign = TextAlign.Center,
                            fontSize = 13.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = { showSourcesSheet = true }) {
                            Text("Выбрать сайты")
                        }
                    }
                }
            }

            isLoading && items.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(modifier = Modifier.size(34.dp), strokeWidth = 3.dp)
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Загрузка тайтлов...",
                            fontSize = 13.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            items.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Ничего не найдено", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Попробуйте другой запрос, смените язык или выберите другие сайты.",
                            textAlign = TextAlign.Center,
                            fontSize = 13.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedButton(onClick = { load(page = 1, append = false) }) {
                            Text("Повторить")
                        }
                    }
                }
            }

            else -> {
                MiddleClickAutoScrollBox(
                    scrollableState = gridState,
                    enabled = !showSourcesSheet && !showFilterSheet,
                    modifier = Modifier.fillMaxSize()
                ) {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Adaptive(minSize = 152.dp),
                        contentPadding = PaddingValues(start = 16.dp, end = 22.dp, top = 8.dp, bottom = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(items, key = { it.uniqueKey }) { item ->
                            val badgeText = if (item.groupedSources.size > 1) {
                                "${item.sourceName} +${item.groupedSources.size - 1}"
                            } else {
                                item.sourceName
                            }
                            val syncedLibraryStatus = libraryStatusIndex.findCategory(item)?.labelRu
                            val newChaptersCount = libraryStatusIndex.findNewChaptersCount(item)
                            MangaGridCard(
                                title = item.title,
                                coverUrl = item.coverUrl,
                                sourceBadge = badgeText,
                                langBadge = item.language.badge,
                                rating = item.rating,
                                categoryBadge = syncedLibraryStatus,
                                newChaptersCount = newChaptersCount,
                                onClick = {
                                    repository.cacheManga(item)
                                    repository.saveCatalogCache(
                                        contentType = contentType,
                                        query = submittedQuery,
                                        language = selectedLanguage,
                                        enabledSources = enabledSources,
                                        filter = catalogFilter,
                                        items = items,
                                        sourceErrors = sourceErrors,
                                        page = currentPage
                                    )
                                    onOpenManga(item.uniqueKey)
                                }
                            )
                        }
                        item(key = "load_more_footer", span = { GridItemSpan(maxLineSpan) }) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 14.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                when {
                                    isLoadingMore -> {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.5.dp)
                                            Text(
                                                text = "Загрузка стр. ${currentPage + 1}...",
                                                fontSize = 13.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    hasMorePages -> {
                                        OutlinedButton(
                                            onClick = { load(page = currentPage + 1, append = true) },
                                            modifier = Modifier.height(40.dp)
                                        ) {
                                            Text("Загрузить ещё", fontSize = 13.5.sp)
                                        }
                                    }
                                    else -> {
                                        Text(
                                            text = "Все доступные тайтлы загружены",
                                            fontSize = 12.5.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                    VerticalScrollbar(
                        adapter = rememberScrollbarAdapter(gridState),
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .padding(end = 4.dp, top = 6.dp, bottom = 6.dp)
                    )
                }
            }
        }
    }

    if (showSourcesSheet) {
        SourcesPickerSheet(
            title = if (contentType == ContentType.MANGA) "Сайты манги" else "Сайты ранобэ",
            sources = typeSources,
            enabledSources = enabledSources,
            onToggle = { id, checked -> repository.preferences.setSourceEnabled(id, checked) },
            onDismiss = { showSourcesSheet = false }
        )
    }

    if (showFilterSheet) {
        var draftTypes by remember(showFilterSheet) { mutableStateOf(catalogFilter.types) }
        var draftExcludedTypes by remember(showFilterSheet) { mutableStateOf(catalogFilter.excludedTypes) }
        var draftGenres by remember(showFilterSheet) { mutableStateOf(catalogFilter.genres) }
        var draftExcludedGenres by remember(showFilterSheet) { mutableStateOf(catalogFilter.excludedGenres) }

        val hasAnyDraft = draftTypes.isNotEmpty() || draftExcludedTypes.isNotEmpty() ||
            draftGenres.isNotEmpty() || draftExcludedGenres.isNotEmpty()

        Dialog(onDismissRequest = { showFilterSheet = false }) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp,
                modifier = Modifier.widthIn(min = 480.dp, max = 660.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Настройки и фильтры", style = MaterialTheme.typography.titleMedium)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (hasAnyDraft) {
                                TextButton(
                                    onClick = {
                                        draftTypes = emptySet()
                                        draftExcludedTypes = emptySet()
                                        draftGenres = emptySet()
                                        draftExcludedGenres = emptySet()
                                    }
                                ) {
                                    Text("Сбросить", fontSize = 12.5.sp)
                                }
                            }
                            IconButton(onClick = { showFilterSheet = false }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Закрыть")
                            }
                        }
                    }

                    Text(
                        text = "1 клик — искать (зелёный) • 2 клик — исключить (красный) • 3 клик — сброс",
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        if (contentType == ContentType.MANGA) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Тип", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    MangaTypeFilter.entries.forEach { type ->
                                        val state = when {
                                            type in draftTypes -> TriFilterState.INCLUDE
                                            type in draftExcludedTypes -> TriFilterState.EXCLUDE
                                            else -> TriFilterState.NEUTRAL
                                        }
                                        TriStateFilterChip(
                                            label = type.labelRu,
                                            state = state,
                                            onClick = {
                                                when (state) {
                                                    TriFilterState.NEUTRAL -> {
                                                        draftTypes = draftTypes + type
                                                        draftExcludedTypes = draftExcludedTypes - type
                                                    }
                                                    TriFilterState.INCLUDE -> {
                                                        draftTypes = draftTypes - type
                                                        draftExcludedTypes = draftExcludedTypes + type
                                                    }
                                                    TriFilterState.EXCLUDE -> {
                                                        draftTypes = draftTypes - type
                                                        draftExcludedTypes = draftExcludedTypes - type
                                                    }
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Жанры", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                MangaGenreFilter.entries.forEach { genre ->
                                    val state = when {
                                        genre in draftGenres -> TriFilterState.INCLUDE
                                        genre in draftExcludedGenres -> TriFilterState.EXCLUDE
                                        else -> TriFilterState.NEUTRAL
                                    }
                                    TriStateFilterChip(
                                        label = genre.labelRu,
                                        state = state,
                                        onClick = {
                                            when (state) {
                                                TriFilterState.NEUTRAL -> {
                                                    draftGenres = draftGenres + genre
                                                    draftExcludedGenres = draftExcludedGenres - genre
                                                }
                                                TriFilterState.INCLUDE -> {
                                                    draftGenres = draftGenres - genre
                                                    draftExcludedGenres = draftExcludedGenres + genre
                                                }
                                                TriFilterState.EXCLUDE -> {
                                                    draftGenres = draftGenres - genre
                                                    draftExcludedGenres = draftExcludedGenres - genre
                                                }
                                            }
                                        }
                                    )
                                }
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Язык сайтов", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                MangaLanguage.entries.forEach { lang ->
                                    CompactChip(
                                        label = lang.labelRu,
                                        selected = selectedLanguage == lang,
                                        onClick = {
                                            if (contentType == ContentType.MANGA) {
                                                repository.preferences.setLanguage(lang)
                                            } else {
                                                repository.preferences.setRanobeLanguage(lang)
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
                            onClick = {
                                draftTypes = emptySet()
                                draftExcludedTypes = emptySet()
                                draftGenres = emptySet()
                                draftExcludedGenres = emptySet()
                                catalogFilter = CatalogFilter()
                                repository.clearCatalogCache(contentType)
                                showFilterSheet = false
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Сбросить", fontSize = 13.sp)
                        }
                        Button(
                            onClick = {
                                val nextFilter = CatalogFilter(
                                    types = draftTypes,
                                    excludedTypes = draftExcludedTypes,
                                    genres = draftGenres,
                                    excludedGenres = draftExcludedGenres
                                )
                                val changed = nextFilter != catalogFilter
                                catalogFilter = nextFilter
                                showFilterSheet = false
                                if (!changed) {
                                    repository.clearCatalogCache(contentType)
                                    load(page = 1, append = false)
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Применить", fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}

private enum class TriFilterState {
    NEUTRAL,
    INCLUDE,
    EXCLUDE
}

@Composable
private fun TriStateFilterChip(
    label: String,
    state: TriFilterState,
    onClick: () -> Unit
) {
    val includeGreen = MintSuccess
    val excludeRed = Color(0xFFFF4D67)
    val bg = when (state) {
        TriFilterState.INCLUDE -> includeGreen.copy(alpha = 0.22f)
        TriFilterState.EXCLUDE -> excludeRed.copy(alpha = 0.22f)
        TriFilterState.NEUTRAL -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    }
    val fg = when (state) {
        TriFilterState.INCLUDE -> includeGreen
        TriFilterState.EXCLUDE -> excludeRed
        TriFilterState.NEUTRAL -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val border = when (state) {
        TriFilterState.INCLUDE -> includeGreen.copy(alpha = 0.78f)
        TriFilterState.EXCLUDE -> excludeRed.copy(alpha = 0.80f)
        TriFilterState.NEUTRAL -> MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
    }

    Surface(
        color = bg,
        contentColor = fg,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, border),
        modifier = Modifier
            .height(30.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            when (state) {
                TriFilterState.INCLUDE -> Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "Включить",
                    modifier = Modifier.size(14.dp)
                )
                TriFilterState.EXCLUDE -> Icon(
                    imageVector = Icons.Rounded.Remove,
                    contentDescription = "Исключить",
                    modifier = Modifier.size(14.dp)
                )
                TriFilterState.NEUTRAL -> Unit
            }
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = if (state != TriFilterState.NEUTRAL) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}
