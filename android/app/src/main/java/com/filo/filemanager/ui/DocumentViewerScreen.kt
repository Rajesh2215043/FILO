package com.filo.filemanager.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.filo.filemanager.AppAction
import com.filo.filemanager.FileItem
import com.filo.filemanager.R
import com.filo.filemanager.haptics.LocalHaptics
import com.filo.filemanager.ui.expressive.ExpressiveTheme
import com.filo.filemanager.ui.expressive.ExpressiveTokens
import com.filo.filemanager.ui.expressive.OrionShapes
import com.filo.filemanager.ui.expressive.OrionTonalIcon
import com.filo.filemanager.ui.expressive.orionSpringClick
import com.filo.filemanager.ui.theme.LocalAppFont
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val InvertColorFilter = ColorFilter.colorMatrix(
    ColorMatrix(
        floatArrayOf(
            -1f, 0f, 0f, 0f, 255f,
            0f, -1f, 0f, 0f, 255f,
            0f, 0f, -1f, 0f, 255f,
            0f, 0f, 0f, 1f, 0f
        )
    )
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentViewerScreen(
    fileItem: FileItem,
    onClose: () -> Unit,
    onAction: (AppAction) -> Unit,
    cornerRoundness: Float = 0.5f
) {
    val colors = ExpressiveTheme.colors
    val haptics = LocalHaptics.current
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var renderer by remember { mutableStateOf<DocumentRenderer?>(null) }
    var pageCount by remember { mutableIntStateOf(0) }
    var needsPassword by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var rendererVersion by remember { mutableIntStateOf(0) }

    DisposableEffect(fileItem) {
        val file = File(fileItem.path)
        val source = when {
            file.name.endsWith(".pdf", true) -> DocumentSource.Pdf(file)
            file.name.endsWith(".docx", true) -> DocumentSource.Docx(file)
            file.name.endsWith(".md", true) -> DocumentSource.Markdown(file)
            else -> DocumentSource.Txt(file)
        }

        val newRenderer = try {
            when (source) {
                is DocumentSource.Pdf -> NativePdfRenderer(context, file)
                else -> SyntheticDocumentRenderer(context, file, source)
            }
        } catch (t: Throwable) {
            android.util.Log.e("DocumentViewer", "Failed to initialize renderer for ${file.name}", t)
            SyntheticDocumentRenderer(context, file, DocumentSource.Txt(file))
        }

        renderer = newRenderer
        pageCount = newRenderer.pageCount
        needsPassword = newRenderer.isPasswordProtected
        loadError = if (!newRenderer.isPasswordProtected) newRenderer.errorMessage else null
        rendererVersion++

        onDispose {
            newRenderer.close()
        }
    }

    // Memory-bounded cache (~32 MB) keyed by "pageIndex@renderWidth"
    val pageCache = remember(fileItem.path, rendererVersion) {
        object : LruCache<String, Bitmap>(32 * 1024) {
            override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
        }
    }
    val thumbnailCache = remember(fileItem.path, rendererVersion) {
        object : LruCache<Int, Bitmap>(48) {}
    }

    val listState = rememberLazyListState()
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }

    var scale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var showChrome by remember { mutableStateOf(true) }
    var invertColors by remember { mutableStateOf(false) }
    var showPagesGrid by remember { mutableStateOf(false) }
    var isBottomExpanded by remember { mutableStateOf(false) }
    var bookmarkedPages by remember { mutableStateOf(setOf<Int>()) }

    val currentPage by remember {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val visibleItems = layoutInfo.visibleItemsInfo
            if (visibleItems.isEmpty()) {
                0
            } else {
                val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
                visibleItems.minByOrNull { item ->
                    abs((item.offset + item.size / 2) - viewportCenter)
                }?.index ?: listState.firstVisibleItemIndex
            }
        }
    }

    BackHandler {
        when {
            showPagesGrid -> showPagesGrid = false
            isBottomExpanded -> isBottomExpanded = false
            scale > 1.05f -> {
                scale = 1f
                panOffset = Offset.Zero
            }
            else -> onClose()
        }
    }

    // Reset zoom helper
    fun resetZoom() {
        scale = 1f
        panOffset = Offset.Zero
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .appGradientBackground()
    ) {
        // ═══ FULL-BLEED DOCUMENT VIEWPORT ═══
        when {
            needsPassword -> {
                PdfPasswordUnlockView(
                    fileName = fileItem.name,
                    onBack = onClose,
                    onUnlock = { password ->
                        val pdfRenderer = renderer as? NativePdfRenderer ?: return@PdfPasswordUnlockView Result.failure(IllegalStateException("Invalid renderer"))
                        val res = pdfRenderer.unlockWithPassword(password)
                        if (res.isSuccess) {
                            pageCount = pdfRenderer.pageCount
                            needsPassword = false
                            loadError = null
                            rendererVersion++
                        }
                        res
                    }
                )
            }

            loadError != null && pageCount == 0 -> {
                PdfErrorView(
                    fileName = fileItem.name,
                    error = loadError ?: "Unable to preview this document.",
                    onBack = onClose,
                    onOpenExternal = { openDocExternally(context, fileItem) }
                )
            }

            pageCount > 0 -> {
                val density = LocalDensity.current
                val baseRenderWidth = remember(viewportSize.width) {
                    if (viewportSize.width > 0) viewportSize.width.coerceIn(720, 1440) else 1080
                }
                val renderTierWidth = remember(baseRenderWidth, scale) {
                    val mult = when {
                        scale >= 2.2f -> 2.5f
                        scale >= 1.35f -> 1.75f
                        else -> 1.0f
                    }
                    (baseRenderWidth * mult).roundToInt().coerceIn(720, 2800)
                }

                // Preload adjacent pages around currentPage for instant scrolling
                LaunchedEffect(currentPage, renderTierWidth, rendererVersion) {
                    val activeRenderer = renderer ?: return@LaunchedEffect
                    withContext(Dispatchers.IO) {
                        val neighbors = listOf(currentPage, currentPage + 1, currentPage - 1, currentPage + 2)
                        for (idx in neighbors) {
                            if (idx in 0 until pageCount) {
                                val key = "$idx@$renderTierWidth"
                                if (pageCache.get(key) == null) {
                                    activeRenderer.renderPage(idx, renderTierWidth)?.let { bmp ->
                                        pageCache.put(key, bmp)
                                    }
                                }
                            }
                        }
                    }
                }

                val topPadding = if (showChrome) 92.dp else 16.dp
                val bottomPadding = if (showChrome) 170.dp else 28.dp

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clipToBounds()
                        .onSizeChanged { viewportSize = it }
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onTap = {
                                    showChrome = !showChrome
                                },
                                onDoubleTap = { tapOffset ->
                                    haptics.tap()
                                    if (scale > 1.25f) {
                                        scale = 1f
                                        panOffset = Offset.Zero
                                    } else {
                                        val targetScale = 2.5f
                                        val centerX = viewportSize.width / 2f
                                        val centerY = viewportSize.height / 2f
                                        val maxPanX = (targetScale - 1f) * viewportSize.width / 2f
                                        val maxPanY = (targetScale - 1f) * viewportSize.height / 2f
                                        val dx = ((centerX - tapOffset.x) * (targetScale - 1f)).coerceIn(-maxPanX, maxPanX)
                                        val dy = ((centerY - tapOffset.y) * (targetScale - 1f) * 0.4f).coerceIn(-maxPanY, maxPanY)
                                        scale = targetScale
                                        panOffset = Offset(dx, dy)
                                    }
                                }
                            )
                        }
                        .pointerInput(viewportSize) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                do {
                                    val event = awaitPointerEvent()
                                    val pressedCount = event.changes.count { it.pressed }
                                    if (pressedCount >= 2) {
                                        val zoomChange = event.calculateZoom()
                                        val panChange = event.calculatePan()
                                        val newScale = (scale * zoomChange).coerceIn(1f, 4.5f)
                                        if (newScale <= 1.01f) {
                                            scale = 1f
                                            panOffset = Offset.Zero
                                        } else {
                                            val maxPanX = (newScale - 1f) * viewportSize.width / 2f
                                            val maxPanY = (newScale - 1f) * viewportSize.height / 2f
                                            scale = newScale
                                            panOffset = Offset(
                                                (panOffset.x + panChange.x).coerceIn(-maxPanX, maxPanX),
                                                (panOffset.y + panChange.y).coerceIn(-maxPanY, maxPanY)
                                            )
                                        }
                                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                                    } else if (pressedCount == 1 && scale > 1.02f) {
                                        val panChange = event.calculatePan()
                                        if (panChange != Offset.Zero) {
                                            val maxPanX = (scale - 1f) * viewportSize.width / 2f
                                            val maxPanY = (scale - 1f) * viewportSize.height / 2f
                                            val newX = (panOffset.x + panChange.x).coerceIn(-maxPanX, maxPanX)
                                            val desiredY = panOffset.y + panChange.y
                                            val clampedY = desiredY.coerceIn(-maxPanY, maxPanY)
                                            val leftoverY = desiredY - clampedY
                                            panOffset = Offset(newX, clampedY)
                                            if (abs(leftoverY) > 0.5f) {
                                                coroutineScope.launch {
                                                    listState.scrollBy(-leftoverY / scale)
                                                }
                                            }
                                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                                        }
                                    }
                                } while (event.changes.any { it.pressed })
                            }
                        }
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                translationX = panOffset.x
                                translationY = panOffset.y
                            },
                        contentPadding = PaddingValues(
                            top = with(density) { topPadding },
                            bottom = with(density) { bottomPadding },
                            start = 10.dp,
                            end = 10.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(
                            count = pageCount,
                            key = { idx -> "$rendererVersion-$idx" }
                        ) { index ->
                            PdfContinuousPageCard(
                                pageIndex = index,
                                pageCount = pageCount,
                                renderer = renderer,
                                renderWidth = renderTierWidth,
                                baseWidth = baseRenderWidth,
                                cache = pageCache,
                                invertColors = invertColors,
                                isBookmarked = bookmarkedPages.contains(index)
                            )
                        }
                    }
                }
            }

            else -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    ExpressiveCircularLoader(size = 44.dp, strokeWidth = 4.dp, color = colors.accent)
                }
            }
        }

        // ═══ TOP FLOATING BAR (CHROME) ═══
        AnimatedVisibility(
            visible = showChrome && !needsPassword && !(loadError != null && pageCount == 0),
            enter = fadeIn(tween(180)) + slideInVertically(tween(200)) { -it / 2 },
            exit = fadeOut(tween(150)) + slideOutVertically(tween(180)) { -it / 2 },
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            ExpressiveDocTopBar(
                fileItem = fileItem,
                currentPage = currentPage,
                pageCount = pageCount,
                scale = scale,
                invertColors = invertColors,
                isBookmarked = bookmarkedPages.contains(currentPage),
                onBack = onClose,
                onResetZoom = { resetZoom() },
                onToggleInvert = {
                    haptics.tap()
                    invertColors = !invertColors
                },
                onToggleBookmark = {
                    haptics.tap()
                    bookmarkedPages = if (bookmarkedPages.contains(currentPage)) {
                        bookmarkedPages - currentPage
                    } else {
                        bookmarkedPages + currentPage
                    }
                },
                onOpenPagesGrid = {
                    haptics.tap()
                    showPagesGrid = true
                }
            )
        }

        // ═══ BOTTOM CHROME: PAGE SCRUBBER + COMPACT ACTION BAR ═══
        AnimatedVisibility(
            visible = showChrome && !needsPassword && !(loadError != null && pageCount == 0),
            enter = fadeIn(tween(180)) + slideInVertically(tween(200)) { it / 2 },
            exit = fadeOut(tween(150)) + slideOutVertically(tween(180)) { it / 2 },
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (pageCount > 1) {
                    PageScrubberBar(
                        currentPage = currentPage,
                        pageCount = pageCount,
                        onJumpToPage = { targetPage ->
                            coroutineScope.launch {
                                listState.scrollToItem(targetPage)
                            }
                        }
                    )
                }

                ExpressiveDocBottomSheet(
                    fileItem = fileItem,
                    currentPage = currentPage,
                    pageCount = pageCount,
                    isExpanded = isBottomExpanded,
                    onToggleExpand = { isBottomExpanded = !isBottomExpanded },
                    onAction = onAction,
                    context = context
                )
            }
        }

        // ═══ ON-DEMAND PAGES THUMBNAIL SHEET ═══
        if (showPagesGrid && pageCount > 0) {
            ModalBottomSheet(
                onDismissRequest = { showPagesGrid = false },
                containerColor = colors.container,
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                dragHandle = {
                    Box(
                        modifier = Modifier
                            .padding(vertical = 10.dp)
                            .size(width = 36.dp, height = 4.dp)
                            .clip(CircleShape)
                            .background(colors.muted.copy(alpha = 0.35f))
                    )
                }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 520.dp)
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.doc_pages_count, pageCount),
                            fontSize = 19.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = LocalAppFont.current,
                            color = colors.text
                        )
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .orionSpringClick(CircleShape) { showPagesGrid = false }
                                .background(colors.card, CircleShape)
                                .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.common_close),
                                tint = colors.text,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 96.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(pageCount) { index ->
                            ExpressiveThumbnailGridItem(
                                index = index,
                                renderer = renderer,
                                cache = thumbnailCache,
                                isSelected = index == currentPage,
                                isBookmarked = bookmarkedPages.contains(index),
                                invertColors = invertColors,
                                onClick = {
                                    showPagesGrid = false
                                    coroutineScope.launch {
                                        listState.scrollToItem(index)
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfContinuousPageCard(
    pageIndex: Int,
    pageCount: Int,
    renderer: DocumentRenderer?,
    renderWidth: Int,
    baseWidth: Int,
    cache: LruCache<String, Bitmap>,
    invertColors: Boolean,
    isBookmarked: Boolean
) {
    val colors = ExpressiveTheme.colors
    var aspectRatio by remember(pageIndex, renderer) { mutableFloatStateOf(1f / 1.414f) }

    val targetKey = "$pageIndex@$renderWidth"
    val fallbackKey = "$pageIndex@$baseWidth"

    var bitmap by remember(pageIndex, renderer) {
        mutableStateOf(cache.get(targetKey) ?: cache.get(fallbackKey))
    }

    LaunchedEffect(pageIndex, renderer) {
        val activeRenderer = renderer ?: return@LaunchedEffect
        aspectRatio = activeRenderer.getPageAspectRatio(pageIndex)
    }

    LaunchedEffect(pageIndex, renderWidth, renderer) {
        val activeRenderer = renderer ?: return@LaunchedEffect
        val cached = cache.get(targetKey)
        if (cached != null) {
            bitmap = cached
        } else {
            // Keep base bitmap visible while high-res zoom render loads
            if (bitmap == null) {
                bitmap = cache.get(fallbackKey)
            }
            val rendered = withContext(Dispatchers.IO) {
                activeRenderer.renderPage(pageIndex, renderWidth)
            }
            if (rendered != null) {
                cache.put(targetKey, rendered)
                bitmap = rendered
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(aspectRatio)
            .shadow(
                elevation = 4.dp,
                shape = RoundedCornerShape(10.dp),
                ambientColor = Color.Transparent,
                spotColor = colors.shadow.copy(alpha = 0.25f)
            )
            .clip(RoundedCornerShape(10.dp))
            .background(if (invertColors) Color(0xFF141414) else Color.White)
            .border(
                width = 0.75.dp,
                color = colors.line.copy(alpha = colors.lineAlpha),
                shape = RoundedCornerShape(10.dp)
            )
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap!!.asImageBitmap(),
                contentDescription = stringResource(R.string.page_number, pageIndex),
                contentScale = ContentScale.FillBounds,
                colorFilter = if (invertColors) InvertColorFilter else null,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                ExpressiveCircularLoader(
                    size = 28.dp,
                    strokeWidth = 2.5.dp,
                    color = colors.accent
                )
            }
        }

        // Subtle page badge in bottom-right corner
        if (pageCount > 1) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.45f))
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "${pageIndex + 1}",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    fontFamily = LocalAppFont.current,
                    color = Color.White
                )
            }
        }

        if (isBookmarked) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.accent)
                    .padding(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Bookmark,
                    contentDescription = null,
                    tint = colors.ink,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
private fun ExpressiveDocTopBar(
    fileItem: FileItem,
    currentPage: Int,
    pageCount: Int,
    scale: Float,
    invertColors: Boolean,
    isBookmarked: Boolean,
    onBack: () -> Unit,
    onResetZoom: () -> Unit,
    onToggleInvert: () -> Unit,
    onToggleBookmark: () -> Unit,
    onOpenPagesGrid: () -> Unit
) {
    val colors = ExpressiveTheme.colors
    val haptics = LocalHaptics.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.container.copy(alpha = 0.92f))
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .orionSpringClick(CircleShape) {
                        haptics.tap()
                        onBack()
                    }
                    .background(colors.card, CircleShape)
                    .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.back),
                    tint = colors.text,
                    modifier = Modifier.size(20.dp)
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp)
            ) {
                Text(
                    text = fileItem.name,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    fontFamily = LocalAppFont.current,
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (pageCount > 0) {
                    Text(
                        text = buildString {
                            append(stringResource(R.string.page_of_total, currentPage + 1, pageCount))
                            if (scale > 1.05f) {
                                append(" · ${(scale * 100).roundToInt()}%")
                            }
                        },
                        fontSize = 11.5.sp,
                        fontFamily = LocalAppFont.current,
                        color = colors.muted
                    )
                }
            }

            if (scale > 1.05f) {
                IconButton(onClick = { haptics.tap(); onResetZoom() }) {
                    Icon(
                        imageVector = Icons.Outlined.FitScreen,
                        contentDescription = stringResource(R.string.doc_reset_zoom),
                        tint = colors.accent
                    )
                }
            }

            IconButton(onClick = onToggleInvert) {
                Icon(
                    imageVector = if (invertColors) Icons.Filled.DarkMode else Icons.Outlined.DarkMode,
                    contentDescription = stringResource(R.string.doc_night_reading),
                    tint = if (invertColors) colors.accent else colors.text
                )
            }

            IconButton(onClick = onToggleBookmark) {
                Icon(
                    imageVector = if (isBookmarked) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                    contentDescription = stringResource(R.string.bookmark),
                    tint = if (isBookmarked) colors.accent else colors.text
                )
            }

            if (pageCount > 1) {
                IconButton(onClick = onOpenPagesGrid) {
                    Icon(
                        imageVector = Icons.Outlined.GridView,
                        contentDescription = stringResource(R.string.doc_pages),
                        tint = colors.text
                    )
                }
            }
        }

        val progress = if (pageCount > 1) {
            (currentPage.toFloat() / (pageCount - 1).coerceAtLeast(1)).coerceIn(0f, 1f)
        } else 1f

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.5.dp)
                .background(colors.line.copy(alpha = 0.25f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress)
                    .fillMaxHeight()
                    .background(colors.accent)
            )
        }
    }
}

@Composable
private fun PageScrubberBar(
    currentPage: Int,
    pageCount: Int,
    onJumpToPage: (Int) -> Unit
) {
    val colors = ExpressiveTheme.colors
    var sliderPos by remember(currentPage) { mutableFloatStateOf(currentPage.toFloat()) }
    var isDragging by remember { mutableStateOf(false) }

    val displayPage = if (isDragging) sliderPos.roundToInt() else currentPage

    Row(
        modifier = Modifier
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .fillMaxWidth()
            .clip(CircleShape)
            .background(colors.container.copy(alpha = 0.94f))
            .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), CircleShape)
            .padding(horizontal = 16.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "${displayPage + 1} / $pageCount",
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = LocalAppFont.current,
            color = colors.text
        )
        Slider(
            value = if (isDragging) sliderPos else currentPage.toFloat(),
            onValueChange = {
                isDragging = true
                sliderPos = it
            },
            onValueChangeFinished = {
                val target = sliderPos.roundToInt().coerceIn(0, pageCount - 1)
                isDragging = false
                onJumpToPage(target)
            },
            valueRange = 0f..(pageCount - 1).coerceAtLeast(1).toFloat(),
            colors = SliderDefaults.colors(
                thumbColor = colors.accent,
                activeTrackColor = colors.accent,
                inactiveTrackColor = colors.card
            ),
            modifier = Modifier.weight(1f).height(32.dp)
        )
    }
}

@Composable
private fun ExpressiveThumbnailGridItem(
    index: Int,
    renderer: DocumentRenderer?,
    cache: LruCache<Int, Bitmap>,
    isSelected: Boolean,
    isBookmarked: Boolean,
    invertColors: Boolean,
    onClick: () -> Unit
) {
    val colors = ExpressiveTheme.colors
    val haptics = LocalHaptics.current
    var bitmap by remember { mutableStateOf(cache.get(index)) }

    LaunchedEffect(index, renderer) {
        if (bitmap == null && renderer != null) {
            withContext(Dispatchers.IO) {
                val newBitmap = renderer.renderPage(index, 240)
                if (newBitmap != null) {
                    cache.put(index, newBitmap)
                    bitmap = newBitmap
                }
            }
        }
    }

    val borderColor = if (isSelected) colors.accent else colors.line.copy(alpha = colors.lineAlpha)
    val borderWidth = if (isSelected) 2.dp else 1.dp

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable {
                haptics.tap()
                onClick()
            }
            .padding(4.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f / 1.35f)
                .clip(RoundedCornerShape(10.dp))
                .background(if (invertColors) Color(0xFF141414) else Color.White)
                .border(borderWidth, borderColor, RoundedCornerShape(10.dp))
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap!!.asImageBitmap(),
                    contentDescription = stringResource(R.string.page_number, index),
                    contentScale = ContentScale.Crop,
                    colorFilter = if (invertColors) InvertColorFilter else null,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    ExpressiveCircularLoader(
                        size = 18.dp,
                        strokeWidth = 2.dp,
                        color = colors.accent
                    )
                }
            }

            if (isBookmarked) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .background(colors.accent, RoundedCornerShape(bottomStart = 8.dp))
                        .padding(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Bookmark,
                        contentDescription = null,
                        tint = colors.ink,
                        modifier = Modifier.size(10.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "${index + 1}",
            fontSize = 11.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
            fontFamily = LocalAppFont.current,
            color = if (isSelected) colors.accent else colors.muted
        )
    }
}

@Composable
private fun PdfPasswordUnlockView(
    fileName: String,
    onBack: () -> Unit,
    onUnlock: suspend (String) -> Result<Unit>
) {
    val colors = ExpressiveTheme.colors
    val haptics = LocalHaptics.current
    val scope = rememberCoroutineScope()

    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var isUnlocking by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(20.dp)
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .orionSpringClick(CircleShape) {
                    haptics.tap()
                    onBack()
                }
                .background(colors.card, CircleShape)
                .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.back),
                tint = colors.text,
                modifier = Modifier.size(20.dp)
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            OrionTonalIcon(
                icon = Icons.Outlined.Lock,
                accent = ExpressiveTokens.OrionSky,
                size = 72.dp,
                shape = OrionShapes.Cookie9Shape
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.doc_password_protected),
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = LocalAppFont.current,
                color = colors.text
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = fileName,
                fontSize = 13.sp,
                fontFamily = LocalAppFont.current,
                color = colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(20.dp))

            OutlinedTextField(
                value = password,
                onValueChange = {
                    password = it
                    errorText = null
                },
                singleLine = true,
                label = { Text(stringResource(R.string.password_label), fontFamily = LocalAppFont.current) },
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { showPassword = !showPassword }) {
                        Icon(
                            imageVector = if (showPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            contentDescription = null,
                            tint = colors.muted
                        )
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(
                    onDone = {
                        if (password.isNotEmpty() && !isUnlocking) {
                            isUnlocking = true
                            scope.launch {
                                val res = onUnlock(password)
                                if (res.isFailure) {
                                    errorText = "Incorrect password or unable to unlock."
                                }
                                isUnlocking = false
                            }
                        }
                    }
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )

            if (errorText != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = errorText!!,
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.error,
                    fontFamily = LocalAppFont.current
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = {
                    haptics.tap()
                    isUnlocking = true
                    scope.launch {
                        val res = onUnlock(password)
                        if (res.isFailure) {
                            errorText = "Incorrect password or unable to unlock."
                        }
                        isUnlocking = false
                    }
                },
                enabled = password.isNotEmpty() && !isUnlocking,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accent,
                    contentColor = colors.ink
                ),
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                if (isUnlocking) {
                    ExpressiveCircularLoader(
                        size = 20.dp,
                        strokeWidth = 2.dp,
                        color = colors.ink
                    )
                } else {
                    Text(
                        text = stringResource(R.string.unlock_action),
                        fontFamily = LocalAppFont.current,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun PdfErrorView(
    fileName: String,
    error: String,
    onBack: () -> Unit,
    onOpenExternal: () -> Unit
) {
    val colors = ExpressiveTheme.colors
    val haptics = LocalHaptics.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(20.dp)
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .orionSpringClick(CircleShape) {
                    haptics.tap()
                    onBack()
                }
                .background(colors.card, CircleShape)
                .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.back),
                tint = colors.text,
                modifier = Modifier.size(20.dp)
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            OrionTonalIcon(
                icon = Icons.Outlined.PictureAsPdf,
                accent = ExpressiveTokens.OrionRose,
                size = 72.dp,
                shape = OrionShapes.Cookie9Shape
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.doc_cant_open),
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = LocalAppFont.current,
                color = colors.text
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "$fileName\n$error",
                fontSize = 13.sp,
                fontFamily = LocalAppFont.current,
                color = colors.muted,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(22.dp))
            Button(
                onClick = {
                    haptics.tap()
                    onOpenExternal()
                },
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accent,
                    contentColor = colors.ink
                ),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
                modifier = Modifier.height(48.dp)
            ) {
                Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.doc_open_external),
                    fontFamily = LocalAppFont.current,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

private fun openDocExternally(context: Context, fileItem: FileItem) {
    try {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            File(fileItem.path)
        )
        val mimeType = getMimeTypeForFile(fileItem.name)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Open with"))
    } catch (_: Exception) {}
}

@Composable
private fun ExpressiveDocBottomSheet(
    fileItem: FileItem,
    currentPage: Int,
    pageCount: Int,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onAction: (AppAction) -> Unit,
    context: Context
) {
    val colors = ExpressiveTheme.colors
    val haptics = LocalHaptics.current

    val chevronRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = tween(220, easing = FastOutSlowInEasing),
        label = "doc_sheet_chevron"
    )

    val ext = fileItem.name.substringAfterLast('.', "").lowercase()
    val sizeFormatted = formatSize(File(fileItem.path).length())

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(
                elevation = 16.dp,
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                ambientColor = Color.Transparent,
                spotColor = colors.shadow.copy(alpha = 0.25f)
            )
            .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
            .background(colors.container.copy(alpha = 0.96f))
            .border(
                1.dp,
                colors.line.copy(alpha = colors.lineAlpha),
                RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
            )
            .animateContentSize(animationSpec = tween(220, easing = FastOutSlowInEasing))
            .navigationBarsPadding()
            .padding(top = 8.dp, bottom = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Orion grab handle
        Box(
            modifier = Modifier
                .padding(bottom = 6.dp)
                .width(36.dp)
                .height(4.dp)
                .clip(CircleShape)
                .background(colors.muted.copy(alpha = 0.35f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    haptics.tap()
                    onToggleExpand()
                }
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DocActionCard(
                    icon = Icons.Outlined.Share,
                    label = stringResource(R.string.share),
                    onClick = {
                        val uri = FileProvider.getUriForFile(
                            context,
                            "${context.packageName}.fileprovider",
                            File(fileItem.path)
                        )
                        val mimeType = when (ext) {
                            "pdf" -> "application/pdf"
                            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                            "json" -> "application/json"
                            "md", "txt" -> "text/plain"
                            else -> "*/*"
                        }
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = mimeType
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(intent, "Share Document"))
                    }
                )

                DocActionCard(
                    icon = Icons.AutoMirrored.Outlined.OpenInNew,
                    label = stringResource(R.string.open_action),
                    onClick = { openDocExternally(context, fileItem) }
                )

                val isFav = fileItem.isPinned
                DocActionCard(
                    icon = if (isFav) Icons.Filled.Star else Icons.Outlined.StarBorder,
                    label = if (isFav) "Unfav" else "Fav",
                    isHighlight = isFav,
                    onClick = { onAction(AppAction.TogglePin(fileItem.path)) }
                )

                if (ext == "pdf") {
                    DocActionCard(
                        icon = Icons.Outlined.Print,
                        label = stringResource(R.string.doc_print),
                        onClick = { openDocExternally(context, fileItem) }
                    )
                }

                DocActionCard(
                    icon = Icons.Outlined.ContentCopy,
                    label = stringResource(R.string.doc_copy_path),
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        clipboard.setPrimaryClip(android.content.ClipData.newPlainText(context.getString(R.string.doc_file_path), fileItem.path))
                        onAction(AppAction.ShowToast(context.getString(R.string.msg_path_copied)))
                    }
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Box(
                modifier = Modifier
                    .size(38.dp)
                    .orionSpringClick(CircleShape) {
                        haptics.tap()
                        onToggleExpand()
                    }
                    .background(colors.card, CircleShape)
                    .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.KeyboardArrowUp,
                    contentDescription = if (isExpanded) "Hide details" else "Show details",
                    tint = colors.text,
                    modifier = Modifier
                        .size(20.dp)
                        .rotate(chevronRotation)
                )
            }
        }

        AnimatedVisibility(
            visible = isExpanded,
            enter = expandVertically(animationSpec = tween(220, easing = FastOutSlowInEasing)) + fadeIn(animationSpec = tween(180)),
            exit = shrinkVertically(animationSpec = tween(220, easing = FastOutSlowInEasing)) + fadeOut(animationSpec = tween(150))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = stringResource(R.string.doc_meta_line, sizeFormatted, ext.uppercase(), currentPage + 1, pageCount),
                    fontSize = 12.sp,
                    fontFamily = LocalAppFont.current,
                    color = colors.muted,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                ExpressiveDocDetailsCard(fileItem = fileItem, pageCount = pageCount)
            }
        }
    }
}

@Composable
private fun DocActionCard(
    icon: ImageVector,
    label: String,
    isDestructive: Boolean = false,
    isHighlight: Boolean = false,
    onClick: () -> Unit
) {
    val colors = ExpressiveTheme.colors
    val haptics = LocalHaptics.current

    val containerBg = when {
        isDestructive -> colors.accent.copy(alpha = 0.12f)
        isHighlight -> colors.accent
        else -> colors.card
    }
    val contentColor = when {
        isDestructive -> colors.accent
        isHighlight -> colors.ink
        else -> colors.text
    }
    val borderColor = when {
        isDestructive -> colors.accent.copy(alpha = 0.35f)
        isHighlight -> colors.accent
        else -> colors.line.copy(alpha = colors.lineAlpha * 2f)
    }

    val shape = RoundedCornerShape(18.dp)

    Row(
        modifier = Modifier
            .orionSpringClick(shape, pressedScale = 0.94f) {
                haptics.tap()
                onClick()
            }
            .background(containerBg, shape)
            .border(1.dp, borderColor, shape)
            .padding(vertical = 8.dp, horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = contentColor,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = LocalAppFont.current,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ExpressiveDocDetailsCard(fileItem: FileItem, pageCount: Int) {
    val colors = ExpressiveTheme.colors
    val ext = fileItem.name.substringAfterLast('.', "—").uppercase()
    val sizeFormatted = formatSize(File(fileItem.path).length())
    val modifiedFormatted = SimpleDateFormat("MMM dd, yyyy · h:mm a", Locale.getDefault())
        .format(Date(fileItem.lastModified))

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(colors.card)
            .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), RoundedCornerShape(20.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            DocDetailItem(
                label = stringResource(R.string.date_modified_label),
                value = modifiedFormatted,
                icon = Icons.Outlined.CalendarToday,
                modifier = Modifier.weight(1f)
            )
            DocDetailItem(
                label = stringResource(R.string.img_format),
                value = ext,
                icon = Icons.Outlined.Description,
                modifier = Modifier.weight(0.6f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            DocDetailItem(
                label = stringResource(R.string.doc_pages),
                value = "$pageCount",
                icon = Icons.AutoMirrored.Outlined.MenuBook,
                modifier = Modifier.weight(1f)
            )
            DocDetailItem(
                label = stringResource(R.string.sort_size_label),
                value = sizeFormatted,
                icon = Icons.Outlined.Storage,
                modifier = Modifier.weight(0.6f)
            )
        }

        Text(
            text = fileItem.path,
            fontSize = 11.sp,
            fontWeight = FontWeight.Normal,
            fontFamily = LocalAppFont.current,
            color = colors.muted.copy(alpha = 0.7f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun DocDetailItem(
    label: String,
    value: String,
    icon: ImageVector,
    modifier: Modifier = Modifier
) {
    val colors = ExpressiveTheme.colors

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.muted,
            modifier = Modifier.size(16.dp)
        )
        Column {
            Text(
                text = label.uppercase(),
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                fontFamily = LocalAppFont.current,
                color = colors.muted,
                letterSpacing = 0.6.sp
            )
            Text(
                text = value,
                fontSize = 13.sp,
                fontWeight = FontWeight.Normal,
                fontFamily = LocalAppFont.current,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
