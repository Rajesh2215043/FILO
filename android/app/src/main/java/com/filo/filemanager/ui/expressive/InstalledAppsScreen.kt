package com.filo.filemanager.ui.expressive

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import android.util.LruCache
import androidx.annotation.StringRes
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.filo.filemanager.AppAction
import com.filo.filemanager.AppState
import com.filo.filemanager.InstalledAppItem
import com.filo.filemanager.R
import com.filo.filemanager.haptics.LocalHaptics
import com.filo.filemanager.ui.FolderPickerDialog
import com.filo.filemanager.ui.formatSize
import com.filo.filemanager.ui.theme.LocalAppFont
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.Locale

private enum class AppFilterTab {
    USER,
    SYSTEM,
    ALL
}

private enum class AppSortOption(@StringRes val labelRes: Int) {
    NAME(R.string.sort_name),
    SIZE(R.string.sort_size_label),
    UPDATED(R.string.installed_apps_sort_updated)
}

private data class InstalledAppActionTile(
    @StringRes val titleRes: Int,
    val subtitle: String,
    val icon: ImageVector,
    val destructive: Boolean = false,
    val onClick: () -> Unit
)

private object AppIconCache {
    val cache = object : LruCache<String, Bitmap>(160) {}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InstalledAppsScreen(
    state: AppState,
    onAction: (AppAction) -> Unit,
    onBack: () -> Unit,
    onTrashClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ExpressiveTheme.colors
    val haptics = LocalHaptics.current
    val context = LocalContext.current

    var filterTab by rememberSaveable { mutableStateOf(AppFilterTab.USER) }
    var sortOption by rememberSaveable { mutableStateOf(AppSortOption.NAME) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showSortMenu by remember { mutableStateOf(false) }

    var activeAppForSheet by remember { mutableStateOf<InstalledAppItem?>(null) }
    var appPendingFolderBackup by remember { mutableStateOf<InstalledAppItem?>(null) }
    var appPendingSafBackup by remember { mutableStateOf<InstalledAppItem?>(null) }
    var appPendingBackupOptions by remember { mutableStateOf<InstalledAppItem?>(null) }

    LaunchedEffect(Unit) {
        if (state.installedApps.isEmpty() && !state.installedAppsLoading) {
            onAction(AppAction.RefreshInstalledApps)
        }
    }

    BackHandler(enabled = searchOpen || activeAppForSheet != null || appPendingBackupOptions != null) {
        when {
            appPendingBackupOptions != null -> appPendingBackupOptions = null
            activeAppForSheet != null -> activeAppForSheet = null
            searchOpen -> {
                searchOpen = false
                searchQuery = ""
            }
        }
    }

    val uninstallLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        onAction(AppAction.RefreshInstalledApps)
    }

    val safBackupTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri: Uri? ->
        val targetApp = appPendingSafBackup
        appPendingSafBackup = null
        if (treeUri != null && targetApp != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (_: Exception) {}
            onAction(AppAction.BackupInstalledAppToSaf(targetApp, treeUri))
        }
    }

    val userCount = remember(state.installedApps) { state.installedApps.count { !it.isSystemApp } }
    val systemCount = remember(state.installedApps) { state.installedApps.count { it.isSystemApp } }

    val displayedApps = remember(state.installedApps, filterTab, sortOption, searchQuery) {
        val base = when (filterTab) {
            AppFilterTab.USER -> state.installedApps.filter { !it.isSystemApp }
            AppFilterTab.SYSTEM -> state.installedApps.filter { it.isSystemApp }
            AppFilterTab.ALL -> state.installedApps
        }
        val q = searchQuery.trim()
        val searched = if (q.isEmpty()) {
            base
        } else {
            base.filter {
                it.appName.contains(q, ignoreCase = true) ||
                    it.packageName.contains(q, ignoreCase = true)
            }
        }
        when (sortOption) {
            AppSortOption.NAME -> searched.sortedBy { it.appName.lowercase(Locale.getDefault()) }
            AppSortOption.SIZE -> searched.sortedByDescending { it.apkSizeBytes }
            AppSortOption.UPDATED -> searched.sortedByDescending { it.lastUpdateTime }
        }
    }

    val listState = rememberLazyListState()

    fun launchApp(app: InstalledAppItem) {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(app.packageName)
        if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(launchIntent)
            } catch (e: Exception) {
                onAction(AppAction.ShowToast(context.getString(R.string.installed_apps_unable_to_open, app.appName)))
            }
        } else {
            onAction(AppAction.ShowToast(context.getString(R.string.installed_apps_no_launcher, app.appName)))
        }
    }

    fun openAppInfo(app: InstalledAppItem) {
        try {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", app.packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            onAction(AppAction.ShowToast(context.getString(R.string.installed_apps_app_info_failed)))
        }
    }

    fun requestUninstall(app: InstalledAppItem) {
        try {
            val intent = Intent(Intent.ACTION_DELETE).apply {
                data = Uri.parse("package:${app.packageName}")
            }
            uninstallLauncher.launch(intent)
        } catch (_: Exception) {
            onAction(AppAction.ShowToast(context.getString(R.string.installed_apps_uninstaller_failed)))
        }
    }

    fun shareApp(app: InstalledAppItem) {
        onAction(AppAction.ShowToast(context.getString(R.string.installed_apps_preparing_share)))
        onAction(
            AppAction.ShareInstalledApp(app) { apkFile, mimeType ->
                try {
                    val uri = FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        apkFile
                    )
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = mimeType
                        putExtra(Intent.EXTRA_STREAM, uri)
                        putExtra(Intent.EXTRA_SUBJECT, "${app.appName} (${app.versionName})")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(shareIntent, context.getString(R.string.installed_apps_share_name, app.appName)))
                } catch (e: Exception) {
                    onAction(AppAction.ShowToast(context.getString(R.string.installed_apps_share_failed, e.localizedMessage ?: context.getString(R.string.error_content_desc))))
                }
            }
        )
    }

    Column(modifier = modifier.fillMaxSize()) {
        OrionTopBar(
            title = stringResource(R.string.cat_installed_apps),
            subtitle = if (state.installedAppsLoading && state.installedApps.isEmpty()) {
                stringResource(R.string.installed_apps_scanning)
            } else {
                pluralStringResource(
                    R.plurals.installed_apps_count_and_size,
                    displayedApps.size,
                    displayedApps.size,
                    formatSize(displayedApps.sumOf { it.apkSizeBytes })
                )
            },
            onBack = onBack,
            actions = {
                OrionFilterIconButton(
                    icon = Icons.Outlined.Search,
                    contentDescription = stringResource(R.string.installed_apps_search),
                    selected = searchOpen || searchQuery.isNotEmpty(),
                    onClick = {
                        searchOpen = !searchOpen
                        if (!searchOpen) searchQuery = ""
                    }
                )
                Box {
                    OrionFilterIconButton(
                        icon = Icons.AutoMirrored.Outlined.Sort,
                        contentDescription = stringResource(R.string.installed_apps_sort),
                        selected = sortOption != AppSortOption.NAME,
                        onClick = { showSortMenu = true }
                    )
                    DropdownMenu(
                        expanded = showSortMenu,
                        onDismissRequest = { showSortMenu = false },
                        containerColor = colors.container,
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        AppSortOption.entries.forEach { opt ->
                            val selected = opt == sortOption
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = stringResource(R.string.installed_apps_sort_by, stringResource(opt.labelRes)),
                                        fontFamily = LocalAppFont.current,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (selected) colors.accent else colors.text
                                    )
                                },
                                trailingIcon = if (selected) {
                                    { Icon(Icons.Default.Check, null, tint = colors.accent, modifier = Modifier.size(18.dp)) }
                                } else null,
                                onClick = {
                                    sortOption = opt
                                    showSortMenu = false
                                }
                            )
                        }
                    }
                }
                OrionSettingsAndTrashActions(
                    onSettingsClick = { onAction(AppAction.SetShowSettingsScreen(true)) },
                    onTrashClick = onTrashClick,
                    trashBadgeCount = state.trashFiles.size
                )
            }
        )

        AnimatedVisibility(
            visible = searchOpen,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 8.dp)
                    .clip(CircleShape)
                    .background(colors.card)
                    .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), CircleShape)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Outlined.Search, null, tint = colors.muted, modifier = Modifier.size(18.dp))
                BasicTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    singleLine = true,
                    textStyle = TextStyle(
                        fontFamily = LocalAppFont.current,
                        fontSize = 14.sp,
                        color = colors.text
                    ),
                    cursorBrush = SolidColor(colors.accent),
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    stringResource(R.string.installed_apps_search_hint),
                                    fontFamily = LocalAppFont.current,
                                    fontSize = 14.sp,
                                    color = colors.muted
                                )
                            }
                            inner()
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
                if (searchQuery.isNotEmpty()) {
                    IconButton(
                        onClick = { searchQuery = "" },
                        modifier = Modifier.size(22.dp)
                    ) {
                        Icon(Icons.Default.Close, stringResource(R.string.clear_content_desc), tint = colors.muted, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        // Filter pills row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OrionChoicePill(
                selected = filterTab == AppFilterTab.USER,
                label = stringResource(R.string.installed_apps_user_count, userCount),
                icon = Icons.Outlined.Apps,
                onClick = { filterTab = AppFilterTab.USER }
            )
            OrionChoicePill(
                selected = filterTab == AppFilterTab.SYSTEM,
                label = stringResource(R.string.installed_apps_system_count, systemCount),
                icon = Icons.Outlined.Android,
                onClick = { filterTab = AppFilterTab.SYSTEM }
            )
            OrionChoicePill(
                selected = filterTab == AppFilterTab.ALL,
                label = stringResource(R.string.installed_apps_all_count, state.installedApps.size),
                onClick = { filterTab = AppFilterTab.ALL }
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        PullToRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = { onAction(AppAction.RefreshInstalledApps) },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            when {
                state.installedAppsLoading && state.installedApps.isEmpty() -> {
                    OrionListSkeleton(rows = 8)
                }
                displayedApps.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState()),
                        contentAlignment = Alignment.Center
                    ) {
                        OrionEmptyState(
                            icon = if (searchQuery.isNotEmpty()) Icons.Outlined.SearchOff else Icons.Outlined.Apps,
                            title = if (searchQuery.isNotEmpty()) stringResource(R.string.installed_apps_no_matches) else stringResource(R.string.installed_apps_no_apps),
                            body = if (searchQuery.isNotEmpty()) {
                                stringResource(R.string.installed_apps_search_again)
                            } else {
                                stringResource(R.string.installed_apps_refresh_hint)
                            },
                            accent = ExpressiveTokens.OrionGreen,
                            actionLabel = if (searchQuery.isNotEmpty()) stringResource(R.string.installed_apps_clear_search) else stringResource(R.string.installed_apps_refresh),
                            onAction = {
                                if (searchQuery.isNotEmpty()) searchQuery = ""
                                else onAction(AppAction.RefreshInstalledApps)
                            }
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                        contentPadding = PaddingValues(top = 4.dp, bottom = 130.dp)
                    ) {
                        itemsIndexed(
                            items = displayedApps,
                            key = { _, app -> app.packageName },
                            contentType = { _, _ -> "installed_app_row" }
                        ) { index, app ->
                            InstalledAppRow(
                                app = app,
                                index = index,
                                totalCount = displayedApps.size,
                                onClick = {
                                    haptics.tap()
                                    activeAppForSheet = app
                                },
                                onOpenClick = {
                                    haptics.tap()
                                    launchApp(app)
                                },
                                onMoreClick = {
                                    haptics.tap()
                                    activeAppForSheet = app
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    // Main App Actions Bottom Sheet
    val selectedApp = activeAppForSheet
    if (selectedApp != null) {
        InstalledAppActionsSheet(
            app = selectedApp,
            hasShizuku = state.hasShizuku,
            onDismiss = { activeAppForSheet = null },
            onOpen = {
                activeAppForSheet = null
                launchApp(selectedApp)
            },
            onAppInfo = {
                activeAppForSheet = null
                openAppInfo(selectedApp)
            },
            onBackup = {
                activeAppForSheet = null
                appPendingBackupOptions = selectedApp
            },
            onShare = {
                activeAppForSheet = null
                shareApp(selectedApp)
            },
            onUninstall = {
                activeAppForSheet = null
                requestUninstall(selectedApp)
            },
            onSilentUninstall = {
                activeAppForSheet = null
                onAction(AppAction.SilentUninstallApp(selectedApp.packageName, selectedApp.appName))
            },
            onCopyPackage = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.installed_apps_package_name), selectedApp.packageName))
                onAction(AppAction.ShowToast(context.getString(R.string.installed_apps_copied, selectedApp.packageName)))
            }
        )
    }

    // Backup Destination Chooser Sheet
    val backupOptionApp = appPendingBackupOptions
    if (backupOptionApp != null) {
        val defaultBackupDir = remember {
            File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "FILO Backups"
            ).absolutePath
        }
        val extLabel = if (backupOptionApp.splitApkPaths.isNotEmpty()) stringResource(R.string.installed_apps_split_bundle) else ".apk"
        ModalBottomSheet(
            onDismissRequest = { appPendingBackupOptions = null },
            containerColor = colors.container,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.installed_apps_backup_name, backupOptionApp.appName),
                    fontFamily = LocalAppFont.current,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.text,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                Text(
                    text = stringResource(R.string.installed_apps_export_metadata, extLabel, formatSize(backupOptionApp.apkSizeBytes)),
                    fontFamily = LocalAppFont.current,
                    fontSize = 12.5.sp,
                    color = colors.muted,
                    modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 4.dp)
                )

                SheetActionTile(
                    icon = Icons.Outlined.DownloadDone,
                    title = stringResource(R.string.installed_apps_backup_default),
                    subtitle = stringResource(R.string.installed_apps_backup_default_desc),
                    shape = orionSegmentedShape(0, 3),
                    accent = ExpressiveTokens.OrionGreen,
                    onClick = {
                        appPendingBackupOptions = null
                        onAction(AppAction.BackupInstalledApp(backupOptionApp, defaultBackupDir))
                    }
                )
                SheetActionTile(
                    icon = Icons.Outlined.FolderOpen,
                    title = stringResource(R.string.installed_apps_backup_local),
                    subtitle = stringResource(R.string.installed_apps_backup_local_desc),
                    shape = orionSegmentedShape(1, 3),
                    accent = ExpressiveTokens.OrionBlue,
                    onClick = {
                        appPendingBackupOptions = null
                        appPendingFolderBackup = backupOptionApp
                    }
                )
                SheetActionTile(
                    icon = Icons.Outlined.SdCard,
                    title = stringResource(R.string.installed_apps_backup_saf),
                    subtitle = stringResource(R.string.installed_apps_backup_saf_desc),
                    shape = orionSegmentedShape(2, 3),
                    accent = ExpressiveTokens.OrionAmber,
                    onClick = {
                        appPendingBackupOptions = null
                        appPendingSafBackup = backupOptionApp
                        safBackupTreeLauncher.launch(null)
                    }
                )
            }
        }
    }

    val folderPickApp = appPendingFolderBackup
    if (folderPickApp != null) {
        FolderPickerDialog(
            initialPath = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath,
            onDismiss = { appPendingFolderBackup = null },
            onFolderSelected = { chosenDir ->
                appPendingFolderBackup = null
                onAction(AppAction.BackupInstalledApp(folderPickApp, chosenDir))
            },
            confirmLabel = stringResource(R.string.installed_apps_backup_here)
        )
    }
}

@Composable
private fun rememberAppIconBitmap(packageName: String, sizeDp: Dp): Bitmap? {
    val context = LocalContext.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val sizePx = with(density) { sizeDp.roundToPx() }.coerceIn(48, 192)
    val icon by produceState<Bitmap?>(initialValue = AppIconCache.cache.get(packageName), key1 = packageName) {
        if (value != null) return@produceState
        val loaded = withContext(Dispatchers.IO) {
            try {
                val drawable = context.packageManager.getApplicationIcon(packageName)
                if (drawable is BitmapDrawable && drawable.bitmap != null && !drawable.bitmap.isRecycled) {
                    drawable.bitmap
                } else {
                    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bmp)
                    drawable.setBounds(0, 0, canvas.width, canvas.height)
                    drawable.draw(canvas)
                    bmp
                }
            } catch (_: Exception) {
                null
            }
        }
        if (loaded != null) {
            AppIconCache.cache.put(packageName, loaded)
            value = loaded
        }
    }
    return icon
}

@Composable
private fun AppIconView(
    packageName: String,
    appName: String,
    size: Dp = 44.dp
) {
    val bmp = rememberAppIconBitmap(packageName, size)
    val shape = RoundedCornerShape(12.dp)
    if (bmp != null) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = appName,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size)
                .clip(shape)
        )
    } else {
        OrionTonalIcon(
            icon = Icons.Outlined.Android,
            accent = ExpressiveTokens.OrionGreen,
            size = size,
            shape = OrionShapes.Cookie9Shape
        )
    }
}

@Composable
private fun InstalledAppRow(
    app: InstalledAppItem,
    index: Int,
    totalCount: Int,
    onClick: () -> Unit,
    onOpenClick: () -> Unit,
    onMoreClick: () -> Unit
) {
    val colors = ExpressiveTheme.colors
    val rowShape = orionSegmentedShape(index, totalCount, outerRadius = 22.dp, innerRadius = 6.dp)
    val metadata = if (app.splitApkPaths.isNotEmpty()) {
        stringResource(
            R.string.installed_apps_row_metadata_split,
            app.versionName, formatSize(app.apkSizeBytes), stringResource(R.string.installed_apps_split_badge)
        )
    } else {
        stringResource(R.string.installed_apps_row_metadata, app.versionName, formatSize(app.apkSizeBytes))
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(rowShape)
            .background(colors.container)
            .border(0.5.dp, colors.line.copy(alpha = colors.lineAlpha * 0.6f), rowShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppIconView(packageName = app.packageName, appName = app.appName, size = 44.dp)

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = app.appName,
                    fontFamily = LocalAppFont.current,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (app.isSystemApp) {
                    Surface(
                        shape = CircleShape,
                        color = colors.card,
                        border = BorderStroke(0.5.dp, colors.line.copy(alpha = colors.lineAlpha))
                    ) {
                        Text(
                            text = stringResource(R.string.installed_apps_system_badge),
                            fontFamily = LocalAppFont.current,
                            fontSize = 10.sp,
                            color = colors.muted,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = metadata,
                fontFamily = LocalAppFont.current,
                fontSize = 12.sp,
                color = colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = app.packageName,
                fontFamily = LocalAppFont.current,
                fontSize = 11.sp,
                color = colors.muted.copy(alpha = 0.72f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (app.isLaunchable) {
            Spacer(modifier = Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(colors.accent.copy(alpha = 0.14f))
                    .clickable(onClick = onOpenClick)
                    .padding(horizontal = 11.dp, vertical = 6.dp)
            ) {
                Text(
                    text = stringResource(R.string.open_action),
                    fontFamily = LocalAppFont.current,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.accent
                )
            }
        }

        IconButton(
            onClick = onMoreClick,
            modifier = Modifier.size(34.dp)
        ) {
            Icon(
                imageVector = Icons.Default.MoreVert,
                contentDescription = stringResource(R.string.installed_apps_actions),
                tint = colors.muted,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InstalledAppActionsSheet(
    app: InstalledAppItem,
    hasShizuku: Boolean,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onAppInfo: () -> Unit,
    onBackup: () -> Unit,
    onShare: () -> Unit,
    onUninstall: () -> Unit,
    onSilentUninstall: () -> Unit,
    onCopyPackage: () -> Unit
) {
    val colors = ExpressiveTheme.colors
    val locale = LocalConfiguration.current.locales[0]
    val updatedStr = if (app.lastUpdateTime > 0L) {
        remember(app.lastUpdateTime, locale) {
            DateFormat.getDateInstance(DateFormat.MEDIUM, locale).format(Date(app.lastUpdateTime))
        }
    } else {
        stringResource(R.string.installed_apps_unknown_date)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.container,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            // App header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppIconView(packageName = app.packageName, appName = app.appName, size = 52.dp)
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = app.appName,
                        fontFamily = LocalAppFont.current,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = app.packageName,
                        fontFamily = LocalAppFont.current,
                        fontSize = 12.sp,
                        color = colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(
                            R.string.installed_apps_detail_metadata,
                            app.versionName, app.versionCode, formatSize(app.apkSizeBytes), updatedStr
                        ),
                        fontFamily = LocalAppFont.current,
                        fontSize = 11.5.sp,
                        color = colors.muted.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Quick horizontal action row
            val actions = buildList {
                if (app.isLaunchable) {
                    add(Triple(R.string.open_action, Icons.AutoMirrored.Outlined.OpenInNew, onOpen))
                }
                add(Triple(R.string.app_info, Icons.Outlined.Info, onAppInfo))
                add(Triple(R.string.installed_apps_backup, Icons.Outlined.SaveAlt, onBackup))
                add(Triple(R.string.share, Icons.Outlined.Share, onShare))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                actions.forEach { (labelRes, icon, callback) ->
                    val label = stringResource(labelRes)
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(18.dp))
                            .background(colors.card)
                            .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), RoundedCornerShape(18.dp))
                            .clickable(onClick = callback)
                            .padding(vertical = 12.dp, horizontal = 6.dp)
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = label,
                            tint = colors.accent,
                            modifier = Modifier.size(21.dp)
                        )
                        Spacer(modifier = Modifier.height(5.dp))
                        Text(
                            text = label,
                            fontFamily = LocalAppFont.current,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.text,
                            maxLines = 2,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            val splitBackupDesc = stringResource(
                if (app.splitApkPaths.isNotEmpty()) R.string.installed_apps_export_split_desc
                else R.string.installed_apps_save_apk_desc
            )
            val uninstallDesc = stringResource(R.string.installed_apps_uninstall_desc)
            val silentUninstallDesc = stringResource(R.string.installed_apps_silent_uninstall_desc)
            val systemManageDesc = stringResource(R.string.installed_apps_system_manage_desc)
            val listTiles = buildList {
                add(InstalledAppActionTile(R.string.installed_apps_backup_apk, splitBackupDesc, Icons.Outlined.SaveAlt, onClick = onBackup))
                add(InstalledAppActionTile(R.string.installed_apps_copy_package, app.packageName, Icons.Outlined.ContentCopy, onClick = onCopyPackage))
                if (!app.isSystemApp) {
                    add(InstalledAppActionTile(R.string.installed_apps_uninstall, uninstallDesc, Icons.Outlined.DeleteOutline, destructive = true, onClick = onUninstall))
                    if (hasShizuku) {
                        add(InstalledAppActionTile(R.string.installed_apps_silent_uninstall, silentUninstallDesc, Icons.Outlined.Bolt, destructive = true, onClick = onSilentUninstall))
                    }
                } else {
                    add(InstalledAppActionTile(R.string.installed_apps_system_manage, systemManageDesc, Icons.Outlined.DeleteOutline, onClick = onAppInfo))
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                listTiles.forEachIndexed { idx, tile ->
                    val accent = if (tile.destructive) ExpressiveTokens.OrionRose else colors.accent
                    SheetActionTile(
                        icon = tile.icon,
                        title = stringResource(tile.titleRes),
                        subtitle = tile.subtitle,
                        shape = orionSegmentedShape(idx, listTiles.size),
                        accent = accent,
                        isDestructive = tile.destructive,
                        onClick = tile.onClick
                    )
                }
            }
        }
    }
}

@Composable
private fun SheetActionTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    shape: androidx.compose.ui.graphics.Shape,
    accent: Color,
    isDestructive: Boolean = false,
    onClick: () -> Unit
) {
    val colors = ExpressiveTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (isDestructive) accent.copy(alpha = 0.08f) else colors.card)
            .border(
                0.75.dp,
                if (isDestructive) accent.copy(alpha = 0.25f) else colors.line.copy(alpha = colors.lineAlpha * 0.7f),
                shape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OrionTonalIcon(
            icon = icon,
            accent = accent,
            size = 38.dp,
            shape = OrionShapes.Cookie9Shape
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = LocalAppFont.current,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                color = if (isDestructive) accent else colors.text
            )
            Text(
                text = subtitle,
                fontFamily = LocalAppFont.current,
                fontSize = 12.sp,
                color = colors.muted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
