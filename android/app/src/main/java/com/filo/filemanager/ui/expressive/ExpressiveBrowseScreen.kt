package com.filo.filemanager.ui.expressive

import android.content.Intent
import android.net.Uri
import android.os.Environment
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.automirrored.outlined.Launch
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filo.filemanager.AppAction
import com.filo.filemanager.AppState
import com.filo.filemanager.FileItem
import com.filo.filemanager.R
import com.filo.filemanager.SortMode
import com.filo.filemanager.ui.getFolderAccent
import com.filo.filemanager.ui.theme.LocalAppFont
import java.io.File

sealed class BrowseStoragePage {
    data class Storage(val item: ConnectedStorageItem) : BrowseStoragePage()
    object ConnectPrompt : BrowseStoragePage()
}

/**
 * Orion-styled Browse Screen:
 * - OrionSearchHeader (or OrionTopBar on ConnectPrompt)
 * - Active Storage switcher pill + item count bar
 * - Scrollable OrionChoicePill breadcrumbs
 * - Filter / Sort / Trash / View-toggle controls strip
 * - HorizontalPager across Internal / SD / Cloud / ConnectPrompt
 * - Segmented list rows & 24dp media/folder grid cards with contentType + key
 */
@Composable
fun ExpressiveBrowseScreen(
    state: AppState,
    onAction: (AppAction) -> Unit,
    onFileClick: (FileItem) -> Unit,
    onFileMenuClick: (FileItem) -> Unit,
    onMenuClick: () -> Unit = {},
    onTrashClick: () -> Unit = { onAction(AppAction.SetTrashScreenVisible(true)) },
    onOrganiseClick: () -> Unit = { onAction(AppAction.OrganiseDownloads) },
    onOpenNewConnection: () -> Unit = {},
    onConnectGoogleDrive: () -> Unit = {},
    onConnectMega: () -> Unit = {},
    onConnectDropbox: () -> Unit = {},
    onConnectNextcloud: () -> Unit = {},
    onConnectWebDav: () -> Unit = {},
    onConnectSftp: () -> Unit = {},
    onConnectFtp: () -> Unit = {},
    onConnectSmb: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    SideEffect {
        com.filo.filemanager.ui.TabSwitchLatencyTracker.onBrowseCompose(
            state.location,
            state.files.size,
            state.isLoading
        )
    }

    val colors = ExpressiveTheme.colors
    val context = LocalContext.current
    var showSortSheet by remember { mutableStateOf(false) }
    var showFilterSheet by remember { mutableStateOf(false) }
    var showStorageSheet by remember { mutableStateOf(false) }

    val rootPath = remember { Environment.getExternalStorageDirectory().absolutePath }

    // Narrow remember keys so AppState mutations like selection or scroll don't rebuild storage list
    val connectedStorages = remember(
        state.storageFreeGb,
        state.storageTotalGb,
        state.sdCardPath,
        state.sdCardStorageFreeGb,
        state.sdCardStorageTotalGb,
        state.isGoogleDriveAuthenticated,
        state.googleDriveAccountEmail,
        state.driveStorageTotalBytes,
        state.driveStorageFreeBytes,
        state.isMegaAuthenticated,
        state.megaAccountEmail,
        state.isDropboxAuthenticated,
        state.dropboxAccountEmail,
        state.smbState.savedConnections,
        state.ftpState.savedConnections,
        state.sftpState.savedConnections,
        state.webDavState.savedConnections,
        context
    ) {
        getConnectedStorages(state, context)
    }

    val hasCloudStorages = remember(connectedStorages) {
        connectedStorages.any { it.id != "internal" && it.id != "sd" }
    }

    val pages = remember(connectedStorages, hasCloudStorages) {
        val list = connectedStorages.map { BrowseStoragePage.Storage(it) }.toMutableList<BrowseStoragePage>()
        if (!hasCloudStorages) {
            list.add(BrowseStoragePage.ConnectPrompt)
        }
        list
    }

    val currentStorageId = remember(state.location, state.sdCardPath) {
        com.filo.filemanager.getStorageIdForLocation(state.location, state.sdCardPath)
    }

    val initialPageIndex = remember(pages) {
        val idx = pages.indexOfFirst { it is BrowseStoragePage.Storage && it.item.id == currentStorageId }
        if (idx >= 0) idx else 0
    }

    val pagerState = rememberPagerState(
        initialPage = initialPageIndex,
        pageCount = { pages.size }
    )

    val activeStorageItem = remember(currentStorageId, connectedStorages) {
        connectedStorages.find { it.id == currentStorageId } ?: connectedStorages.firstOrNull()
    }

    LaunchedEffect(currentStorageId) {
        val targetIndex = pages.indexOfFirst { it is BrowseStoragePage.Storage && it.item.id == currentStorageId }
        if (targetIndex >= 0 && targetIndex != pagerState.currentPage && !pagerState.isScrollInProgress) {
            pagerState.animateScrollToPage(targetIndex)
        }
    }

    LaunchedEffect(pagerState.settledPage) {
        val page = pages.getOrNull(pagerState.settledPage)
        if (page is BrowseStoragePage.Storage && page.item.id != currentStorageId) {
            onAction(AppAction.SwitchToStorage(page.item.id, page.item.location))
        }
    }

    val currentPageObj = pages.getOrNull(pagerState.currentPage)
    val isAtRoot = remember(state.location, currentStorageId, state.sdCardPath, state.driveFolderStack, currentPageObj) {
        when (currentPageObj) {
            is BrowseStoragePage.ConnectPrompt -> true
            is BrowseStoragePage.Storage -> {
                when {
                    currentStorageId == "internal" -> state.location == rootPath || state.location == "home" || !state.location.contains("/")
                    currentStorageId == "sd" -> {
                        val sdRoot = state.sdCardPath ?: "sd"
                        state.location == sdRoot || state.location == "sd"
                    }
                    currentStorageId == "drive" -> state.location == "drive" || state.driveFolderStack.isEmpty()
                    currentStorageId == "mega" -> state.location == "mega" || state.driveFolderStack.isEmpty()
                    currentStorageId == "dropbox" -> state.location == "dropbox" || state.driveFolderStack.isEmpty()
                    else -> state.location.endsWith(":/") || state.driveFolderStack.isEmpty()
                }
            }
            null -> true
        }
    }

    fun navigateUp() {
        if (state.location.startsWith("/")) {
            val parent = File(state.location).parent
            val minRoot = if (currentStorageId == "sd" && state.sdCardPath != null) state.sdCardPath!! else rootPath
            if (parent != null && parent.length >= minRoot.length) {
                onAction(AppAction.SetLocation(parent))
            } else {
                onAction(AppAction.SetLocation(minRoot))
            }
        } else if (state.driveFolderStack.isNotEmpty()) {
            onAction(AppAction.NavigateBackInDrive)
        } else {
            onAction(AppAction.SetLocation("home"))
        }
    }

    BackHandler(enabled = !state.isSelectionMode && state.selectedFiles.isEmpty()) {
        if (!isAtRoot) {
            navigateUp()
        } else {
            onAction(AppAction.SetLocation("home"))
        }
    }

    val headerSubtitle = when (currentPageObj) {
        is BrowseStoragePage.ConnectPrompt -> stringResource(R.string.browse_connect_storage)
        is BrowseStoragePage.Storage -> currentPageObj.item.name
        null -> activeStorageItem?.name ?: stringResource(R.string.internal_storage)
    }

    val currentStorageRoot = when (currentStorageId) {
        "internal" -> rootPath
        "sd" -> state.sdCardPath ?: "sd"
        else -> activeStorageItem?.location ?: rootPath
    }

    Column(modifier = modifier.fillMaxSize()) {
        // 1. Header
        if (currentPageObj is BrowseStoragePage.ConnectPrompt) {
            OrionTopBar(
                title = stringResource(R.string.nav_browse),
                subtitle = headerSubtitle,
                onSubtitleClick = { showStorageSheet = true },
                onBack = { onAction(AppAction.SetLocation("home")) },
                actions = {
                    OrionSettingsAndTrashActions(
                        onSettingsClick = { onAction(AppAction.SetShowSettingsScreen(true)) },
                        onTrashClick = onTrashClick,
                        trashBadgeCount = state.trashFiles.size
                    )
                }
            )
        } else {
            OrionSearchHeader(
                query = state.query,
                onQueryChange = { onAction(AppAction.SetQuery(it)) },
                placeholder = stringResource(R.string.search_files_hint),
                leadingIcon = if (isAtRoot) Icons.Outlined.Folder else Icons.AutoMirrored.Filled.ArrowBack,
                onLeadingClick = if (isAtRoot) onMenuClick else { { navigateUp() } },
                onSettingsClick = { onAction(AppAction.SetShowSettingsScreen(true)) },
                onMenuClick = onMenuClick,
                trailingPillIcon = Icons.Default.AutoAwesome,
                trailingPillTint = ExpressiveTokens.OrionAmber,
                onTrailingPillClick = onOrganiseClick,
                onTrashClick = onTrashClick,
                trashBadgeCount = state.trashFiles.size
            )
        }

        // 2. Storage Switcher + Controls Bar
        if (currentPageObj !is BrowseStoragePage.ConnectPrompt) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(colors.container)
                        .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), CircleShape)
                        .clickable { showStorageSheet = true }
                        .padding(start = 12.dp, end = 8.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = activeStorageItem?.icon ?: Icons.Outlined.Smartphone,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = headerSubtitle,
                        fontFamily = LocalAppFont.current,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Icon(
                        imageVector = Icons.Default.ArrowDropDown,
                        contentDescription = stringResource(R.string.switch_storage),
                        tint = colors.muted,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Text(
                    text = stringResource(R.string.home_n_items, state.files.size),
                    fontFamily = LocalAppFont.current,
                    fontSize = 12.sp,
                    color = colors.muted
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            // 3. Breadcrumbs
            Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                BrowseBreadcrumbs(
                    currentLocation = state.location,
                    rootPath = currentStorageRoot,
                    driveFolderStack = state.driveFolderStack,
                    currentFolderName = state.currentFolderName,
                    storageName = activeStorageItem?.name ?: "Storage",
                    onNavigate = { onAction(AppAction.SetLocation(it)) }
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // 4. Orion Filter & Sort Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OrionChoicePill(
                    selected = state.sortMode != SortMode.ALPHABETICAL,
                    label = when (state.sortMode) {
                        SortMode.ALPHABETICAL -> stringResource(R.string.sort_name)
                        SortMode.DATE -> stringResource(R.string.sort_date_modified)
                        SortMode.SIZE -> stringResource(R.string.sort_size_label)
                    },
                    icon = Icons.AutoMirrored.Outlined.Sort,
                    onClick = { showSortSheet = true }
                )

                OrionChoicePill(
                    selected = state.filter != "all",
                    label = if (state.filter != "all") {
                        when (state.filter) {
                            "image", "images" -> stringResource(R.string.cat_images)
                            "video", "videos" -> stringResource(R.string.cat_videos)
                            "audio" -> stringResource(R.string.cat_audio)
                            "doc", "docs" -> stringResource(R.string.cat_docs)
                            "apk", "apps" -> stringResource(R.string.cat_apps)
                            "archive", "archives" -> stringResource(R.string.cat_archives)
                            else -> state.filter.replaceFirstChar { it.uppercase() }
                        }
                    } else stringResource(R.string.filter_label),
                    icon = Icons.Outlined.FilterList,
                    onClick = { showFilterSheet = true }
                )

                Spacer(modifier = Modifier.weight(1f))

                OrionFilterIconButton(
                    icon = if (state.isListMode) Icons.Default.GridView else Icons.AutoMirrored.Filled.ViewList,
                    contentDescription = stringResource(R.string.common_toggle_view),
                    onClick = { onAction(AppAction.ToggleViewMode) }
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
        }

        // 5. Storage Pager
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) { pageIndex ->
            val page = pages[pageIndex]
            when (page) {
                is BrowseStoragePage.ConnectPrompt -> {
                    ConnectCloudPromptContent(
                        onConnectGoogleDrive = onConnectGoogleDrive,
                        onConnectMega = onConnectMega,
                        onConnectDropbox = onConnectDropbox,
                        onConnectNextcloud = onConnectNextcloud,
                        onConnectWebDav = onConnectWebDav,
                        onConnectSftp = onConnectSftp,
                        onConnectFtp = onConnectFtp,
                        onConnectSmb = onConnectSmb
                    )
                }
                is BrowseStoragePage.Storage -> {
                    val isActivePage = page.item.id == currentStorageId
                    var showSkeleton by remember(page.item.id) { mutableStateOf(false) }
                    LaunchedEffect(isActivePage, state.isLoading, state.location) {
                        if (!isActivePage || state.isLoading) {
                            kotlinx.coroutines.delay(110L)
                            showSkeleton = true
                        } else {
                            showSkeleton = false
                        }
                    }
                    Box(modifier = Modifier.fillMaxSize()) {
                        if (!isActivePage || state.isLoading) {
                            if (showSkeleton) {
                                OrionListSkeleton(rows = 7)
                            }
                        } else if (state.errorMessage != null && state.files.isEmpty()) {
                            StorageErrorCard(
                                message = state.errorMessage,
                                onRetry = { onAction(AppAction.Reload) },
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                        } else if ((state.location.contains("Android/data") || state.location.contains("Android/obb")) && !state.hasShizuku) {
                            ShizukuRestrictedAccessCard(
                                location = state.location,
                                onAction = onAction,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                        } else if (state.files.isEmpty()) {
                            OrionEmptyState(
                                icon = if (currentStorageId == "drive") Icons.Outlined.Cloud else Icons.Outlined.FolderOpen,
                                title = stringResource(R.string.this_folder_empty),
                                body = if (currentStorageId == "drive") "Pick files from Google Drive to view them here." else "Nothing in this folder yet.",
                                accent = ExpressiveTokens.OrionBlue,
                                actionLabel = if (currentStorageId == "drive") stringResource(R.string.select_files_from_drive) else null,
                                onAction = if (currentStorageId == "drive") onConnectGoogleDrive else null
                            )
                        } else if (state.isListMode) {
                            val totalCount = state.files.size
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                                contentPadding = PaddingValues(bottom = 130.dp)
                            ) {
                                itemsIndexed(
                                    items = state.files,
                                    key = { _, file -> file.path },
                                    contentType = { _, file -> if (file.type == "folder") "browse_folder" else "browse_file" }
                                ) { index, file ->
                                    BrowseListRow(
                                        file = file,
                                        isSelected = state.selectedFiles.contains(file.id),
                                        onSelect = { onAction(AppAction.ToggleSelection(file.id)) },
                                        onClick = { onFileClick(file) },
                                        onMenuClick = { onFileMenuClick(file) },
                                        index = index,
                                        totalCount = totalCount
                                    )
                                }
                            }
                        } else {
                            val columns = state.gridColumns.coerceIn(2, 4)
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(columns),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                contentPadding = PaddingValues(bottom = 130.dp)
                            ) {
                                items(
                                    items = state.files,
                                    key = { it.path },
                                    contentType = { if (it.type == "folder") "browse_grid_folder" else "browse_grid_file" }
                                ) { file ->
                                    BrowseGridCard(
                                        file = file,
                                        isSelected = state.selectedFiles.contains(file.id),
                                        onSelect = { onAction(AppAction.ToggleSelection(file.id)) },
                                        onClick = { onFileClick(file) },
                                        onMenuClick = { onFileMenuClick(file) },
                                        columns = columns
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showStorageSheet) {
        StorageSwitcherBottomSheet(
            state = state,
            currentStorageId = currentStorageId,
            onDismissRequest = { showStorageSheet = false },
            onSelectStorage = { location ->
                val stId = com.filo.filemanager.getStorageIdForLocation(location, state.sdCardPath)
                onAction(AppAction.SwitchToStorage(stId, location))
                showStorageSheet = false
            },
            onAddConnection = {
                showStorageSheet = false
                onOpenNewConnection()
            },
            onLogoutStorage = { storage ->
                when {
                    storage.id == "drive" -> onAction(AppAction.SetGoogleDriveAuthStatus(false, null))
                    storage.id == "mega" -> onAction(AppAction.SetMegaAuthStatus(false, null, null))
                    storage.id == "dropbox" -> onAction(AppAction.SetDropboxAuthStatus(false, null))
                    storage.id.startsWith("smb_") -> {
                        val smbId = storage.id.removePrefix("smb_")
                        onAction(AppAction.SmbAction.DeleteConnection(smbId))
                        onAction(AppAction.SmbAction.Disconnect(smbId))
                    }
                    storage.id.startsWith("ftp_") -> {
                        val ftpId = storage.id.removePrefix("ftp_")
                        onAction(AppAction.FtpAction.DeleteConnection(ftpId))
                        onAction(AppAction.FtpAction.Disconnect(ftpId))
                    }
                    storage.id.startsWith("sftp_") -> {
                        val sftpId = storage.id.removePrefix("sftp_")
                        onAction(AppAction.SftpAction.DeleteConnection(sftpId))
                        onAction(AppAction.SftpAction.Disconnect(sftpId))
                    }
                    storage.id.startsWith("webdav_") || storage.id.startsWith("nextcloud_") -> {
                        val webdavId = storage.id.substringAfter("_")
                        onAction(AppAction.WebDavAction.DeleteConnection(webdavId))
                        onAction(AppAction.WebDavAction.Disconnect(webdavId))
                    }
                }
                val internalRoot = Environment.getExternalStorageDirectory().absolutePath
                onAction(AppAction.SwitchToStorage("internal", internalRoot))
                showStorageSheet = false
            }
        )
    }

    if (showSortSheet) {
        SortBottomSheet(
            currentMode = state.sortMode,
            onDismiss = { showSortSheet = false },
            onSelectMode = {
                onAction(AppAction.SetSortMode(it))
                showSortSheet = false
            }
        )
    }

    if (showFilterSheet) {
        FilterBottomSheet(
            currentFilter = state.filter,
            onDismiss = { showFilterSheet = false },
            onSelectFilter = {
                onAction(AppAction.SetFilter(it))
                showFilterSheet = false
            }
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════
// BREADCRUMBS
// ═══════════════════════════════════════════════════════════════════════

@Composable
internal fun BrowseBreadcrumbs(
    currentLocation: String,
    rootPath: String,
    driveFolderStack: List<Pair<String, String>> = emptyList(),
    currentFolderName: String? = null,
    storageName: String = "Storage",
    onNavigate: (String) -> Unit
) {
    val colors = ExpressiveTheme.colors
    val scrollState = rememberScrollState()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(scrollState),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        val isLocalPath = currentLocation.startsWith("/")
        val isRoot = if (isLocalPath) {
            currentLocation == rootPath || currentLocation.length <= rootPath.length
        } else {
            driveFolderStack.isEmpty() && (
                currentLocation == rootPath ||
                    currentLocation == "drive" ||
                    currentLocation == "mega" ||
                    currentLocation == "dropbox" ||
                    currentLocation.endsWith(":/")
                )
        }

        BreadcrumbChip(
            label = storageName,
            active = isRoot,
            onClick = { onNavigate(rootPath) }
        )

        if (isLocalPath) {
            if (currentLocation.startsWith(rootPath) && currentLocation.length > rootPath.length) {
                val relative = currentLocation.removePrefix(rootPath).removePrefix("/")
                val segments = relative.split("/").filter { it.isNotEmpty() }
                var accumulated = rootPath

                segments.forEachIndexed { index, seg ->
                    Text("/", color = colors.muted, fontSize = 12.sp)
                    accumulated = "$accumulated/$seg"
                    val target = accumulated
                    val isLast = index == segments.size - 1
                    BreadcrumbChip(
                        label = seg,
                        active = isLast,
                        onClick = { onNavigate(target) }
                    )
                }
            }
        } else {
            driveFolderStack.forEach { (stackLoc, stackName) ->
                Text("/", color = colors.muted, fontSize = 12.sp)
                BreadcrumbChip(
                    label = stackName,
                    active = false,
                    onClick = { onNavigate(stackLoc) }
                )
            }
            if (currentFolderName != null && !isRoot) {
                Text("/", color = colors.muted, fontSize = 12.sp)
                BreadcrumbChip(
                    label = currentFolderName,
                    active = true,
                    onClick = {}
                )
            }
        }
    }
}

@Composable
private fun BreadcrumbChip(
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    val colors = ExpressiveTheme.colors
    val shape = RoundedCornerShape(if (active) 12.dp else 16.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(if (active) colors.accent else colors.container)
            .then(
                if (!active) Modifier.border(1.dp, colors.line.copy(alpha = colors.lineAlpha), shape)
                else Modifier
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            fontFamily = LocalAppFont.current,
            fontSize = 12.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            color = if (active) colors.ink else colors.text,
            maxLines = 1
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════
// ERROR & SHIZUKU CARDS
// ═══════════════════════════════════════════════════════════════════════

@Composable
private fun StorageErrorCard(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ExpressiveTheme.colors
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OrionEmptyState(
            icon = Icons.Outlined.CloudOff,
            title = stringResource(R.string.failed_to_load_files),
            body = message,
            accent = ExpressiveTokens.OrionRose,
            actionLabel = stringResource(R.string.retry),
            onAction = onRetry
        )
    }
}

@Composable
private fun ShizukuRestrictedAccessCard(
    location: String,
    onAction: (AppAction) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ExpressiveTheme.colors
    val context = LocalContext.current
    var isShizukuRunning by remember { mutableStateOf(false) }

    val isShizukuInstalled = remember(context) {
        try {
            context.packageManager.getPackageInfo("moe.shizuku.privileged.api", 0) != null
        } catch (_: Exception) {
            false
        }
    }

    LaunchedEffect(location) {
        while (true) {
            val running = try { rikka.shizuku.Shizuku.pingBinder() } catch (_: Exception) { false }
            isShizukuRunning = running
            if (running) {
                val hasPerm = try {
                    rikka.shizuku.Shizuku.checkSelfPermission() == android.content.pm.PackageManager.PERMISSION_GRANTED
                } catch (_: Exception) {
                    false
                }
                if (hasPerm) {
                    onAction(AppAction.Reload)
                    break
                }
            }
            kotlinx.coroutines.delay(2000)
        }
    }

    val statusText = when {
        isShizukuRunning -> stringResource(R.string.shizuku_running_desc)
        isShizukuInstalled -> stringResource(R.string.shizuku_not_running_desc)
        else -> stringResource(R.string.shizuku_not_installed_desc)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        OrionInfoCard(
            icon = Icons.Outlined.Lock,
            title = stringResource(R.string.access_restricted_title),
            body = "${stringResource(R.string.access_restricted_desc)}\n\n$statusText",
            accent = ExpressiveTokens.OrionCaution
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            when {
                isShizukuRunning -> {
                    Button(
                        onClick = { onAction(AppAction.RequestShizukuAccess) },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = colors.ink
                        )
                    ) {
                        Icon(Icons.Outlined.Security, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.grant_access_action), fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                    }
                }
                isShizukuInstalled -> {
                    Button(
                        onClick = {
                            val launchIntent = context.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
                            if (launchIntent != null) context.startActivity(launchIntent)
                        },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = colors.ink
                        )
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.Launch, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.open_shizuku_action), fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    OutlinedButton(
                        onClick = { onAction(AppAction.Reload) },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Text(stringResource(R.string.check_again_action), fontWeight = FontWeight.SemiBold, color = colors.text, maxLines = 1, softWrap = false)
                    }
                }
                else -> {
                    Button(
                        onClick = {
                            val playIntent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=moe.shizuku.privileged.api")).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            try {
                                context.startActivity(playIntent)
                            } catch (_: Exception) {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=moe.shizuku.privileged.api")).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                )
                            }
                        },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = colors.ink
                        )
                    ) {
                        Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.install_shizuku_action), fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    OutlinedButton(
                        onClick = { onAction(AppAction.RequestShizukuAccess) },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Text(stringResource(R.string.grant_access_action), fontWeight = FontWeight.SemiBold, color = colors.text, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════
// CONNECT CLOUD PROMPT
// ═══════════════════════════════════════════════════════════════════════

private data class BrowseAddStorageOption(
    val name: String,
    val icon: ImageVector,
    val pastelKey: String,
    val polygonIdx: Int,
    val onClick: () -> Unit
)

@Composable
private fun BrowseAddStorageTile(
    option: BrowseAddStorageOption,
    modifier: Modifier = Modifier
) {
    val colors = ExpressiveTheme.colors
    val semantic = ExpressiveTokens.categorySemantic(option.pastelKey)
    val (bg, fg) = orionTonal(semantic)
    val shape = remember(option.polygonIdx) {
        OrionShapes.shapeOf(OrionShapes.BlobPolygons[option.polygonIdx % OrionShapes.BlobPolygons.size])
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .orionSpringClick(RoundedCornerShape(18.dp), onClick = option.onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(58.dp)
                .background(bg, shape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = option.icon,
                contentDescription = option.name,
                tint = fg,
                modifier = Modifier.size(25.dp)
            )
        }
        Spacer(modifier = Modifier.height(7.dp))
        Text(
            text = option.name,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = LocalAppFont.current,
            color = colors.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ConnectCloudPromptContent(
    onConnectGoogleDrive: () -> Unit,
    onConnectMega: () -> Unit,
    onConnectDropbox: () -> Unit,
    onConnectNextcloud: () -> Unit,
    onConnectWebDav: () -> Unit,
    onConnectSftp: () -> Unit,
    onConnectFtp: () -> Unit,
    onConnectSmb: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ExpressiveTheme.colors
    val (heroBg, heroFg) = orionTonal(ExpressiveTokens.OrionSky)

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = 130.dp)
    ) {
        item(key = "cloud_hero") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .background(heroBg)
                    .padding(20.dp)
            ) {
                OrionSpinner(
                    polygon = OrionShapes.Cookie12Sided,
                    color = heroFg.copy(alpha = 0.08f),
                    size = 128.dp,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = 24.dp, y = 26.dp)
                )
                Column {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .background(heroFg.copy(alpha = 0.14f), OrionShapes.Cookie9Shape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Cloud,
                            contentDescription = null,
                            tint = heroFg,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = stringResource(R.string.connect_cloud_storage),
                        fontFamily = LocalAppFont.current,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = heroFg
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.connect_cloud_desc),
                        fontFamily = LocalAppFont.current,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = heroFg.copy(alpha = 0.85f)
                    )
                }
            }
        }

        item(key = "cloud_providers_title") {
            OrionSectionHeader(
                title = stringResource(R.string.cloud_network_drives),
                subtitle = stringResource(R.string.browse_swipe_switch_hint),
                modifier = Modifier.padding(horizontal = 0.dp)
            )
        }

        item(key = "cloud_providers_grid") {
            val providers = listOf(
                BrowseAddStorageOption("Google", Icons.Outlined.Cloud, "images", 0, onConnectGoogleDrive),
                BrowseAddStorageOption("Mega", Icons.Outlined.Cloud, "archives", 1, onConnectMega),
                BrowseAddStorageOption("Dropbox", Icons.Outlined.Cloud, "videos", 2, onConnectDropbox),
                BrowseAddStorageOption("SMB (NAS)", Icons.Outlined.Dns, "large", 3, onConnectSmb),
                BrowseAddStorageOption("Nextcloud", Icons.Outlined.CloudSync, "downloads", 4, onConnectNextcloud),
                BrowseAddStorageOption("WebDAV", Icons.Outlined.Http, "docs", 5, onConnectWebDav),
                BrowseAddStorageOption("SFTP", Icons.Outlined.Security, "apps", 6, onConnectSftp),
                BrowseAddStorageOption("FTP", Icons.Outlined.FolderShared, "audio", 0, onConnectFtp)
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(colors.container)
                    .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), RoundedCornerShape(26.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    providers.take(4).forEach { p ->
                        BrowseAddStorageTile(option = p, modifier = Modifier.weight(1f))
                    }
                }
                Row(modifier = Modifier.fillMaxWidth()) {
                    providers.drop(4).take(4).forEach { p ->
                        BrowseAddStorageTile(option = p, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════
// LIST ROW & GRID CARD (Preserved internal signatures for ExpressiveCloudScreen)
// ═══════════════════════════════════════════════════════════════════════

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BrowseListRow(
    file: FileItem,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onClick: () -> Unit,
    onMenuClick: () -> Unit,
    index: Int = 0,
    totalCount: Int = 1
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
internal fun BrowseGridCard(
    file: FileItem,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onClick: () -> Unit,
    onMenuClick: () -> Unit,
    columns: Int = 2
) {
    val colors = ExpressiveTheme.colors
    val roundness = LocalCornerRoundness.current
    val baseRadius = when {
        columns >= 4 -> 16f
        columns == 3 -> 20f
        else -> 24f
    }
    val cardShape = RoundedCornerShape((baseRadius * (roundness * 2).coerceIn(0f, 2f)).dp)

    val iconSize = when {
        columns >= 4 -> 36.dp
        columns == 3 -> 44.dp
        else -> 52.dp
    }
    val cardPadding = when {
        columns >= 4 -> 8.dp
        columns == 3 -> 10.dp
        else -> 14.dp
    }
    val titleFontSize = when {
        columns >= 4 -> 11.5.sp
        columns == 3 -> 12.5.sp
        else -> 13.5.sp
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (file.isHidden) 0.55f else 1f)
            .clip(cardShape)
            .background(if (isSelected) colors.accent.copy(alpha = 0.22f) else colors.container)
            .border(
                if (isSelected) 2.dp else 1.dp,
                if (isSelected) colors.accent else colors.line.copy(alpha = colors.lineAlpha),
                cardShape
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onSelect
            )
    ) {
        IconButton(
            onClick = onMenuClick,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(if (columns >= 4) 2.dp else 6.dp)
                .size(if (columns >= 4) 22.dp else 28.dp)
        ) {
            Icon(
                Icons.Default.MoreVert,
                contentDescription = stringResource(R.string.common_menu),
                tint = colors.muted,
                modifier = Modifier.size(if (columns >= 4) 14.dp else 16.dp)
            )
        }

        Column(
            modifier = Modifier.padding(cardPadding),
            verticalArrangement = Arrangement.spacedBy(if (columns >= 4) 6.dp else if (columns == 3) 8.dp else 12.dp)
        ) {
            ExpressiveFileThumbnail(
                file = file,
                isSelected = isSelected,
                size = iconSize,
                lobes = cookieLobesForName(file.name)
            )

            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = file.name,
                    fontFamily = LocalAppFont.current,
                    fontSize = titleFontSize,
                    lineHeight = if (columns >= 4) 14.sp else if (columns == 3) 16.sp else 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                val metaText = if (file.type == "folder") {
                    rememberFolderMeta(file)
                } else {
                    formatFileMeta(file)
                }
                Text(
                    text = metaText,
                    fontFamily = LocalAppFont.current,
                    fontSize = if (columns >= 4) 10.sp else 11.5.sp,
                    lineHeight = if (columns >= 4) 13.sp else 14.sp,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun fileTypeCategory(name: String): String {
    val ext = name.substringAfterLast('.', "").lowercase()
    return when (ext) {
        "jpg", "jpeg", "png", "gif", "webp" -> "images"
        "mp4", "mkv", "mov", "webm" -> "videos"
        "mp3", "flac", "wav", "m4a", "ogg" -> "audio"
        "pdf", "doc", "docx", "txt" -> "docs"
        "apk" -> "apps"
        "zip", "rar", "7z", "tar" -> "archives"
        else -> "large"
    }
}

// ═══════════════════════════════════════════════════════════════════════
// SORT & FILTER BOTTOM SHEETS (Orion Segmented Sheet Rows)
// ═══════════════════════════════════════════════════════════════════════

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SortBottomSheet(
    currentMode: SortMode,
    onDismiss: () -> Unit,
    onSelectMode: (SortMode) -> Unit
) {
    val colors = ExpressiveTheme.colors
    val options = listOf(
        SortMode.ALPHABETICAL to stringResource(R.string.sort_name),
        SortMode.DATE to stringResource(R.string.sort_date_modified),
        SortMode.SIZE to stringResource(R.string.sort_size_label)
    )
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        dragHandle = null,
        containerColor = colors.container,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        ExpressiveSheetContent(
            title = stringResource(R.string.sort_by),
            icon = Icons.AutoMirrored.Outlined.Sort,
            accent = ExpressiveTokens.OrionBlue
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                options.forEachIndexed { idx, (mode, label) ->
                    val isSelected = mode == currentMode
                    val shape = orionSegmentedShape(idx, options.size, selected = isSelected)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(if (isSelected) colors.accent else colors.card)
                            .clickable { onSelectMode(mode) }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = label,
                            fontFamily = LocalAppFont.current,
                            fontSize = 15.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (isSelected) colors.ink else colors.text,
                            modifier = Modifier.weight(1f)
                        )
                        if (isSelected) {
                            Icon(Icons.Default.Check, contentDescription = null, tint = colors.ink, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FilterBottomSheet(
    currentFilter: String,
    onDismiss: () -> Unit,
    onSelectFilter: (String) -> Unit
) {
    val colors = ExpressiveTheme.colors
    val options = listOf(
        "all" to stringResource(R.string.all_files),
        "image" to stringResource(R.string.cat_images),
        "video" to stringResource(R.string.cat_videos),
        "audio" to stringResource(R.string.cat_audio),
        "doc" to stringResource(R.string.cat_docs),
        "apk" to stringResource(R.string.cat_apps),
        "archive" to stringResource(R.string.cat_archives)
    )
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        dragHandle = null,
        containerColor = colors.container,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        ExpressiveSheetContent(
            title = stringResource(R.string.filter_label),
            icon = Icons.Outlined.FilterList,
            accent = ExpressiveTokens.OrionTeal
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                options.forEachIndexed { idx, (filter, label) ->
                    val isSelected = filter == currentFilter
                    val shape = orionSegmentedShape(idx, options.size, selected = isSelected)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(if (isSelected) colors.accent else colors.card)
                            .clickable { onSelectFilter(filter) }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = label,
                            fontFamily = LocalAppFont.current,
                            fontSize = 15.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (isSelected) colors.ink else colors.text,
                            modifier = Modifier.weight(1f)
                        )
                        if (isSelected) {
                            Icon(Icons.Default.Check, contentDescription = null, tint = colors.ink, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}
