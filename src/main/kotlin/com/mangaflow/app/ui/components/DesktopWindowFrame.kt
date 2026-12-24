package com.mangaflow.app.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.FilterNone
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Minimize
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.awt.BasicStroke
import java.awt.Cursor
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.GraphicsEnvironment
import java.awt.MouseInfo
import java.awt.Point
import java.awt.Rectangle
import java.awt.RenderingHints
import java.awt.Toolkit
import java.awt.Window
import javax.swing.JPanel
import javax.swing.JWindow
import javax.swing.SwingUtilities
import kotlin.math.abs

enum class WindowSnapZone {
    NONE,
    MAXIMIZE,
    LEFT_HALF,
    RIGHT_HALF,
    TOP_LEFT,
    TOP_RIGHT,
    BOTTOM_LEFT,
    BOTTOM_RIGHT
}

fun computeUsableScreenBounds(window: Window): Rectangle {
    val gc = window.graphicsConfiguration
    val bounds = gc.bounds
    val insets = Toolkit.getDefaultToolkit().getScreenInsets(gc)
    return Rectangle(
        bounds.x + insets.left,
        bounds.y + insets.top,
        (bounds.width - insets.left - insets.right).coerceAtLeast(640),
        (bounds.height - insets.top - insets.bottom).coerceAtLeast(480)
    )
}

fun findWorkAreaAtPoint(screenX: Int, screenY: Int, fallbackWindow: Window): Rectangle {
    return try {
        val ge = GraphicsEnvironment.getLocalGraphicsEnvironment()
        val toolkit = Toolkit.getDefaultToolkit()
        for (device in ge.screenDevices) {
            val gc = device.defaultConfiguration
            if (gc.bounds.contains(screenX, screenY)) {
                val b = gc.bounds
                val ins = toolkit.getScreenInsets(gc)
                return Rectangle(
                    b.x + ins.left,
                    b.y + ins.top,
                    (b.width - ins.left - ins.right).coerceAtLeast(640),
                    (b.height - ins.top - ins.bottom).coerceAtLeast(480)
                )
            }
        }
        computeUsableScreenBounds(fallbackWindow)
    } catch (_: Throwable) {
        computeUsableScreenBounds(fallbackWindow)
    }
}

fun computeFullMonitorBounds(window: Window): Rectangle {
    return Rectangle(window.graphicsConfiguration.bounds)
}

fun detectWindowSnapZone(screenX: Int, screenY: Int, workArea: Rectangle): WindowSnapZone {
    val edgeThreshold = 10
    val cornerBand = 84
    val nearLeft = screenX <= workArea.x + edgeThreshold
    val nearRight = screenX >= workArea.x + workArea.width - edgeThreshold
    val nearTop = screenY <= workArea.y + edgeThreshold
    val inTopCorner = screenY <= workArea.y + cornerBand
    val inBottomCorner = screenY >= workArea.y + workArea.height - cornerBand

    return when {
        nearLeft && inTopCorner -> WindowSnapZone.TOP_LEFT
        nearLeft && inBottomCorner -> WindowSnapZone.BOTTOM_LEFT
        nearLeft -> WindowSnapZone.LEFT_HALF
        nearRight && inTopCorner -> WindowSnapZone.TOP_RIGHT
        nearRight && inBottomCorner -> WindowSnapZone.BOTTOM_RIGHT
        nearRight -> WindowSnapZone.RIGHT_HALF
        nearTop -> WindowSnapZone.MAXIMIZE
        else -> WindowSnapZone.NONE
    }
}

fun computeSnapBounds(zone: WindowSnapZone, workArea: Rectangle): Rectangle {
    val halfW = workArea.width / 2
    val rightW = workArea.width - halfW
    val halfH = workArea.height / 2
    val bottomH = workArea.height - halfH

    return when (zone) {
        WindowSnapZone.MAXIMIZE -> Rectangle(workArea)
        WindowSnapZone.LEFT_HALF -> Rectangle(workArea.x, workArea.y, halfW, workArea.height)
        WindowSnapZone.RIGHT_HALF -> Rectangle(workArea.x + halfW, workArea.y, rightW, workArea.height)
        WindowSnapZone.TOP_LEFT -> Rectangle(workArea.x, workArea.y, halfW, halfH)
        WindowSnapZone.TOP_RIGHT -> Rectangle(workArea.x + halfW, workArea.y, rightW, halfH)
        WindowSnapZone.BOTTOM_LEFT -> Rectangle(workArea.x, workArea.y + halfH, halfW, bottomH)
        WindowSnapZone.BOTTOM_RIGHT -> Rectangle(workArea.x + halfW, workArea.y + halfH, rightW, bottomH)
        WindowSnapZone.NONE -> Rectangle(workArea)
    }
}

fun applyMagneticEdgeSnap(
    x: Int,
    y: Int,
    width: Int,
    height: Int,
    workArea: Rectangle,
    thresholdPx: Int = 14
): Point {
    var nx = x
    var ny = y
    if (abs(nx - workArea.x) <= thresholdPx) {
        nx = workArea.x
    } else if (abs((nx + width) - (workArea.x + workArea.width)) <= thresholdPx) {
        nx = workArea.x + workArea.width - width
    }
    if (abs(ny - workArea.y) <= thresholdPx) {
        ny = workArea.y
    } else if (abs((ny + height) - (workArea.y + workArea.height)) <= thresholdPx) {
        ny = workArea.y + workArea.height - height
    }
    return Point(nx, ny)
}

/**
 * Translucent Windows Aero Snap preview window shown while dragging the title bar
 * to monitor edges or corners.
 */
private class SnapPreviewOverlay(accentArgb: Int) {
    private val awtAccent = java.awt.Color(accentArgb, true)
    private var previewWindow: JWindow? = null
    private var lastBounds: Rectangle? = null

    fun show(targetBounds: Rectangle) {
        if (lastBounds == targetBounds && previewWindow?.isVisible == true) return
        lastBounds = Rectangle(targetBounds)
        SwingUtilities.invokeLater {
            try {
                val w = previewWindow ?: JWindow().apply {
                    focusableWindowState = false
                    background = java.awt.Color(0, 0, 0, 0)
                    contentPane = object : JPanel() {
                        init {
                            isOpaque = false
                        }

                        override fun paintComponent(g: Graphics) {
                            val g2 = g.create() as Graphics2D
                            try {
                                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
                                val pad = 6
                                val rw = (width - pad * 2).coerceAtLeast(10)
                                val rh = (height - pad * 2).coerceAtLeast(10)
                                g2.color = java.awt.Color(awtAccent.red, awtAccent.green, awtAccent.blue, 52)
                                g2.fillRoundRect(pad, pad, rw, rh, 18, 18)
                                g2.color = java.awt.Color(awtAccent.red, awtAccent.green, awtAccent.blue, 190)
                                g2.stroke = BasicStroke(2f)
                                g2.drawRoundRect(pad, pad, rw, rh, 18, 18)
                            } finally {
                                g2.dispose()
                            }
                        }
                    }
                    previewWindow = this
                }
                w.bounds = targetBounds
                if (!w.isVisible) {
                    w.isVisible = true
                }
                w.repaint()
            } catch (_: Throwable) {
            }
        }
    }

    fun hide() {
        lastBounds = null
        SwingUtilities.invokeLater {
            try {
                previewWindow?.isVisible = false
            } catch (_: Throwable) {
            }
        }
    }

    fun dispose() {
        lastBounds = null
        SwingUtilities.invokeLater {
            try {
                previewWindow?.isVisible = false
                previewWindow?.dispose()
                previewWindow = null
            } catch (_: Throwable) {
            }
        }
    }
}

private enum class ResizeEdge(val awtCursor: Int) {
    LEFT(Cursor.W_RESIZE_CURSOR),
    RIGHT(Cursor.E_RESIZE_CURSOR),
    TOP(Cursor.N_RESIZE_CURSOR),
    BOTTOM(Cursor.S_RESIZE_CURSOR),
    TOP_LEFT(Cursor.NW_RESIZE_CURSOR),
    TOP_RIGHT(Cursor.NE_RESIZE_CURSOR),
    BOTTOM_LEFT(Cursor.SW_RESIZE_CURSOR),
    BOTTOM_RIGHT(Cursor.SE_RESIZE_CURSOR)
}

@Composable
fun ThemedWindowFrame(
    window: Window,
    title: String,
    versionLabel: String,
    appIconBitmap: ImageBitmap?,
    isMaximized: Boolean,
    isSnapped: Boolean,
    isFullscreen: Boolean,
    minWidth: Int = 900,
    minHeight: Int = 620,
    onMinimize: () -> Unit,
    onToggleMaximize: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onRestoreForDrag: (screenX: Int, screenY: Int) -> Unit,
    onSnapWindow: (zone: WindowSnapZone, bounds: Rectangle) -> Unit,
    onClose: () -> Unit,
    content: @Composable () -> Unit
) {
    val borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.72f)
    val accentArgb = MaterialTheme.colorScheme.primary.toArgb()
    val snapOverlay = remember(accentArgb) { SnapPreviewOverlay(accentArgb) }
    DisposableEffect(snapOverlay) {
        onDispose { snapOverlay.dispose() }
    }

    val showFrameChrome = !isFullscreen
    val showBorder = !isFullscreen && !isMaximized

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .then(
                if (showBorder) Modifier.border(1.dp, borderColor) else Modifier
            )
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (showFrameChrome) {
                ThemedTitleBar(
                    window = window,
                    title = title,
                    versionLabel = versionLabel,
                    appIconBitmap = appIconBitmap,
                    isMaximized = isMaximized,
                    isSnapped = isSnapped,
                    snapOverlay = snapOverlay,
                    onMinimize = onMinimize,
                    onToggleMaximize = onToggleMaximize,
                    onToggleFullscreen = onToggleFullscreen,
                    onRestoreForDrag = onRestoreForDrag,
                    onSnapWindow = onSnapWindow,
                    onClose = onClose
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                content()
            }
        }

        // Smooth 8-direction resize handles with magnetic screen-edge snapping when window is not maximized
        if (showBorder) {
            val edgeThickness = 5.dp
            val cornerSize = 10.dp

            ResizeHandle(
                window = window,
                edge = ResizeEdge.TOP,
                minWidth = minWidth,
                minHeight = minHeight,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(horizontal = cornerSize)
                    .height(edgeThickness)
            )
            ResizeHandle(
                window = window,
                edge = ResizeEdge.BOTTOM,
                minWidth = minWidth,
                minHeight = minHeight,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = cornerSize)
                    .height(edgeThickness)
            )
            ResizeHandle(
                window = window,
                edge = ResizeEdge.LEFT,
                minWidth = minWidth,
                minHeight = minHeight,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxHeight()
                    .padding(vertical = cornerSize)
                    .width(edgeThickness)
            )
            ResizeHandle(
                window = window,
                edge = ResizeEdge.RIGHT,
                minWidth = minWidth,
                minHeight = minHeight,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .padding(vertical = cornerSize)
                    .width(edgeThickness)
            )

            ResizeHandle(
                window = window,
                edge = ResizeEdge.TOP_LEFT,
                minWidth = minWidth,
                minHeight = minHeight,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .size(cornerSize)
            )
            ResizeHandle(
                window = window,
                edge = ResizeEdge.TOP_RIGHT,
                minWidth = minWidth,
                minHeight = minHeight,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(cornerSize)
            )
            ResizeHandle(
                window = window,
                edge = ResizeEdge.BOTTOM_LEFT,
                minWidth = minWidth,
                minHeight = minHeight,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .size(cornerSize)
            )
            ResizeHandle(
                window = window,
                edge = ResizeEdge.BOTTOM_RIGHT,
                minWidth = minWidth,
                minHeight = minHeight,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(cornerSize)
            )
        }
    }
}

@Composable
private fun ThemedTitleBar(
    window: Window,
    title: String,
    versionLabel: String,
    appIconBitmap: ImageBitmap?,
    isMaximized: Boolean,
    isSnapped: Boolean,
    snapOverlay: SnapPreviewOverlay,
    onMinimize: () -> Unit,
    onToggleMaximize: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onRestoreForDrag: (screenX: Int, screenY: Int) -> Unit,
    onSnapWindow: (zone: WindowSnapZone, bounds: Rectangle) -> Unit,
    onClose: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Draggable title bar with Windows Aero Snap + Magnetic Edge Snapping + Double-click maximize
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .pointerInput(isMaximized) {
                            detectTapGestures(
                                onDoubleTap = { onToggleMaximize() }
                            )
                        }
                        .pointerInput(isMaximized, isSnapped) {
                            var startMouse = Point(0, 0)
                            var startWinPos = Point(0, 0)
                            var dragging = false
                            var activeZone = WindowSnapZone.NONE
                            var activeZoneBounds: Rectangle? = null

                            detectDragGestures(
                                onDragStart = {
                                    val ptr = MouseInfo.getPointerInfo()?.location ?: return@detectDragGestures
                                    if (isMaximized || isSnapped) {
                                        onRestoreForDrag(ptr.x, ptr.y)
                                    }
                                    startMouse = ptr
                                    startWinPos = Point(window.x, window.y)
                                    activeZone = WindowSnapZone.NONE
                                    activeZoneBounds = null
                                    dragging = true
                                },
                                onDragEnd = {
                                    dragging = false
                                    snapOverlay.hide()
                                    val z = activeZone
                                    val b = activeZoneBounds
                                    activeZone = WindowSnapZone.NONE
                                    activeZoneBounds = null
                                    if (z != WindowSnapZone.NONE && b != null) {
                                        onSnapWindow(z, b)
                                    }
                                },
                                onDragCancel = {
                                    dragging = false
                                    snapOverlay.hide()
                                    activeZone = WindowSnapZone.NONE
                                    activeZoneBounds = null
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    if (!dragging) return@detectDragGestures
                                    val ptr = MouseInfo.getPointerInfo()?.location ?: return@detectDragGestures
                                    val dx = ptr.x - startMouse.x
                                    val dy = ptr.y - startMouse.y

                                    val workArea = findWorkAreaAtPoint(ptr.x, ptr.y, window)
                                    val zone = detectWindowSnapZone(ptr.x, ptr.y, workArea)
                                    activeZone = zone

                                    if (zone != WindowSnapZone.NONE) {
                                        val snapRect = computeSnapBounds(zone, workArea)
                                        activeZoneBounds = snapRect
                                        snapOverlay.show(snapRect)
                                        window.setLocation(startWinPos.x + dx, startWinPos.y + dy)
                                    } else {
                                        activeZoneBounds = null
                                        snapOverlay.hide()
                                        val snappedPos = applyMagneticEdgeSnap(
                                            x = startWinPos.x + dx,
                                            y = startWinPos.y + dy,
                                            width = window.width,
                                            height = window.height,
                                            workArea = workArea
                                        )
                                        window.setLocation(snappedPos.x, snappedPos.y)
                                    }
                                }
                            )
                        }
                        .padding(start = 12.dp, end = 8.dp)
                ) {
                    if (appIconBitmap != null) {
                        Image(
                            bitmap = appIconBitmap,
                            contentDescription = null,
                            modifier = Modifier
                                .size(18.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        text = title,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(5.dp)
                    ) {
                        Text(
                            text = versionLabel,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }

                // Window control buttons
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Start
                ) {
                    TitleBarActionButton(
                        icon = Icons.Rounded.Fullscreen,
                        contentDescription = "Полный экран (F11)",
                        hoverBg = MaterialTheme.colorScheme.surfaceVariant,
                        hoverContent = MaterialTheme.colorScheme.onSurface,
                        onClick = onToggleFullscreen
                    )
                    TitleBarActionButton(
                        icon = Icons.Rounded.Minimize,
                        contentDescription = "Свернуть",
                        hoverBg = MaterialTheme.colorScheme.surfaceVariant,
                        hoverContent = MaterialTheme.colorScheme.onSurface,
                        onClick = onMinimize
                    )
                    TitleBarActionButton(
                        icon = if (isMaximized) Icons.Rounded.FilterNone else Icons.Rounded.CropSquare,
                        contentDescription = if (isMaximized) "Восстановить" else "Развернуть",
                        hoverBg = MaterialTheme.colorScheme.surfaceVariant,
                        hoverContent = MaterialTheme.colorScheme.onSurface,
                        iconSize = 14,
                        onClick = onToggleMaximize
                    )
                    TitleBarActionButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = "Закрыть",
                        hoverBg = Color(0xFFE81123),
                        hoverContent = Color.White,
                        onClick = onClose
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.30f))
        }
    }
}

@Composable
private fun TitleBarActionButton(
    icon: ImageVector,
    contentDescription: String,
    hoverBg: Color,
    hoverContent: Color,
    iconSize: Int = 16,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .width(44.dp)
            .height(36.dp)
            .hoverable(interaction)
            .background(if (hovered) hoverBg else Color.Transparent)
            .clickable(onClick = onClick)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (hovered) hoverContent else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(iconSize.dp)
        )
    }
}

@Composable
private fun ResizeHandle(
    window: Window,
    edge: ResizeEdge,
    minWidth: Int,
    minHeight: Int,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(edge.awtCursor)))
            .pointerInput(edge) {
                var startMouse = Point(0, 0)
                var startBounds = Rectangle()
                detectDragGestures(
                    onDragStart = {
                        startMouse = MouseInfo.getPointerInfo()?.location ?: Point(0, 0)
                        startBounds = Rectangle(window.bounds)
                    },
                    onDragEnd = {
                        // Native Windows vertical stretch when top resize edge hits top of screen
                        if (edge == ResizeEdge.TOP) {
                            val ptr = MouseInfo.getPointerInfo()?.location ?: return@detectDragGestures
                            val wa = findWorkAreaAtPoint(ptr.x, ptr.y, window)
                            if (ptr.y <= wa.y + 4) {
                                window.setBounds(window.x, wa.y, window.width, wa.height)
                            }
                        }
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        val ptr = MouseInfo.getPointerInfo()?.location ?: return@detectDragGestures
                        val wa = findWorkAreaAtPoint(ptr.x, ptr.y, window)
                        val magnetPx = 12
                        val dx = ptr.x - startMouse.x
                        val dy = ptr.y - startMouse.y

                        var x = startBounds.x
                        var y = startBounds.y
                        var w = startBounds.width
                        var h = startBounds.height

                        when (edge) {
                            ResizeEdge.RIGHT, ResizeEdge.TOP_RIGHT, ResizeEdge.BOTTOM_RIGHT -> {
                                w = (startBounds.width + dx).coerceAtLeast(minWidth)
                                if (abs((x + w) - (wa.x + wa.width)) <= magnetPx) {
                                    w = (wa.x + wa.width - x).coerceAtLeast(minWidth)
                                }
                            }
                            ResizeEdge.LEFT, ResizeEdge.TOP_LEFT, ResizeEdge.BOTTOM_LEFT -> {
                                val newW = (startBounds.width - dx).coerceAtLeast(minWidth)
                                x = startBounds.x + (startBounds.width - newW)
                                w = newW
                                if (abs(x - wa.x) <= magnetPx) {
                                    val rightEdge = startBounds.x + startBounds.width
                                    x = wa.x
                                    w = (rightEdge - wa.x).coerceAtLeast(minWidth)
                                }
                            }
                            else -> Unit
                        }

                        when (edge) {
                            ResizeEdge.BOTTOM, ResizeEdge.BOTTOM_LEFT, ResizeEdge.BOTTOM_RIGHT -> {
                                h = (startBounds.height + dy).coerceAtLeast(minHeight)
                                if (abs((y + h) - (wa.y + wa.height)) <= magnetPx) {
                                    h = (wa.y + wa.height - y).coerceAtLeast(minHeight)
                                }
                            }
                            ResizeEdge.TOP, ResizeEdge.TOP_LEFT, ResizeEdge.TOP_RIGHT -> {
                                val newH = (startBounds.height - dy).coerceAtLeast(minHeight)
                                y = startBounds.y + (startBounds.height - newH)
                                h = newH
                                if (abs(y - wa.y) <= magnetPx) {
                                    val bottomEdge = startBounds.y + startBounds.height
                                    y = wa.y
                                    h = (bottomEdge - wa.y).coerceAtLeast(minHeight)
                                }
                            }
                            else -> Unit
                        }

                        window.setBounds(x, y, w, h)
                    }
                )
            }
    )
}
