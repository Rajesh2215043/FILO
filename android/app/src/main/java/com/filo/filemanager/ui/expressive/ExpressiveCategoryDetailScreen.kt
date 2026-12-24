package com.filo.filemanager.ui.expressive

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Deselect
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.videoFrameMillis
import com.filo.filemanager.AppAction
import com.filo.filemanager.AppState
import com.filo.filemanager.DocsGroupBy
import com.filo.filemanager.DocsSortBy
import com.filo.filemanager.FileItem
import com.filo.filemanager.canonicalCategoryKey
import com.filo.filemanager.groupCategoryItems
import com.filo.filemanager.sortDocumentItems
import com.filo.filemanager.ui.formatSize
import com.filo.filemanager.ui.getFolderAccent
import com.filo.filemanager.ui.theme.LocalAppFont
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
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

    val canonicalKey = remember(categoryKey) { canonicalCategoryKey(categoryKey) }
    val supportsSortAndGroup = remember(canonicalKey) { canonicalKey != "empty_folders" }
    var showSortGroupSheet by remember { mutableStateOf(false) }
    val collapsedGroups = remember(canonicalKey) { mutableStateMapOf<String, Boolean>() }

    val rawFiles = files ?: state.files
    val activeSort = if (!supportsSortAndGroup) {
        null
    } else if (canonicalKey == "docs") {
        state.docsSortBy
    } else {
        state.categorySortBy[canonicalKey] ?: DocsSortBy.DATE_DESC
    }
    val activeGroup = if (!supportsSortAndGroup) {
        null
    } else if (canonicalKey == "docs") {
        state.docsGroupBy
    } else {
        state.categoryGroupBy[canonicalKey] ?: DocsGroupBy.DATE
    }

    val smallPrepared = remember(rawFiles, supportsFolderBuckets, canonicalKey, activeSort, activeGroup) {
        if (rawFiles.size <= 800) {
            prepareCategoryDisplayData(
                rawFiles = rawFiles,
                includeFolders = supportsFolderBuckets,
                categoryKey = canonicalKey,
                docsSortBy = activeSort,
                docsGroupBy = activeGroup
            )
        } else {
            null
        }
    }
    val largePrepared by produceState<CategoryDisplayData?>(
        initialValue = null,
        key1 = rawFiles,
        key2 = supportsFolderBuckets,
        key3 = Triple(canonicalKey, activeSort, activeGroup)
    ) {
        if (rawFiles.size > 800) {
            value = null
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                prepareCategoryDisplayData(
                    rawFiles = rawFiles,
                    includeFolders = supportsFolderBuckets,
                    categoryKey = canonicalKey,
                    docsSortBy = activeSort,
                    docsGroupBy = activeGroup
                )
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

    val effectiveFolderGroup = if (activeGroup == DocsGroupBy.FOLDER) DocsGroupBy.DATE else activeGroup
    val smallFolderPrepared = remember(selectedFolder, canonicalKey, activeSort, effectiveFolderGroup) {
        if (selectedFolder != null && selectedFolder.files.size <= 800) {
            prepareCategoryDisplayData(
                rawFiles = selectedFolder.files,
                includeFolders = false,
                categoryKey = canonicalKey,
                docsSortBy = activeSort,
                docsGroupBy = effectiveFolderGroup
            )
        } else {
            null
        }
    }
    val largeFolderPrepared by produceState<CategoryDisplayData?>(
        initialValue = null,
        key1 = selectedFolder,
        key2 = Triple(canonicalKey, activeSort, effectiveFolderGroup)
    ) {
        val bucket = selectedFolder
        if (bucket != null && bucket.files.size > 800) {
            value = null
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                prepareCategoryDisplayData(
                    rawFiles = bucket.files,
                    includeFolders = false,
                    categoryKey = canonicalKey,
                    docsSortBy = activeSort,
                    docsGroupBy = effectiveFolderGroup
                )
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
                    if (supportsSortAndGroup) {
                        val effectiveSort = activeSort ?: DocsSortBy.DATE_DESC
                        val effectiveGroup = activeGroup ?: DocsGroupBy.DATE
                        OrionFilterIconButton(
                            icon = Icons.AutoMirrored.Outlined.Sort,
                            contentDescription = "Sort and group $categoryTitle",
                            selected = effectiveSort != DocsSortBy.DATE_DESC || effectiveGroup != DocsGroupBy.DATE,
                            onClick = { showSortGroupSheet = true }
                        )
                    }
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
                kotlinx.coroutines.delay(180L)
                showCategorySkeleton = true
            } else {
                showCategorySkeleton = false
            }
        }

        val isReducedMotion = LocalReducedMotion.current
        val listDensity = LocalListDensity.current
        val showExtensions = LocalShowFileExtensions.current
        val iconShapeType = LocalIconShapeType.current
        val roundness = LocalCornerRoundness.current
        val context = LocalContext.current
        val currentSnapshot = CategoryViewSnapshot(
            showAllFolders = showAllFolders,
            folderPath = selectedFolder?.path,
            folderBuckets = folderBuckets,
            data = activeData,
            showLoading = showLoadingState,
            showSkeleton = showLoadingState && showCategorySkeleton
        )

        PullToRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = { onAction(AppAction.Refresh) },
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) {
        AnimatedContent(
            targetState = currentSnapshot,
            contentKey = { "${it.showAllFolders}_${it.folderPath ?: "root"}" },
            transitionSpec = {
                if (isReducedMotion) {
                    fadeIn(snap()).togetherWith(fadeOut(snap()))
                } else {
                    val initDepth = when {
                        initialState.folderPath != null -> 2
                        initialState.showAllFolders -> 1
                        else -> 0
                    }
                    val targetDepth = when {
                        targetState.folderPath != null -> 2
                        targetState.showAllFolders -> 1
                        else -> 0
                    }
                    if (initDepth == targetDepth) {
                        fadeIn(ExpressiveMotion.FadeTween)
                            .togetherWith(fadeOut(ExpressiveMotion.ExitTween))
                            .using(SizeTransform(clip = false))
                    } else {
                        val isForward = targetDepth > initDepth
                        val enterOffsetSpec = ExpressiveMotion.folderEnterSpec()
                        val exitOffsetSpec = ExpressiveMotion.folderExitSpec()
                        val fadeInSpec = ExpressiveMotion.folderFadeInSpec()
                        val fadeOutSpec = ExpressiveMotion.folderFadeOutSpec()
                        val transform = if (isForward) {
                            (slideInHorizontally(enterOffsetSpec) { it / 5 } +
                                fadeIn(fadeInSpec)).togetherWith(
                                slideOutHorizontally(exitOffsetSpec) { -it / 5 } +
                                    fadeOut(fadeOutSpec)
                            ).apply { targetContentZIndex = 1f }
                        } else {
                            (slideInHorizontally(enterOffsetSpec) { -it / 5 } +
                                fadeIn(fadeInSpec)).togetherWith(
                                slideOutHorizontally(exitOffsetSpec) { it / 5 } +
                                    fadeOut(fadeOutSpec)
                            ).apply { targetContentZIndex = 0f }
                        }
                        transform using SizeTransform(clip = false)
                    }
                }
            },
            label = "category_folder_transition",
            modifier = Modifier.fillMaxSize().clipToBounds()
        ) { targetSnapshot ->
            val targetShowAll = targetSnapshot.showAllFolders
            val targetFolderPath = targetSnapshot.folderPath
            val targetFolderBuckets = targetSnapshot.folderBuckets
            val targetFiles = targetSnapshot.data.sortedFiles
            val targetGroupedByDate = targetSnapshot.data.groupedByDate

            if (targetSnapshot.showLoading) {
                if (targetSnapshot.showSkeleton) {
                    OrionListSkeleton(rows = 7)
                }
            } else if (targetFiles.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    contentAlignment = Alignment.Center
                ) {
                    OrionEmptyState(
                        icon = fileIconForCategory(categoryKey, ""),
                        title = getEmptyMessage(categoryKey, context),
                        body = stringResource(R.string.cat_files_appear_here),
                        accent = ExpressiveTokens.categorySemantic(categoryKey)
                    )
                }
            } else if (targetShowAll && targetFolderPath == null && targetFolderBuckets.isNotEmpty()) {
                val folderRows = remember(targetFolderBuckets) { targetFolderBuckets.chunked(2) }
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
                val activeListState = if (targetFolderPath != null) folderListState else rootListState
                LazyColumn(
                    state = activeListState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 130.dp)
                ) {
                    if (targetFolderBuckets.isNotEmpty() && targetFolderPath == null) {
                        item(key = "category_folders_section", contentType = "cat_folders_strip") {
                            CategoryFoldersStrip(
                                folders = targetFolderBuckets,
                                categoryKey = categoryKey,
                                onFolderClick = { bucket -> selectedFolderPath = bucket.path },
                                onViewAllClick = { showAllFolders = true }
                            )
                        }
                    }

                    if (supportsSortAndGroup) {
                        val effectiveSort = activeSort ?: DocsSortBy.DATE_DESC
                        val effectiveGroup = activeGroup ?: DocsGroupBy.DATE
                        item(key = "cat_sort_group_chip_bar", contentType = "cat_controls") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = colors.card,
                                    border = BorderStroke(1.dp, colors.line.copy(alpha = colors.lineAlpha)),
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable { showSortGroupSheet = true }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Outlined.Sort,
                                            contentDescription = null,
                                            tint = colors.accent,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "Sort: ${effectiveSort.shortLabel}",
                                            fontFamily = LocalAppFont.current,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = colors.text
                                        )
                                    }
                                }
                                Surface(
                                    shape = CircleShape,
                                    color = if (effectiveGroup != DocsGroupBy.NONE) colors.accent.copy(alpha = 0.14f) else colors.card,
                                    border = BorderStroke(
                                        1.dp,
                                        if (effectiveGroup != DocsGroupBy.NONE) colors.accent.copy(alpha = 0.45f) else colors.line.copy(alpha = colors.lineAlpha)
                                    ),
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable { showSortGroupSheet = true }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.AccountTree,
                                            contentDescription = null,
                                            tint = if (effectiveGroup != DocsGroupBy.NONE) colors.accent else colors.muted,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "Group: ${effectiveGroup.shortLabel}",
                                            fontFamily = LocalAppFont.current,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = colors.text
                                        )
                                    }
                                }
                            }
                        }
                    }

                    val selectedFiles = state.selectedFiles
                    val isListMode = state.isListMode
                    targetGroupedByDate.forEach { (dateLabel, filesInGroup) ->
                        val isCollapsed = dateLabel.isNotEmpty() && (collapsedGroups[dateLabel] == true)
                        if (dateLabel.isNotEmpty()) {
                            item(key = "header_${targetFolderPath ?: "all"}_$dateLabel", contentType = "cat_date_header") {
                                val groupIds = remember(filesInGroup) { filesInGroup.map { it.id } }
                                val selectedInGroup = remember(groupIds, selectedFiles) {
                                    groupIds.count { selectedFiles.contains(it) }
                                }
                                val groupToggleState = when {
                                    selectedInGroup == 0 -> ToggleableState.Off
                                    selectedInGroup == groupIds.size && groupIds.isNotEmpty() -> ToggleableState.On
                                    else -> ToggleableState.Indeterminate
                                }
                                val toggleGroupAction = remember(groupIds, groupToggleState, onAction) {
                                    {
                                        if (groupToggleState == ToggleableState.On) {
                                            onAction(AppAction.DeselectFiles(groupIds))
                                        } else {
                                            onAction(AppAction.SelectFiles(groupIds))
                                        }
                                    }
                                }
                                val chevronRot by animateFloatAsState(
                                    targetValue = if (isCollapsed) -90f else 0f,
                                    animationSpec = tween(200),
                                    label = "cat_group_chevron"
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable {
                                                collapsedGroups[dateLabel] = !isCollapsed
                                            }
                                            .padding(vertical = 6.dp, horizontal = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = dateLabel,
                                            fontFamily = LocalAppFont.current,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.muted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "${filesInGroup.size}",
                                            fontFamily = LocalAppFont.current,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = colors.muted.copy(alpha = 0.72f)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Icon(
                                            imageVector = Icons.Outlined.ExpandMore,
                                            contentDescription = if (isCollapsed) "Expand $dateLabel" else "Collapse $dateLabel",
                                            tint = colors.muted.copy(alpha = 0.8f),
                                            modifier = Modifier
                                                .size(18.dp)
                                                .rotate(chevronRot)
                                        )
                                    }
                                    TriStateCheckbox(
                                        state = groupToggleState,
                                        onClick = toggleGroupAction,
                                        colors = CheckboxDefaults.colors(
                                            checkedColor = colors.accent,
                                            checkmarkColor = colors.ink,
                                            uncheckedColor = colors.muted.copy(alpha = 0.65f)
                                        ),
                                        modifier = Modifier.semantics {
                                            contentDescription = "Select all items in $dateLabel"
                                        }
                                    )
                                }
                            }
                        }

                        if (!isCollapsed && isListMode) {
                            itemsIndexed(
                                items = filesInGroup,
                                key = { _, f -> "cat_row_${targetFolderPath ?: "all"}_${dateLabel}_${f.id}" },
                                contentType = { _, _ -> "cat_list_row" }
                            ) { index, file ->
                                Box(
                                    modifier = Modifier
                                        .padding(horizontal = 16.dp)
                                        .padding(bottom = if (index < filesInGroup.lastIndex) 3.dp else 0.dp)
                                ) {
                                    CategoryFileRow(
                                        file = file,
                                        isSelected = selectedFiles.contains(file.id),
                                        index = index,
                                        totalCount = filesInGroup.size,
                                        onSelect = remember(file.id, onAction) { { onAction(AppAction.ToggleSelection(file.id)) } },
                                        onClick = remember(file, onFileClick) { { onFileClick(file) } },
                                        onMenuClick = remember(file, onFileMenuClick) { { onFileMenuClick(file) } },
                                        density = listDensity,
                                        showExtensions = showExtensions,
                                        iconShapeType = iconShapeType,
                                        context = context
                                    )
                                }
                            }
                        } else if (!isCollapsed) {
                            val rowChunks = filesInGroup.chunked(columns)
                            itemsIndexed(
                                items = rowChunks,
                                key = { _, row -> "cat_grid_${targetFolderPath ?: "all"}_${dateLabel}_${row.first().id}" },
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
                                            isSelected = selectedFiles.contains(file.id),
                                            columns = columns,
                                            onSelect = remember(file.id, onAction) { { onAction(AppAction.ToggleSelection(file.id)) } },
                                            onClick = remember(file, onFileClick) { { onFileClick(file) } },
                                            onMenuClick = remember(file, onFileMenuClick) { { onFileMenuClick(file) } },
                                            roundness = roundness,
                                            showExtensions = showExtensions,
                                            context = context,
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

        if (showSortGroupSheet && supportsSortAndGroup) {
            CategorySortAndGroupBottomSheet(
                categoryTitle = categoryTitle,
                currentSort = activeSort ?: DocsSortBy.DATE_DESC,
                currentGroup = activeGroup ?: DocsGroupBy.DATE,
                onSelectSort = { onAction(AppAction.SetCategorySortBy(canonicalKey, it)) },
                onSelectGroup = {
                    collapsedGroups.clear()
                    onAction(AppAction.SetCategoryGroupBy(canonicalKey, it))
                },
                onDismiss = { showSortGroupSheet = false }
            )
        }
    }
}

private val catImageExts = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic")
private val catVideoExts = setOf("mp4", "mkv", "mov", "webm", "avi", "3gp", "ts", "m4v")
private val catAudioExts = setOf("mp3", "flac", "wav", "m4a", "ogg")
private val catDocExts = setOf("pdf", "doc", "docx", "txt", "xls", "xlsx", "xlsm", "ods", "ppt", "pptx", "pptm", "pps", "ppsx", "odp", "csv", "tsv", "rtf", "odt", "md", "json", "xml", "html", "htm")
private val catApkExts = setOf("apk", "xapk")
private val catArchiveExts = setOf("zip", "rar", "7z", "tar", "gz")
private val catImageTypes = setOf("image", "images")
private val catVideoTypes = setOf("video", "videos")
private val catDocTypes = setOf("doc", "docs", "documents")
private val catApkTypes = setOf("apk", "app", "apps")
private val catArchiveTypes = setOf("archive", "archives")

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CategoryFileRow(
    file: FileItem,
    isSelected: Boolean,
    index: Int,
    totalCount: Int,
    onSelect: () -> Unit,
    onClick: () -> Unit,
    onMenuClick: () -> Unit,
    density: com.filo.filemanager.ListDensity = LocalListDensity.current,
    showExtensions: Boolean = LocalShowFileExtensions.current,
    iconShapeType: com.filo.filemanager.IconShapeType = LocalIconShapeType.current,
    context: android.content.Context = LocalContext.current
) {
    val colors = ExpressiveTheme.colors
    val appFont = LocalAppFont.current
    val rowShape = orionSegmentedShape(index, totalCount, selected = isSelected, outerRadius = 22.dp, innerRadius = 6.dp)
    val thumbSize = when (density) {
        com.filo.filemanager.ListDensity.COMPACT -> 38.dp
        com.filo.filemanager.ListDensity.DEFAULT -> 46.dp
        com.filo.filemanager.ListDensity.COZY -> 54.dp
    }
    val vPad = when (density) {
        com.filo.filemanager.ListDensity.COMPACT -> 7.dp
        com.filo.filemanager.ListDensity.DEFAULT -> 11.dp
        com.filo.filemanager.ListDensity.COZY -> 15.dp
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (file.isHidden) Modifier.graphicsLayer { alpha = 0.55f } else Modifier)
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
            .padding(horizontal = 14.dp, vertical = vPad),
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
                size = thumbSize,
                lobes = cookieLobesForName(file.name),
                iconShapeType = iconShapeType,
                context = context
            )
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = displayFileName(file, showExtensions),
                fontFamily = appFont,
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
                remember(file.lastModified, file.sizeBytes, file.size) { formatFileMeta(file) }
            }
            if (meta.isNotEmpty()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = meta,
                    fontFamily = appFont,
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
    roundness: Float = LocalCornerRoundness.current,
    showExtensions: Boolean = LocalShowFileExtensions.current,
    context: android.content.Context = LocalContext.current,
    modifier: Modifier = Modifier
) {
    val colors = ExpressiveTheme.colors
    val appFont = LocalAppFont.current
    val baseRadius = when {
        columns >= 4 -> 16f
        columns == 3 -> 20f
        else -> 24f
    }
    val cardShape = remember(baseRadius, roundness) {
        RoundedCornerShape((baseRadius * (roundness * 2).coerceIn(0f, 2f)).dp)
    }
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
            .then(if (file.isHidden) Modifier.graphicsLayer { alpha = 0.55f } else Modifier)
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
                    val isVideo = remember(file.type, ext) { file.type == "video" || ext in catVideoExts }
                    if (!loadFailed) {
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

                if (isSelected) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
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
                text = displayFileName(file, showExtensions),
                fontFamily = appFont,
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
                remember(file.lastModified, file.sizeBytes, file.size) { formatFileMeta(file) }
            }
            Text(
                text = meta,
                fontFamily = appFont,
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

private data class CategoryViewSnapshot(
    val showAllFolders: Boolean,
    val folderPath: String?,
    val folderBuckets: List<CategoryFolderBucket>,
    val data: CategoryDisplayData,
    val showLoading: Boolean,
    val showSkeleton: Boolean
)

private val categoryDateFormatLocal = object : ThreadLocal<SimpleDateFormat>() {
    override fun initialValue(): SimpleDateFormat = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
}

private fun prepareCategoryDisplayData(
    rawFiles: List<FileItem>,
    includeFolders: Boolean = false,
    categoryKey: String = "docs",
    docsSortBy: DocsSortBy? = null,
    docsGroupBy: DocsGroupBy? = null
): CategoryDisplayData {
    if (rawFiles.isEmpty()) return CategoryDisplayData(emptyList(), 0L, emptyMap(), emptyList())

    if (docsSortBy != null && docsGroupBy != null) {
        val sorted = sortDocumentItems(rawFiles, docsSortBy)
        val grouped = groupCategoryItems(
            items = sorted,
            categoryKey = categoryKey,
            groupBy = docsGroupBy,
            sortBy = docsSortBy
        )
        var totalBytes = 0L
        val folderMap = if (includeFolders) LinkedHashMap<String, MutableFolderAccumulator>(32) else null
        for (file in sorted) {
            totalBytes += file.sizeBytes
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
        return CategoryDisplayData(sorted, totalBytes, grouped, folderBuckets)
    }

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
        coverFile.type == "video" || ext in catVideoExts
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
        in catImageExts -> "images"
        in catVideoExts -> "videos"
        in catAudioExts -> "audio"
        in catDocExts -> "docs"
        in catApkExts -> "apps"
        in catArchiveExts -> "archives"
        else -> "large"
    }
}

private fun fileIconForCategory(type: String, ext: String): ImageVector {
    return when {
        type == "folder" -> Icons.Outlined.Folder
        type in catImageTypes || ext in catImageExts -> Icons.Outlined.Image
        type in catVideoTypes || ext in catVideoExts -> Icons.Outlined.VideoFile
        type == "audio" || ext in catAudioExts -> Icons.Outlined.AudioFile
        type in catDocTypes || ext in catDocExts -> Icons.Outlined.Description
        type in catApkTypes || ext in catApkExts -> Icons.Outlined.Apps
        type in catArchiveTypes || ext in catArchiveExts -> Icons.Outlined.Archive
        else -> Icons.AutoMirrored.Outlined.InsertDriveFile
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun CategorySortAndGroupBottomSheet(
    categoryTitle: String,
    currentSort: DocsSortBy,
    currentGroup: DocsGroupBy,
    onSelectSort: (DocsSortBy) -> Unit,
    onSelectGroup: (DocsGroupBy) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = ExpressiveTheme.colors
    val appFont = LocalAppFont.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.container,
        contentColor = colors.text,
        dragHandle = { BottomSheetDefaults.DragHandle(color = colors.muted.copy(alpha = 0.4f)) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Text(
                text = "Sort & Group $categoryTitle",
                fontFamily = appFont,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = colors.text
            )
            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Group By",
                fontFamily = appFont,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.muted
            )
            Spacer(modifier = Modifier.height(8.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DocsGroupBy.entries.forEach { group ->
                    val selected = group == currentGroup
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectGroup(group) },
                        label = {
                            Text(
                                text = group.label,
                                fontFamily = appFont,
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                            )
                        },
                        leadingIcon = if (selected) {
                            {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        } else null,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = colors.accent.copy(alpha = 0.2f),
                            selectedLabelColor = colors.accent,
                            selectedLeadingIconColor = colors.accent,
                            containerColor = colors.card,
                            labelColor = colors.text
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = colors.line.copy(alpha = colors.lineAlpha),
                            selectedBorderColor = colors.accent
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = "Sort By",
                fontFamily = appFont,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.muted
            )
            Spacer(modifier = Modifier.height(8.dp))

            val sortOptions = DocsSortBy.entries
            sortOptions.forEachIndexed { idx, option ->
                val selected = option == currentSort
                val shape = orionSegmentedShape(idx, sortOptions.size, selected = selected, outerRadius = 18.dp, innerRadius = 6.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = if (idx < sortOptions.lastIndex) 3.dp else 0.dp)
                        .clip(shape)
                        .background(if (selected) colors.accent.copy(alpha = 0.16f) else colors.card)
                        .border(
                            width = if (selected) 1.dp else 0.5.dp,
                            color = if (selected) colors.accent else colors.line.copy(alpha = colors.lineAlpha * 0.7f),
                            shape = shape
                        )
                        .clickable {
                            onSelectSort(option)
                            onDismiss()
                        }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = option.label,
                        fontFamily = appFont,
                        fontSize = 14.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) colors.accent else colors.text
                    )
                    if (selected) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Selected",
                            tint = colors.accent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}
