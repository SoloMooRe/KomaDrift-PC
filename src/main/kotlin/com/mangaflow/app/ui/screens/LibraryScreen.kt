package com.mangaflow.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mangaflow.app.data.local.LibImportSite
import com.mangaflow.app.data.local.LibraryImportSummary
import com.mangaflow.app.data.local.LibraryMangaEntity
import com.mangaflow.app.data.local.LibraryViewMode
import com.mangaflow.app.data.model.ContentType
import com.mangaflow.app.data.model.LibraryCategory
import com.mangaflow.app.data.model.MangaLanguage
import com.mangaflow.app.data.repository.GroupedLibraryEntry
import com.mangaflow.app.data.repository.MangaRepository
import com.mangaflow.app.data.repository.TitleGrouping
import com.mangaflow.app.ui.components.CategoryPickerSheet
import com.mangaflow.app.ui.components.CompactChip
import com.mangaflow.app.ui.components.CompactSearchBar
import com.mangaflow.app.ui.components.MangaCoverImage
import com.mangaflow.app.ui.components.MangaGridCard
import com.mangaflow.app.ui.components.NewChaptersBadgeCircle
import com.mangaflow.app.ui.components.SmallBadge
import com.mangaflow.app.ui.theme.MintSuccess
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private enum class LibrarySort(val label: String) {
    RECENT("Недавние"),
    TITLE_ASC("По названию (А-Я)"),
    TITLE_DESC("По названию (Я-А)"),
    ADDED("По дате добавления")
}

private val DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")

private fun formatAddedDate(epochMillis: Long): String {
    if (epochMillis <= 0L) return "—"
    return try {
        Instant.ofEpochMilli(epochMillis)
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
            .format(DATE_FORMATTER)
    } catch (_: Throwable) {
        "—"
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun LibraryScreen(
    repository: MangaRepository,
    openMangaLibImportImmediately: Boolean = false,
    onConsumeOpenMangaLibImport: () -> Unit = {},
    onOpenMangaLibLogin: () -> Unit = {},
    onOpenManga: (String) -> Unit
) {
    val libraryItems by repository.observeLibrary().collectAsState(initial = emptyList())
    val allDownloads by repository.observeAllDownloads().collectAsState(initial = emptyList())
    val allProgress by repository.observeAllProgress().collectAsState(initial = emptyList())
    val offlineOnlyMode by repository.preferences.offlineOnlyMode.collectAsState()
    val viewMode by repository.preferences.libraryViewMode.collectAsState()
    val authStates by repository.preferences.authStates.collectAsState()
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()

    var selectedCategory by remember { mutableStateOf<LibraryCategory?>(null) }
    var selectedType by remember { mutableStateOf<ContentType?>(null) }
    var showTypeMenu by remember { mutableStateOf(false) }
    var onlyDownloaded by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var sortMode by remember { mutableStateOf(LibrarySort.RECENT) }
    var categoryEditTarget by remember { mutableStateOf<LibraryMangaEntity?>(null) }

    // MangaLib account integration state
    var showMangaLibDialog by remember { mutableStateOf(false) }
    var selectedLibSites by remember { mutableStateOf(setOf(LibImportSite.MANGALIB)) }
    var overwriteCategories by remember { mutableStateOf(false) }
    var importBusy by remember { mutableStateOf(false) }
    var importProgressText by remember { mutableStateOf("") }
    var importDialogError by remember { mutableStateOf<String?>(null) }
    var importSummaryBanner by remember { mutableStateOf<LibraryImportSummary?>(null) }

    val mangalibAuth = authStates["mangalib"]
    val isMangaLibLoggedIn = mangalibAuth?.isLoggedIn == true
    val mangalibUsername = mangalibAuth?.username?.takeIf { it.isNotBlank() } ?: "MangaLib"

    LaunchedEffect(openMangaLibImportImmediately, isMangaLibLoggedIn) {
        if (openMangaLibImportImmediately && isMangaLibLoggedIn) {
            importDialogError = null
            importProgressText = ""
            showMangaLibDialog = true
            onConsumeOpenMangaLibImport()
        }
    }

    val downloadsByManga = remember(allDownloads) {
        allDownloads.groupBy { it.mangaKey }.mapValues { it.value.size }
    }

    val readCountByManga = remember(allProgress) {
        allProgress.filter { it.isRead }.groupBy { it.mangaKey }.mapValues { it.value.size }
    }

    // Deduplicate entries across sites by normalized original title into a single card!
    val groupedLibrary = remember(libraryItems) {
        TitleGrouping.deduplicateLibraryEntries(libraryItems)
    }

    fun groupDownloadCount(group: GroupedLibraryEntry): Int =
        group.allKeys.sumOf { downloadsByManga[it] ?: 0 }

    fun groupReadCount(group: GroupedLibraryEntry): Int =
        group.allKeys.sumOf { readCountByManga[it] ?: 0 }

    val typeFiltered = remember(groupedLibrary, selectedType, onlyDownloaded, downloadsByManga) {
        groupedLibrary.filter { group ->
            val item = group.primary
            (selectedType == null || item.contentType == selectedType) &&
                (!onlyDownloaded || groupDownloadCount(group) > 0)
        }
    }

    val countsByCategory = remember(typeFiltered) {
        LibraryCategory.entries.associateWith { cat ->
            typeFiltered.count { it.primary.category == cat }
        }
    }

    // Order in sidebar matching MangaLib screenshot: Все, Читаю, В планах, Брошено, Прочитано
    val sidebarCategories = remember {
        listOf(
            LibraryCategory.READING,
            LibraryCategory.PLANNED,
            LibraryCategory.DROPPED,
            LibraryCategory.COMPLETED
        )
    }

    val filtered = remember(typeFiltered, selectedCategory, searchQuery, sortMode) {
        typeFiltered
            .filter { group ->
                val item = group.primary
                (selectedCategory == null || item.category == selectedCategory) &&
                    (searchQuery.isBlank() || item.title.contains(searchQuery, ignoreCase = true) ||
                        item.altTitle.contains(searchQuery, ignoreCase = true))
            }
            .let { list ->
                val baseComparator: Comparator<GroupedLibraryEntry> = when (sortMode) {
                    LibrarySort.RECENT -> compareByDescending { maxOf(it.primary.lastReadAt, it.primary.addedAt) }
                    LibrarySort.TITLE_ASC -> compareBy { it.primary.title.lowercase() }
                    LibrarySort.TITLE_DESC -> compareByDescending { it.primary.title.lowercase() }
                    LibrarySort.ADDED -> compareByDescending { it.primary.addedAt }
                }
                // Always pin titles with newly released chapters at the very top of Library!
                list.sortedWith(
                    compareByDescending<GroupedLibraryEntry> { it.newChaptersCount > 0 }
                        .thenByDescending { it.newChaptersCount }
                        .then(baseComparator)
                )
            }
    }

    fun openGroupedLibraryItem(group: GroupedLibraryEntry) {
        val mangaItems = group.members.map { it.toMangaItem() }
        val primaryItem = group.primary.toMangaItem().copy(groupedSources = mangaItems)
        repository.cacheManga(primaryItem)
        if (mangaItems.size > 1) {
            repository.registerGroupedAlternatives(mangaItems)
        }
        onOpenManga(group.primary.uniqueKey)
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // LEFT FILTER SIDEBAR (MangaLib-inspired layout)
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)),
            modifier = Modifier
                .width(232.dp)
                .fillMaxHeight()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Section: Списки
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (offlineOnlyMode) "Списки • Оффлайн" else "Списки",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (offlineOnlyMode) {
                        Icon(
                            imageVector = Icons.Rounded.CloudOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    SidebarCountRow(
                        label = "Все",
                        count = typeFiltered.size,
                        selected = selectedCategory == null,
                        onClick = { selectedCategory = null }
                    )
                    sidebarCategories.forEach { cat ->
                        SidebarCountRow(
                            label = cat.labelRu,
                            count = countsByCategory[cat] ?: 0,
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat }
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))

                // Section: Вид (Список / Плитка)
                Text(
                    text = "Вид",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )

                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    SidebarViewModeRow(
                        icon = Icons.AutoMirrored.Rounded.ViewList,
                        label = "Список",
                        selected = viewMode == LibraryViewMode.LIST,
                        onClick = { repository.preferences.setLibraryViewMode(LibraryViewMode.LIST) }
                    )
                    SidebarViewModeRow(
                        icon = Icons.Rounded.GridView,
                        label = "Плитка",
                        selected = viewMode == LibraryViewMode.GRID,
                        onClick = { repository.preferences.setLibraryViewMode(LibraryViewMode.GRID) }
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))

                // Section: Тип тайтла
                Text(
                    text = "Тип тайтла",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )

                Box(modifier = Modifier.fillMaxWidth()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(34.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showTypeMenu = true }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = when (selectedType) {
                                    null -> "Все типы"
                                    ContentType.MANGA -> "Манга"
                                    ContentType.RANOBE -> "Ранобэ"
                                },
                                fontSize = 12.5.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Icon(
                                imageVector = Icons.Rounded.ArrowDropDown,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = showTypeMenu,
                        onDismissRequest = { showTypeMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Все типы") },
                            onClick = { selectedType = null; showTypeMenu = false }
                        )
                        DropdownMenuItem(
                            text = { Text("Манга") },
                            onClick = { selectedType = ContentType.MANGA; showTypeMenu = false }
                        )
                        DropdownMenuItem(
                            text = { Text("Ранобэ") },
                            onClick = { selectedType = ContentType.RANOBE; showTypeMenu = false }
                        )
                    }
                }

                // Offline downloaded filter row
                SidebarViewModeRow(
                    icon = Icons.Rounded.DownloadDone,
                    label = "Только скачанные",
                    selected = onlyDownloaded,
                    onClick = { onlyDownloaded = !onlyDownloaded }
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))

                // Section: Сортировка (radio buttons matching screenshot)
                Text(
                    text = "Сортировка",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    LibrarySort.entries.forEach { mode ->
                        val selected = sortMode == mode
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { sortMode = mode }
                                .padding(horizontal = 4.dp, vertical = 3.dp)
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = { sortMode = mode },
                                modifier = Modifier.size(26.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = mode.label,
                                fontSize = 12.5.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // RIGHT MAIN CONTENT AREA
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Top bar: Full-width Filter by Title + MangaLib Import button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CompactSearchBar(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = "Фильтр по названию",
                    onSearch = {},
                    onClear = { searchQuery = "" },
                    modifier = Modifier.weight(1f)
                )

                Surface(
                    color = if (isMangaLibLoggedIn) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(
                        1.dp,
                        if (isMangaLibLoggedIn) MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                    ),
                    modifier = Modifier
                        .height(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            importDialogError = null
                            importProgressText = ""
                            showMangaLibDialog = true
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CloudDownload,
                            contentDescription = null,
                            tint = if (isMangaLibLoggedIn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Импорт с MangaLib",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isMangaLibLoggedIn) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            if (importSummaryBanner != null) {
                val s = importSummaryBanner!!
                val labelPart = if (s.profileLabel.isNotBlank()) " (${s.profileLabel})" else ""
                Surface(
                    color = MintSuccess.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Импорт с MangaLib$labelPart завершён: добавлено ${s.added}, обновлено ${s.updated}, пропущено ${s.skipped}",
                            fontSize = 12.5.sp,
                            color = MintSuccess,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { importSummaryBanner = null }) {
                            Text("Скрыть", fontSize = 12.sp)
                        }
                    }
                }
            }

            if (filtered.isEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.24f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Rounded.BookmarkBorder,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.size(52.dp)
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = if (libraryItems.isEmpty()) "В библиотеке пока пусто" else "В этом списке нет тайтлов",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Добавляйте тайтлы из каталога или перенесите свои закладки из аккаунта MangaLib.",
                                fontSize = 13.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            if (libraryItems.isEmpty()) {
                                Spacer(Modifier.height(14.dp))
                                Button(onClick = {
                                    importDialogError = null
                                    importProgressText = ""
                                    showMangaLibDialog = true
                                }) {
                                    Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(17.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Импорт с MangaLib")
                                }
                            }
                        }
                    }
                }
            } else if (viewMode == LibraryViewMode.LIST) {
                // LIST VIEW (Matching screenshot)
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(end = 10.dp, top = 4.dp, bottom = 8.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            itemsIndexed(filtered, key = { _, it -> it.primary.uniqueKey }) { idx, group ->
                                val entity = group.primary
                                val sourceLabel = if (group.distinctSourceCount > 1) {
                                    "${entity.sourceName} +${group.distinctSourceCount - 1}"
                                } else {
                                    entity.sourceName
                                }
                                LibraryListRow(
                                    entity = entity,
                                    sourceLabel = sourceLabel,
                                    showCategoryBadge = selectedCategory == null,
                                    readCount = groupReadCount(group),
                                    downloadedCount = groupDownloadCount(group),
                                    newChaptersCount = group.newChaptersCount,
                                    onClick = { openGroupedLibraryItem(group) },
                                    onEditCategory = { categoryEditTarget = entity }
                                )
                                if (idx < filtered.lastIndex) {
                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f),
                                        modifier = Modifier.padding(horizontal = 14.dp)
                                    )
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
            } else {
                // GRID VIEW (Tiles)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Adaptive(minSize = 152.dp),
                        contentPadding = PaddingValues(end = 14.dp, bottom = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(filtered, key = { it.primary.uniqueKey }) { group ->
                            val entity = group.primary
                            val langBadge = MangaLanguage.entries.firstOrNull { it.code == entity.languageCode }?.badge ?: "RU"
                            val sourceBadge = if (group.distinctSourceCount > 1) {
                                "${entity.sourceName} +${group.distinctSourceCount - 1}"
                            } else {
                                entity.sourceName
                            }
                            Box(
                                modifier = Modifier.combinedClickable(
                                    onClick = { openGroupedLibraryItem(group) },
                                    onLongClick = { categoryEditTarget = entity }
                                )
                            ) {
                                MangaGridCard(
                                    title = entity.title,
                                    coverUrl = entity.localCoverPath?.takeIf { it.isNotBlank() } ?: entity.coverUrl,
                                    sourceBadge = sourceBadge,
                                    langBadge = langBadge,
                                    categoryBadge = entity.category.labelRu,
                                    downloadedCount = groupDownloadCount(group),
                                    newChaptersCount = group.newChaptersCount,
                                    onClick = { openGroupedLibraryItem(group) },
                                    onEditCategoryClick = { categoryEditTarget = entity }
                                )
                            }
                        }
                    }
                    VerticalScrollbar(
                        adapter = rememberScrollbarAdapter(gridState),
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .padding(end = 2.dp, top = 4.dp, bottom = 4.dp)
                    )
                }
            }
        }
    }

    // MANGALIB ACCOUNT IMPORT DIALOG
    if (showMangaLibDialog) {
        AlertDialog(
            onDismissRequest = { if (!importBusy) showMangaLibDialog = false },
            title = { Text("Импорт тайтлов с MangaLib") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!isMangaLibLoggedIn) {
                        Text(
                            text = "Войдите в свой аккаунт MangaLib — после входа все ваши закладки можно будет перенести в библиотеку одним нажатием.",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Сопоставление списков: Читаю → Читаю • В планах → В планах • Прочитано и Любимые → Прочитано • Брошено → Брошено.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Surface(
                            color = MintSuccess.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.VerifiedUser,
                                    contentDescription = null,
                                    tint = MintSuccess,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Аккаунт: $mangalibUsername",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MintSuccess,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        Text("Откуда перенести закладки:", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            LibImportSite.entries.forEach { site ->
                                val selected = site in selectedLibSites
                                CompactChip(
                                    label = site.sourceName,
                                    selected = selected,
                                    onClick = {
                                        if (!importBusy) {
                                            selectedLibSites = if (selected) {
                                                if (selectedLibSites.size > 1) selectedLibSites - site else selectedLibSites
                                            } else {
                                                selectedLibSites + site
                                            }
                                        }
                                    }
                                )
                            }
                        }

                        Text(
                            text = "Списки «Прочитано» и «Любимые» с MangaLib будут добавлены в категорию «Прочитано».",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !importBusy) { overwriteCategories = !overwriteCategories }
                        ) {
                            Checkbox(
                                checked = overwriteCategories,
                                enabled = !importBusy,
                                onCheckedChange = { overwriteCategories = it }
                            )
                            Text(
                                text = "Обновлять категорию у уже добавленных тайтлов",
                                fontSize = 12.5.sp
                            )
                        }

                        if (importBusy && importProgressText.isNotBlank()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Text(importProgressText, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                            }
                        }

                        if (!importDialogError.isNullOrBlank()) {
                            Text(
                                text = importDialogError!!,
                                color = MaterialTheme.colorScheme.error,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            },
            confirmButton = {
                if (!isMangaLibLoggedIn) {
                    Button(
                        onClick = {
                            showMangaLibDialog = false
                            onOpenMangaLibLogin()
                        }
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Login, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Войти в MangaLib")
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!importDialogError.isNullOrBlank() && !importBusy) {
                            TextButton(
                                onClick = {
                                    showMangaLibDialog = false
                                    onOpenMangaLibLogin()
                                }
                            ) {
                                Text("Войти заново")
                            }
                        }
                        Button(
                            enabled = !importBusy,
                            onClick = {
                                scope.launch {
                                    importBusy = true
                                    importDialogError = null
                                    importProgressText = "Подключение к MangaLib..."
                                    val res = repository.importFromMangaLibAccount(
                                        sites = selectedLibSites,
                                        overwriteExistingCategory = overwriteCategories,
                                        onProgress = { msg -> importProgressText = msg }
                                    )
                                    importBusy = false
                                    if (res.isSuccess) {
                                        importSummaryBanner = res.getOrNull()
                                        showMangaLibDialog = false
                                    } else {
                                        importDialogError = res.exceptionOrNull()?.message
                                            ?: "Не удалось импортировать закладки с MangaLib"
                                    }
                                }
                            }
                        ) {
                            Text(if (importBusy) "Импортируем..." else "Импортировать тайтлы")
                        }
                    }
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !importBusy,
                    onClick = { showMangaLibDialog = false }
                ) {
                    Text("Отмена")
                }
            }
        )
    }

    categoryEditTarget?.let { target ->
        CategoryPickerSheet(
            currentCategory = target.category,
            onSelectCategory = { newCat ->
                scope.launch { repository.updateCategory(target.uniqueKey, newCat) }
            },
            onRemove = {
                scope.launch { repository.removeFromLibrary(target.uniqueKey) }
            },
            onDismiss = { categoryEditTarget = null }
        )
    }
}

@Composable
private fun SidebarCountRow(
    label: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val bg = when {
        selected -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.95f)
        hovered -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        else -> Color.Transparent
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .hoverable(interaction)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = "$count",
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
        )
    }
}

@Composable
private fun SidebarViewModeRow(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val bg = when {
        selected -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.95f)
        hovered -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        else -> Color.Transparent
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .hoverable(interaction)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(17.dp)
        )
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun LibraryListRow(
    entity: LibraryMangaEntity,
    sourceLabel: String = entity.sourceName,
    showCategoryBadge: Boolean,
    readCount: Int,
    downloadedCount: Int,
    newChaptersCount: Int = 0,
    onClick: () -> Unit,
    onEditCategory: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val rowBg = if (hovered) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f) else Color.Transparent

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBg)
            .hoverable(interaction)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Cover thumbnail (matching screenshot proportions)
        Box(
            modifier = Modifier
                .width(62.dp)
                .height(88.dp)
                .clip(RoundedCornerShape(7.dp))
        ) {
            MangaCoverImage(
                coverPathOrUrl = entity.localCoverPath?.takeIf { it.isNotBlank() } ?: entity.coverUrl,
                contentDescription = entity.title,
                modifier = Modifier.fillMaxSize()
            )
            if (downloadedCount > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(3.dp)
                        .background(MintSuccess.copy(alpha = 0.94f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = "$downloadedCount",
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.Black
                    )
                }
            }
            if (newChaptersCount > 0) {
                NewChaptersBadgeCircle(
                    count = newChaptersCount,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(3.dp)
                )
            }
        }

        // Middle: Title + badges + Continue/progress line
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = entity.title,
                fontSize = 14.5.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SmallBadge(
                    text = sourceLabel,
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (showCategoryBadge) {
                    val (catBg, catFg) = when (entity.category) {
                        LibraryCategory.READING -> MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) to MaterialTheme.colorScheme.primary
                        LibraryCategory.COMPLETED -> MintSuccess.copy(alpha = 0.20f) to MintSuccess
                        LibraryCategory.DROPPED -> MaterialTheme.colorScheme.error.copy(alpha = 0.20f) to MaterialTheme.colorScheme.error
                        LibraryCategory.PLANNED -> MaterialTheme.colorScheme.secondary.copy(alpha = 0.22f) to MaterialTheme.colorScheme.secondary
                    }
                    SmallBadge(
                        text = entity.category.labelRu,
                        containerColor = catBg,
                        contentColor = catFg
                    )
                }
                if (entity.contentType == ContentType.RANOBE) {
                    SmallBadge(
                        text = "Ранобэ",
                        containerColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.20f),
                        contentColor = MaterialTheme.colorScheme.tertiary
                    )
                }
                if (newChaptersCount > 0) {
                    SmallBadge(
                        text = "+$newChaptersCount нов.",
                        containerColor = Color(0xFFE53935),
                        contentColor = Color.White
                    )
                }
            }

            val progressLine = when {
                !entity.lastReadChapterTitle.isNullOrBlank() && readCount > 0 ->
                    "Продолжить: ${entity.lastReadChapterTitle} • прочитано $readCount"
                !entity.lastReadChapterTitle.isNullOrBlank() ->
                    "Продолжить: ${entity.lastReadChapterTitle}"
                readCount > 0 ->
                    "Прочитано глав: $readCount"
                entity.altTitle.isNotBlank() ->
                    entity.altTitle
                else -> ""
            }
            if (progressLine.isNotBlank()) {
                Text(
                    text = progressLine,
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Right: Added date + "..." button (matching screenshot)
        Column(
            horizontalAlignment = Alignment.End,
            modifier = Modifier.padding(end = 8.dp)
        ) {
            Text(
                text = "Добавлено",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
            )
            Text(
                text = formatAddedDate(entity.addedAt),
                fontSize = 12.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        IconButton(
            onClick = onEditCategory,
            modifier = Modifier.size(34.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.MoreHoriz,
                contentDescription = "Изменить список",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
