package com.mangaflow.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil3.PlatformContext
import coil3.compose.SubcomposeAsyncImage
import coil3.request.ImageRequest
import com.mangaflow.app.data.model.LibraryCategory
import com.mangaflow.app.data.model.SourceInfo
import com.mangaflow.app.ui.theme.AmberWarn
import com.mangaflow.app.ui.theme.MintSuccess
import java.io.File
import kotlin.math.abs
import kotlin.math.sign

/**
 * Browser-style middle-click autoscroll velocity curve (px/sec) from vertical cursor distance.
 * Gentle fine control near the anchor (+/-14 px dead zone), ramping up rapidly like Chrome/Edge/Vivaldi
 * the farther below/above the anchor the cursor moves.
 */
internal fun computeAutoScrollVelocity(deltaY: Float): Float {
    val dist = abs(deltaY)
    val deadZone = 14f
    if (dist < deadZone) return 0f
    val effective = dist - deadZone
    val speed = (
        effective * 3.8f +
            effective * effective * 0.065f +
            effective * effective * effective * 0.000045f
        ).coerceAtMost(14_000f)
    return sign(deltaY) * speed
}

class AutoScrollController {
    var isActive by mutableStateOf(false)
        internal set

    fun stop() {
        isActive = false
    }
}

@Composable
fun rememberAutoScrollController(): AutoScrollController = remember { AutoScrollController() }

/**
 * Reusable browser-style middle-click autoscroll wrapper for any [ScrollableState]
 * (LazyColumn, LazyVerticalGrid, ScrollState). Supports BOTH quick middle-click toggle
 * and hold-middle-button drag & release.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun MiddleClickAutoScrollBox(
    scrollableState: ScrollableState?,
    enabled: Boolean = true,
    controller: AutoScrollController = rememberAutoScrollController(),
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    var anchor by remember { mutableStateOf(Offset.Zero) }
    var pointer by remember { mutableStateOf(Offset.Zero) }
    var middleHeld by remember { mutableStateOf(false) }
    var pressTimeMs by remember { mutableLongStateOf(0L) }
    var draggedWhileHeld by remember { mutableStateOf(false) }

    LaunchedEffect(enabled, scrollableState) {
        if (!enabled || scrollableState == null) {
            controller.isActive = false
            middleHeld = false
        }
    }

    LaunchedEffect(controller.isActive, scrollableState) {
        val st = scrollableState
        if (!controller.isActive || st == null) return@LaunchedEffect
        var lastNanos = 0L
        while (controller.isActive) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dtSec = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    val velocity = computeAutoScrollVelocity(pointer.y - anchor.y)
                    if (velocity != 0f) {
                        st.dispatchRawDelta(velocity * dtSec)
                    }
                }
                lastNanos = frameNanos
            }
        }
    }

    Box(
        modifier = modifier
            .onPointerEvent(PointerEventType.Press, pass = PointerEventPass.Initial) { ev ->
                if (enabled && scrollableState != null && ev.button == PointerButton.Tertiary) {
                    val pos = ev.changes.firstOrNull()?.position ?: Offset.Zero
                    ev.changes.forEach { it.consume() }
                    if (controller.isActive) {
                        controller.isActive = false
                        middleHeld = false
                    } else {
                        anchor = pos
                        pointer = pos
                        pressTimeMs = System.currentTimeMillis()
                        draggedWhileHeld = false
                        middleHeld = true
                        controller.isActive = true
                    }
                } else if (controller.isActive) {
                    ev.changes.forEach { it.consume() }
                    controller.isActive = false
                    middleHeld = false
                }
            }
            .onPointerEvent(PointerEventType.Move, pass = PointerEventPass.Initial) { ev ->
                if (controller.isActive) {
                    ev.changes.firstOrNull()?.position?.let { pos ->
                        pointer = pos
                        if (middleHeld && abs(pos.y - anchor.y) >= 16f) {
                            draggedWhileHeld = true
                        }
                    }
                }
            }
            .onPointerEvent(PointerEventType.Release, pass = PointerEventPass.Initial) { ev ->
                if (middleHeld && (ev.button == PointerButton.Tertiary || !ev.buttons.isTertiaryPressed)) {
                    middleHeld = false
                    val heldMs = System.currentTimeMillis() - pressTimeMs
                    if (draggedWhileHeld || heldMs >= 240L) {
                        controller.isActive = false
                    }
                }
            }
            .onPointerEvent(PointerEventType.Scroll, pass = PointerEventPass.Initial) { ev ->
                if (controller.isActive && !ev.keyboardModifiers.isCtrlPressed) {
                    controller.isActive = false
                    middleHeld = false
                }
            }
    ) {
        content()

        if (controller.isActive && enabled) {
            val dy = pointer.y - anchor.y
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
                drawCircle(
                    color = Color.White,
                    radius = 2.6.dp.toPx(),
                    center = anchor
                )
                val upColor = if (dy < -14f) accentColor else Color.White.copy(alpha = 0.65f)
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

                val downColor = if (dy > 14f) accentColor else Color.White.copy(alpha = 0.65f)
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
    }
}

@Composable
fun CompactTopBar(
    title: String,
    leading: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (leading != null) {
                    leading()
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    content = actions
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
        }
    }
}

@Composable
fun CompactSearchBar(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    onSearch: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        modifier = modifier
            .fillMaxWidth()
            .height(38.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        fontSize = 13.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = TextStyle(
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 13.5.sp
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown &&
                                (event.key == Key.Enter || event.key == Key.NumPadEnter)
                            ) {
                                onSearch()
                                true
                            } else {
                                false
                            }
                        }
                )
            }
            if (value.isNotEmpty()) {
                Icon(
                    imageVector = Icons.Rounded.Clear,
                    contentDescription = "Очистить",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(18.dp)
                        .clickable(onClick = onClear)
                )
            }
        }
    }
}

@Composable
fun CompactChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    leadingIcon: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val bg = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    val fg = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    val border = if (selected) MaterialTheme.colorScheme.secondary.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)

    Surface(
        color = bg,
        contentColor = fg,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, border),
        modifier = modifier
            .height(30.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (leadingIcon != null) leadingIcon()
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

@Composable
fun MangaCoverImage(
    coverPathOrUrl: String,
    contentDescription: String,
    modifier: Modifier = Modifier
) {
    val data: Any = if (coverPathOrUrl.isNotBlank() && !coverPathOrUrl.startsWith("http")) {
        File(coverPathOrUrl)
    } else {
        coverPathOrUrl
    }

    val request = remember(data) {
        ImageRequest.Builder(PlatformContext.INSTANCE)
            .data(data)
            .build()
    }

    SubcomposeAsyncImage(
        model = request,
        contentDescription = contentDescription,
        contentScale = ContentScale.Crop,
        modifier = modifier,
        loading = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                    modifier = Modifier.size(26.dp)
                )
            }
        },
        error = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                    modifier = Modifier.size(26.dp)
                )
            }
        }
    )
}

@Composable
fun MangaGridCard(
    title: String,
    coverUrl: String,
    sourceBadge: String,
    langBadge: String,
    rating: String = "",
    categoryBadge: String? = null,
    downloadedCount: Int = 0,
    newChaptersCount: Int = 0,
    onClick: () -> Unit,
    onEditCategoryClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()

    Card(
        modifier = modifier
            .fillMaxWidth()
            .hoverable(interactionSource)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        border = if (hovered) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.75f)) else null,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = if (hovered) 5.dp else 1.dp)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.68f)
                    .clip(RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp))
            ) {
                MangaCoverImage(
                    coverPathOrUrl = coverUrl,
                    contentDescription = title,
                    modifier = Modifier.fillMaxSize()
                )

                // Compact top badges
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(5.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    SmallBadge(
                        text = sourceBadge,
                        containerColor = Color.Black.copy(alpha = 0.74f),
                        contentColor = Color.White,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(Modifier.width(3.dp))
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                            SmallBadge(
                                text = langBadge,
                                containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.92f),
                                contentColor = Color.White
                            )
                            if (onEditCategoryClick != null && hovered) {
                                Surface(
                                    color = Color.Black.copy(alpha = 0.78f),
                                    shape = RoundedCornerShape(6.dp),
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable(onClick = onEditCategoryClick)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.MoreVert,
                                            contentDescription = "Категория",
                                            tint = Color.White,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        }
                        if (newChaptersCount > 0) {
                            NewChaptersBadgeCircle(count = newChaptersCount)
                        }
                    }
                }

                // Bottom compact scrim
                if (categoryBadge != null || rating.isNotBlank() || downloadedCount > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                                )
                            )
                            .padding(horizontal = 6.dp, vertical = 5.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (categoryBadge != null) {
                                val (catBg, catFg) = when (categoryBadge) {
                                    "Читаю" -> MaterialTheme.colorScheme.primary.copy(alpha = 0.94f) to Color.White
                                    "Прочитано" -> MintSuccess.copy(alpha = 0.92f) to Color.Black
                                    "Брошено" -> MaterialTheme.colorScheme.error.copy(alpha = 0.90f) to Color.White
                                    else -> MaterialTheme.colorScheme.secondary.copy(alpha = 0.92f) to Color.White
                                }
                                SmallBadge(
                                    text = categoryBadge,
                                    containerColor = catBg,
                                    contentColor = catFg
                                )
                            } else if (rating.isNotBlank()) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Rounded.Star,
                                        contentDescription = null,
                                        tint = AmberWarn,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Spacer(Modifier.width(2.dp))
                                    Text(
                                        text = rating,
                                        color = Color.White,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            } else {
                                Spacer(Modifier.width(1.dp))
                            }

                            if (downloadedCount > 0) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .background(MintSuccess.copy(alpha = 0.92f), RoundedCornerShape(4.dp))
                                        .padding(horizontal = 4.dp, vertical = 1.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DownloadDone,
                                        contentDescription = null,
                                        tint = Color.Black,
                                        modifier = Modifier.size(10.dp)
                                    )
                                    Spacer(Modifier.width(2.dp))
                                    Text(
                                        text = "$downloadedCount",
                                        color = Color.Black,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            } else if (categoryBadge != null && rating.isNotBlank()) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Rounded.Star,
                                        contentDescription = null,
                                        tint = AmberWarn,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Spacer(Modifier.width(2.dp))
                                    Text(
                                        text = rating,
                                        color = Color.White,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Text(
                text = title,
                fontSize = 12.5.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    .height(34.dp)
            )
        }
    }
}

@Composable
fun NewChaptersBadgeCircle(
    count: Int,
    modifier: Modifier = Modifier
) {
    if (count <= 0) return
    val label = if (count > 99) "99+" else "$count"
    Surface(
        color = Color(0xFFE53935),
        contentColor = Color.White,
        shape = CircleShape,
        border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.92f)),
        shadowElevation = 3.dp,
        modifier = modifier
            .height(24.dp)
            .widthIn(min = 24.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = if (label.length > 1) 6.dp else 0.dp)
        ) {
            Text(
                text = label,
                fontSize = 11.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1
            )
        }
    }
}

@Composable
fun SmallBadge(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = containerColor,
        contentColor = contentColor,
        shape = RoundedCornerShape(5.dp),
        modifier = modifier
    ) {
        Text(
            text = text,
            fontSize = 9.5.sp,
            lineHeight = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
        )
    }
}

@Composable
fun SourcesPickerSheet(
    title: String,
    sources: List<SourceInfo>,
    enabledSources: Set<String>,
    onToggle: (String, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .widthIn(min = 420.dp, max = 560.dp)
                .heightIn(max = 580.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(text = title, style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Закрыть")
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                LazyColumn(modifier = Modifier.weight(1f, fill = false)) {
                    items(sources, key = { it.id }) { src ->
                        val checked = src.id in enabledSources
                        ListItem(
                            headlineContent = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(src.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    Spacer(Modifier.width(6.dp))
                                    SmallBadge(
                                        text = src.languageLabel,
                                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    if (src.isAdult) {
                                        Spacer(Modifier.width(4.dp))
                                        SmallBadge(
                                            text = "18+",
                                            containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.85f),
                                            contentColor = Color.White
                                        )
                                    }
                                }
                            },
                            supportingContent = {
                                Text(src.description, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            leadingContent = {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { onToggle(src.id, it) }
                                )
                            },
                            modifier = Modifier.clickable { onToggle(src.id, !checked) }
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Готово")
                    }
                }
            }
        }
    }
}

@Composable
fun CategoryPickerSheet(
    currentCategory: LibraryCategory?,
    onSelectCategory: (LibraryCategory) -> Unit,
    onRemove: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier.widthIn(min = 340.dp, max = 440.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Категория библиотеки",
                        style = MaterialTheme.typography.titleMedium
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Закрыть")
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                LibraryCategory.entries.forEach { cat ->
                    val selected = cat == currentCategory
                    ListItem(
                        headlineContent = {
                            Text(
                                text = cat.labelRu,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        },
                        trailingContent = {
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        },
                        modifier = Modifier.clickable {
                            onSelectCategory(cat)
                            onDismiss()
                        }
                    )
                }
                if (currentCategory != null && onRemove != null) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    ListItem(
                        headlineContent = {
                            Text(
                                text = "Убрать из библиотеки",
                                color = MaterialTheme.colorScheme.error
                            )
                        },
                        leadingContent = {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error
                            )
                        },
                        modifier = Modifier.clickable {
                            onRemove()
                            onDismiss()
                        }
                    )
                }
            }
        }
    }
}
