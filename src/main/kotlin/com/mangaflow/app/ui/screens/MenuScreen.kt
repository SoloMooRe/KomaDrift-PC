package com.mangaflow.app.ui.screens

import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.BookmarkRemove
import androidx.compose.material.icons.rounded.Cached
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mangaflow.app.BuildConfig
import com.mangaflow.app.data.local.AppPaths
import com.mangaflow.app.data.model.ContentType
import com.mangaflow.app.data.model.MangaLanguage
import com.mangaflow.app.data.model.ReaderMode
import com.mangaflow.app.data.repository.MangaRepository
import com.mangaflow.app.data.update.AppUpdateManager
import com.mangaflow.app.data.update.UpdateUiState
import com.mangaflow.app.ui.components.CompactChip
import com.mangaflow.app.ui.components.CompactTopBar
import com.mangaflow.app.ui.theme.MintSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MenuScreen(
    repository: MangaRepository,
    updateManager: AppUpdateManager,
    activeRefreshRateHz: Float,
    onRelocateDataDir: suspend (File) -> Result<File>,
    onOpenSources: () -> Unit,
    onOpenAccounts: () -> Unit
) {
    val enabledSources by repository.preferences.enabledSources.collectAsState()
    val selectedLanguage by repository.preferences.selectedLanguage.collectAsState()
    val readerMode by repository.preferences.readerMode.collectAsState()
    val autoSwitchMangaManhwa by repository.preferences.autoSwitchMangaManhwa.collectAsState()
    val offlineOnly by repository.preferences.offlineOnlyMode.collectAsState()
    val darkTheme by repository.preferences.darkTheme.collectAsState()
    val disableAutoTracking by repository.preferences.disableAutoTracking.collectAsState()
    val autoDownloadOnRead by repository.preferences.autoDownloadOnRead.collectAsState()
    val lastCacheCleanupAt by repository.preferences.lastCacheCleanupAt.collectAsState()
    val cacheSizeBytes by repository.frameCache.cacheSizeBytes.collectAsState()
    val autoCheckUpdates by repository.preferences.autoCheckUpdates.collectAsState()
    val currentDataDir by AppPaths.dataDirFlow.collectAsState()
    val updateState by updateManager.state.collectAsState()
    val authStates by repository.preferences.authStates.collectAsState()

    val mangaSources = remember { repository.sourceRegistry.getInfoByType(ContentType.MANGA) }
    val ranobeSources = remember { repository.sourceRegistry.getInfoByType(ContentType.RANOBE) }
    val totalSourcesCount = mangaSources.size + ranobeSources.size
    val enabledMangaCount = mangaSources.count { it.id in enabledSources }
    val enabledRanobeCount = ranobeSources.count { it.id in enabledSources }
    val loggedInCount = remember(authStates) { authStates.values.count { it.isLoggedIn } }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var migratingFolder by remember { mutableStateOf(false) }
    var folderStatusMsg by remember { mutableStateOf<String?>(null) }
    var folderStatusIsError by remember { mutableStateOf(false) }
    var clearingCache by remember { mutableStateOf(false) }
    var cacheStatusMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        repository.frameCache.refreshCacheSize()
    }

    fun applyNewFolder(target: File) {
        scope.launch {
            migratingFolder = true
            folderStatusMsg = "Перенос базы данных и загрузок..."
            folderStatusIsError = false
            val res = onRelocateDataDir(target)
            migratingFolder = false
            if (res.isSuccess) {
                folderStatusMsg = "Папка успешно изменена: ${res.getOrNull()?.absolutePath}"
                folderStatusIsError = false
            } else {
                folderStatusMsg = "Ошибка переноса: ${res.exceptionOrNull()?.message ?: "не удалось переместить"}"
                folderStatusIsError = true
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        CompactTopBar(title = "Меню и настройки")

        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .widthIn(max = 920.dp)
                    .fillMaxSize()
            ) {
                item {
                    Text(
                        text = "Настройки приложения",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(horizontal = 2.dp)
                    )
                }

                item {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Язык манги", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                }
                                Spacer(Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    MangaLanguage.entries.forEach { lang ->
                                        CompactChip(
                                            label = lang.labelRu,
                                            selected = selectedLanguage == lang,
                                            onClick = { repository.preferences.setLanguage(lang) }
                                        )
                                    }
                                }
                            }

                            Column {
                                Text("Режим читалки манги", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    ReaderMode.entries.forEach { mode ->
                                        CompactChip(
                                            label = mode.labelRu,
                                            selected = readerMode == mode,
                                            onClick = { repository.preferences.setReaderMode(mode) }
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(19.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Column {
                                        Text("Автопереключение манга / манхва", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            text = "На манге — горизонтальное чтение, на манхве и вебтунах — вертикальное",
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Switch(
                                    checked = autoSwitchMangaManhwa,
                                    onCheckedChange = { repository.preferences.setAutoSwitchMangaManhwa(it) }
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(19.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Column {
                                        Text("Аппаратное ускорение (VSync)", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            text = "Частота монитора: ${activeRefreshRateHz.toInt()} Гц (Skiko Direct3D)",
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Rounded.CloudOff, contentDescription = null, modifier = Modifier.size(19.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Column {
                                        Text("Оффлайн-режим", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            text = "Читать только скачанные главы без сети",
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Switch(
                                    checked = offlineOnly,
                                    onCheckedChange = { repository.preferences.setOfflineOnlyMode(it) }
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Rounded.DownloadForOffline, contentDescription = null, modifier = Modifier.size(19.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Column {
                                        Text("Автоскачка при чтении", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            text = "Открываемые главы сразу скачиваются и сохраняются в «Загрузки»",
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Switch(
                                    checked = autoDownloadOnRead,
                                    onCheckedChange = { repository.preferences.setAutoDownloadOnRead(it) }
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Rounded.BookmarkRemove, contentDescription = null, modifier = Modifier.size(19.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Column {
                                        Text("Выключить автоматическое добавление", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            text = "Не добавлять тайтлы в «Читаю» и не отмечать прочитанные главы автоматически",
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Switch(
                                    checked = disableAutoTracking,
                                    onCheckedChange = { repository.preferences.setDisableAutoTracking(it) }
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.DarkMode, contentDescription = null, modifier = Modifier.size(19.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Тёмная тема", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                }
                                Switch(
                                    checked = darkTheme,
                                    onCheckedChange = { repository.preferences.setDarkTheme(it) }
                                )
                            }
                        }
                    }
                }

                // Sources submenu
                item {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenSources)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Checklist,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Выбор сайтов", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = "Манга: $enabledMangaCount/${mangaSources.size} • Ранобэ: $enabledRanobeCount/${ranobeSources.size}",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Accounts submenu
                item {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenAccounts)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AccountCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Аккаунты и вход на сайты", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = if (loggedInCount > 0) {
                                        "Подключено аккаунтов: $loggedInCount из $totalSourcesCount"
                                    } else {
                                        "Вход на сайты (гостевой режим активен)"
                                    },
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Reader frame cache & prefetch card (500 MB cap, weekly auto-cleanup, manual clear)
                item {
                    val cacheMb = cacheSizeBytes / (1024.0 * 1024.0)
                    val lastCleanupText = remember(lastCacheCleanupAt) {
                        if (lastCacheCleanupAt > 0L) {
                            SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(lastCacheCleanupAt))
                        } else {
                            "ещё не выполнялась"
                        }
                    }
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Cached,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Кэш фреймов и предзагрузка", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        text = "Занято: %.1f МБ / 500 МБ • автоочистка раз в неделю (посл.: %s)".format(cacheMb, lastCleanupText),
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            Text(
                                text = "При чтении полностью предзагружается текущая глава, затем следующая. При превышении 500 МБ удаляется всё, кроме читаемой и следующей главы. Данные входа и скачанные вручную главы не затрагиваются.",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            if (!cacheStatusMsg.isNullOrBlank()) {
                                Text(
                                    text = cacheStatusMsg!!,
                                    fontSize = 12.sp,
                                    color = MintSuccess
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    enabled = !clearingCache,
                                    onClick = {
                                        scope.launch {
                                            clearingCache = true
                                            cacheStatusMsg = null
                                            val freed = repository.frameCache.clearAllCacheManually()
                                            clearingCache = false
                                            val freedMb = freed / (1024.0 * 1024.0)
                                            cacheStatusMsg = "Кэш очищен (освобождено %.1f МБ). Логин и загрузки сохранены.".format(freedMb)
                                        }
                                    },
                                    modifier = Modifier.height(38.dp)
                                ) {
                                    if (clearingCache) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text("Очистка...", fontSize = 13.sp)
                                    } else {
                                        Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(17.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Очистить кэш", fontSize = 13.sp)
                                    }
                                }
                            }
                        }
                    }
                }

                // Data & downloads folder card (with Change + Open + Reset)
                item {
                    val isCustom = remember(currentDataDir) { AppPaths.isCustomDataDir }
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FolderOpen,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Папка данных и загрузок", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        text = currentDataDir.absolutePath,
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            if (!folderStatusMsg.isNullOrBlank()) {
                                Text(
                                    text = folderStatusMsg!!,
                                    fontSize = 12.sp,
                                    color = if (folderStatusIsError) MaterialTheme.colorScheme.error else MintSuccess
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    enabled = !migratingFolder,
                                    onClick = {
                                        scope.launch {
                                            val chosen = withContext(Dispatchers.IO) {
                                                AppPaths.chooseFolderDialog(currentDataDir)
                                            }
                                            if (chosen != null) {
                                                applyNewFolder(chosen)
                                            }
                                        }
                                    },
                                    modifier = Modifier.height(38.dp)
                                ) {
                                    if (migratingFolder) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text("Перенос...", fontSize = 13.sp)
                                    } else {
                                        Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = null, modifier = Modifier.size(17.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Изменить папку", fontSize = 13.sp)
                                    }
                                }

                                OutlinedButton(
                                    enabled = !migratingFolder,
                                    onClick = { AppPaths.openInFileManager(currentDataDir) },
                                    modifier = Modifier.height(38.dp)
                                ) {
                                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Открыть", fontSize = 13.sp)
                                }

                                if (isCustom) {
                                    OutlinedButton(
                                        enabled = !migratingFolder,
                                        onClick = { applyNewFolder(AppPaths.defaultDataDir) },
                                        modifier = Modifier.height(38.dp)
                                    ) {
                                        Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text("По умолчанию", fontSize = 13.sp)
                                    }
                                }
                            }
                        }
                    }
                }

                // Online Updates (fixed to SoloMooRe/KomaDrift-PC, no repo editing)
                item {
                    val isChecking = updateState is UpdateUiState.Checking
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.SystemUpdate, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Онлайн-обновления KomaDrift PC",
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "Установлена версия v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE}) • ${updateManager.distributionType.labelRu}",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Проверять обновления при запуске", fontSize = 13.5.sp)
                                Switch(
                                    checked = autoCheckUpdates,
                                    onCheckedChange = { repository.preferences.setAutoCheckUpdates(it) }
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    enabled = !isChecking,
                                    onClick = { scope.launch { updateManager.checkForUpdates(silentIfUpToDate = false) } },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp)
                                ) {
                                    if (isChecking) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text("Проверяем обновления...", fontSize = 13.sp)
                                    } else {
                                        Text("Проверить обновления", fontSize = 13.sp)
                                    }
                                }
                                OutlinedButton(
                                    onClick = {
                                        updateManager.openReleasePage("https://github.com/${updateManager.activeRepoSlug()}/releases")
                                    },
                                    modifier = Modifier.height(40.dp)
                                ) {
                                    Text("Релизы", fontSize = 13.sp)
                                }
                            }
                        }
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
