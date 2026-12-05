package com.filo.filemanager.ui.expressive

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import com.filo.filemanager.R
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Deselect
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.videoFrameMillis
import com.filo.filemanager.AppAction
import com.filo.filemanager.AppState
import com.filo.filemanager.FileItem
import com.filo.filemanager.ui.formatSize
import com.filo.filemanager.ui.getFolderAccent
import com.filo.filemanager.ui.theme.LocalAppFont
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun ExpressiveCategoryDetailScreen(
    categoryKey: String,
    state: AppState,
    onAction: (AppAction) -> Unit,
    onBack: () -> Unit,
    onTrashClick: () -> Unit,
    onFileClick: (FileItem) -> Unit,
    onFileMenuClick: (FileItem) -> Unit,
    modifier: Modifier = Modifier,
    files: List<FileItem>? = null
) {
    val colors = ExpressiveTheme.colors
    val context = LocalContext.current
    val categoryTitle = remember(categoryKey, context) { getCategoryTitle(categoryKey, context) }
    val supportsFolderBuckets = remember(categoryKey) {
        categoryKey.lowercase(Locale.getDefault()) in setOf(
            "image", "images",
            "video", "videos",
            "audio", "music",
            "doc", "docs", "documents"
        )
    }

    val rawFiles = files ?: state.files
    val smallPrepared = remember(rawFiles, supportsFolderBuckets) {
        if (rawFiles.size <= 150) {
            prepareCategoryDisplayData(rawFiles, includeFolders = supportsFolderBuckets)
        } else {
            null
        }
    }
    val largePrepared by produceState<CategoryDisplayData?>(
        initialValue = null,
        key1 = rawFiles,
        key2 = supportsFolderBuckets
    ) {
        if (rawFiles.size > 150) {
            value = null
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                prepareCategoryDisplayData(rawFiles, includeFolders = supportsFolderBuckets)
            }
        } else {
            value = null
        }
    }
    val prepared = smallPrepared ?: largePrepared ?: CategoryDisplayData(emptyList(), 0L, linkedMapOf(), emptyList())

    var selectedFolderPath by rememberSaveable(categoryKey) { mutableStateOf<String?>(null) }
    var showAllFolders by rememberSaveable(categoryKey) { mutableStateOf(false) }

    val selectedFolder = remember(selectedFolderPath, prepared.folders, supportsFolderBuckets) {
        if (!supportsFolderBuckets || selectedFolderPath == null) {
            null
        } else {
            prepared.folders.find { it.path == selectedFolderPath }
        }
    }
    LaunchedEffect(selectedFolderPath, prepared.folders) {
        if (selectedFolderPath != null && prepared.folders.isNotEmpty() && selectedFolder == null) {
            selectedFolderPath = null
        }
    }

    val smallFolderPrepared = remember(selectedFolder) {
        if (selectedFolder != null && selectedFolder.files.size <= 150) {
            prepareCategoryDisplayData(selectedFolder.files, includeFolders = false)
        } else {
            null
        }
    }
    val largeFolderPrepared by produceState<CategoryDisplayData?>(
        initialValue = null,
        key1 = selectedFolder
    ) {
        val bucket = selectedFolder
        if (bucket != null && bucket.files.size > 150) {
            value = null
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                prepareCategoryDisplayData(bucket.files, includeFolders = false)
            }
        } else {
            value = null
        }
    }
    val folderPrepared = smallFolderPrepared ?: largeFolderPrepared ?: CategoryDisplayData(emptyList(), 0L, linkedMapOf(), emptyList())

    val activeData = if (selectedFolder != null) folderPrepared else prepared
    val sortedFiles = activeData.sortedFiles
    val totalBytes = activeData.totalBytes
    val groupedByDate = activeData.groupedByDate
    val folderBuckets = if (supportsFolderBuckets && selectedFolder == null) prepared.folders else emptyList()

    val rootListState = rememberLazyListState()
    val folderListState = rememberLazyListState()
    val allFoldersListState = rememberLazyListState()
    LaunchedEffect(selectedFolderPath) {
        if (selectedFolderPath != null) {
            folderListState.scrollToItem(0)
        }
    }
    LaunchedEffect(showAllFolders) {
        if (showAllFolders) {
            allFoldersListState.scrollToItem(0)
        }
    }

    BackHandler(
        enabled = !state.isSelectionMode &&
            state.selectedFiles.isEmpty() &&
            (selectedFolder != null || showAllFolders)
    ) {
        if (selectedFolder != null) {
            selectedFolderPath = null
        } else if (showAllFolders) {
            showAllFolders = false
        }
    }

    val topTitle = selectedFolder?.name ?: if (showAllFolders) getCategoryFoldersTitle(categoryKey, context) else categoryTitle
    val subtitle = remember(selectedFolder, showAllFolders, folderBuckets.size, sortedFiles.size, totalBytes) {
        if (showAllFolders && selectedFolder == null) {
            val fStr = if (folderBuckets.size == 1) "1 folder" else "${folderBuckets.size} folders"
            val cStr = if (prepared.sortedFiles.size == 1) "1 file" else "${prepared.sortedFiles.size} files"
            "$fStr · $cStr"
        } else if (sortedFiles.isEmpty()) {
            "0 files"
        } else {
            val countStr = if (sortedFiles.size == 1) "1 file" else "${sortedFiles.size} files"
            "$countStr · ${formatSize(totalBytes)}"
        }
    }

    val columns = state.gridColumns.coerceIn(2, 4)

    Column(modifier = modifier.fillMaxSize()) {
        OrionTopBar(
            title = topTitle,
            subtitle = subtitle,
            onBack = {
                if (selectedFolder != null) {
                    selectedFolderPath = null
                } else if (showAllFolders) {
                    showAllFolders = false
                } else {
                    onBack()
                }
            },
            actions = {
                val allSelected = sortedFiles.isNotEmpty() && sortedFiles.all { state.selectedFiles.contains(it.id) }
                if (!showAllFolders || selectedFolder != null) {
                    OrionFilterIconButton(
                        icon = if (allSelected) Icons.Default.Deselect else Icons.Default.SelectAll,
                        contentDescription = if (allSelected) "Deselect all" else "Select all",
                        selected = allSelected,
                        onClick = {
                            if (allSelected) {
                                onAction(AppAction.SelectNone)
                            } else {
                                onAction(AppAction.SelectAll(sortedFiles.map { it.id }))
                            }
                        }
                    )
                    OrionFilterIconButton(
                        icon = if (state.isListMode) Icons.Default.GridView else Icons.AutoMirrored.Filled.ViewList,
                        contentDescription = if (state.isListMode) "Switch to grid view" else "Switch to list view",
                        onClick = { onAction(AppAction.ToggleViewMode) }
                    )
                }
                OrionSettingsAndTrashActions(
                    onSettingsClick = { onAction(AppAction.SetShowSettingsScreen(true)) },
                    onTrashClick = onTrashClick,
                    trashBadgeCount = state.trashFiles.size
                )
            }
        )

        val folderLoading = selectedFolder != null && selectedFolder.files.isNotEmpty() && sortedFiles.isEmpty()
        val rootLoading = selectedFolder == null && ((state.isLoading && files == null) || (rawFiles.isNotEmpty() && sortedFiles.isEmpty()))
        val showLoadingState = folderLoading || rootLoading
        var showCategorySkeleton by remember(categoryKey, selectedFolderPath) { mutableStateOf(false) }
        LaunchedEffect(showLoadingState, categoryKey, selectedFolderPath) {
            if (showLoadingState) {
                kotlinx.coroutines.delay(110L)
                showCategorySkeleton = true
            } else {
                showCategorySkeleton = false
            }
        }

        if (showLoadingState) {
            if (showCategorySkeleton) {
                OrionListSkeleton(rows = 7)
            }
        } else if (sortedFiles.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                OrionEmptyState(
                    icon = fileIconForCategory(categoryKey, ""),
                    title = getEmptyMessage(categoryKey, context),
                    body = stringResource(R.string.cat_files_appear_here),
                    accent = ExpressiveTokens.categorySemantic(categoryKey)
                )
            }
        } else if (showAllFolders && selectedFolder == null && folderBuckets.isNotEmpty()) {
            val folderRows = remember(folderBuckets) { folderBuckets.chunked(2) }
            LazyColumn(
                state = allFoldersListState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 8.dp, bottom = 130.dp)
            ) {
                itemsIndexed(
                    items = folderRows,
                    key = { _, row -> "all_folder_row_${row.first().path}" },
                    contentType = { _, _ -> "cat_folder_grid_row" }
                ) { rowIndex, rowFolders ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .padding(bottom = if (rowIndex < folderRows.lastIndex) 12.dp else 0.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        rowFolders.forEach { bucket ->
                            CategoryFolderGridCard(
                                folder = bucket,
                                categoryKey = categoryKey,
                                onClick = {
                                    showAllFolders = false
                                    selectedFolderPath = bucket.path
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (rowFolders.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        } else {
            val activeListState = if (selectedFolder != null) folderListState else rootListState
            LazyColumn(
                state = activeListState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 4.dp, bottom = 130.dp)
            ) {
                if (folderBuckets.isNotEmpty()) {
                    item(key = "category_folders_section", contentType = "cat_folders_strip") {
                        CategoryFoldersStrip(
                            folders = folderBuckets,
                            categoryKey = categoryKey,
                            onFolderClick = { bucket -> selectedFolderPath = bucket.path },
                            onViewAllClick = { showAllFolders = true }
                        )
                    }
                }

                groupedByDate.forEach { (dateLabel, filesInGroup) ->
                    item(key = "header_${selectedFolderPath ?: "all"}_$dateLabel", contentType = "cat_date_header") {
                        Text(
                            text = dateLabel,
                            fontFamily = LocalAppFont.current,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.muted,
                            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 8.dp)
                        )
                    }

                    if (state.isListMode) {
                        itemsIndexed(
                            items = filesInGroup,
                            key = { _, f -> "cat_row_${selectedFolderPath ?: "all"}_${dateLabel}_${f.id}" },
                            contentType = { _, _ -> "cat_list_row" }
                        ) { index, file ->
                            Box(
                                modifier = Modifier
                                    .padding(horizontal = 16.dp)
                                    .padding(bottom = if (index < filesInGroup.lastIndex) 3.dp else 0.dp)
                            ) {
                                CategoryFileRow(
                                    file = file,
                                    isSelected = state.selectedFiles.contains(file.id),
                                    index = index,
                                    totalCount = filesInGroup.size,
                                    onSelect = { onAction(AppAction.ToggleSelection(file.id)) },
                                    onClick = { onFileClick(file) },
                                    onMenuClick = { onFileMenuClick(file) }
                                )
                            }
                        }
                    } else {
                        val rowChunks = filesInGroup.chunked(columns)
                        itemsIndexed(
                            items = rowChunks,
                            key = { _, row -> "cat_grid_${selectedFolderPath ?: "all"}_${dateLabel}_${row.first().id}" },
                            contentType = { _, _ -> "cat_grid_row" }
                        ) { rowIndex, rowFiles ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                                    .padding(bottom = if (rowIndex < rowChunks.lastIndex) 10.dp else 0.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                rowFiles.forEach { file ->
                                    CategoryGridCard(
                                        file = file,
                                        isSelected = state.selectedFiles.contains(file.id),
                                        columns = columns,
                                        onSelect = { onAction(AppAction.ToggleSelection(file.id)) },
                                        onClick = { onFileClick(file) },
                                        onMenuClick = { onFileMenuClick(file) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (rowFiles.size < columns) {
                                    repeat(columns - rowFiles.size) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CategoryFileRow(
    file: FileItem,
    isSelected: Boolean,
    index: Int,
    totalCount: Int,
    onSelect: () -> Unit,
    onClick: () -> Unit,
    onMenuClick: () -> Unit
) {
    val colors = ExpressiveTheme.colors
    val rowShape = orionSegmentedShape(index, totalCount, selected = isSelected, outerRadius = 22.dp, innerRadius = 6.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (file.isHidden) 0.55f else 1f)
            .clip(rowShape)
            .background(if (isSelected) colors.accent.copy(alpha = 0.22f) else colors.container)
            .then(
                if (isSelected) Modifier.border(1.5.dp, colors.accent, rowShape)
                else Modifier.border(0.5.dp, colors.line.copy(alpha = colors.lineAlpha * 0.6f), rowShape)
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onSelect
            )
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onSelect
            )
        ) {
            ExpressiveFileThumbnail(
                file = file,
                isSelected = isSelected,
                size = 46.dp,
                lobes = cookieLobesForName(file.name)
            )
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = file.name,
                fontFamily = LocalAppFont.current,
                fontSize = 14.5.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Medium,
                color = colors.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val meta = if (file.type == "folder") {
                rememberFolderMeta(file)
            } else {
                formatFileMeta(file)
            }
            if (meta.isNotEmpty()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = meta,
                    fontFamily = LocalAppFont.current,
                    fontSize = 12.sp,
                    lineHeight = 15.sp,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        IconButton(onClick = onMenuClick, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.common_menu), tint = colors.muted, modifier = Modifier.size(18.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CategoryGridCard(
    file: FileItem,
    isSelected: Boolean,
    columns: Int,
    onSelect: () -> Unit,
    onClick: () -> Unit,
    onMenuClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ExpressiveTheme.colors
    val reduced = LocalReducedMotion.current
    val roundness = LocalCornerRoundness.current
    val baseRadius = when {
        columns >= 4 -> 16f
        columns == 3 -> 20f
        else -> 24f
    }
    val cardShape = RoundedCornerShape((baseRadius * (roundness * 2).coerceIn(0f, 2f)).dp)
    val ext = remember(file.name) { file.name.substringAfterLast('.', "").lowercase(Locale.getDefault()) }
    val hasPreview = remember(file.name, file.path, file.thumbnailLink) { hasThumbnail(file) }
    val pastel = remember(file.name, file.type) {
        if (file.type == "folder") getFolderAccent(file.name)
        else ExpressiveTokens.categoryPastel(fileCategoryForName(file.name))
    }

    Card(
        shape = cardShape,
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) colors.accent.copy(alpha = 0.22f) else colors.container
        ),
        border = BorderStroke(
            if (isSelected) 2.dp else 1.dp,
            if (isSelected) colors.accent else colors.line.copy(alpha = colors.lineAlpha)
        ),
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (file.isHidden) 0.55f else 1f)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onSelect
            )
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(if (columns >= 4) 1f else 4f / 3f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.card)
            ) {
                if (hasPreview) {
                    var loadFailed by remember(file.path, file.thumbnailLink) { mutableStateOf(false) }
                    val isVideo = file.type == "video" || ext in setOf("mp4", "mkv", "mov", "webm", "avi", "3gp", "ts", "m4v")
                    if (!loadFailed) {
                        val context = LocalContext.current
                        val model = remember(file.path, file.thumbnailLink) {
                            when {
                                file.thumbnailLink != null -> file.thumbnailLink
                                file.path.isNotEmpty() -> File(file.path)
                                else -> null
                            }
                        }
                        if (model != null) {
                            val request = remember(model, isVideo) {
                                ImageRequest.Builder(context)
                                    .data(model)
                                    .size(320)
                                    .allowRgb565(true)
                                    .crossfade(false)
                                    .apply {
                                        if (isVideo) videoFrameMillis(1000L)
                                    }
                                    .listener(onError = { _, _ -> loadFailed = true })
                                    .build()
                            }
                            AsyncImage(
                                model = request,
                                contentDescription = file.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            if (isVideo) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .size(36.dp)
                                        .background(Color.Black.copy(alpha = 0.55f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        } else {
                            loadFailed = true
                        }
                    } else {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CookieIcon(
                                icon = fileIconForFile(file.type, ext),
                                bgColor = pastel,
                                iconTint = ExpressiveTokens.OnPastel,
                                size = if (columns >= 4) 34.dp else 44.dp,
                                lobes = cookieLobesForName(file.name)
                            )
                        }
                    }
                } else {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CookieIcon(
                            icon = fileIconForFile(file.type, ext),
                            bgColor = pastel,
                            iconTint = ExpressiveTokens.OnPastel,
                            size = if (columns >= 4) 34.dp else 44.dp,
                            lobes = cookieLobesForName(file.name)
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(5.dp)
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.4f))
                        .clickable(onClick = onMenuClick),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = stringResource(R.string.home_options),
                        tint = Color.White,
                        modifier = Modifier.size(15.dp)
                    )
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = isSelected,
                    enter = scaleIn(
                        initialScale = 0f,
                        animationSpec = if (reduced) snap() else ExpressiveMotion.SpringSpec
                    ) + fadeIn(ExpressiveMotion.FastTween),
                    exit = scaleOut(
                        targetScale = 0f,
                        animationSpec = if (reduced) snap() else ExpressiveMotion.FastTween
                    ) + fadeOut(ExpressiveMotion.FadeTween),
                    modifier = Modifier.align(Alignment.TopStart)
                ) {
                    Box(
                        modifier = Modifier
                            .padding(6.dp)
                            .size(26.dp)
                            .background(colors.accent, OrionShapes.Cookie9Shape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onSelect
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = stringResource(R.string.common_selected),
                            tint = colors.ink,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = file.name,
                fontFamily = LocalAppFont.current,
                fontSize = if (columns >= 4) 11.5.sp else if (columns == 3) 13.sp else 14.sp,
                lineHeight = if (columns >= 4) 14.sp else if (columns == 3) 16.sp else 18.sp,
                fontWeight = FontWeight.Medium,
                color = colors.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            Spacer(modifier = Modifier.height(2.dp))

            val meta = if (file.type == "folder") {
                rememberFolderMeta(file)
            } else {
                formatFileMeta(file)
            }
            Text(
                text = meta,
                fontFamily = LocalAppFont.current,
                fontSize = if (columns >= 4) 10.sp else 11.5.sp,
                color = colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
            )
        }
    }
}

private fun getCategoryTitle(categoryKey: String, context: android.content.Context): String {
    return when (categoryKey.lowercase(Locale.getDefault())) {
        "image", "images" -> context.getString(R.string.cat_images)
        "video", "videos" -> context.getString(R.string.cat_videos)
        "audio", "music" -> context.getString(R.string.cat_audio)
        "doc", "docs", "documents" -> context.getString(R.string.cat_documents)
        "apk", "app", "apps" -> context.getString(R.string.cat_apps)
        "download", "downloads" -> context.getString(R.string.cat_downloads)
        "archive", "archives" -> context.getString(R.string.cat_archives)
        "large", "largefiles", "other files", "other" -> context.getString(R.string.cat_other_files)
        "duplicates", "duplicate" -> context.getString(R.string.cat_duplicates)
        "empty folders", "empty_folders" -> context.getString(R.string.cat_empty_folders)
        else -> categoryKey.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
    }
}

private fun getCategoryFoldersTitle(categoryKey: String, context: android.content.Context): String {
    return when (categoryKey.lowercase(Locale.getDefault())) {
        "image", "images" -> context.getString(R.string.cat_image_folders)
        "video", "videos" -> context.getString(R.string.cat_video_folders)
        "audio", "music" -> context.getString(R.string.cat_audio_folders)
        "doc", "docs", "documents" -> context.getString(R.string.cat_doc_folders)
        else -> context.getString(R.string.cat_n_folders, getCategoryTitle(categoryKey, context))
    }
}

private fun getEmptyMessage(categoryKey: String, context: android.content.Context): String {
    return when (categoryKey.lowercase(Locale.getDefault())) {
        "image", "images" -> context.getString(R.string.cat_none_images)
        "video", "videos" -> context.getString(R.string.cat_none_videos)
        "audio", "music" -> context.getString(R.string.cat_none_audio)
        "doc", "docs", "documents" -> context.getString(R.string.cat_none_docs)
        "apk", "app", "apps" -> context.getString(R.string.cat_none_apps)
        "download", "downloads" -> context.getString(R.string.cat_none_downloads)
        "archive", "archives" -> context.getString(R.string.cat_none_archives)
        "large", "largefiles", "other files", "other" -> context.getString(R.string.cat_none_other)
        "duplicates", "duplicate" -> context.getString(R.string.cat_none_duplicates)
        "empty folders", "empty_folders" -> context.getString(R.string.cat_none_empty_folders)
        else -> context.getString(R.string.cat_none_files)
    }
}

private data class CategoryFolderBucket(
    val path: String,
    val name: String,
    val files: List<FileItem>,
    val totalBytes: Long,
    val coverFile: FileItem
)

private class MutableFolderAccumulator(
    val path: String,
    val name: String,
    val coverFile: FileItem,
    val files: MutableList<FileItem> = mutableListOf(),
    var totalBytes: Long = 0L
)

private data class CategoryDisplayData(
    val sortedFiles: List<FileItem>,
    val totalBytes: Long,
    val groupedByDate: Map<String, List<FileItem>>,
    val folders: List<CategoryFolderBucket>
)

private val categoryDateFormatLocal = object : ThreadLocal<SimpleDateFormat>() {
    override fun initialValue(): SimpleDateFormat = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
}

private fun prepareCategoryDisplayData(
    rawFiles: List<FileItem>,
    includeFolders: Boolean = false
): CategoryDisplayData {
    if (rawFiles.isEmpty()) return CategoryDisplayData(emptyList(), 0L, emptyMap(), emptyList())
    val alreadyDesc = rawFiles.size <= 1 || (0 until rawFiles.size - 1).all { rawFiles[it].lastModified >= rawFiles[it + 1].lastModified }
    val sorted = if (alreadyDesc) rawFiles else rawFiles.sortedByDescending { it.lastModified }

    val cal = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val todayStartMs = cal.timeInMillis
    val yesterdayStartMs = todayStartMs - 86_400_000L
    val df = categoryDateFormatLocal.get()!!

    var totalBytes = 0L
    val map = linkedMapOf<String, MutableList<FileItem>>()
    val folderMap = if (includeFolders) LinkedHashMap<String, MutableFolderAccumulator>(32) else null
    var lastDayKey = Long.MIN_VALUE
    var lastLabel = ""
    for (file in sorted) {
        totalBytes += file.sizeBytes
        val ts = file.lastModified
        val group = when {
            ts <= 0L -> "Earlier"
            ts >= todayStartMs -> "Today"
            ts >= yesterdayStartMs -> "Yesterday"
            else -> {
                val dayBucket = ts / 86_400_000L
                if (dayBucket == lastDayKey) {
                    lastLabel
                } else {
                    lastDayKey = dayBucket
                    lastLabel = df.format(Date(ts))
                    lastLabel
                }
            }
        }
        map.getOrPut(group) { mutableListOf() }.add(file)

        if (folderMap != null) {
            val p = file.path
            val lastSlash = p.lastIndexOf('/')
            if (lastSlash > 0) {
                val parentPath = p.substring(0, lastSlash)
                val acc = folderMap.getOrPut(parentPath) {
                    val prevSlash = parentPath.lastIndexOf('/')
                    val folderName = if (prevSlash >= 0 && prevSlash < parentPath.length - 1) {
                        parentPath.substring(prevSlash + 1)
                    } else {
                        "Storage"
                    }
                    MutableFolderAccumulator(
                        path = parentPath,
                        name = folderName,
                        coverFile = file
                    )
                }
                acc.files.add(file)
                acc.totalBytes += file.sizeBytes
            }
        }
    }

    val folderBuckets = if (folderMap != null && folderMap.isNotEmpty()) {
        folderMap.values
            .map { acc ->
                CategoryFolderBucket(
                    path = acc.path,
                    name = acc.name,
                    files = acc.files,
                    totalBytes = acc.totalBytes,
                    coverFile = acc.coverFile
                )
            }
            .sortedWith(
                compareByDescending<CategoryFolderBucket> { it.files.size }
                    .thenByDescending { it.coverFile.lastModified }
                    .thenBy { it.name.lowercase(Locale.getDefault()) }
            )
    } else {
        emptyList()
    }

    return CategoryDisplayData(sorted, totalBytes, map, folderBuckets)
}

@Composable
private fun CategoryFoldersStrip(
    folders: List<CategoryFolderBucket>,
    categoryKey: String,
    onFolderClick: (CategoryFolderBucket) -> Unit,
    onViewAllClick: () -> Unit
) {
    val colors = ExpressiveTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 4.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.cat_folders),
                    fontFamily = LocalAppFont.current,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.text
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "${folders.size}",
                    fontFamily = LocalAppFont.current,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.muted
                )
            }

            if (folders.size > 3) {
                Surface(
                    shape = CircleShape,
                    color = colors.card,
                    border = BorderStroke(1.dp, colors.line.copy(alpha = colors.lineAlpha)),
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onViewAllClick)
                ) {
                    Text(
                        text = stringResource(R.string.cat_view_all),
                        fontFamily = LocalAppFont.current,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.accent,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(
                items = folders,
                key = { "folder_card_${it.path}" },
                contentType = { "cat_folder_card" }
            ) { folder ->
                CategoryFolderCard(
                    folder = folder,
                    categoryKey = categoryKey,
                    onClick = { onFolderClick(folder) }
                )
            }
        }
    }
}

@Composable
private fun CategoryFolderCard(
    folder: CategoryFolderBucket,
    categoryKey: String,
    onClick: () -> Unit
) {
    val colors = ExpressiveTheme.colors
    val roundness = LocalCornerRoundness.current
    val cardShape = RoundedCornerShape((20f * (roundness * 2).coerceIn(0.4f, 1.8f)).dp)

    Card(
        shape = cardShape,
        colors = CardDefaults.cardColors(containerColor = colors.container),
        border = BorderStroke(1.dp, colors.line.copy(alpha = colors.lineAlpha * 0.8f)),
        modifier = Modifier
            .width(126.dp)
            .clip(cardShape)
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(7.dp)) {
            CategoryFolderCoverThumbnail(
                folderName = folder.name,
                coverFile = folder.coverFile,
                categoryKey = categoryKey,
                count = folder.files.size,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(92.dp)
            )
            Spacer(modifier = Modifier.height(7.dp))
            Text(
                text = folder.name,
                fontFamily = LocalAppFont.current,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 3.dp)
            )
            Text(
                text = formatSize(folder.totalBytes),
                fontFamily = LocalAppFont.current,
                fontSize = 11.sp,
                color = colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 3.dp, vertical = 1.dp)
            )
        }
    }
}

@Composable
private fun CategoryFolderGridCard(
    folder: CategoryFolderBucket,
    categoryKey: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ExpressiveTheme.colors
    val roundness = LocalCornerRoundness.current
    val cardShape = RoundedCornerShape((22f * (roundness * 2).coerceIn(0.4f, 1.8f)).dp)

    Card(
        shape = cardShape,
        colors = CardDefaults.cardColors(containerColor = colors.container),
        border = BorderStroke(1.dp, colors.line.copy(alpha = colors.lineAlpha * 0.8f)),
        modifier = modifier
            .clip(cardShape)
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            CategoryFolderCoverThumbnail(
                folderName = folder.name,
                coverFile = folder.coverFile,
                categoryKey = categoryKey,
                count = folder.files.size,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(4f / 3f)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = folder.name,
                fontFamily = LocalAppFont.current,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            val countStr = stringResource(R.string.home_n_items, folder.files.size)
            Text(
                text = "$countStr · ${formatSize(folder.totalBytes)}",
                fontFamily = LocalAppFont.current,
                fontSize = 11.5.sp,
                color = colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
            )
        }
    }
}

@Composable
private fun CategoryFolderCoverThumbnail(
    folderName: String,
    coverFile: FileItem,
    categoryKey: String,
    count: Int,
    modifier: Modifier = Modifier
) {
    val colors = ExpressiveTheme.colors
    val context = LocalContext.current
    val ext = remember(coverFile.name) { coverFile.name.substringAfterLast('.', "").lowercase(Locale.getDefault()) }
    val isVideo = remember(coverFile.type, ext) {
        coverFile.type == "video" || ext in setOf("mp4", "mkv", "mov", "webm", "avi", "3gp", "ts", "m4v")
    }
    val hasPreview = remember(coverFile.name, coverFile.path, coverFile.thumbnailLink) { hasThumbnail(coverFile) }
    var loadFailed by remember(coverFile.path, coverFile.thumbnailLink) { mutableStateOf(false) }
    val showingImagePreview = hasPreview && !loadFailed

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(colors.card)
    ) {
        if (showingImagePreview) {
            val model = remember(coverFile.path, coverFile.thumbnailLink) {
                when {
                    coverFile.thumbnailLink != null -> coverFile.thumbnailLink
                    coverFile.path.isNotEmpty() -> File(coverFile.path)
                    else -> null
                }
            }
            if (model != null) {
                val request = remember(model, isVideo) {
                    ImageRequest.Builder(context)
                        .data(model)
                        .size(256)
                        .allowRgb565(true)
                        .crossfade(false)
                        .apply {
                            if (isVideo) videoFrameMillis(1000L)
                        }
                        .listener(onError = { _, _ -> loadFailed = true })
                        .build()
                }
                AsyncImage(
                    model = request,
                    contentDescription = coverFile.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                if (isVideo) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(30.dp)
                            .background(Color.Black.copy(alpha = 0.52f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            } else {
                loadFailed = true
            }
        }

        if (!hasPreview || loadFailed) {
            val pastel = remember(categoryKey, folderName) {
                ExpressiveTokens.categoryPastel(categoryKey)
            }
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CookieIcon(
                    icon = fileIconForCategory(categoryKey, ext),
                    bgColor = pastel,
                    iconTint = ExpressiveTokens.OnPastel,
                    size = 44.dp,
                    lobes = cookieLobesForName(folderName)
                )
            }
        }

        if (showingImagePreview) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.58f))
                        )
                    )
            )
        }

        Surface(
            shape = CircleShape,
            color = if (showingImagePreview) Color.Black.copy(alpha = 0.62f) else colors.container.copy(alpha = 0.92f),
            border = if (showingImagePreview) null else BorderStroke(0.5.dp, colors.line.copy(alpha = colors.lineAlpha)),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
            ) {
                val badgeContentColor = if (showingImagePreview) Color.White else colors.text
                Icon(
                    imageVector = Icons.Default.Folder,
                    contentDescription = null,
                    tint = badgeContentColor,
                    modifier = Modifier.size(11.dp)
                )
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = "$count",
                    fontFamily = LocalAppFont.current,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = badgeContentColor
                )
            }
        }
    }
}

private fun fileTypeCategory(name: String): String {
    val ext = name.substringAfterLast('.', "").lowercase(Locale.getDefault())
    return when (ext) {
        "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic" -> "images"
        "mp4", "mkv", "mov", "webm", "avi" -> "videos"
        "mp3", "flac", "wav", "m4a", "ogg" -> "audio"
        "pdf", "doc", "docx", "txt", "xls", "xlsx", "ppt", "pptx" -> "docs"
        "apk", "xapk" -> "apps"
        "zip", "rar", "7z", "tar", "gz" -> "archives"
        else -> "large"
    }
}

private fun fileIconForCategory(type: String, ext: String): ImageVector {
    return when {
        type == "folder" -> Icons.Outlined.Folder
        type in setOf("image", "images") || ext in setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic") -> Icons.Outlined.Image
        type in setOf("video", "videos") || ext in setOf("mp4", "mkv", "mov", "webm", "avi") -> Icons.Outlined.VideoFile
        type == "audio" || ext in setOf("mp3", "flac", "wav", "m4a", "ogg") -> Icons.Outlined.AudioFile
        type in setOf("doc", "docs", "documents") || ext in setOf("pdf", "doc", "docx", "txt", "xls", "xlsx", "ppt", "pptx") -> Icons.Outlined.Description
        type in setOf("apk", "app", "apps") || ext in setOf("apk", "xapk") -> Icons.Outlined.Apps
        type in setOf("archive", "archives") || ext in setOf("zip", "rar", "7z", "tar", "gz") -> Icons.Outlined.Archive
        else -> Icons.AutoMirrored.Outlined.InsertDriveFile
    }
}
