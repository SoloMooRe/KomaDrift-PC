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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.awt.Cursor
import java.awt.MouseInfo
import java.awt.Point
import java.awt.Rectangle
import java.awt.Toolkit
import java.awt.Window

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

fun computeFullMonitorBounds(window: Window): Rectangle {
    return Rectangle(window.graphicsConfiguration.bounds)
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
    isFullscreen: Boolean,
    minWidth: Int = 900,
    minHeight: Int = 620,
    onMinimize: () -> Unit,
    onToggleMaximize: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onRestoreForDrag: (screenX: Int, screenY: Int) -> Unit,
    onClose: () -> Unit,
    content: @Composable () -> Unit
) {
    val borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.72f)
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
                    onMinimize = onMinimize,
                    onToggleMaximize = onToggleMaximize,
                    onToggleFullscreen = onToggleFullscreen,
                    onRestoreForDrag = onRestoreForDrag,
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

        // Smooth 8-direction resize handles when window is floating
        if (showBorder) {
            val edgeThickness = 5.dp
            val cornerSize = 10.dp

            // Edges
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

            // Corners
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
    onMinimize: () -> Unit,
    onToggleMaximize: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onRestoreForDrag: (screenX: Int, screenY: Int) -> Unit,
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
                // Draggable area with icon & title + double-click maximize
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
                        .pointerInput(isMaximized) {
                            var startMouse = Point(0, 0)
                            var startWinPos = Point(0, 0)
                            var dragging = false
                            detectDragGestures(
                                onDragStart = {
                                    val ptr = MouseInfo.getPointerInfo()?.location ?: return@detectDragGestures
                                    if (isMaximized) {
                                        onRestoreForDrag(ptr.x, ptr.y)
                                    }
                                    startMouse = ptr
                                    startWinPos = Point(window.x, window.y)
                                    dragging = true
                                },
                                onDragEnd = { dragging = false },
                                onDragCancel = { dragging = false },
                                onDrag = { change, _ ->
                                    change.consume()
                                    if (!dragging) return@detectDragGestures
                                    val ptr = MouseInfo.getPointerInfo()?.location ?: return@detectDragGestures
                                    val dx = ptr.x - startMouse.x
                                    val dy = ptr.y - startMouse.y
                                    window.setLocation(startWinPos.x + dx, startWinPos.y + dy)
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
                    onDrag = { change, _ ->
                        change.consume()
                        val ptr = MouseInfo.getPointerInfo()?.location ?: return@detectDragGestures
                        val dx = ptr.x - startMouse.x
                        val dy = ptr.y - startMouse.y

                        var x = startBounds.x
                        var y = startBounds.y
                        var w = startBounds.width
                        var h = startBounds.height

                        when (edge) {
                            ResizeEdge.RIGHT, ResizeEdge.TOP_RIGHT, ResizeEdge.BOTTOM_RIGHT -> {
                                w = (startBounds.width + dx).coerceAtLeast(minWidth)
                            }
                            ResizeEdge.LEFT, ResizeEdge.TOP_LEFT, ResizeEdge.BOTTOM_LEFT -> {
                                val newW = (startBounds.width - dx).coerceAtLeast(minWidth)
                                x = startBounds.x + (startBounds.width - newW)
                                w = newW
                            }
                            else -> Unit
                        }

                        when (edge) {
                            ResizeEdge.BOTTOM, ResizeEdge.BOTTOM_LEFT, ResizeEdge.BOTTOM_RIGHT -> {
                                h = (startBounds.height + dy).coerceAtLeast(minHeight)
                            }
                            ResizeEdge.TOP, ResizeEdge.TOP_LEFT, ResizeEdge.TOP_RIGHT -> {
                                val newH = (startBounds.height - dy).coerceAtLeast(minHeight)
                                y = startBounds.y + (startBounds.height - newH)
                                h = newH
                            }
                            else -> Unit
                        }

                        window.setBounds(x, y, w, h)
                    }
                )
            }
    )
}
