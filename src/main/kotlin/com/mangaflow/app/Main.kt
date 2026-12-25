package com.mangaflow.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.mangaflow.app.data.model.ContentType
import com.mangaflow.app.data.repository.MangaRepository
import com.mangaflow.app.data.update.AppUpdateManager
import com.mangaflow.app.ui.components.AppUpdateDialogHost
import com.mangaflow.app.ui.components.ThemedWindowFrame
import com.mangaflow.app.ui.components.WindowSnapZone
import com.mangaflow.app.ui.components.computeFullMonitorBounds
import com.mangaflow.app.ui.components.computeUsableScreenBounds
import com.mangaflow.app.ui.screens.AccountsScreen
import com.mangaflow.app.ui.screens.CatalogScreen
import com.mangaflow.app.ui.screens.DownloadsScreen
import com.mangaflow.app.ui.screens.LibraryScreen
import com.mangaflow.app.ui.screens.MangaDetailsScreen
import com.mangaflow.app.ui.screens.MenuScreen
import com.mangaflow.app.ui.screens.ReaderScreen
import com.mangaflow.app.ui.screens.SourcesScreen
import com.mangaflow.app.ui.screens.WebLoginScreen
import com.mangaflow.app.ui.theme.MangaFlowTheme
import kotlinx.coroutines.launch
import org.jetbrains.skia.Image as SkiaImage
import java.awt.Dimension
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.io.File
import javax.swing.SwingUtilities

private enum class SidebarTab(
    val label: String,
    val icon: ImageVector
) {
    CATALOG("Каталог", Icons.Rounded.Explore),
    RANOBE("Ранобэ", Icons.AutoMirrored.Rounded.MenuBook),
    LIBRARY("Библиотека", Icons.Rounded.CollectionsBookmark),
    DOWNLOADS("Загрузки", Icons.Rounded.DownloadForOffline),
    MENU("Меню", Icons.Rounded.Tune)
}

private sealed class Screen {
    data class Tab(val tab: SidebarTab) : Screen()
    data object Sources : Screen()
    data object Accounts : Screen()
    data class Details(val mangaKey: String) : Screen()
    data class Reader(val mangaKey: String, val chapterId: String) : Screen()
    data class WebLogin(val sourceId: String) : Screen()
}

private fun detectMonitorRefreshRateHz(): Float {
    return try {
        val ge = GraphicsEnvironment.getLocalGraphicsEnvironment()
        val rate = ge.defaultScreenDevice.displayMode.refreshRate
        if (rate > 0) rate.toFloat() else 60f
    } catch (_: Throwable) {
        60f
    }
}

private fun loadAppIconBitmap(): ImageBitmap? {
    return try {
        val stream = object {}.javaClass.getResourceAsStream("/icon.png") ?: return null
        stream.use { SkiaImage.makeFromEncoded(it.readBytes()).toComposeImageBitmap() }
    } catch (_: Throwable) {
        null
    }
}

fun main() = application {
    lateinit var container: AppContainer
    val exitApp: () -> Unit = {
        try {
            container.shutdown()
        } catch (_: Throwable) {
        }
        exitApplication()
    }
    container = remember { AppContainer(onRequestAppExit = exitApp) }
    val appIconBitmap = remember { loadAppIconBitmap() }
    val refreshRateHz = remember { detectMonitorRefreshRateHz() }

    val windowState = rememberWindowState(
        placement = WindowPlacement.Floating,
        position = WindowPosition(Alignment.Center),
        size = DpSize(
            container.preferences.savedWindowWidth.dp,
            container.preferences.savedWindowHeight.dp
        )
    )

    // Custom borderless maximize, Aero Snap & fullscreen state (NEVER uses AWT exclusive setFullScreenWindow which freezes Direct3D)
    var isMaximized by remember { mutableStateOf(container.preferences.savedWindowMaximized) }
    var isSnapped by remember { mutableStateOf(false) }
    var isFullscreen by remember { mutableStateOf(false) }
    var savedFloatingBounds by remember { mutableStateOf<Rectangle?>(null) }
    var wasMaximizedBeforeFullscreen by remember { mutableStateOf(false) }
    var awtWindowRef by remember { mutableStateOf<java.awt.Window?>(null) }

    fun applyBoundsSafe(rect: Rectangle) {
        val w = awtWindowRef ?: return
        SwingUtilities.invokeLater {
            w.bounds = rect
            w.validate()
            w.repaint()
        }
    }

    fun toggleMaximize() {
        val w = awtWindowRef ?: return
        if (isFullscreen) {
            isFullscreen = false
        }
        if (isMaximized) {
            isMaximized = false
            isSnapped = false
            val restore = savedFloatingBounds ?: Rectangle(
                100,
                80,
                container.preferences.savedWindowWidth,
                container.preferences.savedWindowHeight
            )
            applyBoundsSafe(restore)
        } else {
            if (!isSnapped) {
                savedFloatingBounds = Rectangle(w.bounds)
            }
            isSnapped = false
            isMaximized = true
            applyBoundsSafe(computeUsableScreenBounds(w))
        }
    }

    fun snapWindow(zone: WindowSnapZone, targetBounds: Rectangle) {
        val w = awtWindowRef ?: return
        if (zone == WindowSnapZone.NONE) return
        if (!isMaximized && !isSnapped) {
            savedFloatingBounds = Rectangle(w.bounds)
        }
        isFullscreen = false
        if (zone == WindowSnapZone.MAXIMIZE) {
            isMaximized = true
            isSnapped = false
        } else {
            isMaximized = false
            isSnapped = true
        }
        applyBoundsSafe(targetBounds)
    }

    fun enterFullscreen() {
        val w = awtWindowRef ?: return
        if (isFullscreen) return
        if (!isMaximized && !isSnapped) {
            savedFloatingBounds = Rectangle(w.bounds)
        }
        wasMaximizedBeforeFullscreen = isMaximized
        isFullscreen = true
        applyBoundsSafe(computeFullMonitorBounds(w))
    }

    fun exitFullscreen() {
        val w = awtWindowRef ?: return
        if (!isFullscreen) return
        isFullscreen = false
        if (wasMaximizedBeforeFullscreen) {
            isMaximized = true
            applyBoundsSafe(computeUsableScreenBounds(w))
        } else {
            isMaximized = false
            isSnapped = false
            val restore = savedFloatingBounds ?: Rectangle(
                100,
                80,
                container.preferences.savedWindowWidth,
                container.preferences.savedWindowHeight
            )
            applyBoundsSafe(restore)
        }
    }

    fun toggleFullscreen() {
        if (isFullscreen) exitFullscreen() else enterFullscreen()
    }

    fun restoreForDrag(screenX: Int, screenY: Int) {
        val w = awtWindowRef ?: return
        if (!isMaximized && !isSnapped) return
        val targetW = savedFloatingBounds?.width ?: container.preferences.savedWindowWidth
        val targetH = savedFloatingBounds?.height ?: container.preferences.savedWindowHeight
        val ratio = ((screenX - w.x).toFloat() / w.width.coerceAtLeast(1).toFloat()).coerceIn(0.15f, 0.85f)
        val newX = screenX - (targetW * ratio).toInt()
        val newY = (screenY - 18).coerceAtLeast(0)
        isMaximized = false
        isSnapped = false
        val rect = Rectangle(newX, newY, targetW, targetH)
        savedFloatingBounds = rect
        w.bounds = rect
    }

    fun saveGeometryAndExit() {
        val boundsToSave = if (isMaximized || isFullscreen || isSnapped) {
            savedFloatingBounds
        } else {
            awtWindowRef?.bounds
        }
        container.preferences.saveWindowGeometry(
            width = boundsToSave?.width ?: container.preferences.savedWindowWidth,
            height = boundsToSave?.height ?: container.preferences.savedWindowHeight,
            maximized = if (isFullscreen) wasMaximizedBeforeFullscreen else isMaximized
        )
        exitApp()
    }

    val backStack = remember { mutableStateListOf<Screen>(Screen.Tab(SidebarTab.CATALOG)) }

    fun popBack() {
        if (backStack.size > 1) {
            val popped = backStack.removeAt(backStack.lastIndex)
            if (popped is Screen.Reader) exitFullscreen()
        }
    }

    Window(
        onCloseRequest = { saveGeometryAndExit() },
        state = windowState,
        title = "KomaDrift PC",
        icon = appIconBitmap?.let { BitmapPainter(it) },
        undecorated = true,
        resizable = true,
        onPreviewKeyEvent = { event ->
            if (event.type == KeyEventType.KeyDown) {
                when (event.key) {
                    Key.F11 -> {
                        toggleFullscreen()
                        true
                    }
                    Key.Escape -> {
                        val top = backStack.lastOrNull()
                        when {
                            isFullscreen -> {
                                exitFullscreen()
                                true
                            }
                            top !is Screen.Reader && backStack.size > 1 -> {
                                popBack()
                                true
                            }
                            else -> false
                        }
                    }
                    else -> false
                }
            } else {
                false
            }
        }
    ) {
        LaunchedEffect(window) {
            awtWindowRef = window
            window.minimumSize = Dimension(900, 620)
            savedFloatingBounds = Rectangle(window.bounds)
            if (isMaximized) {
                applyBoundsSafe(computeUsableScreenBounds(window))
            }
        }

        val darkTheme by container.preferences.darkTheme.collectAsState()
        val autoCheckUpdates by container.preferences.autoCheckUpdates.collectAsState()
        val offlineOnly by container.preferences.offlineOnlyMode.collectAsState()

        LaunchedEffect(Unit) {
            launch { container.frameCache.runWeeklyCleanupIfDue() }
            if (!offlineOnly) {
                launch { container.repository.checkWatchedTitlesForNewChapters() }
            }
            if (autoCheckUpdates && !offlineOnly) {
                container.updateManager.checkForUpdates(silentIfUpToDate = true)
            }
        }

        MangaFlowTheme(darkTheme = darkTheme) {
            ThemedWindowFrame(
                window = window,
                title = "KomaDrift PC",
                versionLabel = "v${BuildConfig.VERSION_NAME}",
                appIconBitmap = appIconBitmap,
                isMaximized = isMaximized,
                isSnapped = isSnapped,
                isFullscreen = isFullscreen,
                onMinimize = { windowState.isMinimized = true },
                onToggleMaximize = ::toggleMaximize,
                onToggleFullscreen = ::toggleFullscreen,
                onRestoreForDrag = ::restoreForDrag,
                onSnapWindow = ::snapWindow,
                onClose = ::saveGeometryAndExit
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    modifier = Modifier.fillMaxSize()
                ) {
                    KomaDriftDesktopRoot(
                        repository = container.repository,
                        updateManager = container.updateManager,
                        appIconBitmap = appIconBitmap,
                        activeRefreshRateHz = refreshRateHz,
                        backStack = backStack,
                        isFullscreen = isFullscreen,
                        onRelocateDataDir = { dir -> container.relocateDataDirectory(dir) },
                        onToggleFullscreen = ::toggleFullscreen,
                        onExitFullscreen = ::exitFullscreen,
                        onBack = ::popBack
                    )
                }
            }
            AppUpdateDialogHost(updateManager = container.updateManager)
        }
    }
}

@Composable
private fun KomaDriftDesktopRoot(
    repository: MangaRepository,
    updateManager: AppUpdateManager,
    appIconBitmap: ImageBitmap?,
    activeRefreshRateHz: Float,
    backStack: MutableList<Screen>,
    isFullscreen: Boolean,
    onRelocateDataDir: suspend (File) -> Result<File>,
    onToggleFullscreen: () -> Unit,
    onExitFullscreen: () -> Unit,
    onBack: () -> Unit
) {
    val current = backStack.lastOrNull() ?: Screen.Tab(SidebarTab.CATALOG)
    val offlineOnly by repository.preferences.offlineOnlyMode.collectAsState()
    val hasBadgeUpdate by updateManager.hasBadgeUpdate.collectAsState()
    var reopenMangaLibImportOnReturn by remember { mutableStateOf(false) }

    val showSidebar = current !is Screen.Reader
    val activeTab = (current as? Screen.Tab)?.tab
        ?: (backStack.lastOrNull { it is Screen.Tab } as? Screen.Tab)?.tab
        ?: SidebarTab.CATALOG

    fun selectTab(tab: SidebarTab) {
        backStack.clear()
        backStack.add(Screen.Tab(tab))
    }

    fun openManga(mangaKey: String) {
        backStack.add(Screen.Details(mangaKey))
    }

    fun openReader(mangaKey: String, chapterId: String) {
        backStack.add(Screen.Reader(mangaKey, chapterId))
    }

    fun openWebLogin(sourceId: String) {
        backStack.add(Screen.WebLogin(sourceId))
    }

    Row(modifier = Modifier.fillMaxSize()) {
        if (showSidebar) {
            DesktopSidebar(
                appIconBitmap = appIconBitmap,
                activeTab = activeTab,
                offlineOnly = offlineOnly,
                hasUpdateBadge = hasBadgeUpdate,
                onSelectTab = ::selectTab
            )
            VerticalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
        }

        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
            when (val screen = current) {
                is Screen.Tab -> when (screen.tab) {
                    SidebarTab.CATALOG -> CatalogScreen(
                        repository = repository,
                        contentType = ContentType.MANGA,
                        onOpenManga = ::openManga
                    )
                    SidebarTab.RANOBE -> CatalogScreen(
                        repository = repository,
                        contentType = ContentType.RANOBE,
                        onOpenManga = ::openManga
                    )
                    SidebarTab.LIBRARY -> LibraryScreen(
                        repository = repository,
                        openMangaLibImportImmediately = reopenMangaLibImportOnReturn,
                        onConsumeOpenMangaLibImport = { reopenMangaLibImportOnReturn = false },
                        onOpenMangaLibLogin = {
                            reopenMangaLibImportOnReturn = true
                            openWebLogin("mangalib")
                        },
                        onOpenManga = ::openManga
                    )
                    SidebarTab.DOWNLOADS -> DownloadsScreen(
                        repository = repository,
                        onOpenReader = ::openReader,
                        onOpenManga = ::openManga
                    )
                    SidebarTab.MENU -> MenuScreen(
                        repository = repository,
                        updateManager = updateManager,
                        activeRefreshRateHz = activeRefreshRateHz,
                        onRelocateDataDir = onRelocateDataDir,
                        onOpenSources = { backStack.add(Screen.Sources) },
                        onOpenAccounts = { backStack.add(Screen.Accounts) }
                    )
                }

                Screen.Sources -> SourcesScreen(
                    repository = repository,
                    onBack = onBack
                )

                Screen.Accounts -> AccountsScreen(
                    repository = repository,
                    onBack = onBack,
                    onOpenWebLogin = ::openWebLogin
                )

                is Screen.Details -> MangaDetailsScreen(
                    mangaKey = screen.mangaKey,
                    repository = repository,
                    onBack = onBack,
                    onOpenReader = ::openReader
                )

                is Screen.Reader -> ReaderScreen(
                    mangaKey = screen.mangaKey,
                    initialChapterId = screen.chapterId,
                    repository = repository,
                    isFullscreen = isFullscreen,
                    onToggleFullscreen = onToggleFullscreen,
                    onExitFullscreen = onExitFullscreen,
                    onBack = onBack
                )

                is Screen.WebLogin -> WebLoginScreen(
                    sourceId = screen.sourceId,
                    repository = repository,
                    onLoginSuccess = onBack,
                    onBack = {
                        reopenMangaLibImportOnReturn = false
                        onBack()
                    }
                )
            }
        }
    }
}

@Composable
private fun DesktopSidebar(
    appIconBitmap: ImageBitmap?,
    activeTab: SidebarTab,
    offlineOnly: Boolean,
    hasUpdateBadge: Boolean,
    onSelectTab: (SidebarTab) -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .width(206.dp)
            .fillMaxHeight()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp)
            ) {
                if (appIconBitmap != null) {
                    Image(
                        bitmap = appIconBitmap,
                        contentDescription = "KomaDrift",
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(8.dp))
                    )
                    Spacer(Modifier.width(10.dp))
                }
                Column {
                    Text(
                        text = "KomaDrift",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "PC v${BuildConfig.VERSION_NAME}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            SidebarTab.entries.forEach { tab ->
                val selected = activeTab == tab
                val bg = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent
                val fg = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(bg)
                        .clickable { onSelectTab(tab) }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = tab.label,
                        tint = fg,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = tab.label,
                        fontSize = 13.5.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) MaterialTheme.colorScheme.onSurface else fg,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (tab == SidebarTab.MENU && hasUpdateBadge) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.secondary)
                        )
                    }
                }
            }

            Spacer(Modifier.weight(1f))

            if (offlineOnly) {
                Surface(
                    color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CloudOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Оффлайн-режим",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }
                }
            }
        }
    }
}
