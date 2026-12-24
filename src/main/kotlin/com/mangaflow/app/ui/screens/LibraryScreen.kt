package com.mangaflow.app.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mangaflow.app.data.local.AppPaths
import com.mangaflow.app.data.local.LibImportSite
import com.mangaflow.app.data.local.LibraryExportFormat
import com.mangaflow.app.data.local.LibraryExporter
import com.mangaflow.app.data.local.LibraryImportSummary
import com.mangaflow.app.data.local.LibraryMangaEntity
import com.mangaflow.app.data.local.MangaLibImporter
import com.mangaflow.app.data.model.ContentType
import com.mangaflow.app.data.model.LibraryCategory
import com.mangaflow.app.data.model.MangaLanguage
import com.mangaflow.app.data.repository.MangaRepository
import com.mangaflow.app.ui.components.CategoryPickerSheet
import com.mangaflow.app.ui.components.CompactChip
import com.mangaflow.app.ui.components.CompactSearchBar
import com.mangaflow.app.ui.components.CompactTopBar
import com.mangaflow.app.ui.components.MangaGridCard
import com.mangaflow.app.ui.theme.MintSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

private enum class LibrarySort(val label: String) {
    RECENT("Недавние"),
    TITLE("По названию"),
    ADDED("По дате добавления")
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun LibraryScreen(
    repository: MangaRepository,
    onOpenManga: (String) -> Unit
) {
    val libraryItems by repository.observeLibrary().collectAsState(initial = emptyList())
    val allDownloads by repository.observeAllDownloads().collectAsState(initial = emptyList())
    val offlineOnlyMode by repository.preferences.offlineOnlyMode.collectAsState()
    val authStates by repository.preferences.authStates.collectAsState()
    val scope = rememberCoroutineScope()
    val gridState = rememberLazyGridState()

    var selectedCategory by remember { mutableStateOf<LibraryCategory?>(null) }
    var selectedType by remember { mutableStateOf<ContentType?>(null) }
    var onlyDownloaded by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showSearch by remember { mutableStateOf(false) }
    var sortMode by remember { mutableStateOf(LibrarySort.RECENT) }
    var showSortMenu by remember { mutableStateOf(false) }
    var categoryEditTarget by remember { mutableStateOf<LibraryMangaEntity?>(null) }

    // Export state
    var showExportDialog by remember { mutableStateOf(false) }
    var exportFormat by remember { mutableStateOf(LibraryExportFormat.JSON) }
    var exportOnlyFiltered by remember { mutableStateOf(false) }
    var exportedFileBanner by remember { mutableStateOf<File?>(null) }
    var statusErrorBanner by remember { mutableStateOf<String?>(null) }

    // Import state
    var showImportDialog by remember { mutableStateOf(false) }
    var importTab by remember { mutableIntStateOf(0) } // 0 = MangaLib online, 1 = File JSON
    var mangalibUserInput by remember { mutableStateOf("") }
    var selectedLibSites by remember { mutableStateOf(setOf(LibImportSite.MANGALIB)) }
    var overwriteCategories by remember { mutableStateOf(false) }
    var importBusy by remember { mutableStateOf(false) }
    var importProgressText by remember { mutableStateOf("") }
    var importDialogError by remember { mutableStateOf<String?>(null) }
    var importSummaryBanner by remember { mutableStateOf<LibraryImportSummary?>(null) }

    val isMangaLibLoggedIn = authStates["mangalib"]?.isLoggedIn == true

    val downloadsByManga = remember(allDownloads) {
        allDownloads.groupBy { it.mangaKey }.mapValues { it.value.size }
    }

    val typeFiltered = remember(libraryItems, selectedType) {
        libraryItems.filter { selectedType == null || it.contentType == selectedType }
    }

    val countsByCategory = remember(typeFiltered) {
        LibraryCategory.entries.associateWith { cat ->
            typeFiltered.count { it.category == cat }
        }
    }

    val filtered = remember(typeFiltered, selectedCategory, onlyDownloaded, searchQuery, sortMode, downloadsByManga) {
        typeFiltered
            .filter { item ->
                (selectedCategory == null || item.category == selectedCategory) &&
                    (!onlyDownloaded || (downloadsByManga[item.uniqueKey] ?: 0) > 0) &&
                    (searchQuery.isBlank() || item.title.contains(searchQuery, ignoreCase = true) ||
                        item.altTitle.contains(searchQuery, ignoreCase = true))
            }
            .let { list ->
                when (sortMode) {
                    LibrarySort.RECENT -> list.sortedByDescending { maxOf(it.lastReadAt, it.addedAt) }
                    LibrarySort.TITLE -> list.sortedBy { it.title.lowercase() }
                    LibrarySort.ADDED -> list.sortedByDescending { it.addedAt }
                }
            }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        CompactTopBar(
            title = if (offlineOnlyMode) "Библиотека • Оффлайн" else "Библиотека",
            actions = {
                if (offlineOnlyMode) {
                    Icon(
                        imageVector = Icons.Rounded.CloudOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                CompactChip(
                    label = "Импорт",
                    selected = false,
                    onClick = {
                        importDialogError = null
                        importProgressText = ""
                        showImportDialog = true
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.FileDownload,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                )
                if (libraryItems.isNotEmpty()) {
                    CompactChip(
                        label = "Экспорт",
                        selected = false,
                        onClick = {
                            statusErrorBanner = null
                            showExportDialog = true
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.FileUpload,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    )
                }
                IconButton(
                    onClick = { showSearch = !showSearch; if (!showSearch) searchQuery = "" },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(Icons.Rounded.Search, contentDescription = "Поиск", modifier = Modifier.size(20.dp))
                }
                Box {
                    IconButton(
                        onClick = { showSortMenu = true },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = "Сортировка", modifier = Modifier.size(20.dp))
                    }
                    DropdownMenu(
                        expanded = showSortMenu,
                        onDismissRequest = { showSortMenu = false }
                    ) {
                        LibrarySort.entries.forEach { mode ->
                            DropdownMenuItem(
                                text = { Text(mode.label) },
                                onClick = {
                                    sortMode = mode
                                    showSortMenu = false
                                }
                            )
                        }
                    }
                }
            }
        )

        if (importSummaryBanner != null) {
            val s = importSummaryBanner!!
            val labelPart = if (s.profileLabel.isNotBlank()) " (${s.profileLabel})" else ""
            Surface(
                color = MintSuccess.copy(alpha = 0.16f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Импорт$labelPart завершён: добавлено ${s.added}, обновлено ${s.updated}, пропущено ${s.skipped}",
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

        if (exportedFileBanner != null) {
            Surface(
                color = MintSuccess.copy(alpha = 0.16f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Библиотека экспортирована: ${exportedFileBanner!!.name}",
                        fontSize = 12.5.sp,
                        color = MintSuccess,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = {
                            AppPaths.openInFileManager(exportedFileBanner!!.parentFile ?: AppPaths.dataDir)
                        }) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Папка", fontSize = 12.sp)
                        }
                        TextButton(onClick = { exportedFileBanner = null }) {
                            Text("Скрыть", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        if (!statusErrorBanner.isNullOrBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.error.copy(alpha = 0.16f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                Text(
                    text = statusErrorBanner!!,
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 12.5.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }

        if (showSearch) {
            CompactSearchBar(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = "Фильтр по названию...",
                onSearch = {},
                onClear = { searchQuery = "" },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CompactChip(
                label = "Все (${typeFiltered.size})",
                selected = selectedCategory == null,
                onClick = { selectedCategory = null }
            )
            LibraryCategory.entries.forEach { cat ->
                val count = countsByCategory[cat] ?: 0
                CompactChip(
                    label = "${cat.labelRu} ($count)",
                    selected = selectedCategory == cat,
                    onClick = { selectedCategory = if (selectedCategory == cat) null else cat }
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CompactChip(
                label = "Всё",
                selected = selectedType == null,
                onClick = { selectedType = null }
            )
            CompactChip(
                label = "Манга",
                selected = selectedType == ContentType.MANGA,
                onClick = { selectedType = if (selectedType == ContentType.MANGA) null else ContentType.MANGA }
            )
            CompactChip(
                label = "Ранобэ",
                selected = selectedType == ContentType.RANOBE,
                onClick = { selectedType = if (selectedType == ContentType.RANOBE) null else ContentType.RANOBE }
            )
            CompactChip(
                label = "Оффлайн",
                selected = onlyDownloaded,
                onClick = { onlyDownloaded = !onlyDownloaded },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.DownloadDone,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                }
            )
        }

        if (filtered.isEmpty()) {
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
                        text = if (libraryItems.isEmpty()) "В библиотеке пока пусто" else "В этой категории нет тайтлов",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Добавляйте тайтлы из каталога или импортируйте свой список закладок с MangaLib.",
                        fontSize = 13.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    if (libraryItems.isEmpty()) {
                        Spacer(Modifier.height(14.dp))
                        Button(onClick = {
                            importTab = 0
                            importDialogError = null
                            showImportDialog = true
                        }) {
                            Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Импортировать с MangaLib")
                        }
                    }
                }
            }
        } else {
            Box(modifier = Modifier.fillMaxSize()) {
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Adaptive(minSize = 152.dp),
                    contentPadding = PaddingValues(start = 16.dp, end = 22.dp, top = 8.dp, bottom = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(filtered, key = { it.uniqueKey }) { entity ->
                        val langBadge = MangaLanguage.entries.firstOrNull { it.code == entity.languageCode }?.badge ?: "RU"
                        Box(
                            modifier = Modifier.combinedClickable(
                                onClick = {
                                    repository.cacheManga(entity.toMangaItem())
                                    onOpenManga(entity.uniqueKey)
                                },
                                onLongClick = { categoryEditTarget = entity }
                            )
                        ) {
                            MangaGridCard(
                                title = entity.title,
                                coverUrl = entity.localCoverPath?.takeIf { it.isNotBlank() } ?: entity.coverUrl,
                                sourceBadge = entity.sourceName,
                                langBadge = langBadge,
                                categoryBadge = entity.category.labelRu,
                                downloadedCount = downloadsByManga[entity.uniqueKey] ?: 0,
                                onClick = {
                                    repository.cacheManga(entity.toMangaItem())
                                    onOpenManga(entity.uniqueKey)
                                },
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
                        .padding(end = 4.dp, top = 6.dp, bottom = 6.dp)
                )
            }
        }
    }

    // IMPORT DIALOG (MangaLib online + JSON file)
    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { if (!importBusy) showImportDialog = false },
            title = { Text("Импорт тайтлов в библиотеку") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CompactChip(
                            label = "С MangaLib",
                            selected = importTab == 0,
                            onClick = { if (!importBusy) { importTab = 0; importDialogError = null } }
                        )
                        CompactChip(
                            label = "Из файла JSON",
                            selected = importTab == 1,
                            onClick = { if (!importBusy) { importTab = 1; importDialogError = null } }
                        )
                    }

                    if (importTab == 0) {
                        Text(
                            text = if (isMangaLibLoggedIn) {
                                "Вставьте ссылку на профиль или ID пользователя MangaLib (или оставьте пустым — загрузятся закладки из вашего подключённого аккаунта)."
                            } else {
                                "Вставьте ссылку на профиль MangaLib (например: https://mangalib.me/ru/user/123456) или просто цифровой ID. Для приватных списков войдите в MangaLib в Меню → Аккаунты."
                            },
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        OutlinedTextField(
                            value = mangalibUserInput,
                            onValueChange = {
                                mangalibUserInput = it
                                importDialogError = null
                            },
                            enabled = !importBusy,
                            label = { Text("Ссылка на профиль или ID MangaLib") },
                            placeholder = { Text("https://mangalib.me/ru/user/123456") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Text("Сайты сети Lib для импорта:", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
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
                    } else {
                        Text(
                            text = "Поддерживаются JSON-файлы, экспортированные из KomaDrift PC, а также JSON-выгрузки закладок MangaLib / Lib.Social.",
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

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
            },
            confirmButton = {
                if (importTab == 0) {
                    Button(
                        enabled = !importBusy && (mangalibUserInput.isNotBlank() || isMangaLibLoggedIn),
                        onClick = {
                            scope.launch {
                                importBusy = true
                                importDialogError = null
                                importProgressText = "Подключение к MangaLib..."
                                val res = repository.importFromMangaLib(
                                    rawUserInput = mangalibUserInput,
                                    sites = selectedLibSites,
                                    overwriteExistingCategory = overwriteCategories,
                                    onProgress = { msg -> importProgressText = msg }
                                )
                                importBusy = false
                                if (res.isSuccess) {
                                    importSummaryBanner = res.getOrNull()
                                    showImportDialog = false
                                } else {
                                    importDialogError = res.exceptionOrNull()?.message ?: "Ошибка импорта с MangaLib"
                                }
                            }
                        }
                    ) {
                        Text(if (importBusy) "Импортируем..." else "Импортировать")
                    }
                } else {
                    Button(
                        enabled = !importBusy,
                        onClick = {
                            scope.launch {
                                importBusy = true
                                importDialogError = null
                                importProgressText = "Чтение файла..."
                                try {
                                    val file = withContext(Dispatchers.IO) {
                                        AppPaths.openFileDialog(
                                            title = "Выберите JSON-файл с тайтлами",
                                            filterDescription = "JSON файлы (*.json)|*.json"
                                        )
                                    }
                                    if (file == null) {
                                        importBusy = false
                                        return@launch
                                    }
                                    val entries = withContext(Dispatchers.IO) {
                                        MangaLibImporter.parseJsonFile(file.readText(Charsets.UTF_8))
                                    }
                                    if (entries.isEmpty()) {
                                        importDialogError = "В выбранном файле не найдено распознанных тайтлов."
                                    } else {
                                        val summary = repository.importLibraryEntries(
                                            entries = entries,
                                            overwriteExistingCategory = overwriteCategories,
                                            profileLabel = file.name
                                        )
                                        importSummaryBanner = summary
                                        showImportDialog = false
                                    }
                                } catch (e: Exception) {
                                    importDialogError = "Ошибка чтения файла: ${e.message ?: "неверный формат JSON"}"
                                } finally {
                                    importBusy = false
                                }
                            }
                        }
                    ) {
                        Text("Выбрать JSON-файл...")
                    }
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !importBusy,
                    onClick = { showImportDialog = false }
                ) {
                    Text("Отмена")
                }
            }
        )
    }

    // EXPORT DIALOG
    if (showExportDialog) {
        val targetList = if (exportOnlyFiltered) filtered else libraryItems
        AlertDialog(
            onDismissRequest = { showExportDialog = false },
            title = { Text("Экспорт библиотеки") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Что экспортировать:", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CompactChip(
                            label = "Вся библиотека (${libraryItems.size})",
                            selected = !exportOnlyFiltered,
                            onClick = { exportOnlyFiltered = false }
                        )
                        if (filtered.size != libraryItems.size) {
                            CompactChip(
                                label = "Текущий фильтр (${filtered.size})",
                                selected = exportOnlyFiltered,
                                onClick = { exportOnlyFiltered = true }
                            )
                        }
                    }

                    Text("Формат файла:", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    LibraryExportFormat.entries.forEach { fmt ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { exportFormat = fmt }
                                .padding(vertical = 2.dp)
                        ) {
                            RadioButton(
                                selected = exportFormat == fmt,
                                onClick = { exportFormat = fmt }
                            )
                            Text(fmt.label, fontSize = 13.sp)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = targetList.isNotEmpty(),
                    onClick = {
                        showExportDialog = false
                        val fmt = exportFormat
                        val listToExport = targetList.toList()
                        scope.launch {
                            try {
                                val defaultName = "KomaDrift-Library-${LocalDate.now()}.${fmt.extension}"
                                val chosen = withContext(Dispatchers.IO) {
                                    AppPaths.saveFileDialog(
                                        defaultFileName = defaultName,
                                        filterDescription = fmt.filterDescription,
                                        extension = fmt.extension
                                    )
                                }
                                if (chosen != null) {
                                    val saved = withContext(Dispatchers.IO) {
                                        LibraryExporter.exportToFile(listToExport, fmt, chosen)
                                    }
                                    exportedFileBanner = saved
                                    statusErrorBanner = null
                                }
                            } catch (e: Exception) {
                                statusErrorBanner = "Ошибка экспорта: ${e.message ?: "не удалось сохранить файл"}"
                            }
                        }
                    }
                ) {
                    Text("Сохранить файл...")
                }
            },
            dismissButton = {
                TextButton(onClick = { showExportDialog = false }) {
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
