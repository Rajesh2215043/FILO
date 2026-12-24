package com.filo.filemanager.ui

import android.content.Context
import android.content.Intent
import android.media.ExifInterface
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.filo.filemanager.AppAction
import com.filo.filemanager.FileItem
import com.filo.filemanager.R
import com.filo.filemanager.cast.FiloCastButton
import com.filo.filemanager.cast.FiloCastManager
import com.filo.filemanager.cast.FiloCastStatusBanner
import com.filo.filemanager.haptics.LocalHaptics
import com.filo.filemanager.ui.expressive.ExpressiveConfirmationSheet
import com.filo.filemanager.ui.expressive.ExpressiveTheme
import com.filo.filemanager.ui.expressive.ExpressiveTokens
import com.filo.filemanager.ui.expressive.LocalReducedMotion
import com.filo.filemanager.ui.expressive.OrionShapes
import com.filo.filemanager.ui.expressive.OrionTonalIcon
import com.filo.filemanager.ui.expressive.orionSpringClick
import com.filo.filemanager.ui.theme.LocalAppFont
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageViewerScreen(
    files: List<FileItem>,
    initialIndex: Int,
    cornerRoundness: Float = 0.5f,
    onAction: (AppAction) -> Unit,
    onClose: () -> Unit,
    onDeleteClick: (FileItem) -> Unit,
    onNavigateToFolder: (String) -> Unit
) {
    val colors = ExpressiveTheme.colors
    val haptics = LocalHaptics.current
    val reduced = LocalReducedMotion.current
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val castState by FiloCastManager.castState.collectAsState()

    val safeInitial = initialIndex.coerceIn(0, (files.size - 1).coerceAtLeast(0))
    val pagerState = rememberPagerState(
        initialPage = safeInitial,
        pageCount = { files.size }
    )
    var showControls by remember { mutableStateOf(true) }
    var showInfoSheet by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }
    var showEditorSheet by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var dismissDragProgress by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(files) {
        if (files.isEmpty()) onClose()
    }

    val filmstripState = rememberLazyListState()
    LaunchedEffect(pagerState.currentPage, files.size) {
        if (files.size > 1 && pagerState.currentPage in files.indices) {
            filmstripState.animateScrollToItem((pagerState.currentPage - 2).coerceAtLeast(0))
        }
    }

    BackHandler {
        when {
            showDeleteConfirm -> showDeleteConfirm = false
            showExportSheet -> showExportSheet = false
            showInfoSheet -> showInfoSheet = false
            !showControls -> showControls = true
            else -> onClose()
        }
    }

    val currentFile = files.getOrNull(pagerState.currentPage)

    LaunchedEffect(castState.isConnected, currentFile?.path) {
        if (castState.isConnected && currentFile != null) {
            FiloCastManager.castImage(context, currentFile)
        }
    }

    LaunchedEffect(castState.errorMessage) {
        val msg = castState.errorMessage
        if (!msg.isNullOrBlank()) {
            onAction(AppAction.ShowToast(msg))
        }
    }

    if (showDeleteConfirm && currentFile != null) {
        ExpressiveConfirmationSheet(
            title = stringResource(R.string.img_delete_title, currentFile.name),
            subtitle = stringResource(R.string.delete_warning_undone),
            confirmLabel = stringResource(R.string.delete_action),
            cancelLabel = stringResource(R.string.cancel),
            onConfirm = {
                haptics.delete()
                showDeleteConfirm = false
                onDeleteClick(currentFile)
            },
            onDismissRequest = {
                haptics.tap()
                showDeleteConfirm = false
            }
        )
    }

    val backdropAlpha = (1f - dismissDragProgress * 0.55f).coerceIn(0.3f, 1f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF09090C).copy(alpha = backdropAlpha))
    ) {
        // Full-bleed edge-to-edge swipeable gallery pager
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            pageSpacing = 14.dp,
            beyondViewportPageCount = 1
        ) { page ->
            val file = files.getOrNull(page)
            if (file != null) {
                AestheticZoomableImage(
                    file = file,
                    isCurrentPage = page == pagerState.currentPage,
                    onSingleTap = { showControls = !showControls },
                    onDismissDragProgress = { progress ->
                        dismissDragProgress = progress
                    },
                    onDismiss = onClose
                )
            }
        }

        // Top floating translucent header + Cast status
        AnimatedVisibility(
            visible = showControls && currentFile != null && dismissDragProgress < 0.08f,
            enter = if (reduced) fadeIn() else fadeIn(tween(180)) + slideInVertically(tween(200)) { -it / 2 },
            exit = if (reduced) fadeOut() else fadeOut(tween(150)) + slideOutVertically(tween(180)) { -it / 2 },
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            if (currentFile != null) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    AestheticImageTopBar(
                        file = currentFile,
                        currentIndex = pagerState.currentPage,
                        totalCount = files.size,
                        onBack = onClose,
                        onToggleFavorite = {
                            haptics.tap()
                            onAction(AppAction.TogglePin(currentFile.path))
                        },
                        onShowInfo = {
                            haptics.tap()
                            showInfoSheet = true
                        },
                        onExport = {
                            haptics.tap()
                            showExportSheet = true
                        },
                        onCastUnavailable = { msg ->
                            onAction(AppAction.ShowToast(msg))
                        }
                    )
                    FiloCastStatusBanner(
                        castState = castState,
                        onStopCasting = { FiloCastManager.stopCasting(context) },
                        onDismissError = { FiloCastManager.clearError() },
                        darkOverlay = true,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }
            }
        }

        // Bottom floating filmstrip + glass pill action dock
        AnimatedVisibility(
            visible = showControls && currentFile != null && dismissDragProgress < 0.08f,
            enter = if (reduced) fadeIn() else fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 2 },
            exit = if (reduced) fadeOut() else fadeOut(tween(150)) + slideOutVertically(tween(180)) { it / 2 },
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            if (currentFile != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f))
                            )
                        )
                        .navigationBarsPadding()
                        .padding(bottom = 14.dp, top = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (files.size > 1) {
                        LazyRow(
                            state = filmstripState,
                            contentPadding = PaddingValues(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp)
                        ) {
                            itemsIndexed(
                                items = files,
                                key = { idx, f -> "img_strip_${idx}_${f.id}" }
                            ) { idx, item ->
                                val selected = idx == pagerState.currentPage
                                val thumbSize by animateDpAsState(
                                    targetValue = if (selected) 48.dp else 38.dp,
                                    animationSpec = if (reduced) snap() else tween(180),
                                    label = "thumb_strip_size"
                                )
                                val thumbShape = RoundedCornerShape(if (selected) 12.dp else 9.dp)
                                Box(
                                    modifier = Modifier
                                        .size(thumbSize)
                                        .clip(thumbShape)
                                        .background(Color.White.copy(alpha = 0.08f))
                                        .then(
                                            if (selected) Modifier.border(2.dp, colors.accent, thumbShape)
                                            else Modifier.border(0.5.dp, Color.White.copy(alpha = 0.22f), thumbShape)
                                        )
                                        .clickable {
                                            haptics.tap()
                                            coroutineScope.launch {
                                                pagerState.animateScrollToPage(idx)
                                            }
                                        }
                                ) {
                                    AsyncImage(
                                        model = remember(item.path) {
                                            ImageRequest.Builder(context)
                                                .data(File(item.path))
                                                .size(120)
                                                .allowRgb565(true)
                                                .crossfade(false)
                                                .build()
                                        },
                                        contentDescription = item.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                        }
                    }

                    AestheticFloatingActionDock(
                        file = currentFile,
                        context = context,
                        onExportClick = {
                            haptics.tap()
                            showExportSheet = true
                        },
                        onEditClick = {
                            haptics.tap()
                            showEditorSheet = true
                        },
                        onDeleteClick = {
                            haptics.tap()
                            showDeleteConfirm = true
                        }
                    )
                }
            }
        }

        if (showExportSheet && currentFile != null) {
            ImageExportBottomSheet(
                files = listOf(currentFile),
                onDismiss = { showExportSheet = false },
                onFeedback = { msg -> onAction(AppAction.ShowToast(msg)) }
            )
        }

        if (showEditorSheet && currentFile != null && currentFile.path.startsWith("/")) {
            ImageEditorBottomSheet(
                sourceFile = File(currentFile.path),
                onDismiss = { showEditorSheet = false },
                onSaved = {
                    onAction(AppAction.Reload)
                }
            )
        }

        // Modern EXIF & Details bottom sheet
        if (showInfoSheet && currentFile != null) {
            val exifData = remember(currentFile.path) { extractExifData(currentFile.path) }
            ModalBottomSheet(
                onDismissRequest = { showInfoSheet = false },
                containerColor = colors.container,
                dragHandle = { BottomSheetDefaults.DragHandle(color = colors.muted.copy(alpha = 0.4f)) }
            ) {
                AestheticImageDetailsSheetContent(
                    file = currentFile,
                    exifData = exifData,
                    onOpenExternal = {
                        showInfoSheet = false
                        openImageExternally(context, currentFile)
                    }
                )
            }
        }
    }
}

@Composable
private fun AestheticZoomableImage(
    file: FileItem,
    isCurrentPage: Boolean,
    onSingleTap: () -> Unit,
    onDismissDragProgress: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val dismissThresholdPx = with(density) { 145.dp.toPx() }

    var targetScale by remember(file.path) { mutableFloatStateOf(1f) }
    var offset by remember(file.path) { mutableStateOf(Offset.Zero) }
    var verticalDragY by remember(file.path) { mutableFloatStateOf(0f) }

    val animatedScale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
        label = "img_zoom_scale"
    )

    // Reset zoom smoothly if user swiped away to another page
    LaunchedEffect(isCurrentPage) {
        if (!isCurrentPage && targetScale > 1f) {
            targetScale = 1f
            offset = Offset.Zero
        }
    }

    val dragScale = if (verticalDragY > 0f && targetScale <= 1.02f) {
        (1f - (verticalDragY / (dismissThresholdPx * 3.5f))).coerceIn(0.84f, 1f)
    } else 1f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(file.path) {
                detectTapGestures(
                    onTap = { onSingleTap() },
                    onDoubleTap = {
                        if (targetScale > 1.05f) {
                            targetScale = 1f
                            offset = Offset.Zero
                        } else {
                            targetScale = 2.5f
                            offset = Offset.Zero
                        }
                    }
                )
            }
            .pointerInput(file.path) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var isDraggingToDismiss = false
                    var accumulatedY = 0f
                    var accumulatedX = 0f

                    do {
                        val event = awaitPointerEvent()
                        val pointerCount = event.changes.count { it.pressed }
                        val zoom = event.calculateZoom()
                        val pan = event.calculatePan()

                        if (pointerCount >= 2 || targetScale > 1.02f || zoom != 1f) {
                            isDraggingToDismiss = false
                            verticalDragY = 0f
                            onDismissDragProgress(0f)

                            val newScale = (targetScale * zoom).coerceIn(1f, 5f)
                            targetScale = newScale

                            if (newScale > 1.02f) {
                                val maxPanX = (newScale - 1f) * size.width.toFloat() / 2f
                                val maxPanY = (newScale - 1f) * size.height.toFloat() / 2f
                                offset = Offset(
                                    x = (offset.x + pan.x).coerceIn(-maxPanX, maxPanX),
                                    y = (offset.y + pan.y).coerceIn(-maxPanY, maxPanY)
                                )
                                event.changes.forEach {
                                    if (it.positionChanged()) it.consume()
                                }
                            } else {
                                offset = Offset.Zero
                            }
                        } else if (pointerCount == 1) {
                            accumulatedX += pan.x
                            accumulatedY += pan.y
                            if (!isDraggingToDismiss && accumulatedY > 28f && accumulatedY > abs(accumulatedX) * 1.45f) {
                                isDraggingToDismiss = true
                            }
                            if (isDraggingToDismiss) {
                                verticalDragY = (verticalDragY + pan.y).coerceAtLeast(0f)
                                onDismissDragProgress((verticalDragY / dismissThresholdPx).coerceIn(0f, 1f))
                                event.changes.forEach {
                                    if (it.positionChanged()) it.consume()
                                }
                            }
                        }
                    } while (event.changes.any { it.pressed })

                    if (isDraggingToDismiss) {
                        if (verticalDragY >= dismissThresholdPx) {
                            onDismissDragProgress(0f)
                            onDismiss()
                        } else {
                            verticalDragY = 0f
                            onDismissDragProgress(0f)
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        val model = remember(file.path, file.thumbnailLink) {
            when {
                file.path.isNotEmpty() -> File(file.path)
                file.thumbnailLink != null -> file.thumbnailLink
                else -> null
            }
        }
        val effectiveScale = animatedScale * dragScale
        AsyncImage(
            model = remember(model) {
                ImageRequest.Builder(context)
                    .data(model)
                    .crossfade(false)
                    .build()
            },
            contentDescription = file.name,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = effectiveScale
                    scaleY = effectiveScale
                    translationX = offset.x
                    translationY = offset.y + verticalDragY
                }
        )
    }
}

@Composable
private fun AestheticImageTopBar(
    file: FileItem,
    currentIndex: Int,
    totalCount: Int,
    onBack: () -> Unit,
    onToggleFavorite: () -> Unit,
    onShowInfo: () -> Unit,
    onExport: () -> Unit,
    onCastUnavailable: (String) -> Unit
) {
    val colors = ExpressiveTheme.colors
    val sizeFormatted = remember(file.path, file.sizeBytes) {
        formatSize(File(file.path).length().takeIf { it > 0L } ?: file.sizeBytes)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent)
                )
            )
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .orionSpringClick(CircleShape) { onBack() }
                .background(Color.White.copy(alpha = 0.14f), CircleShape)
                .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.common_back),
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp)
        ) {
            Text(
                text = file.name,
                fontFamily = LocalAppFont.current,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(1.dp))
            Text(
                text = stringResource(R.string.img_of_count, currentIndex + 1, totalCount, sizeFormatted),
                fontFamily = LocalAppFont.current,
                fontSize = 12.sp,
                color = Color.White.copy(alpha = 0.72f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Box(
            modifier = Modifier
                .size(40.dp)
                .background(Color.White.copy(alpha = 0.14f), CircleShape)
                .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            FiloCastButton(
                tint = Color.White,
                onUnavailableClick = onCastUnavailable,
                modifier = Modifier.size(36.dp)
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        Box(
            modifier = Modifier
                .size(40.dp)
                .orionSpringClick(CircleShape) { onExport() }
                .background(Color.White.copy(alpha = 0.14f), CircleShape)
                .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.IosShare,
                contentDescription = "Export / Save As",
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        val isFav = file.isPinned
        Box(
            modifier = Modifier
                .size(40.dp)
                .orionSpringClick(CircleShape) { onToggleFavorite() }
                .background(
                    if (isFav) colors.accent else Color.White.copy(alpha = 0.14f),
                    CircleShape
                )
                .border(
                    1.dp,
                    if (isFav) colors.accent else Color.White.copy(alpha = 0.16f),
                    CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isFav) Icons.Filled.Star else Icons.Outlined.StarBorder,
                contentDescription = if (isFav) "Unfavorite" else "Favorite",
                tint = if (isFav) colors.ink else Color.White,
                modifier = Modifier.size(20.dp)
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        Box(
            modifier = Modifier
                .size(40.dp)
                .orionSpringClick(CircleShape) { onShowInfo() }
                .background(Color.White.copy(alpha = 0.14f), CircleShape)
                .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = stringResource(R.string.details_title),
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun AestheticFloatingActionDock(
    file: FileItem,
    context: Context,
    onExportClick: () -> Unit,
    onEditClick: () -> Unit = {},
    onDeleteClick: () -> Unit
) {
    val haptics = LocalHaptics.current

    Surface(
        shape = RoundedCornerShape(28.dp),
        color = Color(0xFF16161B).copy(alpha = 0.88f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            DockActionButton(
                icon = Icons.Outlined.Share,
                label = stringResource(R.string.share),
                onClick = {
                    haptics.tap()
                    try {
                        val uri = androidx.core.content.FileProvider.getUriForFile(
                            context,
                            "${context.packageName}.fileprovider",
                            File(file.path)
                        )
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "image/*"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(intent, "Share Image"))
                    } catch (_: Exception) {}
                }
            )

            DockActionButton(
                icon = Icons.Outlined.IosShare,
                label = "Export",
                onClick = onExportClick
            )

            DockActionButton(
                icon = Icons.Outlined.Edit,
                label = stringResource(R.string.edit_action),
                onClick = {
                    haptics.tap()
                    if (file.path.startsWith("/")) {
                        onEditClick()
                    } else {
                        try {
                            val uri = androidx.core.content.FileProvider.getUriForFile(
                                context,
                                "${context.packageName}.fileprovider",
                                File(file.path)
                            )
                            val intent = Intent(Intent.ACTION_EDIT).apply {
                                setDataAndType(uri, "image/*")
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(intent, "Edit Image"))
                        } catch (_: Exception) {}
                    }
                }
            )

            DockActionButton(
                icon = Icons.Outlined.Wallpaper,
                label = stringResource(R.string.img_set_as),
                onClick = {
                    haptics.tap()
                    try {
                        val uri = androidx.core.content.FileProvider.getUriForFile(
                            context,
                            "${context.packageName}.fileprovider",
                            File(file.path)
                        )
                        val intent = Intent(Intent.ACTION_ATTACH_DATA).apply {
                            setDataAndType(uri, "image/*")
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            putExtra("mimeType", "image/*")
                        }
                        context.startActivity(Intent.createChooser(intent, context.getString(R.string.img_set_as)))
                    } catch (_: Exception) {}
                }
            )

            DockActionButton(
                icon = Icons.AutoMirrored.Outlined.OpenInNew,
                label = stringResource(R.string.open_action),
                onClick = {
                    haptics.tap()
                    openImageExternally(context, file)
                }
            )

            DockActionButton(
                icon = Icons.Outlined.Delete,
                label = stringResource(R.string.delete_label),
                tint = ExpressiveTokens.OrionRose,
                onClick = onDeleteClick
            )
        }
    }
}

@Composable
private fun DockActionButton(
    icon: ImageVector,
    label: String,
    tint: Color = Color.White,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(21.dp)
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            fontFamily = LocalAppFont.current,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = tint.copy(alpha = 0.92f),
            maxLines = 1
        )
    }
}

@Composable
private fun AestheticImageDetailsSheetContent(
    file: FileItem,
    exifData: ExifData,
    onOpenExternal: () -> Unit
) {
    val colors = ExpressiveTheme.colors
    val modifiedFormatted = remember(file.lastModified) {
        SimpleDateFormat("MMM dd, yyyy · h:mm a", Locale.getDefault()).format(Date(file.lastModified))
    }
    val ext = remember(file.name) { file.name.substringAfterLast('.', "—").uppercase() }
    val sizeFormatted = remember(file.path, file.sizeBytes) {
        formatSize(File(file.path).length().takeIf { it > 0L } ?: file.sizeBytes)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OrionTonalIcon(
                icon = Icons.Outlined.Image,
                accent = ExpressiveTokens.categorySemantic("images"),
                size = 44.dp,
                shape = OrionShapes.Cookie6Shape
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = file.name,
                    fontFamily = LocalAppFont.current,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(R.string.img_size_dim, sizeFormatted, exifData.dimensions ?: ext),
                    fontFamily = LocalAppFont.current,
                    fontSize = 12.5.sp,
                    color = colors.muted
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(colors.card)
                .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), RoundedCornerShape(20.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ExpressiveDetailItem(
                    label = stringResource(R.string.date_modified_label),
                    value = modifiedFormatted,
                    icon = Icons.Outlined.CalendarToday,
                    modifier = Modifier.weight(1f)
                )
                ExpressiveDetailItem(
                    label = stringResource(R.string.img_format),
                    value = ext,
                    icon = Icons.Outlined.Image,
                    modifier = Modifier.weight(0.6f)
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ExpressiveDetailItem(
                    label = stringResource(R.string.img_resolution),
                    value = exifData.dimensions ?: "—",
                    icon = Icons.Outlined.AspectRatio,
                    modifier = Modifier.weight(1f)
                )
                ExpressiveDetailItem(
                    label = stringResource(R.string.sort_size_label),
                    value = sizeFormatted,
                    icon = Icons.Outlined.Storage,
                    modifier = Modifier.weight(0.6f)
                )
            }
            if (exifData.source != null) {
                ExpressiveDetailItem(
                    label = stringResource(R.string.img_camera),
                    value = exifData.source,
                    icon = Icons.Outlined.CameraAlt,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (exifData.exposure != null) {
                ExpressiveDetailItem(
                    label = stringResource(R.string.img_exposure),
                    value = exifData.exposure,
                    icon = Icons.Outlined.Camera,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Text(
                text = file.path,
                fontFamily = LocalAppFont.current,
                fontSize = 11.5.sp,
                color = colors.muted.copy(alpha = 0.8f),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }

        Button(
            onClick = onOpenExternal,
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.accent,
                contentColor = colors.ink
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.img_open_in_gallery),
                fontFamily = LocalAppFont.current,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun ExpressiveDetailItem(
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
        Icon(icon, contentDescription = null, tint = colors.muted, modifier = Modifier.size(16.dp))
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

private fun openImageExternally(context: Context, file: FileItem) {
    try {
        val uri = androidx.core.content.FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            File(file.path)
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "image/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Open with"))
    } catch (_: Exception) {}
}

data class ExifData(
    val dimensions: String?,
    val source: String?,
    val exposure: String? = null
)

fun extractExifData(path: String): ExifData {
    return try {
        val exif = ExifInterface(path)
        val width = exif.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0)
        val length = exif.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0)
        val make = exif.getAttribute(ExifInterface.TAG_MAKE)
        val model = exif.getAttribute(ExifInterface.TAG_MODEL)
        val fNumber = exif.getAttribute(ExifInterface.TAG_F_NUMBER)
        val iso = exif.getAttribute(ExifInterface.TAG_ISO_SPEED_RATINGS)
        val focal = exif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH)

        val dims = if (width > 0 && length > 0) "${width} × ${length}" else null
        val source = if (make != null && model != null) "$make $model" else model ?: make
        val expParts = buildList {
            if (!fNumber.isNullOrBlank()) add("f/$fNumber")
            if (!iso.isNullOrBlank()) add("ISO $iso")
            if (!focal.isNullOrBlank()) add("${focal.substringBefore('/') }mm")
        }
        val exposure = if (expParts.isNotEmpty()) expParts.joinToString(" · ") else null
        ExifData(dims, source, exposure)
    } catch (_: Exception) {
        ExifData(null, null, null)
    }
}
