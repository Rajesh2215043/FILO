package com.filo.filemanager.ui.expressive

import com.filo.filemanager.R
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filo.filemanager.AppAction
import com.filo.filemanager.AppState
import com.filo.filemanager.FileItem
import com.filo.filemanager.haptics.LocalHaptics
import com.filo.filemanager.ui.theme.LocalAppFont

data class CloudConnection(
    val id: String,
    val name: String,
    val accountInfo: String,
    val rootLocation: String,
    val icon: ImageVector,
    val category: String,
    val totalBytes: Long = 0L,
    val freeBytes: Long = 0L
)

/**
 * Orion-styled Cloud & NAS Screen:
 * - Disconnected: OrionEmptyState + OrionShapes.BlobPolygons 4x2 provider grid
 * - Connected: Hero tonal account banner with swipe switching, pagination pills,
 *   disconnect pill, BrowseBreadcrumbs, OrionChoicePill controls, and segmented list / 24dp grid.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpressiveCloudScreen(
    state: AppState,
    onAction: (AppAction) -> Unit,
    onConnectGoogleDrive: () -> Unit,
    onConnectMega: () -> Unit,
    onConnectDropbox: () -> Unit,
    onConnectNextcloud: () -> Unit,
    onConnectWebDav: () -> Unit,
    onConnectSftp: () -> Unit,
    onConnectFtp: () -> Unit,
    onConnectSmb: () -> Unit,
    onLogoutGoogleDrive: () -> Unit = {},
    onFileClick: (FileItem) -> Unit = {},
    onFileMenuClick: (FileItem) -> Unit = {},
    onMenuClick: () -> Unit = {},
    onTrashClick: () -> Unit = { onAction(AppAction.SetTrashScreenVisible(true)) },
    modifier: Modifier = Modifier
) {
    val colors = ExpressiveTheme.colors
    val haptics = LocalHaptics.current
    var showSortSheet by remember { mutableStateOf(false) }
    var showFilterSheet by remember { mutableStateOf(false) }
    var showLogoutConfirmForConn by remember { mutableStateOf<CloudConnection?>(null) }

    val activeConnections = remember(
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
        state.webDavState.savedConnections
    ) {
        val list = mutableListOf<CloudConnection>()
        if (state.isGoogleDriveAuthenticated) {
            list.add(
                CloudConnection(
                    id = "drive",
                    name = "Google Drive",
                    accountInfo = state.googleDriveAccountEmail ?: "Connected",
                    rootLocation = "drive",
                    icon = Icons.Outlined.Cloud,
                    category = "docs",
                    totalBytes = state.driveStorageTotalBytes,
                    freeBytes = state.driveStorageFreeBytes
                )
            )
        }
        if (state.isMegaAuthenticated) {
            list.add(
                CloudConnection(
                    id = "mega",
                    name = "Mega",
                    accountInfo = state.megaAccountEmail ?: "Connected",
                    rootLocation = "mega",
                    icon = Icons.Outlined.Cloud,
                    category = "archives"
                )
            )
        }
        if (state.isDropboxAuthenticated) {
            list.add(
                CloudConnection(
                    id = "dropbox",
                    name = "Dropbox",
                    accountInfo = state.dropboxAccountEmail ?: "Connected",
                    rootLocation = "dropbox",
                    icon = Icons.Outlined.Cloud,
                    category = "videos"
                )
            )
        }
        state.smbState.savedConnections.forEach { conn ->
            list.add(
                CloudConnection(
                    id = "smb_${conn.id}",
                    name = conn.displayName.ifBlank { conn.host },
                    accountInfo = "SMB · ${conn.host}",
                    rootLocation = "smb_${conn.id}:/",
                    icon = Icons.Outlined.Dns,
                    category = "large"
                )
            )
        }
        state.ftpState.savedConnections.forEach { conn ->
            list.add(
                CloudConnection(
                    id = "ftp_${conn.id}",
                    name = conn.displayName.ifBlank { conn.host },
                    accountInfo = "FTP · ${conn.host}",
                    rootLocation = "ftp_${conn.id}:/",
                    icon = Icons.Outlined.FolderShared,
                    category = "audio"
                )
            )
        }
        state.sftpState.savedConnections.forEach { conn ->
            list.add(
                CloudConnection(
                    id = "sftp_${conn.id}",
                    name = conn.displayName.ifBlank { conn.host },
                    accountInfo = "SFTP · ${conn.host}",
                    rootLocation = "sftp_${conn.id}:/",
                    icon = Icons.Outlined.Security,
                    category = "apps"
                )
            )
        }
        state.webDavState.savedConnections.forEach { conn ->
            val prefix = if (conn.isNextcloud) "nextcloud" else "webdav"
            list.add(
                CloudConnection(
                    id = "${prefix}_${conn.id}",
                    name = conn.displayName.ifBlank { if (conn.isNextcloud) "Nextcloud" else "WebDAV" },
                    accountInfo = if (conn.isNextcloud) "Nextcloud · ${conn.serverUrl}" else "WebDAV · ${conn.serverUrl}",
                    rootLocation = "${prefix}_${conn.id}:/",
                    icon = Icons.Outlined.CloudSync,
                    category = "downloads"
                )
            )
        }
        list
    }

    val currentConnectionIndex = remember(state.location, activeConnections) {
        val idx = activeConnections.indexOfFirst { conn ->
            state.location == conn.rootLocation ||
                state.location.startsWith("${conn.id}:") ||
                (conn.id == "drive" && state.location.startsWith("drive")) ||
                (conn.id == "mega" && state.location.startsWith("mega")) ||
                (conn.id == "dropbox" && state.location.startsWith("dropbox"))
        }
        if (idx >= 0) idx else 0
    }

    LaunchedEffect(activeConnections, state.location) {
        if (state.location == "cloud" && activeConnections.isNotEmpty()) {
            onAction(AppAction.SetLocation(activeConnections[0].rootLocation))
        }
    }

    if (activeConnections.isEmpty()) {
        LazyColumn(
            modifier = modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 130.dp)
        ) {
            item(key = "cloud_header") {
                ExpressiveScreenHeader(
                    title = stringResource(R.string.cloud_nas_title),
                    subtitle = stringResource(R.string.cloud_nas_sub),
                    leftIcon = Icons.Default.Menu,
                    onLeftClick = onMenuClick,
                    leftDescription = stringResource(R.string.nav_open_menu),
                    rightAction = {
                        OrionSettingsAndTrashActions(
                            onSettingsClick = { onAction(AppAction.SetShowSettingsScreen(true)) },
                            onTrashClick = onTrashClick,
                            trashBadgeCount = state.trashFiles.size
                        )
                    },
                    showSearch = false,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }

            item(key = "cloud_empty") {
                OrionEmptyState(
                    icon = Icons.Outlined.CloudQueue,
                    title = stringResource(R.string.cloud_none_connected),
                    body = stringResource(R.string.cloud_link_hint),
                    accent = ExpressiveTokens.OrionSky
                )
            }

            item(key = "add_storage_title") {
                OrionSectionHeader(
                    title = stringResource(R.string.cloud_add_storage),
                    subtitle = stringResource(R.string.cloud_add_storage_sub)
                )
            }

            item(key = "add_storage_grid") {
                val providers = listOf(
                    AddStorageOption("Mega", Icons.Outlined.Cloud, "archives", 0, onConnectMega),
                    AddStorageOption("Dropbox", Icons.Outlined.Cloud, "videos", 1, onConnectDropbox),
                    AddStorageOption("Nextcloud", Icons.Outlined.CloudSync, "downloads", 2, onConnectNextcloud),
                    AddStorageOption("WebDAV", Icons.Outlined.Http, "docs", 3, onConnectWebDav),
                    AddStorageOption("SFTP", Icons.Outlined.Security, "apps", 4, onConnectSftp),
                    AddStorageOption("FTP", Icons.Outlined.FolderShared, "audio", 5, onConnectFtp),
                    AddStorageOption("SMB", Icons.Outlined.Dns, "large", 6, onConnectSmb),
                    AddStorageOption("Google", Icons.Outlined.Cloud, "images", 0, onConnectGoogleDrive)
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(26.dp))
                        .background(colors.container)
                        .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), RoundedCornerShape(26.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        providers.take(4).forEach { p ->
                            AddStorageTile(option = p, modifier = Modifier.weight(1f))
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth()) {
                        providers.drop(4).take(4).forEach { p ->
                            AddStorageTile(option = p, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    } else {
        val activeConn = activeConnections.getOrElse(currentConnectionIndex) { activeConnections[0] }
        val isAtRoot = state.location == activeConn.rootLocation
        var dragOffset by remember { mutableFloatStateOf(0f) }
        val density = LocalDensity.current
        val swipeThresholdPx = with(density) { 36.dp.toPx() }

        fun switchConnection(targetIndex: Int) {
            val safeIndex = (targetIndex + activeConnections.size) % activeConnections.size
            if (safeIndex != currentConnectionIndex) {
                haptics.tap()
                onAction(AppAction.SetLocation(activeConnections[safeIndex].rootLocation))
            }
        }

        val connSemantic = ExpressiveTokens.categorySemantic(activeConn.category)
        val (heroBg, heroFg) = orionTonal(connSemantic)

        Column(modifier = modifier.fillMaxSize()) {
            // Top bar
            ExpressiveScreenHeader(
                title = stringResource(R.string.cloud_nas_title),
                subtitle = stringResource(R.string.cloud_connected_count, activeConnections.size),
                leftIcon = if (!isAtRoot) Icons.AutoMirrored.Filled.ArrowBack else Icons.Default.Menu,
                onLeftClick = {
                    if (!isAtRoot) {
                        if (state.location.startsWith("drive") || state.location.startsWith("mega") || state.location.startsWith("dropbox")) {
                            onAction(AppAction.NavigateBackInDrive)
                        } else if (state.location.contains("/")) {
                            val parent = state.location.substringBeforeLast("/")
                            onAction(AppAction.SetLocation(parent.ifEmpty { activeConn.rootLocation }))
                        } else {
                            onAction(AppAction.SetLocation(activeConn.rootLocation))
                        }
                    } else {
                        onMenuClick()
                    }
                },
                leftDescription = if (!isAtRoot) stringResource(R.string.nav_navigate_back) else stringResource(R.string.nav_open_menu),
                rightAction = {
                    OrionSettingsAndTrashActions(
                        onSettingsClick = { onAction(AppAction.SetShowSettingsScreen(true)) },
                        onTrashClick = onTrashClick,
                        trashBadgeCount = state.trashFiles.size
                    )
                },
                showSearch = false,
                modifier = Modifier.padding(horizontal = 16.dp)
            )

            // Orion Swipeable Hero Connection Banner
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(heroBg)
                    .pointerInput(activeConnections.size, currentConnectionIndex) {
                        if (activeConnections.size > 1) {
                            detectHorizontalDragGestures(
                                onDragEnd = {
                                    if (dragOffset < -swipeThresholdPx) {
                                        switchConnection(currentConnectionIndex + 1)
                                    } else if (dragOffset > swipeThresholdPx) {
                                        switchConnection(currentConnectionIndex - 1)
                                    }
                                    dragOffset = 0f
                                },
                                onDragCancel = { dragOffset = 0f },
                                onHorizontalDrag = { _, dragAmount -> dragOffset += dragAmount }
                            )
                        }
                    }
                    .padding(16.dp)
            ) {
                OrionSpinner(
                    polygon = OrionShapes.Cookie12Sided,
                    color = heroFg.copy(alpha = 0.08f),
                    size = 116.dp,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = 22.dp, y = 26.dp)
                )

                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .background(heroFg.copy(alpha = 0.15f), OrionShapes.Cookie9Shape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(activeConn.icon, contentDescription = null, tint = heroFg, modifier = Modifier.size(21.dp))
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = activeConn.name,
                                fontFamily = LocalAppFont.current,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = heroFg,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = activeConn.accountInfo.ifEmpty { "Connected storage" },
                                fontFamily = LocalAppFont.current,
                                fontSize = 12.5.sp,
                                color = heroFg.copy(alpha = 0.82f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (activeConnections.size > 1) {
                            IconButton(
                                onClick = { switchConnection(currentConnectionIndex - 1) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Default.ChevronLeft, contentDescription = stringResource(R.string.previous_track), tint = heroFg)
                            }
                            IconButton(
                                onClick = { switchConnection(currentConnectionIndex + 1) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Default.ChevronRight, contentDescription = stringResource(R.string.next_track), tint = heroFg)
                            }
                        }

                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(heroFg.copy(alpha = 0.14f))
                                .clickable {
                                    haptics.tap()
                                    showLogoutConfirmForConn = activeConn
                                }
                                .padding(horizontal = 11.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.disconnect_action),
                                fontFamily = LocalAppFont.current,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = heroFg
                            )
                        }
                    }

                    if (activeConnections.size > 1) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            activeConnections.forEachIndexed { index, _ ->
                                val isSelected = index == currentConnectionIndex
                                Box(
                                    modifier = Modifier
                                        .height(5.dp)
                                        .width(if (isSelected) 20.dp else 6.dp)
                                        .clip(CircleShape)
                                        .background(if (isSelected) heroFg else heroFg.copy(alpha = 0.35f))
                                        .clickable { switchConnection(index) }
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (!isAtRoot) {
                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                    BrowseBreadcrumbs(
                        currentLocation = state.location,
                        rootPath = activeConn.rootLocation,
                        storageName = activeConn.name,
                        onNavigate = { onAction(AppAction.SetLocation(it)) }
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
            }

            // Controls bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OrionChoicePill(
                    selected = !state.sortPreference.isDefault() || state.isFolderSortOverride,
                    label = buildString {
                        append(state.sortPreference.field.shortLabel)
                        append(if (state.sortPreference.direction == com.filo.filemanager.SortDirection.ASCENDING) " ↑" else " ↓")
                        if (state.isFolderSortOverride) append(" · Folder")
                    },
                    icon = Icons.AutoMirrored.Outlined.Sort,
                    onClick = { showSortSheet = true }
                )
                OrionChoicePill(
                    selected = state.filter != "all",
                    label = if (state.filter == "all") "Filter" else state.filter.replaceFirstChar { it.uppercase() },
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

            Spacer(modifier = Modifier.height(8.dp))

            PullToRefreshBox(
                isRefreshing = state.isRefreshing,
                onRefresh = { onAction(AppAction.Refresh) },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                if (state.isLoading) {
                    OrionListSkeleton(rows = 6)
                } else if (state.files.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState()),
                        contentAlignment = Alignment.Center
                    ) {
                        OrionEmptyState(
                            icon = Icons.Outlined.FolderOpen,
                            title = stringResource(R.string.cloud_this_folder_empty),
                            body = stringResource(R.string.post_cloud_no_files, activeConn.name),
                            accent = connSemantic
                        )
                    }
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
                            key = { _, f -> f.id },
                            contentType = { _, f -> if (f.type == "folder") "cloud_folder" else "cloud_file" }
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
                            key = { it.id },
                            contentType = { if (it.type == "folder") "cloud_grid_folder" else "cloud_grid_file" }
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

    if (showSortSheet) {
        val matchingConn = activeConnections.firstOrNull {
            state.location == it.rootLocation || state.location.startsWith(it.rootLocation + "/")
        }
        val folderLabel = state.currentFolderName?.takeIf { it.isNotBlank() }
            ?: matchingConn?.name
            ?: "Cloud Storage"
        SortBottomSheet(
            currentPreference = state.sortPreference,
            isFolderOverride = state.isFolderSortOverride,
            folderLabel = folderLabel,
            onDismiss = { showSortSheet = false },
            onApply = { field, direction, scope ->
                onAction(AppAction.SetSortPreference(field, direction, scope))
                showSortSheet = false
            },
            onResetOverride = {
                onAction(AppAction.ClearFolderSortOverride)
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

    val connToDisconnect = showLogoutConfirmForConn
    if (connToDisconnect != null) {
        val isCloudService = connToDisconnect.id in listOf("drive", "mega", "dropbox")
        ExpressiveConfirmationSheet(
            title = if (isCloudService) "Log out of ${connToDisconnect.name}?" else "Disconnect ${connToDisconnect.name}?",
            subtitle = stringResource(R.string.cloud_disconnect_confirm, connToDisconnect.accountInfo),
            confirmLabel = if (isCloudService) "Log out" else stringResource(R.string.disconnect_action),
            cancelLabel = "Cancel",
            onConfirm = {
                when {
                    connToDisconnect.id == "drive" -> {
                        onLogoutGoogleDrive()
                        onAction(AppAction.SetGoogleDriveAuthStatus(false, null))
                    }
                    connToDisconnect.id == "mega" -> onAction(AppAction.SetMegaAuthStatus(false, null, null))
                    connToDisconnect.id == "dropbox" -> onAction(AppAction.SetDropboxAuthStatus(false, null))
                    connToDisconnect.id.startsWith("smb_") -> {
                        val smbId = connToDisconnect.id.removePrefix("smb_")
                        onAction(AppAction.SmbAction.DeleteConnection(smbId))
                        onAction(AppAction.SmbAction.Disconnect(smbId))
                    }
                    connToDisconnect.id.startsWith("ftp_") -> {
                        val ftpId = connToDisconnect.id.removePrefix("ftp_")
                        onAction(AppAction.FtpAction.DeleteConnection(ftpId))
                        onAction(AppAction.FtpAction.Disconnect(ftpId))
                    }
                    connToDisconnect.id.startsWith("sftp_") -> {
                        val sftpId = connToDisconnect.id.removePrefix("sftp_")
                        onAction(AppAction.SftpAction.DeleteConnection(sftpId))
                        onAction(AppAction.SftpAction.Disconnect(sftpId))
                    }
                    connToDisconnect.id.startsWith("webdav_") || connToDisconnect.id.startsWith("nextcloud_") -> {
                        val webdavId = connToDisconnect.id.substringAfter("_")
                        onAction(AppAction.WebDavAction.DeleteConnection(webdavId))
                        onAction(AppAction.WebDavAction.Disconnect(webdavId))
                    }
                }
                showLogoutConfirmForConn = null
                onAction(AppAction.SetLocation("cloud"))
            },
            onDismissRequest = { showLogoutConfirmForConn = null }
        )
    }
}

private data class AddStorageOption(
    val name: String,
    val icon: ImageVector,
    val pastelKey: String,
    val polygonIdx: Int,
    val onClick: () -> Unit
)

@Composable
private fun AddStorageTile(
    option: AddStorageOption,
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
