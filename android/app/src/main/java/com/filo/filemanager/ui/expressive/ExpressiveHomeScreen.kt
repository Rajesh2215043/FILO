package com.filo.filemanager.ui.expressive

import android.os.Environment
import android.text.format.DateFormat
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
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
import com.filo.filemanager.ui.formatSize
import com.filo.filemanager.ui.theme.LocalAppFont
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Date
import kotlin.math.cos
import kotlin.math.sin

private var hasPlayedStorageGaugeAnimationInSession = false

/**
 * Orion-styled Home Screen:
 * 1. OrionSearchHeader (52dp pill with Cookie9Sided drawer badge, live search, Organise AI action, Settings w/ badge)
 * 2. Metadata & quick-connect bar ("X.X GB free · Internal storage" + "+ Connect")
 * 3. Hero Connected Storage Showcase Carousel (178dp HorizontalPager with OrionSpinner & progress meter)
 * 4. Smart Cleaner / Organise Banner Deck
 * 5. Browse by Category 4×2 stacked scalloped polygon grid (OrionShapes.BlobPolygons)
 * 6. Recent Files / Search Results segmented card list
 */
@Composable
fun ExpressiveHomeScreen(
    state: AppState,
    onAction: (AppAction) -> Unit,
    onMenuClick: () -> Unit,
    onTrashClick: () -> Unit,
    onOrganiseClick: () -> Unit,
    onFileClick: (FileItem) -> Unit,
    onFileMenuClick: (FileItem) -> Unit,
    onOpenNewConnection: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    SideEffect {
        com.filo.filemanager.ui.TabSwitchLatencyTracker.onHomeCompose(state.recentFiles.size)
    }

    val colors = ExpressiveTheme.colors
    val context = LocalContext.current
    var showStorageSheet by remember { mutableStateOf(false) }

    val downloadsCount by produceState(initialValue = 0) {
        value = withContext(Dispatchers.IO) {
            try {
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                    .listFiles()?.count { !it.name.startsWith(".") } ?: 0
            } catch (_: Exception) {
                0
            }
        }
    }

    val storages = remember(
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
        state.webDavState.savedConnections
    ) {
        getConnectedStorages(state, context)
    }

    val displayedFiles = remember(state.query, state.files) {
        if (state.query.isNotEmpty()) state.files else emptyList()
    }

    val internalRoot = remember { Environment.getExternalStorageDirectory().absolutePath }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 132.dp)
    ) {
        // 1. Orion Header
        item(key = "header", contentType = "header") {
            OrionSearchHeader(
                query = state.query,
                onQueryChange = { onAction(AppAction.SetQuery(it)) },
                placeholder = stringResource(R.string.search_files_hint),
                leadingIcon = Icons.Outlined.Folder,
                onLeadingClick = onMenuClick,
                onSettingsClick = { onAction(AppAction.SetShowSettingsScreen(true)) },
                onMenuClick = onMenuClick,
                trailingPillIcon = Icons.Default.AutoAwesome,
                trailingPillTint = ExpressiveTokens.OrionAmber,
                onTrailingPillClick = onOrganiseClick,
                onTrashClick = onTrashClick,
                trashBadgeCount = state.trashFiles.size
            )
        }

        // 2. Metadata & Action Row
        item(key = "meta_row", contentType = "meta_row") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val metaLabel = if (state.query.isNotEmpty()) {
                    stringResource(R.string.home_search_results_count, displayedFiles.size, state.query)
                } else {
                    val connSuffix = if (storages.size > 1) {
                        stringResource(R.string.home_storages_suffix, storages.size)
                    } else {
                        stringResource(R.string.home_internal_storage_suffix)
                    }
                    stringResource(R.string.home_gb_free_suffix, "%.1f".format(state.storageFreeGb)) + connSuffix
                }
                Text(
                    text = metaLabel,
                    fontFamily = LocalAppFont.current,
                    fontSize = 12.5.sp,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onOpenNewConnection)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AddCircleOutline,
                        contentDescription = null,
                        tint = colors.text,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.add_connection),
                        fontFamily = LocalAppFont.current,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.text
                    )
                }
            }
        }

        if (state.query.isEmpty()) {
            // 4. Connected Storage Hero Carousel
            item(key = "storage_hero", contentType = "storage_hero") {
                ExpressiveStorageCard(
                    state = state,
                    storages = storages,
                    onOpenStorageSwitcher = { showStorageSheet = true },
                    onAction = onAction,
                    modifier = Modifier
                        .padding(top = 4.dp, bottom = 10.dp)
                        .orionReveal(0)
                )
            }

            // 5. Smart Cleaner / Organise Banner Deck
            item(key = "cleaner_deck", contentType = "banner_deck") {
                val reclaimable = state.cleanerData?.let { it.duplicates.totalSizeBytes + it.largeFilesSizeBytes } ?: 0L
                val deckTitle = if (reclaimable > 0L) {
                    stringResource(R.string.home_ready_to_clean, formatSize(reclaimable))
                } else {
                    stringResource(R.string.home_smart_storage_tools)
                }
                val cleanerSub = stringResource(R.string.home_smart_storage_tools_sub)
                OrionBannerStrip(
                    title = deckTitle,
                    subtitle = cleanerSub,
                    buttonLabel = stringResource(R.string.home_clean_action),
                    leadingContent = {
                        OrionTonalIcon(
                            icon = Icons.Outlined.CleaningServices,
                            accent = ExpressiveTokens.OrionGreen,
                            size = 44.dp,
                            shape = OrionShapes.Cookie9Shape
                        )
                    },
                    onAction = { onAction(AppAction.SetCleanerScreenVisible(true)) },
                    onCardClick = { onAction(AppAction.SetCleanerScreenVisible(true)) },
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .orionReveal(1)
                )
            }

            // 6. Browse by Category (4 top + 4 bottom stacked grid)
            item(key = "categories_header", contentType = "section_header") {
                OrionSectionHeader(
                    title = stringResource(R.string.home_browse_by_category),
                    subtitle = stringResource(R.string.home_browse_by_category_sub),
                    modifier = Modifier.padding(top = 12.dp)
                )
            }

            item(key = "categories_grid", contentType = "categories_grid") {
                ExpressiveCategoriesSection(
                    state = state,
                    downloadsCount = downloadsCount,
                    onAction = onAction,
                    modifier = Modifier.orionReveal(2)
                )
            }
        }

        // Search Results (Recent files section removed from Home)
        if (state.query.isNotEmpty()) {
            item(key = "files_title", contentType = "section_header") {
                OrionSectionHeader(
                    title = stringResource(R.string.home_search_results, displayedFiles.size),
                    modifier = Modifier.padding(top = 10.dp)
                )
            }

            if (displayedFiles.isEmpty()) {
                item(key = "files_empty", contentType = "empty_state") {
                    OrionEmptyState(
                        icon = Icons.Outlined.SearchOff,
                        title = stringResource(R.string.no_files_found_query, state.query),
                        body = stringResource(R.string.home_try_diff_name),
                        accent = ExpressiveTokens.OrionBlue,
                        actionLabel = stringResource(R.string.home_clear_search),
                        onAction = { onAction(AppAction.SetQuery("")) }
                    )
                }
            } else {
                itemsIndexed(
                    items = displayedFiles,
                    key = { _, file -> file.id },
                    contentType = { _, _ -> "recent_file_row" }
                ) { index, file ->
                    val isSelected = state.selectedFiles.contains(file.id)
                    val segShape = orionSegmentedShape(index, displayedFiles.size, isSelected)
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 16.dp, vertical = 1.5.dp)
                            .clip(segShape)
                            .background(colors.container)
                            .border(1.dp, colors.line.copy(alpha = colors.lineAlpha * 0.7f), segShape)
                    ) {
                        ExpressiveRecentFileRow(
                            file = file,
                            isSelected = isSelected,
                            onSelect = { onAction(AppAction.ToggleSelection(file.id)) },
                            onClick = { onFileClick(file) },
                            onMenuClick = { onFileMenuClick(file) },
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }

    // Storage Switcher Bottom Sheet
    if (showStorageSheet) {
        val currentStId = com.filo.filemanager.getStorageIdForLocation(state.location, state.sdCardPath)
        StorageSwitcherBottomSheet(
            state = state,
            currentStorageId = currentStId,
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
                onAction(AppAction.SwitchToStorage("internal", internalRoot))
                showStorageSheet = false
            }
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════
// HOME HEADER (preserved public symbol)
// ═══════════════════════════════════════════════════════════════════════

@Composable
fun ExpressiveHomeHeader(
    query: String,
    onQueryChange: (String) -> Unit,
    onMenuClick: () -> Unit,
    onTrashClick: () -> Unit,
    onAiSearchClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    OrionSearchHeader(
        query = query,
        onQueryChange = onQueryChange,
        placeholder = stringResource(R.string.search_files_hint),
        leadingIcon = Icons.Outlined.Folder,
        onLeadingClick = onMenuClick,
        onSettingsClick = onMenuClick,
        onMenuClick = onMenuClick,
        trailingPillIcon = Icons.Default.AutoAwesome,
        trailingPillTint = ExpressiveTokens.OrionAmber,
        onTrailingPillClick = onAiSearchClick,
        onTrashClick = onTrashClick,
        modifier = modifier
    )
}

// ═══════════════════════════════════════════════════════════════════════
// CONNECTED STORAGES
// ═══════════════════════════════════════════════════════════════════════

data class ConnectedStorageItem(
    val id: String,
    val name: String,
    val detail: String,
    val totalGb: Float,
    val freeGb: Float,
    val location: String,
    val icon: ImageVector,
    val category: String,
    val gaugeColor: Color
)

fun getConnectedStorages(state: AppState, context: android.content.Context): List<ConnectedStorageItem> {
    val items = mutableListOf<ConnectedStorageItem>()
    val rootPath = Environment.getExternalStorageDirectory().absolutePath

    items.add(
        ConnectedStorageItem(
            id = "internal",
            name = context.getString(R.string.internal_storage),
            detail = context.getString(R.string.home_gb_free_suffix, "%.1f".format(state.storageFreeGb)),
            totalGb = state.storageTotalGb.coerceAtLeast(1f),
            freeGb = state.storageFreeGb.coerceAtLeast(0f),
            location = rootPath,
            icon = Icons.Outlined.PhoneAndroid,
            category = "large",
            gaugeColor = ExpressiveTokens.OrionTeal
        )
    )

    val sdLoc = state.sdCardPath ?: "sd"
    if (state.sdCardStorageTotalGb > 0f || (state.sdCardPath != null && state.sdCardPath != "sd")) {
        items.add(
            ConnectedStorageItem(
                id = "sd",
                name = context.getString(R.string.sd_card_storage),
                detail = context.getString(R.string.home_gb_free_suffix, "%.1f".format(state.sdCardStorageFreeGb)),
                totalGb = state.sdCardStorageTotalGb.coerceAtLeast(0.1f),
                freeGb = state.sdCardStorageFreeGb.coerceAtLeast(0f),
                location = sdLoc,
                icon = Icons.Outlined.SdCard,
                category = "large",
                gaugeColor = ExpressiveTokens.OrionAmber
            )
        )
    }

    if (state.isGoogleDriveAuthenticated) {
        val driveTotal = if (state.driveStorageTotalBytes > 0L) {
            state.driveStorageTotalBytes.toFloat() / (1024f * 1024f * 1024f)
        } else 15f
        val driveFree = if (state.driveStorageTotalBytes > 0L) {
            state.driveStorageFreeBytes.toFloat() / (1024f * 1024f * 1024f)
        } else 15f
        items.add(
            ConnectedStorageItem(
                id = "drive",
                name = context.getString(R.string.google_drive),
                detail = state.googleDriveAccountEmail ?: context.getString(R.string.home_connected),
                totalGb = driveTotal,
                freeGb = driveFree,
                location = "drive",
                icon = Icons.Outlined.Cloud,
                category = "docs",
                gaugeColor = ExpressiveTokens.OrionBlue
            )
        )
    }

    if (state.isMegaAuthenticated) {
        items.add(
            ConnectedStorageItem(
                id = "mega",
                name = context.getString(R.string.mega),
                detail = state.megaAccountEmail ?: context.getString(R.string.home_connected),
                totalGb = 20f,
                freeGb = 20f,
                location = "mega",
                icon = Icons.Outlined.Cloud,
                category = "archives",
                gaugeColor = ExpressiveTokens.OrionRose
            )
        )
    }

    if (state.isDropboxAuthenticated) {
        items.add(
            ConnectedStorageItem(
                id = "dropbox",
                name = context.getString(R.string.dropbox),
                detail = state.dropboxAccountEmail ?: context.getString(R.string.home_connected),
                totalGb = 2f,
                freeGb = 2f,
                location = "dropbox",
                icon = Icons.Outlined.Cloud,
                category = "videos",
                gaugeColor = ExpressiveTokens.OrionIndigo
            )
        )
    }

    state.smbState.savedConnections.forEach { conn ->
        items.add(
            ConnectedStorageItem(
                id = "smb_${conn.id}",
                name = conn.displayName.ifBlank { conn.host },
                detail = "SMB · ${conn.host}",
                totalGb = 0f,
                freeGb = 0f,
                location = "smb_${conn.id}:/",
                icon = Icons.Outlined.Dns,
                category = "large",
                gaugeColor = ExpressiveTokens.OrionTeal
            )
        )
    }

    state.ftpState.savedConnections.forEach { conn ->
        items.add(
            ConnectedStorageItem(
                id = "ftp_${conn.id}",
                name = conn.displayName.ifBlank { conn.host },
                detail = "FTP · ${conn.host}",
                totalGb = 0f,
                freeGb = 0f,
                location = "ftp_${conn.id}:/",
                icon = Icons.Outlined.FolderShared,
                category = "audio",
                gaugeColor = ExpressiveTokens.OrionPurple
            )
        )
    }

    state.sftpState.savedConnections.forEach { conn ->
        items.add(
            ConnectedStorageItem(
                id = "sftp_${conn.id}",
                name = conn.displayName.ifBlank { conn.host },
                detail = "SFTP · ${conn.host}",
                totalGb = 0f,
                freeGb = 0f,
                location = "sftp_${conn.id}:/",
                icon = Icons.Outlined.Security,
                category = "apps",
                gaugeColor = ExpressiveTokens.OrionSky
            )
        )
    }

    state.webDavState.savedConnections.forEach { conn ->
        val prefix = if (conn.isNextcloud) "nextcloud" else "webdav"
        items.add(
            ConnectedStorageItem(
                id = "${prefix}_${conn.id}",
                name = conn.displayName.ifBlank { if (conn.isNextcloud) "Nextcloud" else "WebDAV" },
                detail = if (conn.isNextcloud) "Nextcloud · ${conn.serverUrl}" else "WebDAV · ${conn.serverUrl}",
                totalGb = 0f,
                freeGb = 0f,
                location = "${prefix}_${conn.id}:/",
                icon = Icons.Outlined.CloudSync,
                category = "downloads",
                gaugeColor = ExpressiveTokens.OrionGreen
            )
        )
    }

    return items
}

// ═══════════════════════════════════════════════════════════════════════
// HERO STORAGE SHOWCASE CAROUSEL (Orion 176dp banner style)
// ═══════════════════════════════════════════════════════════════════════

@Composable
fun ExpressiveStorageCard(
    state: AppState,
    onOpenStorageSwitcher: () -> Unit,
    modifier: Modifier = Modifier,
    storages: List<ConnectedStorageItem>? = null,
    onAction: (AppAction) -> Unit = {}
) {
    val colors = ExpressiveTheme.colors
    val context = LocalContext.current
    val storageList = storages ?: remember(state.storageFreeGb, state.storageTotalGb, state.sdCardPath, context) {
        getConnectedStorages(state, context)
    }
    val pagerState = rememberPagerState(pageCount = { storageList.size })
    val reduced = LocalReducedMotion.current

    if (storageList.size > 1 && !reduced) {
        LaunchedEffect(pagerState.currentPage, pagerState.isScrollInProgress) {
            if (!pagerState.isScrollInProgress) {
                delay(5500)
                val nextPage = (pagerState.currentPage + 1) % storageList.size
                pagerState.animateScrollToPage(
                    page = nextPage,
                    animationSpec = tween(durationMillis = 520, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))
                )
            }
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(horizontal = 16.dp),
            pageSpacing = 12.dp,
            modifier = Modifier.fillMaxWidth()
        ) { pageIndex ->
            val storage = storageList.getOrElse(pageIndex) { storageList[0] }
            val (cardBg, cardFg) = orionTonal(storage.gaugeColor)
            val hasCapacity = storage.totalGb > 0f
            val totalGb = storage.totalGb.coerceAtLeast(0.1f)
            val freeGb = storage.freeGb.coerceAtLeast(0f)
            val usedGb = (totalGb - freeGb).coerceAtLeast(0f)
            val usedFraction = if (hasCapacity) (usedGb / totalGb).coerceIn(0.03f, 1f) else 0f
            val cardShape = RoundedCornerShape(28.dp)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(178.dp)
                    .orionSpringClick(cardShape) {
                        val stId = com.filo.filemanager.getStorageIdForLocation(storage.location, state.sdCardPath)
                        onAction(AppAction.SwitchToStorage(stId, storage.location))
                    }
                    .background(cardBg, cardShape)
                    .clipToBounds()
                    .padding(18.dp)
            ) {
                OrionSpinner(
                    polygon = OrionShapes.Cookie12Sided,
                    color = cardFg.copy(alpha = 0.11f),
                    size = 164.dp,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = 34.dp, y = 38.dp)
                )

                // Top row: 48dp Cookie9 badge + Switch pill
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopStart),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .background(cardFg.copy(alpha = 0.15f), OrionShapes.Cookie9Shape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = storage.icon,
                            contentDescription = null,
                            tint = cardFg,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    Row(
                        modifier = Modifier
                            .orionSpringClick(CircleShape, onClick = onOpenStorageSwitcher)
                            .background(cardFg.copy(alpha = 0.14f), CircleShape)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.home_switch_storage_label),
                            fontFamily = LocalAppFont.current,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = cardFg
                        )
                        Icon(
                            imageVector = Icons.Default.ArrowDropDown,
                            contentDescription = stringResource(R.string.switch_storage),
                            tint = cardFg,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                // Bottom info: large free-space headline, detail, and meter
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomStart)
                ) {
                    if (hasCapacity) {
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "%.1f GB".format(freeGb),
                                fontFamily = LocalAppFont.current,
                                fontSize = 27.sp,
                                fontWeight = FontWeight.Bold,
                                color = cardFg
                            )
                            Text(
                                text = stringResource(R.string.storage_gb_free),
                                fontFamily = LocalAppFont.current,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = cardFg.copy(alpha = 0.85f),
                                modifier = Modifier.padding(bottom = 4.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = stringResource(
                                R.string.home_storage_used,
                                storage.name,
                                "%.1f".format(usedGb),
                                "%.1f".format(totalGb)
                            ),
                            fontFamily = LocalAppFont.current,
                            fontSize = 12.5.sp,
                            color = cardFg.copy(alpha = 0.8f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape)
                                .background(cardFg.copy(alpha = 0.18f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(usedFraction)
                                    .fillMaxHeight()
                                    .clip(CircleShape)
                                    .background(cardFg)
                            )
                        }
                    } else {
                        Text(
                            text = storage.name,
                            fontFamily = LocalAppFont.current,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            color = cardFg,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = storage.detail,
                            fontFamily = LocalAppFont.current,
                            fontSize = 13.sp,
                            color = cardFg.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        if (storageList.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                storageList.indices.forEach { index ->
                    val isActive = index == pagerState.currentPage
                    val dotWidthState = animateDpAsState(
                        targetValue = if (isActive) 18.dp else 6.dp,
                        animationSpec = if (reduced) androidx.compose.animation.core.snap() else ExpressiveMotion.DpSpringSpec,
                        label = "dot_width"
                    )
                    val dotColorState = animateColorAsState(
                        targetValue = if (isActive) colors.accent else colors.muted.copy(alpha = 0.35f),
                        animationSpec = if (reduced) androidx.compose.animation.core.snap() else ExpressiveMotion.ColorTween,
                        label = "dot_color"
                    )
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 3.dp)
                            .height(6.dp)
                            .layout { measurable, constraints ->
                                val w = dotWidthState.value.roundToPx()
                                val placeable = measurable.measure(constraints.copy(minWidth = w, maxWidth = w))
                                layout(placeable.width, placeable.height) {
                                    placeable.placeRelative(0, 0)
                                }
                            }
                            .clip(CircleShape)
                            .drawBehind { drawRect(dotColorState.value) }
                    )
                }
            }
        }
    }
}

/**
 * 78dp Cookie Gauge with 24 dots around perimeter (kept public for compatibility).
 */
@Composable
fun StorageDotsGauge(
    usedPercent: Int,
    modifier: Modifier = Modifier,
    gaugeColor: Color = ExpressiveTokens.PastelPeach
) {
    val totalDots = 24
    val usedDots = ((usedPercent / 100f) * totalDots).toInt().coerceIn(0, totalDots)
    val peachShape = rememberIconShape(lobes = 10, amplitude = 0.08f)
    val reduced = LocalReducedMotion.current

    val animFraction = remember {
        Animatable(if (hasPlayedStorageGaugeAnimationInSession || reduced) 1f else 0f)
    }
    LaunchedEffect(Unit) {
        if (!hasPlayedStorageGaugeAnimationInSession && !reduced) {
            hasPlayedStorageGaugeAnimationInSession = true
            animFraction.animateTo(1f, animationSpec = tween(600))
        }
    }

    Box(
        modifier = modifier
            .clip(peachShape)
            .background(gaugeColor),
        contentAlignment = Alignment.Center
    ) {
        androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize().padding(10.dp)) {
            val radius = size.minDimension / 2f
            val center = Offset(size.width / 2f, size.height / 2f)
            val currentVisibleDots = (totalDots * animFraction.value).toInt()

            for (i in 0 until totalDots) {
                if (i > currentVisibleDots) continue
                val angle = (-Math.PI / 2 + (i.toDouble() / totalDots) * 2 * Math.PI).toFloat()
                val dotRadius = radius * 0.82f
                val dx = center.x + dotRadius * cos(angle)
                val dy = center.y + dotRadius * sin(angle)
                val isUsed = i < usedDots
                drawCircle(
                    color = if (isUsed) ExpressiveTokens.DarkInk else ExpressiveTokens.DarkInk.copy(alpha = 0.28f),
                    radius = 2.2.dp.toPx(),
                    center = Offset(dx, dy)
                )
            }
        }

        Text(
            text = "$usedPercent%",
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = ExpressiveTokens.DarkInk
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════
// BROWSE BY CATEGORY (Scalloped Orion Polygon Row)
// ═══════════════════════════════════════════════════════════════════════

@Composable
fun ExpressiveCategoriesSection(
    state: AppState,
    onAction: (AppAction) -> Unit,
    modifier: Modifier = Modifier,
    downloadsCount: Int = 0
) {
    val context = LocalContext.current
    val categories = remember {
        listOf(
            CategoryItem(R.string.cat_images, Icons.Outlined.Image, "images", "image", ExpressiveTokens.OrionTeal),
            CategoryItem(R.string.cat_videos, Icons.Outlined.VideoFile, "videos", "video", ExpressiveTokens.OrionRose),
            CategoryItem(R.string.cat_audio, Icons.Outlined.AudioFile, "audio", "audio", ExpressiveTokens.OrionPurple),
            CategoryItem(R.string.cat_docs, Icons.Outlined.Description, "docs", "doc", ExpressiveTokens.OrionAmber),
            CategoryItem(R.string.cat_apps, Icons.Outlined.Apps, "apps", "apk", ExpressiveTokens.OrionGreen),
            CategoryItem(R.string.cat_downloads, Icons.Outlined.Download, "downloads", "download", ExpressiveTokens.OrionBlue),
            CategoryItem(R.string.cat_archives, Icons.Outlined.Archive, "archives", "archive", ExpressiveTokens.OrionIndigo),
            CategoryItem(R.string.cat_large, Icons.Outlined.Storage, "large", "large", ExpressiveTokens.OrionSky)
        )
    }

    val cleaner = state.cleanerData
    fun getCategorySubtitle(filterKey: String): String {
        if (cleaner == null) {
            return if (filterKey == "download" && downloadsCount > 0) context.getString(R.string.home_n_items, downloadsCount) else "--"
        }
        val formatted = when (filterKey) {
            "image" -> formatSize(cleaner.images.totalSizeBytes)
            "video" -> formatSize(cleaner.videos.totalSizeBytes)
            "audio" -> formatSize(cleaner.audio.totalSizeBytes)
            "doc" -> formatSize(cleaner.documents.totalSizeBytes)
            "apk" -> formatSize(cleaner.apps.totalSizeBytes)
            "download" -> context.getString(R.string.home_n_items, cleaner.downloadsCount.takeIf { it > 0 } ?: downloadsCount)
            "archive" -> formatSize(cleaner.archives.totalSizeBytes)
            "large" -> formatSize(if (cleaner.largeFilesSizeBytes > 0L) cleaner.largeFilesSizeBytes else cleaner.otherBytes)
            else -> ""
        }
        return formatted.replace(".00", "")
    }

    val rows = remember(categories) { categories.chunked(4) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        rows.forEachIndexed { rowIdx, rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowItems.forEachIndexed { colIdx, cat ->
                    val globalIdx = rowIdx * 4 + colIdx
                    val polygon = OrionShapes.BlobPolygons[globalIdx % OrionShapes.BlobPolygons.size]
                    val shape = remember(polygon) { OrionShapes.shapeOf(polygon) }
                    CategoryBlobTile(
                        item = cat,
                        subtitle = getCategorySubtitle(cat.filterKey),
                        shape = shape,
                        onClick = { onAction(AppAction.SetLocation("category/${cat.filterKey}")) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

private data class CategoryItem(
    @androidx.annotation.StringRes val titleRes: Int,
    val icon: ImageVector,
    val pastelKey: String,
    val filterKey: String,
    val accent: Color
)

@Composable
private fun CategoryBlobTile(
    item: CategoryItem,
    subtitle: String,
    shape: androidx.compose.ui.graphics.Shape,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ExpressiveTheme.colors
    val (bg, fg) = orionTonal(item.accent)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .orionSpringClick(RoundedCornerShape(18.dp), onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 2.dp)
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .background(bg, shape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = item.icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(27.dp)
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(item.titleRes),
            fontFamily = LocalAppFont.current,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = colors.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        if (subtitle.isNotEmpty()) {
            Text(
                text = subtitle,
                fontFamily = LocalAppFont.current,
                fontSize = 10.5.sp,
                color = colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════
// RECENT FILE ROW
// ═══════════════════════════════════════════════════════════════════════

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ExpressiveRecentFileRow(
    file: FileItem,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onClick: () -> Unit,
    onMenuClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ExpressiveTheme.colors
    val isFolder = file.type == "folder"
    val reduced = LocalReducedMotion.current
    val rowBgState = animateColorAsState(
        targetValue = if (isSelected) colors.insetCard else Color.Transparent,
        animationSpec = if (reduced) androidx.compose.animation.core.snap() else ExpressiveMotion.ColorTween,
        label = "recent_row_bg"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (file.isHidden) 0.55f else 1f)
            .clip(RoundedCornerShape(16.dp))
            .drawBehind { drawRect(rowBgState.value) }
            .combinedClickable(
                onClick = onClick,
                onLongClick = onSelect
            )
            .padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onSelect
            ),
            contentAlignment = Alignment.Center
        ) {
            ExpressiveFileThumbnail(
                file = file,
                isSelected = isSelected,
                size = 44.dp,
                lobes = cookieLobesForName(file.name)
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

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
            Spacer(modifier = Modifier.height(2.dp))
            val metaStr = if (isFolder) rememberFolderMeta(file) else formatFileMeta(file)
            Text(
                text = metaStr,
                fontFamily = LocalAppFont.current,
                fontSize = 12.sp,
                lineHeight = 15.sp,
                color = colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        IconButton(onClick = onMenuClick) {
            Icon(
                imageVector = Icons.Default.MoreVert,
                contentDescription = stringResource(R.string.home_options),
                tint = colors.muted,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════
// STORAGE SWITCHER BOTTOM SHEET
// ═══════════════════════════════════════════════════════════════════════

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageSwitcherBottomSheet(
    state: AppState,
    onDismissRequest: () -> Unit,
    onSelectStorage: (String) -> Unit,
    onAddConnection: () -> Unit,
    currentStorageId: String? = null,
    onLogoutStorage: ((ConnectedStorageItem) -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState()
    val colors = ExpressiveTheme.colors
    val context = LocalContext.current
    var storageToDisconnect by remember { mutableStateOf<ConnectedStorageItem?>(null) }

    val storages = remember(
        state.storageFreeGb,
        state.storageTotalGb,
        state.sdCardPath,
        state.sdCardStorageFreeGb,
        state.sdCardStorageTotalGb,
        state.isGoogleDriveAuthenticated,
        state.googleDriveAccountEmail,
        state.isMegaAuthenticated,
        state.megaAccountEmail,
        state.isDropboxAuthenticated,
        state.dropboxAccountEmail,
        state.smbState.savedConnections,
        state.ftpState.savedConnections,
        state.sftpState.savedConnections,
        state.webDavState.savedConnections
    ) {
        getConnectedStorages(state, context)
    }

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 4.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(colors.line.copy(alpha = 0.25f))
            )
        },
        containerColor = colors.container,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.storage_locations),
                fontFamily = LocalAppFont.current,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.text,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
            )

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                storages.forEachIndexed { idx, storage ->
                    val isSelected = currentStorageId != null && storage.id == currentStorageId
                    val isCloudOrNetwork = storage.id != "internal" && storage.id != "sd"
                    val itemShape = orionSegmentedShape(idx, storages.size, isSelected)
                    StorageSourceTile(
                        storage = storage,
                        shape = itemShape,
                        isSelected = isSelected,
                        onClick = { onSelectStorage(storage.location) },
                        onDisconnectClick = if (isCloudOrNetwork && onLogoutStorage != null) {
                            { storageToDisconnect = storage }
                        } else null
                    )
                }
            }

            val cloudStorages = remember(storages) {
                storages.filter { it.id != "internal" && it.id != "sd" }
            }
            val activeCloudStorage = remember(currentStorageId, cloudStorages) {
                cloudStorages.find { it.id == currentStorageId } ?: cloudStorages.firstOrNull()
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onAddConnection,
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = colors.ink
                    )
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        stringResource(R.string.add_connection),
                        fontFamily = LocalAppFont.current,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }

                if (onLogoutStorage != null && activeCloudStorage != null) {
                    val isCloud = activeCloudStorage.id in listOf("drive", "mega", "dropbox")
                    val (roseBg, roseFg) = orionTonal(ExpressiveTokens.OrionRose)
                    Button(
                        onClick = { storageToDisconnect = activeCloudStorage },
                        modifier = Modifier.height(48.dp),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = roseBg,
                            contentColor = roseFg
                        )
                    ) {
                        Icon(
                            Icons.AutoMirrored.Outlined.Logout,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isCloud) stringResource(R.string.logout_action) else stringResource(R.string.disconnect_action),
                            fontFamily = LocalAppFont.current,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }

    val itemToDisconnect = storageToDisconnect
    if (itemToDisconnect != null) {
        val isCloud = itemToDisconnect.id in listOf("drive", "mega", "dropbox")
        ExpressiveConfirmationSheet(
            title = if (isCloud) stringResource(R.string.logout_prompt, itemToDisconnect.name) else stringResource(R.string.disconnect_prompt, itemToDisconnect.name),
            subtitle = stringResource(R.string.home_disconnect_confirm, itemToDisconnect.detail),
            confirmLabel = if (isCloud) stringResource(R.string.logout_action) else stringResource(R.string.disconnect_action),
            cancelLabel = stringResource(R.string.cancel),
            onConfirm = {
                onLogoutStorage?.invoke(itemToDisconnect)
                storageToDisconnect = null
                onDismissRequest()
            },
            onDismissRequest = { storageToDisconnect = null }
        )
    }
}

@Composable
private fun StorageSourceTile(
    storage: ConnectedStorageItem,
    shape: androidx.compose.ui.graphics.Shape,
    isSelected: Boolean = false,
    onClick: () -> Unit,
    onDisconnectClick: (() -> Unit)? = null
) {
    val colors = ExpressiveTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .orionSpringClick(shape, onClick = onClick)
            .background(if (isSelected) colors.insetCard else colors.card, shape)
            .then(
                if (isSelected) Modifier.border(1.5.dp, colors.accent, shape)
                else Modifier.border(1.dp, colors.line.copy(alpha = colors.lineAlpha * 0.6f), shape)
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OrionTonalIcon(
            icon = storage.icon,
            accent = storage.gaugeColor,
            size = 42.dp,
            shape = OrionShapes.Cookie9Shape
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = storage.name,
                fontFamily = LocalAppFont.current,
                fontSize = 15.sp,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                color = colors.text
            )
            Text(
                text = storage.detail,
                fontFamily = LocalAppFont.current,
                fontSize = 12.sp,
                color = colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (onDisconnectClick != null) {
            IconButton(
                onClick = onDisconnectClick,
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.Logout,
                    contentDescription = stringResource(R.string.home_disconnect),
                    tint = ExpressiveTokens.OrionRose,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        if (isSelected) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = stringResource(R.string.home_active),
                tint = colors.accent,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
