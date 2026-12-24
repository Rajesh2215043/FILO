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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import com.filo.filemanager.HomeShortcut
import com.filo.filemanager.R
import com.filo.filemanager.ui.formatSize
import com.filo.filemanager.ui.theme.LocalAppFont
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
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
@OptIn(ExperimentalMaterial3Api::class)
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
    var showSortSheet by remember { mutableStateOf(false) }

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
        context,
        state.storageFreeGb,
        state.storageTotalGb,
        state.sdCardPath,
        state.sdCardStorageFreeGb,
        state.sdCardStorageTotalGb,
        state.externalVolumes,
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

    PullToRefreshBox(
        isRefreshing = state.isRefreshing,
        onRefresh = { onAction(AppAction.Refresh) },
        modifier = modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 132.dp)
        ) {
        // 1. Orion Header
        item(key = "header", contentType = "header") {
            OrionSearchHeader(
                query = state.query,
                onQueryChange = { onAction(AppAction.SetQuery(it)) },
                placeholder = stringResource(R.string.search_files_hint),
                leadingIcon = Icons.Outlined.Folder,
                onLeadingClick = null,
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
                    if (state.isLoading && displayedFiles.isEmpty()) {
                        stringResource(R.string.post_searching_query, state.query)
                    } else {
                        stringResource(R.string.home_search_results_count, displayedFiles.size, state.query)
                    }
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

            // 4b. Pinned Shortcuts / Bookmarks on Home
            item(key = "home_shortcuts", contentType = "home_shortcuts") {
                ExpressiveShortcutsSection(
                    shortcuts = state.homeShortcuts,
                    onOpenShortcut = { shortcut ->
                        if (!shortcut.isFolder && shortcut.path.startsWith("/")) {
                            val localFile = java.io.File(shortcut.path)
                            if (!localFile.exists()) {
                                onAction(AppAction.ShowToast("Target no longer exists on storage"))
                            } else {
                                val existing = state.files.find { it.path == shortcut.path }
                                    ?: state.recentFiles.find { it.path == shortcut.path }
                                val item = existing ?: FileItem(
                                    id = (localFile.absolutePath.hashCode() and 0x7FFFFFFF),
                                    path = localFile.absolutePath,
                                    name = localFile.name,
                                    type = shortcut.kind.ifBlank { "file" },
                                    kind = "file",
                                    size = formatSize(localFile.length()),
                                    changed = "",
                                    owner = "Me",
                                    isPinned = true,
                                    sizeBytes = localFile.length(),
                                    lastModified = localFile.lastModified()
                                )
                                onFileClick(item)
                            }
                        } else {
                            onAction(AppAction.OpenHomeShortcut(shortcut))
                        }
                    },
                    onRemoveShortcut = { shortcut ->
                        onAction(AppAction.RemoveHomeShortcut(shortcut.path))
                    },
                    modifier = Modifier.orionReveal(1)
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

            item(key = "installed_apps_banner", contentType = "banner_deck") {
                val userAppCount = remember(state.installedApps) { state.installedApps.count { !it.isSystemApp } }
                val appsSubtitle = if (userAppCount > 0) {
                    "$userAppCount user apps · Open, backup APK, share & uninstall"
                } else {
                    stringResource(R.string.cat_installed_apps_desc)
                }
                OrionBannerStrip(
                    title = stringResource(R.string.cat_installed_apps),
                    subtitle = appsSubtitle,
                    buttonLabel = "Manage",
                    leadingContent = {
                        OrionTonalIcon(
                            icon = Icons.Outlined.Apps,
                            accent = ExpressiveTokens.OrionTeal,
                            size = 44.dp,
                            shape = OrionShapes.Cookie9Shape
                        )
                    },
                    onAction = { onAction(AppAction.SetLocation("category/installed_apps")) },
                    onCardClick = { onAction(AppAction.SetLocation("category/installed_apps")) },
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .orionReveal(3)
                )
            }
        }

        // Search Results (Recent files section removed from Home)
        if (state.query.isNotEmpty()) {
            item(key = "files_title", contentType = "section_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 16.dp, top = 10.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (state.isLoading && displayedFiles.isEmpty()) stringResource(R.string.post_searching) else stringResource(R.string.home_search_results, displayedFiles.size),
                        fontFamily = LocalAppFont.current,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.text,
                        modifier = Modifier.weight(1f)
                    )
                    OrionChoicePill(
                        selected = !state.sortPreference.isDefault(),
                        label = buildString {
                            append(state.sortPreference.field.shortLabel)
                            append(if (state.sortPreference.direction == com.filo.filemanager.SortDirection.ASCENDING) " ↑" else " ↓")
                        },
                        icon = Icons.AutoMirrored.Outlined.Sort,
                        onClick = { showSortSheet = true }
                    )
                }
            }

            if (state.isLoading && displayedFiles.isEmpty()) {
                item(key = "files_loading", contentType = "loading_skeleton") {
                    OrionListSkeleton(rows = 6)
                }
            } else if (displayedFiles.isEmpty()) {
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
                    key = { _, file -> file.path },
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
    }

    // Storage Switcher Bottom Sheet
    if (showStorageSheet) {
        val currentStId = com.filo.filemanager.getStorageIdForLocation(state.location, state.sdCardPath, state.externalVolumes)
        StorageSwitcherBottomSheet(
            state = state,
            currentStorageId = currentStId,
            onDismissRequest = { showStorageSheet = false },
            onSelectStorage = { location ->
                val stId = com.filo.filemanager.getStorageIdForLocation(location, state.sdCardPath, state.externalVolumes)
                onAction(AppAction.SwitchToStorage(stId, location))
                showStorageSheet = false
            }
        )
    }

    if (showSortSheet) {
        SortBottomSheet(
            currentPreference = state.sortPreference,
            isFolderOverride = state.isFolderSortOverride,
            folderLabel = "Search results",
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
        onLeadingClick = null,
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

@Immutable
data class ConnectedStorageItem(
    val id: String,
    val name: String,
    val detail: String,
    val totalGb: Float,
    val freeGb: Float,
    val location: String,
    val icon: ImageVector,
    val category: String,
    val gaugeColor: Color,
    val needsSafPermission: Boolean = false,
    val externalVolume: com.filo.filemanager.data.StorageVolumeInfo? = null
)

fun getConnectedStorages(state: AppState, context: android.content.Context): ImmutableList<ConnectedStorageItem> {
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

    if (state.externalVolumes.isNotEmpty()) {
        state.externalVolumes.forEach { vol ->
            val icon = if (vol.isUsbOtg) Icons.Outlined.Usb else Icons.Outlined.SdCard
            val color = if (vol.isUsbOtg) ExpressiveTokens.OrionSky else ExpressiveTokens.OrionAmber
            val detail = when {
                vol.needsSafPermission -> context.getString(R.string.post_grant_folder)
                vol.totalGb > 0f -> context.getString(R.string.home_gb_free_suffix, "%.1f".format(vol.freeGb))
                vol.isUsbOtg -> context.getString(R.string.post_usb_otg)
                else -> context.getString(R.string.post_external_storage)
            }
            items.add(
                ConnectedStorageItem(
                    id = vol.id,
                    name = vol.label,
                    detail = detail,
                    totalGb = vol.totalGb,
                    freeGb = vol.freeGb,
                    location = vol.path,
                    icon = icon,
                    category = "large",
                    gaugeColor = color,
                    needsSafPermission = vol.needsSafPermission,
                    externalVolume = vol
                )
            )
        }
    } else {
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
    }

    return items.toImmutableList()
}

// ═══════════════════════════════════════════════════════════════════════
// HERO STORAGE SHOWCASE CAROUSEL (Orion 176dp banner style)
// ═══════════════════════════════════════════════════════════════════════

@Composable
fun ExpressiveStorageCard(
    state: AppState,
    onOpenStorageSwitcher: () -> Unit,
    modifier: Modifier = Modifier,
    storages: ImmutableList<ConnectedStorageItem>? = null,
    onAction: (AppAction) -> Unit = {}
) {
    val colors = ExpressiveTheme.colors
    val context = LocalContext.current
    val storageList = storages ?: remember(
        context,
        state.storageFreeGb,
        state.storageTotalGb,
        state.sdCardPath,
        state.externalVolumes
    ) {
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
                        if (storage.needsSafPermission && storage.externalVolume != null) {
                            onAction(AppAction.RequestExternalVolumeSafAccess(storage.externalVolume))
                        } else {
                            val stId = com.filo.filemanager.getStorageIdForLocation(
                                storage.location,
                                state.sdCardPath,
                                state.externalVolumes
                            )
                            onAction(AppAction.SwitchToStorage(stId, storage.location))
                        }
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
                                text = stringResource(R.string.post_free),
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
            CategoryItem(R.string.cat_apps, Icons.Outlined.InstallMobile, "apps", "apk", ExpressiveTokens.OrionGreen),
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
    val density = LocalListDensity.current
    val showExtensions = LocalShowFileExtensions.current
    val vPad = when (density) {
        com.filo.filemanager.ListDensity.COMPACT -> 6.dp
        com.filo.filemanager.ListDensity.DEFAULT -> 10.dp
        com.filo.filemanager.ListDensity.COZY -> 14.dp
    }
    val thumbSize = when (density) {
        com.filo.filemanager.ListDensity.COMPACT -> 38.dp
        com.filo.filemanager.ListDensity.DEFAULT -> 44.dp
        com.filo.filemanager.ListDensity.COZY -> 52.dp
    }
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
            .padding(vertical = vPad, horizontal = 4.dp),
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
                size = thumbSize,
                lobes = cookieLobesForName(file.name)
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = displayFileName(file, showExtensions),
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
    onAddConnection: (() -> Unit)? = null,
    currentStorageId: String? = null,
    onLogoutStorage: ((ConnectedStorageItem) -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState()
    val colors = ExpressiveTheme.colors
    val context = LocalContext.current
    var storageToDisconnect by remember { mutableStateOf<ConnectedStorageItem?>(null) }

    val storages = remember(
        context,
        state.storageFreeGb,
        state.storageTotalGb,
        state.sdCardPath,
        state.sdCardStorageFreeGb,
        state.sdCardStorageTotalGb,
        state.externalVolumes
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

            Column(
                modifier = Modifier.padding(bottom = if (onAddConnection == null) 10.dp else 0.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                storages.forEachIndexed { idx, storage ->
                    val isSelected = currentStorageId != null && storage.id == currentStorageId
                    val isCloudOrNetwork = storage.id != "internal" && storage.id != "sd" && !storage.id.startsWith("usb_") && !storage.id.startsWith("sd_")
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
                storages.filter { it.id != "internal" && it.id != "sd" && !it.id.startsWith("usb_") && !it.id.startsWith("sd_") }
            }
            val activeCloudStorage = remember(currentStorageId, cloudStorages) {
                cloudStorages.find { it.id == currentStorageId } ?: cloudStorages.firstOrNull()
            }

            if (onAddConnection != null || (onLogoutStorage != null && activeCloudStorage != null)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onAddConnection != null) {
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

// ═══════════════════════════════════════════════════════════════════════
// HOME SHORTCUTS / BOOKMARKS SECTION
// ═══════════════════════════════════════════════════════════════════════

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ExpressiveShortcutsSection(
    shortcuts: ImmutableList<HomeShortcut>,
    onOpenShortcut: (HomeShortcut) -> Unit,
    onRemoveShortcut: (HomeShortcut) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ExpressiveTheme.colors

    Column(modifier = modifier.fillMaxWidth()) {
        OrionSectionHeader(
            title = stringResource(R.string.post_shortcuts),
            subtitle = if (shortcuts.isEmpty()) {
                stringResource(R.string.post_shortcuts_sub)
            } else {
                stringResource(R.string.post_shortcuts_count, shortcuts.size)
            }
        )

        if (shortcuts.isEmpty()) {
            val shape = RoundedCornerShape(22.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp)
                    .clip(shape)
                    .background(colors.container)
                    .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), shape)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OrionTonalIcon(
                    icon = Icons.Outlined.PushPin,
                    accent = ExpressiveTokens.OrionAmber,
                    size = 38.dp,
                    shape = OrionShapes.Cookie9Shape
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.post_pin_frequent),
                        fontFamily = LocalAppFont.current,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(R.string.post_pin_help),
                        fontFamily = LocalAppFont.current,
                        fontSize = 12.sp,
                        color = colors.muted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        } else {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(
                    items = shortcuts,
                    key = { it.path }
                ) { shortcut ->
                    HomeShortcutCard(
                        shortcut = shortcut,
                        onClick = { onOpenShortcut(shortcut) },
                        onRemove = { onRemoveShortcut(shortcut) }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomeShortcutCard(
    shortcut: HomeShortcut,
    onClick: () -> Unit,
    onRemove: () -> Unit
) {
    val colors = ExpressiveTheme.colors
    val shape = RoundedCornerShape(22.dp)
    val (icon, accent) = remember(shortcut.kind, shortcut.isFolder, shortcut.isRemote, shortcut.path) {
        when {
            shortcut.path.startsWith("drive") || shortcut.path.startsWith("mega") || shortcut.path.startsWith("dropbox") ->
                Icons.Outlined.Cloud to ExpressiveTokens.OrionBlue
            shortcut.isRemote ->
                Icons.Outlined.Lan to ExpressiveTokens.OrionIndigo
            shortcut.isFolder ->
                Icons.Outlined.Folder to ExpressiveTokens.OrionAmber
            shortcut.kind == "image" ->
                Icons.Outlined.Image to ExpressiveTokens.OrionTeal
            shortcut.kind == "video" ->
                Icons.Outlined.VideoFile to ExpressiveTokens.OrionRose
            shortcut.kind == "audio" ->
                Icons.Outlined.AudioFile to ExpressiveTokens.OrionPurple
            shortcut.kind == "doc" ->
                Icons.Outlined.Description to ExpressiveTokens.OrionAmber
            shortcut.kind == "apk" ->
                Icons.Outlined.InstallMobile to ExpressiveTokens.OrionGreen
            shortcut.kind == "archive" ->
                Icons.Outlined.Archive to ExpressiveTokens.OrionIndigo
            else ->
                Icons.AutoMirrored.Outlined.InsertDriveFile to ExpressiveTokens.OrionSky
        }
    }

    Box(
        modifier = Modifier
            .width(152.dp)
            .clip(shape)
            .background(colors.container)
            .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), shape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onRemove
            )
            .padding(12.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                OrionTonalIcon(
                    icon = icon,
                    accent = accent,
                    size = 38.dp,
                    shape = OrionShapes.Cookie9Shape
                )

                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(colors.card)
                        .clickable(onClick = onRemove),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.post_unpin_name, shortcut.name),
                        tint = colors.muted,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }

            Column {
                Text(
                    text = shortcut.name,
                    fontFamily = LocalAppFont.current,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = shortcut.subtitle.ifBlank {
                        when {
                            shortcut.isRemote -> "Remote location"
                            shortcut.isFolder -> "Folder"
                            else -> "File"
                        }
                    },
                    fontFamily = LocalAppFont.current,
                    fontSize = 11.5.sp,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

