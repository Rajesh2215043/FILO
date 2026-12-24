package com.filo.filemanager.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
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
import com.filo.filemanager.ui.office.PptDocumentRenderer
import com.filo.filemanager.ui.theme.LocalAppFont
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

private data class PdfTextSelection(
    val pageIndex: Int,
    val startIndex: Int,
    val endIndex: Int
)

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
    cornerRoundness: Float = 0.5f,
    isViewerDark: Boolean = ExpressiveTheme.colors.isDark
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

    LaunchedEffect(fileItem.path) {
        renderer?.close()
        renderer = null
        pageCount = 0
        needsPassword = false
        loadError = null

        val file = File(fileItem.path)
        val ext = file.name.substringAfterLast('.', "").lowercase(Locale.getDefault())
        val newRenderer = try {
            when (ext) {
                "pdf" -> NativePdfRenderer(context, file, deferInit = true)
                "pptx", "pptm", "ppt", "ppsx", "pps", "odp" -> PptDocumentRenderer(context, file, deferInit = true)
                "docx" -> SyntheticDocumentRenderer(context, file, DocumentSource.Docx(file), deferInit = true)
                "md", "markdown" -> SyntheticDocumentRenderer(context, file, DocumentSource.Markdown(file), deferInit = true)
                else -> SyntheticDocumentRenderer(context, file, DocumentSource.Txt(file), deferInit = true)
            }
        } catch (t: Throwable) {
            android.util.Log.e("DocumentViewer", "Failed to create renderer for ${file.name}", t)
            SyntheticDocumentRenderer(context, file, DocumentSource.Txt(file), deferInit = true)
        }

        try {
            newRenderer.initialize()
        } catch (t: Throwable) {
            android.util.Log.e("DocumentViewer", "Failed to initialize renderer for ${file.name}", t)
        }

        if (!currentCoroutineContext().isActive) {
            newRenderer.close()
            return@LaunchedEffect
        }

        renderer = newRenderer
        pageCount = newRenderer.pageCount
        needsPassword = newRenderer.isPasswordProtected
        loadError = if (!newRenderer.isPasswordProtected) newRenderer.errorMessage else null
        rendererVersion++
    }

    DisposableEffect(renderer) {
        val activeRenderer = renderer
        onDispose {
            activeRenderer?.close()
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
    val invertColors = isViewerDark
    var showPagesGrid by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }
    var showPdfToolsSheet by remember { mutableStateOf(false) }
    var isBottomExpanded by remember { mutableStateOf(false) }
    var bookmarkedPages by remember(fileItem.path) {
        mutableStateOf(ViewerPersistence.getBookmarks(context, fileItem.path))
    }
    var searchOpen by remember(fileItem.path) { mutableStateOf(false) }
    var searchQuery by remember(fileItem.path) { mutableStateOf("") }
    var searchMatches by remember(fileItem.path) { mutableStateOf<List<Int>>(emptyList()) }
    var activeSearchIdx by remember(fileItem.path) { mutableIntStateOf(0) }
    var isSearchingPdf by remember(fileItem.path) { mutableStateOf(false) }

    var restoredLastPage by remember(fileItem.path) { mutableStateOf(false) }

    // Restore last read page once renderer initializes
    LaunchedEffect(fileItem.path, pageCount, rendererVersion) {
        if (pageCount > 1) {
            if (!restoredLastPage) {
                val saved = ViewerPersistence.getLastPage(context, fileItem.path)
                if (saved in 1 until pageCount && listState.firstVisibleItemIndex == 0) {
                    listState.scrollToItem(saved)
                }
                restoredLastPage = true
            }
        }
    }

    LaunchedEffect(searchQuery, fileItem.path, searchOpen) {
        if (!searchOpen || searchQuery.trim().length < 2) {
            searchMatches = emptyList()
            activeSearchIdx = 0
            isSearchingPdf = false
            return@LaunchedEffect
        }
        val f = File(fileItem.path)
        if (!f.name.endsWith(".pdf", ignoreCase = true) || !f.exists()) {
            searchMatches = emptyList()
            return@LaunchedEffect
        }
        isSearchingPdf = true
        val hits = PdfToolsHelper.searchPdfPages(context, f, searchQuery.trim())
        searchMatches = hits
        activeSearchIdx = 0
        isSearchingPdf = false
        if (hits.isNotEmpty()) {
            listState.animateScrollToItem(hits.first())
        }
    }

    // Interactive PDF Text Selection state
    val isPdfDocument = remember(fileItem.name, renderer) {
        fileItem.name.endsWith(".pdf", ignoreCase = true) || renderer is NativePdfRenderer
    }
    val pageTextBoxes = remember(fileItem.path, rendererVersion) {
        mutableStateMapOf<Int, List<PdfCharBox>>()
    }
    var activeSelection by remember(fileItem.path, rendererVersion) {
        mutableStateOf<PdfTextSelection?>(null)
    }
    var wholeDocSelectedText by remember(fileItem.path, rendererVersion) {
        mutableStateOf<String?>(null)
    }
    var isDraggingSelectionHandle by remember { mutableStateOf(false) }
    var snippetToExport by remember { mutableStateOf<String?>(null) }

    val selectedText: String by remember {
        derivedStateOf {
            wholeDocSelectedText ?: run {
                val sel = activeSelection ?: return@run ""
                val boxes = pageTextBoxes[sel.pageIndex] ?: return@run ""
                if (boxes.isEmpty()) return@run ""
                val s = minOf(sel.startIndex, sel.endIndex).coerceIn(0, boxes.lastIndex)
                val e = maxOf(sel.startIndex, sel.endIndex).coerceIn(s, boxes.lastIndex)
                buildString {
                    for (i in s..e) {
                        append(boxes[i].text)
                    }
                }.trim()
            }
        }
    }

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

    LaunchedEffect(fileItem.path, currentPage, pageCount, restoredLastPage) {
        if (restoredLastPage && pageCount > 1) {
            ViewerPersistence.saveLastPage(context, fileItem.path, currentPage)
        }
    }

    BackHandler {
        when {
            snippetToExport != null -> snippetToExport = null
            showExportSheet -> showExportSheet = false
            activeSelection != null || wholeDocSelectedText != null -> {
                activeSelection = null
                wholeDocSelectedText = null
            }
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

    suspend fun ensurePdfTextBoxes(pageIdx: Int): List<PdfCharBox> {
        pageTextBoxes[pageIdx]?.let { return it }
        val pdfRenderer = renderer as? NativePdfRenderer ?: return emptyList()
        val boxes = pdfRenderer.extractPageTextBoxes(pageIdx)
        pageTextBoxes[pageIdx] = boxes
        return boxes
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
                val configuration = LocalConfiguration.current
                val density = LocalDensity.current
                val screenWidthPx = remember(configuration.screenWidthDp, density) {
                    with(density) { configuration.screenWidthDp.dp.roundToPx() }.coerceIn(720, 1440)
                }
                val baseRenderWidth = remember(viewportSize.width, screenWidthPx) {
                    if (viewportSize.width > 0) viewportSize.width.coerceIn(720, 1440) else screenWidthPx
                }
                val renderTierWidth = remember(baseRenderWidth, scale) {
                    val mult = when {
                        scale >= 2.2f -> 2.5f
                        scale >= 1.35f -> 1.75f
                        else -> 1.0f
                    }
                    (baseRenderWidth * mult).roundToInt().coerceIn(720, 2800)
                }

                // Preload adjacent pages around currentPage (yielding briefly so visible page renders first)
                LaunchedEffect(currentPage, renderTierWidth, rendererVersion) {
                    val activeRenderer = renderer ?: return@LaunchedEffect
                    kotlinx.coroutines.delay(40)
                    withContext(Dispatchers.IO) {
                        val neighbors = listOf(currentPage + 1, currentPage - 1, currentPage + 2)
                        for (idx in neighbors) {
                            if (!currentCoroutineContext().isActive) break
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

                val safeTopInset = WindowInsets.statusBars.union(WindowInsets.displayCutout)
                    .asPaddingValues()
                    .calculateTopPadding()
                val safeBottomInset = WindowInsets.navigationBars
                    .asPaddingValues()
                    .calculateBottomPadding()

                val topPadding by animateDpAsState(
                    targetValue = if (showChrome) safeTopInset + 72.dp else safeTopInset + 16.dp,
                    animationSpec = tween(180),
                    label = "docTopPadding"
                )
                val bottomPadding by animateDpAsState(
                    targetValue = if (showChrome) {
                        safeBottomInset + if (pageCount > 1) 148.dp else 104.dp
                    } else {
                        safeBottomInset + 20.dp
                    },
                    animationSpec = tween(180),
                    label = "docBottomPadding"
                )

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clipToBounds()
                        .onSizeChanged { viewportSize = it }
                        .pointerInput(activeSelection, wholeDocSelectedText) {
                            detectTapGestures(
                                onTap = {
                                    if (activeSelection != null || wholeDocSelectedText != null) {
                                        activeSelection = null
                                        wholeDocSelectedText = null
                                    } else {
                                        showChrome = !showChrome
                                    }
                                },
                                onDoubleTap = { tapOffset ->
                                    if (isDraggingSelectionHandle) return@detectTapGestures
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
                                if (isDraggingSelectionHandle) return@awaitEachGesture
                                do {
                                    val event = awaitPointerEvent()
                                    if (isDraggingSelectionHandle || event.changes.any { it.isConsumed }) {
                                        continue
                                    }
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
                        userScrollEnabled = !isDraggingSelectionHandle,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                translationX = panOffset.x
                                translationY = panOffset.y
                            },
                        contentPadding = PaddingValues(
                            top = topPadding,
                            bottom = bottomPadding,
                            start = 10.dp,
                            end = 10.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)
                    ) {
                        items(
                            count = pageCount,
                            key = { idx -> "$rendererVersion-$idx" }
                        ) { index ->
                            val pageSelection = activeSelection?.takeIf { it.pageIndex == index }
                            val boxes = pageTextBoxes[index].orEmpty()
                            PdfContinuousPageCard(
                                pageIndex = index,
                                pageCount = pageCount,
                                renderer = renderer,
                                renderWidth = renderTierWidth,
                                baseWidth = baseRenderWidth,
                                cache = pageCache,
                                invertColors = invertColors,
                                isBookmarked = bookmarkedPages.contains(index),
                                isPdf = isPdfDocument,
                                charBoxes = boxes,
                                selection = pageSelection,
                                isWholeDocHighlighted = wholeDocSelectedText != null,
                                zoomScale = scale,
                                onUpdateSelection = { updated ->
                                    wholeDocSelectedText = null
                                    activeSelection = updated
                                },
                                onDragHandleStateChanged = { dragging ->
                                    isDraggingSelectionHandle = dragging
                                },
                                onEnsureTextBoxesLoaded = { ensurePdfTextBoxes(index) },
                                onNoTextFeedback = {
                                    onAction(AppAction.ShowToast("No selectable text on this page"))
                                }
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
                isPdf = isPdfDocument,
                onBack = onClose,
                onResetZoom = { resetZoom() },
                onToggleInvert = {
                    haptics.tap()
                    onAction(AppAction.ToggleViewerTheme(isViewerDark))
                },
                onToggleBookmark = {
                    haptics.tap()
                    val updated = if (bookmarkedPages.contains(currentPage)) {
                        bookmarkedPages - currentPage
                    } else {
                        bookmarkedPages + currentPage
                    }
                    bookmarkedPages = updated
                    ViewerPersistence.saveBookmarks(context, fileItem.path, updated)
                },
                onOpenPagesGrid = {
                    haptics.tap()
                    showPagesGrid = true
                },
                onOpenExport = {
                    haptics.tap()
                    showExportSheet = true
                },
                onOpenSearch = {
                    haptics.tap()
                    searchOpen = !searchOpen
                    if (!searchOpen) searchQuery = ""
                },
                onOpenPdfTools = {
                    haptics.tap()
                    showPdfToolsSheet = true
                },
                searchOpen = searchOpen,
                searchQuery = searchQuery,
                onSearchQueryChange = { searchQuery = it },
                searchMatchCount = searchMatches.size,
                activeSearchIdx = activeSearchIdx,
                isSearching = isSearchingPdf,
                onPrevMatch = {
                    if (searchMatches.isNotEmpty()) {
                        val next = (activeSearchIdx - 1 + searchMatches.size) % searchMatches.size
                        activeSearchIdx = next
                        coroutineScope.launch { listState.animateScrollToItem(searchMatches[next]) }
                    }
                },
                onNextMatch = {
                    if (searchMatches.isNotEmpty()) {
                        val next = (activeSearchIdx + 1) % searchMatches.size
                        activeSearchIdx = next
                        coroutineScope.launch { listState.animateScrollToItem(searchMatches[next]) }
                    }
                }
            )
        }

        // ═══ FLOATING CONTEXTUAL TEXT SELECTION TOOLBAR ═══
        AnimatedVisibility(
            visible = selectedText.isNotEmpty() && !needsPassword,
            enter = fadeIn(tween(160)) + slideInVertically(tween(180)) { -it / 2 },
            exit = fadeOut(tween(140)) + slideOutVertically(tween(150)) { -it / 2 },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = if (showChrome) 68.dp else 12.dp, start = 12.dp, end = 12.dp)
        ) {
            PdfSelectionToolbar(
                selectedText = selectedText,
                pageCount = pageCount,
                isWholePageSelected = run {
                    val sel = activeSelection
                    val boxes = sel?.let { pageTextBoxes[it.pageIndex] }
                    sel != null && boxes != null && boxes.isNotEmpty() &&
                        minOf(sel.startIndex, sel.endIndex) == 0 &&
                        maxOf(sel.startIndex, sel.endIndex) == boxes.lastIndex
                },
                isWholeDocSelected = wholeDocSelectedText != null,
                onCopy = {
                    haptics.tap()
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("PDF Text", selectedText))
                    onAction(AppAction.ShowToast("Copied to clipboard"))
                },
                onShare = {
                    haptics.tap()
                    ExportUtils.sharePlainText(context, selectedText, "Share selected text")
                },
                onSelectAllPage = {
                    haptics.tap()
                    coroutineScope.launch {
                        val targetPage = activeSelection?.pageIndex ?: currentPage
                        val boxes = ensurePdfTextBoxes(targetPage)
                        if (boxes.isNotEmpty()) {
                            wholeDocSelectedText = null
                            activeSelection = PdfTextSelection(targetPage, 0, boxes.lastIndex)
                        } else {
                            onAction(AppAction.ShowToast("No embedded text detected on this page"))
                        }
                    }
                },
                onSelectAllDocument = {
                    haptics.tap()
                    coroutineScope.launch {
                        val pdfRenderer = renderer as? NativePdfRenderer ?: return@launch
                        val allText = pdfRenderer.extractTextForPages((0 until pageCount).toList())
                        if (allText.isBlank()) {
                            onAction(AppAction.ShowToast("No embedded text detected in document"))
                        } else {
                            activeSelection = null
                            wholeDocSelectedText = allText.trim()
                        }
                    }
                },
                onExportTxt = {
                    haptics.tap()
                    snippetToExport = selectedText
                },
                onDismiss = {
                    activeSelection = null
                    wholeDocSelectedText = null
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
                    onExportClick = { showExportSheet = true },
                    onPrintClick = {
                        val nativePdf = renderer as? NativePdfRenderer
                        if (nativePdf != null) {
                            val printable = nativePdf.getPrintableFile()
                                ?: File(fileItem.path).takeIf { it.exists() }
                            printPdfDocument(
                                context = context,
                                pdfFile = printable,
                                jobName = fileItem.name,
                                onError = { msg -> onAction(AppAction.ShowToast(msg)) }
                            )
                        } else {
                            printRenderedDocument(
                                context = context,
                                renderer = renderer,
                                jobName = fileItem.name,
                                onError = { msg -> onAction(AppAction.ShowToast(msg)) }
                            )
                        }
                    },
                    onCopyAllTextClick = (renderer as? PptDocumentRenderer)?.let { pptRenderer ->
                        {
                            coroutineScope.launch {
                                val text = pptRenderer.extractAllText()
                                if (text.isBlank()) {
                                    onAction(AppAction.ShowToast("No text found in presentation"))
                                } else {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                    clipboard.setPrimaryClip(android.content.ClipData.newPlainText(fileItem.name, text))
                                    onAction(AppAction.ShowToast("Presentation text copied"))
                                }
                            }
                        }
                    },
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

        if (showExportSheet) {
            PdfExportBottomSheet(
                fileItem = fileItem,
                externalRenderer = renderer as? NativePdfRenderer,
                currentPage = currentPage,
                onDismiss = { showExportSheet = false },
                onFeedback = { msg -> onAction(AppAction.ShowToast(msg)) }
            )
        }

        if (showPdfToolsSheet && isPdfDocument) {
            PdfToolsBottomSheet(
                pdfFile = File(fileItem.path),
                currentPage = currentPage,
                pageCount = pageCount,
                onDismiss = { showPdfToolsSheet = false },
                onCreatedPdf = { created ->
                    onAction(AppAction.ShowToast("Created ${created.name} in Documents/FILO_PDF"))
                }
            )
        }

        if (snippetToExport != null) {
            ExportSelectedTextSheet(
                selectedText = snippetToExport!!,
                sourceFile = fileItem,
                onDismiss = { snippetToExport = null },
                onFeedback = { msg -> onAction(AppAction.ShowToast(msg)) }
            )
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
    isBookmarked: Boolean,
    isPdf: Boolean,
    charBoxes: List<PdfCharBox>,
    selection: PdfTextSelection?,
    isWholeDocHighlighted: Boolean,
    zoomScale: Float,
    onUpdateSelection: (PdfTextSelection?) -> Unit,
    onDragHandleStateChanged: (Boolean) -> Unit,
    onEnsureTextBoxesLoaded: suspend () -> List<PdfCharBox>,
    onNoTextFeedback: () -> Unit
) {
    val colors = ExpressiveTheme.colors
    val haptics = LocalHaptics.current
    val density = LocalDensity.current
    var aspectRatio by remember(pageIndex, renderer) { mutableFloatStateOf(1f / 1.414f) }
    var cardSize by remember { mutableStateOf(IntSize.Zero) }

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

    val currentBoxes by rememberUpdatedState(charBoxes)
    val currentSelection by rememberUpdatedState(selection)
    val currentZoomScale by rememberUpdatedState(zoomScale)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(aspectRatio)
            .onSizeChanged { cardSize = it }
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
            .then(
                if (isPdf) {
                    Modifier.pointerInput(pageIndex) {
                        val scopeCtx = currentCoroutineContext()
                        while (scopeCtx.isActive) {
                            var pendingLongPress: Pair<Offset, PointerId>? = null
                            awaitPointerEventScope {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                if (cardSize.width <= 0 || cardSize.height <= 0) return@awaitPointerEventScope

                                val sel = currentSelection
                                val boxes = currentBoxes

                                // 1. Check if user grabbed Start or End selection handle
                                if (sel != null && boxes.isNotEmpty() && sel.startIndex in boxes.indices && sel.endIndex in boxes.indices) {
                                    val minIdx = minOf(sel.startIndex, sel.endIndex)
                                    val maxIdx = maxOf(sel.startIndex, sel.endIndex)
                                    val startBox = boxes[minIdx]
                                    val endBox = boxes[maxIdx]
                                    val startHandlePos = Offset(startBox.left * cardSize.width, startBox.bottom * cardSize.height)
                                    val endHandlePos = Offset(endBox.right * cardSize.width, endBox.bottom * cardSize.height)
                                    val hitRadius = with(density) { (30.dp.toPx() / currentZoomScale.coerceAtLeast(1f)).coerceAtLeast(18f) }

                                    val distStart = (down.position - startHandlePos).getDistance()
                                    val distEnd = (down.position - endHandlePos).getDistance()
                                    val draggingStart = distStart <= hitRadius && distStart <= distEnd
                                    val draggingEnd = !draggingStart && distEnd <= hitRadius

                                    if (draggingStart || draggingEnd) {
                                        down.consume()
                                        onDragHandleStateChanged(true)
                                        haptics.tap()
                                        var anchorStart = minIdx
                                        var anchorEnd = maxIdx
                                        try {
                                            while (true) {
                                                val event = awaitPointerEvent()
                                                val activeChange = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                                                if (activeChange == null || !activeChange.pressed) break
                                                activeChange.consume()
                                                val nx = (activeChange.position.x / cardSize.width).coerceIn(0f, 1f)
                                                val ny = (activeChange.position.y / cardSize.height).coerceIn(0f, 1f)
                                                val hitIdx = findNearestPdfCharIndex(boxes, nx, ny)
                                                if (hitIdx >= 0) {
                                                    if (draggingStart) anchorStart = hitIdx else anchorEnd = hitIdx
                                                    onUpdateSelection(
                                                        PdfTextSelection(
                                                            pageIndex = pageIndex,
                                                            startIndex = minOf(anchorStart, anchorEnd),
                                                            endIndex = maxOf(anchorStart, anchorEnd)
                                                        )
                                                    )
                                                }
                                            }
                                        } finally {
                                            onDragHandleStateChanged(false)
                                        }
                                        return@awaitPointerEventScope
                                    }
                                }

                                // 2. Wait for single-finger long press without exceeding touchSlop
                                val touchSlop = viewConfiguration.touchSlop
                                val longPressMs = viewConfiguration.longPressTimeoutMillis
                                val startMs = System.currentTimeMillis()
                                var longPressed = false
                                var canceledOrMoved = false

                                while (!canceledOrMoved) {
                                    val remaining = longPressMs - (System.currentTimeMillis() - startMs)
                                    if (remaining <= 0L) {
                                        longPressed = true
                                        break
                                    }
                                    val event = withTimeoutOrNull(remaining) { awaitPointerEvent() }
                                    if (event == null) {
                                        longPressed = true
                                        break
                                    }
                                    if (event.changes.count { it.pressed } != 1) {
                                        canceledOrMoved = true
                                        break
                                    }
                                    val ch = event.changes.first()
                                    if (!ch.pressed || (ch.position - down.position).getDistance() > touchSlop) {
                                        canceledOrMoved = true
                                        break
                                    }
                                }

                                if (longPressed) {
                                    if (currentBoxes.isNotEmpty()) {
                                        val activeBoxes = currentBoxes
                                        val nx = (down.position.x / cardSize.width).coerceIn(0f, 1f)
                                        val ny = (down.position.y / cardSize.height).coerceIn(0f, 1f)
                                        val hitIdx = findNearestPdfCharIndex(activeBoxes, nx, ny, maxNormalizedDist = 0.08f)
                                        if (hitIdx >= 0) {
                                            onDragHandleStateChanged(true)
                                            haptics.tap()
                                            val (wordStart, wordEnd) = expandWordBounds(activeBoxes, hitIdx)
                                            val anchorIdx = wordStart
                                            onUpdateSelection(PdfTextSelection(pageIndex, wordStart, wordEnd))
                                            try {
                                                while (true) {
                                                    val event = awaitPointerEvent()
                                                    val ch = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                                                    if (ch == null || !ch.pressed) break
                                                    ch.consume()
                                                    val dnx = (ch.position.x / cardSize.width).coerceIn(0f, 1f)
                                                    val dny = (ch.position.y / cardSize.height).coerceIn(0f, 1f)
                                                    val dHit = findNearestPdfCharIndex(activeBoxes, dnx, dny)
                                                    if (dHit >= 0) {
                                                        onUpdateSelection(
                                                            PdfTextSelection(
                                                                pageIndex = pageIndex,
                                                                startIndex = minOf(anchorIdx, dHit),
                                                                endIndex = maxOf(anchorIdx, dHit)
                                                            )
                                                        )
                                                    }
                                                }
                                            } finally {
                                                onDragHandleStateChanged(false)
                                            }
                                        } else {
                                            onNoTextFeedback()
                                        }
                                    } else {
                                        pendingLongPress = down.position to down.id
                                    }
                                }
                            }

                            val pending = pendingLongPress
                            if (pending != null) {
                                val (pressPos, pointerId) = pending
                                val activeBoxes = onEnsureTextBoxesLoaded()
                                if (activeBoxes.isEmpty()) {
                                    onNoTextFeedback()
                                } else {
                                    val nx = (pressPos.x / cardSize.width).coerceIn(0f, 1f)
                                    val ny = (pressPos.y / cardSize.height).coerceIn(0f, 1f)
                                    val hitIdx = findNearestPdfCharIndex(activeBoxes, nx, ny, maxNormalizedDist = 0.08f)
                                    if (hitIdx >= 0) {
                                        onDragHandleStateChanged(true)
                                        haptics.tap()
                                        val (wordStart, wordEnd) = expandWordBounds(activeBoxes, hitIdx)
                                        val anchorIdx = wordStart
                                        onUpdateSelection(PdfTextSelection(pageIndex, wordStart, wordEnd))
                                        try {
                                            awaitPointerEventScope {
                                                while (true) {
                                                    val event = awaitPointerEvent()
                                                    val ch = event.changes.firstOrNull { it.id == pointerId } ?: event.changes.firstOrNull()
                                                    if (ch == null || !ch.pressed) break
                                                    ch.consume()
                                                    val dnx = (ch.position.x / cardSize.width).coerceIn(0f, 1f)
                                                    val dny = (ch.position.y / cardSize.height).coerceIn(0f, 1f)
                                                    val dHit = findNearestPdfCharIndex(activeBoxes, dnx, dny)
                                                    if (dHit >= 0) {
                                                        onUpdateSelection(
                                                            PdfTextSelection(
                                                                pageIndex = pageIndex,
                                                                startIndex = minOf(anchorIdx, dHit),
                                                                endIndex = maxOf(anchorIdx, dHit)
                                                            )
                                                        )
                                                    }
                                                }
                                            }
                                        } finally {
                                            onDragHandleStateChanged(false)
                                        }
                                    } else {
                                        onNoTextFeedback()
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Modifier
                }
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

        // Interactive text selection highlight + draggable handles overlay
        val hasHighlight = (selection != null || isWholeDocHighlighted) && charBoxes.isNotEmpty()
        if (hasHighlight) {
            val highlightColor = colors.accent.copy(alpha = 0.36f)
            val handleColor = colors.accent
            val minIdx = if (isWholeDocHighlighted) 0 else minOf(selection!!.startIndex, selection.endIndex).coerceIn(0, charBoxes.lastIndex)
            val maxIdx = if (isWholeDocHighlighted) charBoxes.lastIndex else maxOf(selection!!.startIndex, selection.endIndex).coerceIn(minIdx, charBoxes.lastIndex)

            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                // Group contiguous selected boxes on the same line into merged highlight rects
                var lineLeft = -1f
                var lineTop = 0f
                var lineRight = 0f
                var lineBottom = 0f

                fun flushLineRect() {
                    if (lineLeft >= 0f && lineRight > lineLeft && lineBottom > lineTop) {
                        drawRoundRect(
                            color = highlightColor,
                            topLeft = Offset(lineLeft * w, lineTop * h),
                            size = Size((lineRight - lineLeft) * w, (lineBottom - lineTop) * h),
                            cornerRadius = CornerRadius(3f / zoomScale.coerceAtLeast(1f))
                        )
                    }
                    lineLeft = -1f
                }

                for (i in minIdx..maxIdx) {
                    val box = charBoxes[i]
                    if (box.text == "\n") {
                        flushLineRect()
                        continue
                    }
                    if (box.right <= box.left || box.bottom <= box.top) continue
                    if (lineLeft < 0f) {
                        lineLeft = box.left
                        lineTop = box.top
                        lineRight = box.right
                        lineBottom = box.bottom
                    } else if (abs(box.top - lineTop) < 0.018f && box.left >= lineLeft - 0.02f) {
                        lineLeft = minOf(lineLeft, box.left)
                        lineTop = minOf(lineTop, box.top)
                        lineRight = maxOf(lineRight, box.right)
                        lineBottom = maxOf(lineBottom, box.bottom)
                    } else {
                        flushLineRect()
                        lineLeft = box.left
                        lineTop = box.top
                        lineRight = box.right
                        lineBottom = box.bottom
                    }
                }
                flushLineRect()

                if (selection != null && !isWholeDocHighlighted) {
                    val invScale = 1f / zoomScale.coerceAtLeast(1f)
                    val strokeW = (2.2.dp.toPx() * invScale).coerceAtLeast(1.2f)
                    val knobRadius = (6.5.dp.toPx() * invScale).coerceAtLeast(4f)

                    val startBox = charBoxes[minIdx]
                    val sx = startBox.left * w
                    val sTop = startBox.top * h
                    val sBot = startBox.bottom * h
                    drawLine(
                        color = handleColor,
                        start = Offset(sx, sTop),
                        end = Offset(sx, sBot + knobRadius),
                        strokeWidth = strokeW
                    )
                    drawCircle(
                        color = handleColor,
                        radius = knobRadius,
                        center = Offset(sx - knobRadius * 0.45f, sBot + knobRadius)
                    )

                    val endBox = charBoxes[maxIdx]
                    val ex = endBox.right * w
                    val eTop = endBox.top * h
                    val eBot = endBox.bottom * h
                    drawLine(
                        color = handleColor,
                        start = Offset(ex, eTop),
                        end = Offset(ex, eBot + knobRadius),
                        strokeWidth = strokeW
                    )
                    drawCircle(
                        color = handleColor,
                        radius = knobRadius,
                        center = Offset(ex + knobRadius * 0.45f, eBot + knobRadius)
                    )
                }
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
    isPdf: Boolean,
    onBack: () -> Unit,
    onResetZoom: () -> Unit,
    onToggleInvert: () -> Unit,
    onToggleBookmark: () -> Unit,
    onOpenPagesGrid: () -> Unit,
    onOpenExport: () -> Unit,
    onOpenSearch: () -> Unit = {},
    onOpenPdfTools: () -> Unit = {},
    searchOpen: Boolean = false,
    searchQuery: String = "",
    onSearchQueryChange: (String) -> Unit = {},
    searchMatchCount: Int = 0,
    activeSearchIdx: Int = 0,
    isSearching: Boolean = false,
    onPrevMatch: () -> Unit = {},
    onNextMatch: () -> Unit = {}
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

            if (isPdf) {
                IconButton(onClick = onOpenSearch) {
                    Icon(
                        imageVector = if (searchOpen) Icons.Filled.SearchOff else Icons.Outlined.Search,
                        contentDescription = "Search in PDF",
                        tint = if (searchOpen) colors.accent else colors.text
                    )
                }
                IconButton(onClick = onOpenPdfTools) {
                    Icon(
                        imageVector = Icons.Outlined.Build,
                        contentDescription = "PDF Tools",
                        tint = colors.text
                    )
                }
                IconButton(onClick = onOpenExport) {
                    Icon(
                        imageVector = Icons.Outlined.IosShare,
                        contentDescription = "Export / Save As",
                        tint = colors.text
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

        AnimatedVisibility(visible = searchOpen && isPdf) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = { Text("Find text in PDF…", fontSize = 13.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    trailingIcon = {
                        if (isSearching) {
                            ExpressiveCircularLoader(size = 16.dp, strokeWidth = 2.dp, color = colors.accent)
                        } else if (searchQuery.isNotEmpty()) {
                            Text(
                                text = if (searchMatchCount == 0) "0/0" else "${activeSearchIdx + 1}/$searchMatchCount",
                                fontSize = 11.5.sp,
                                color = colors.muted,
                                modifier = Modifier.padding(end = 8.dp)
                            )
                        }
                    }
                )
                IconButton(onClick = onPrevMatch, enabled = searchMatchCount > 0) {
                    Icon(Icons.Outlined.KeyboardArrowUp, contentDescription = "Previous match", tint = colors.text)
                }
                IconButton(onClick = onNextMatch, enabled = searchMatchCount > 0) {
                    Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = "Next match", tint = colors.text)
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
            val ext = remember(fileName) { fileName.substringAfterLast('.', "").lowercase(Locale.getDefault()) }
            val errorIcon = when (ext) {
                "pptx", "pptm", "ppt", "ppsx", "pps", "odp" -> Icons.Outlined.Slideshow
                "docx", "doc" -> Icons.Outlined.Description
                else -> Icons.Outlined.PictureAsPdf
            }
            val errorTitle = when (ext) {
                "pptx", "pptm", "ppt", "ppsx", "pps", "odp" -> stringResource(R.string.post_doc_presentation_error)
                "docx", "doc" -> stringResource(R.string.post_doc_document_error)
                else -> stringResource(R.string.doc_cant_open)
            }
            OrionTonalIcon(
                icon = errorIcon,
                accent = ExpressiveTokens.OrionRose,
                size = 72.dp,
                shape = OrionShapes.Cookie9Shape
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = errorTitle,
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

private tailrec fun Context.findPrintActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findPrintActivity()
    else -> null
}

private fun printPdfDocument(
    context: Context,
    pdfFile: File?,
    jobName: String,
    onError: (String) -> Unit
) {
    if (pdfFile == null || !pdfFile.exists() || !pdfFile.canRead()) {
        onError("Unable to access PDF for printing.")
        return
    }
    val hostContext = context.findPrintActivity() ?: context
    val printManager = hostContext.getSystemService(Context.PRINT_SERVICE) as? PrintManager
    if (printManager == null) {
        onError("Print service is unavailable on this device.")
        return
    }
    try {
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes?,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback?,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback?.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder(jobName)
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .build()
                callback?.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>?,
                destination: ParcelFileDescriptor?,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback?
            ) {
                if (destination == null) {
                    callback?.onWriteFailed("Invalid print destination")
                    return
                }
                kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
                    try {
                        pdfFile.inputStream().use { input ->
                            android.os.ParcelFileDescriptor.AutoCloseOutputStream(destination).use { output ->
                                val buffer = ByteArray(64 * 1024)
                                while (true) {
                                    if (cancellationSignal?.isCanceled == true) {
                                        callback?.onWriteCancelled()
                                        return@launch
                                    }
                                    val read = input.read(buffer)
                                    if (read <= 0) break
                                    output.write(buffer, 0, read)
                                }
                                output.flush()
                            }
                        }
                        callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                    } catch (e: Exception) {
                        callback?.onWriteFailed(e.localizedMessage ?: "Failed to write PDF print output")
                    } finally {
                        try {
                            destination.close()
                        } catch (_: Exception) {}
                    }
                }
            }
        }
        printManager.print(jobName, adapter, PrintAttributes.Builder().build())
    } catch (e: Exception) {
        onError("Unable to start print dialog: ${e.localizedMessage ?: "Error"}")
    }
}

private fun printRenderedDocument(
    context: Context,
    renderer: DocumentRenderer?,
    jobName: String,
    onError: (String) -> Unit
) {
    if (renderer == null || renderer.pageCount <= 0) {
        onError("No pages available to print.")
        return
    }
    val hostContext = context.findPrintActivity() ?: context
    val printManager = hostContext.getSystemService(Context.PRINT_SERVICE) as? PrintManager
    if (printManager == null) {
        onError("Print service is unavailable on this device.")
        return
    }
    try {
        val totalPages = renderer.pageCount
        val adapter = object : PrintDocumentAdapter() {
            private var currentAttributes: PrintAttributes? = null

            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes?,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback?,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback?.onLayoutCancelled()
                    return
                }
                currentAttributes = newAttributes
                val info = PrintDocumentInfo.Builder(jobName)
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(totalPages)
                    .build()
                callback?.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>?,
                destination: ParcelFileDescriptor?,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback?
            ) {
                if (destination == null) {
                    callback?.onWriteFailed("Invalid print destination")
                    return
                }
                val attrs = currentAttributes ?: PrintAttributes.Builder()
                    .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                    .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                    .build()
                kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
                    var printedDoc: android.print.pdf.PrintedPdfDocument? = null
                    try {
                        printedDoc = android.print.pdf.PrintedPdfDocument(hostContext, attrs)
                        for (i in 0 until totalPages) {
                            if (cancellationSignal?.isCanceled == true) {
                                callback?.onWriteCancelled()
                                return@launch
                            }
                            val pageBitmap = renderer.renderPage(i, 1280) ?: continue
                            val page = printedDoc.startPage(i)
                            val canvas = page.canvas
                            val cw = canvas.width.toFloat()
                            val ch = canvas.height.toFloat()
                            val scale = minOf(cw / pageBitmap.width.toFloat(), ch / pageBitmap.height.toFloat())
                            val drawW = pageBitmap.width * scale
                            val drawH = pageBitmap.height * scale
                            val left = (cw - drawW) / 2f
                            val top = (ch - drawH) / 2f
                            val destRect = android.graphics.RectF(left, top, left + drawW, top + drawH)
                            canvas.drawBitmap(pageBitmap, null, destRect, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
                            printedDoc.finishPage(page)
                        }
                        android.os.ParcelFileDescriptor.AutoCloseOutputStream(destination).use { out ->
                            printedDoc.writeTo(out)
                            out.flush()
                        }
                        callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                    } catch (e: Exception) {
                        callback?.onWriteFailed(e.localizedMessage ?: "Failed to print document")
                    } finally {
                        try { printedDoc?.close() } catch (_: Exception) {}
                        try { destination.close() } catch (_: Exception) {}
                    }
                }
            }
        }
        printManager.print(jobName, adapter, PrintAttributes.Builder().build())
    } catch (e: Exception) {
        onError("Unable to start print dialog: ${e.localizedMessage ?: "Error"}")
    }
}

@Composable
private fun ExpressiveDocBottomSheet(
    fileItem: FileItem,
    currentPage: Int,
    pageCount: Int,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onExportClick: () -> Unit,
    onPrintClick: () -> Unit,
    onCopyAllTextClick: (() -> Unit)?,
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
                        val mimeType = getMimeTypeForFile(fileItem.name)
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
                    label = if (isFav) stringResource(R.string.post_unfavorite) else stringResource(R.string.favorite_action),
                    isHighlight = isFav,
                    onClick = { onAction(AppAction.TogglePin(fileItem.path)) }
                )

                if (ext == "pdf") {
                    DocActionCard(
                        icon = Icons.Outlined.IosShare,
                        label = stringResource(R.string.post_export),
                        onClick = onExportClick
                    )
                }

                if (ext == "pdf" || ext in setOf("pptx", "pptm", "ppt", "ppsx", "pps", "odp", "docx")) {
                    DocActionCard(
                        icon = Icons.Outlined.Print,
                        label = stringResource(R.string.doc_print),
                        onClick = onPrintClick
                    )
                }

                if (onCopyAllTextClick != null) {
                    DocActionCard(
                        icon = Icons.Outlined.Notes,
                        label = stringResource(R.string.post_copy_text),
                        onClick = onCopyAllTextClick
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

private fun findNearestPdfCharIndex(
    boxes: List<PdfCharBox>,
    normX: Float,
    normY: Float,
    maxNormalizedDist: Float = Float.MAX_VALUE
): Int {
    var bestIdx = -1
    var bestScore = Float.MAX_VALUE
    for (i in boxes.indices) {
        val box = boxes[i]
        if (box.isWhitespaceOnly && box.right <= box.left) continue
        val dx = when {
            normX < box.left -> box.left - normX
            normX > box.right -> normX - box.right
            else -> 0f
        }
        val dy = when {
            normY < box.top -> box.top - normY
            normY > box.bottom -> normY - box.bottom
            else -> 0f
        }
        val score = dy * 3.5f + dx
        if (score < bestScore) {
            bestScore = score
            bestIdx = i
        }
    }
    if (bestIdx >= 0 && maxNormalizedDist < Float.MAX_VALUE) {
        val chosen = boxes[bestIdx]
        val dx = when {
            normX < chosen.left -> chosen.left - normX
            normX > chosen.right -> normX - chosen.right
            else -> 0f
        }
        val dy = when {
            normY < chosen.top -> chosen.top - normY
            normY > chosen.bottom -> normY - chosen.bottom
            else -> 0f
        }
        if (hypot(dx, dy) > maxNormalizedDist) return -1
    }
    return bestIdx
}

private fun expandWordBounds(boxes: List<PdfCharBox>, centerIdx: Int): Pair<Int, Int> {
    if (centerIdx !in boxes.indices) return 0 to 0
    if (boxes[centerIdx].isWhitespaceOnly) return centerIdx to centerIdx
    var start = centerIdx
    while (start > 0 && !boxes[start - 1].isWhitespaceOnly) {
        start--
    }
    var end = centerIdx
    while (end < boxes.lastIndex && !boxes[end + 1].isWhitespaceOnly) {
        end++
    }
    return start to end
}

@Composable
private fun PdfSelectionToolbar(
    selectedText: String,
    pageCount: Int,
    isWholePageSelected: Boolean,
    isWholeDocSelected: Boolean,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onSelectAllPage: () -> Unit,
    onSelectAllDocument: () -> Unit,
    onExportTxt: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = ExpressiveTheme.colors
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = colors.container.copy(alpha = 0.97f),
        shadowElevation = 10.dp,
        border = androidx.compose.foundation.BorderStroke(1.dp, colors.line.copy(alpha = colors.lineAlpha * 1.4f))
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            SelectionToolbarAction(
                icon = Icons.Outlined.ContentCopy,
                label = "Copy",
                onClick = onCopy
            )
            SelectionToolbarAction(
                icon = Icons.Outlined.Share,
                label = "Share",
                onClick = onShare
            )
            if (!isWholePageSelected && !isWholeDocSelected) {
                SelectionToolbarAction(
                    icon = Icons.Outlined.SelectAll,
                    label = "Select All",
                    onClick = onSelectAllPage
                )
            } else if (pageCount > 1 && !isWholeDocSelected) {
                SelectionToolbarAction(
                    icon = Icons.Outlined.SelectAll,
                    label = "All Pages",
                    onClick = onSelectAllDocument
                )
            }
            SelectionToolbarAction(
                icon = Icons.Outlined.Description,
                label = "Export .txt",
                onClick = onExportTxt
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Clear selection",
                    tint = colors.muted,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun SelectionToolbarAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    val colors = ExpressiveTheme.colors
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = colors.accent,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = label,
            fontFamily = LocalAppFont.current,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.text,
            maxLines = 1
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExportSelectedTextSheet(
    selectedText: String,
    sourceFile: FileItem,
    onDismiss: () -> Unit,
    onFeedback: (String) -> Unit
) {
    val colors = ExpressiveTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val defaultName = remember(sourceFile.name) {
        val base = sourceFile.name.substringBeforeLast('.').ifBlank { "document" }
        "${base}_selection.txt"
    }
    var fileName by remember(defaultName) { mutableStateOf(defaultName) }
    var showFolderPicker by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }

    fun saveToDestination(dest: ExportDestination) {
        isSaving = true
        scope.launch {
            val res = ExportUtils.exportPlainTextSnippet(
                context = context,
                text = selectedText,
                suggestedFileName = fileName.ifBlank { defaultName },
                destination = dest
            )
            isSaving = false
            res.onSuccess { batch ->
                if (dest is ExportDestination.ShareOnly) {
                    ExportUtils.launchShareIntent(
                        context = context,
                        uris = batch.shareUris,
                        mimeType = "text/plain",
                        chooserTitle = "Share text file"
                    )
                }
                onFeedback(batch.message)
                onDismiss()
            }.onFailure { err ->
                onFeedback(err.localizedMessage ?: "Failed to save text.")
            }
        }
    }

    val safTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri: Uri? ->
        if (treeUri != null) {
            saveToDestination(ExportDestination.SafTree(treeUri))
        }
    }

    if (showFolderPicker) {
        val initialDir = File(sourceFile.path).parentFile?.takeIf { it.exists() && it.canRead() }?.absolutePath
            ?: Environment.getExternalStorageDirectory().absolutePath
        FolderPickerDialog(
            initialPath = initialDir,
            onDismiss = { showFolderPicker = false },
            onFolderSelected = { chosen ->
                showFolderPicker = false
                saveToDestination(ExportDestination.LocalFolder(chosen))
            },
            confirmLabel = "Save here"
        )
    }

    ModalBottomSheet(
        onDismissRequest = { if (!isSaving) onDismiss() },
        dragHandle = null,
        containerColor = colors.container,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp)
                .padding(top = 14.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Export Selection as .txt",
                fontFamily = LocalAppFont.current,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.text
            )
            Text(
                text = "${selectedText.length} characters selected",
                fontFamily = LocalAppFont.current,
                fontSize = 12.sp,
                color = colors.muted
            )
            OutlinedTextField(
                value = fileName,
                onValueChange = { fileName = it },
                label = { Text("Filename") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { showFolderPicker = true },
                    enabled = !isSaving,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.ink),
                    modifier = Modifier.weight(1f).height(46.dp)
                ) {
                    Text("Save to Folder", fontFamily = LocalAppFont.current, fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = { saveToDestination(ExportDestination.ShareOnly) },
                    enabled = !isSaving,
                    shape = CircleShape,
                    modifier = Modifier.weight(1f).height(46.dp)
                ) {
                    Text("Share .txt", fontFamily = LocalAppFont.current, fontWeight = FontWeight.SemiBold)
                }
            }
            OutlinedButton(
                onClick = { safTreeLauncher.launch(null) },
                enabled = !isSaving,
                shape = CircleShape,
                modifier = Modifier.fillMaxWidth().height(42.dp)
            ) {
                Text("Choose via System Picker (SAF / SD Card)", fontFamily = LocalAppFont.current)
            }
        }
    }
}
